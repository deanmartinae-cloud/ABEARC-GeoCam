package ph.gov.davaocity.geocamera;

import android.Manifest;
import android.app.AlertDialog;
import android.app.PendingIntent;
import android.content.Intent;
import android.graphics.Color;
import android.graphics.drawable.ColorDrawable;
import android.net.Uri;
import android.content.pm.PackageManager;
import android.content.SharedPreferences;
import android.os.Build;
import android.os.Bundle;
import android.provider.MediaStore;
import android.view.MotionEvent;
import android.view.ScaleGestureDetector;
import android.view.View;
import android.view.ViewConfiguration;
import android.widget.PopupWindow;
import android.widget.Button;
import android.widget.ImageButton;
import android.widget.LinearLayout;
import android.widget.TextView;
import android.widget.Toast;

import androidx.activity.result.ActivityResultLauncher;
import androidx.activity.result.IntentSenderRequest;
import androidx.activity.result.contract.ActivityResultContracts;
import androidx.appcompat.app.AppCompatActivity;
import androidx.appcompat.app.AppCompatDelegate;
import androidx.core.content.ContextCompat;
import androidx.recyclerview.widget.GridLayoutManager;
import androidx.recyclerview.widget.RecyclerView;

import java.io.InputStream;
import java.io.OutputStream;
import java.util.ArrayList;
import java.util.Collections;
import java.util.Comparator;
import java.util.HashSet;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Locale;
import java.util.Set;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;
import java.util.concurrent.atomic.AtomicInteger;

public class GalleryActivity extends AppCompatActivity {
    private RecyclerView recyclerView;
    private TextView emptyText, titleText;
    private PhotoAdapter adapter;
    private GridLayoutManager gridLayoutManager;
    private ScaleGestureDetector scaleDetector;
    private static final int SLIDE_SELECT_DELAY_MS = 500;
    private int spanCount = 3;
    private LinearLayout selectionBar;
    private ImageButton bottomSyncButton;
    private boolean slideSelecting = false;
    private int lastSlidePosition = RecyclerView.NO_POSITION;
    private int slideStartPosition = RecyclerView.NO_POSITION;
    private float slideStartX = 0f;
    private float slideStartY = 0f;
    private int touchSlop = 0;
    private boolean suppressNextClick = false;
    private boolean slidePaintSelect = true;
    private final Set<Integer> slideChangedPositions = new HashSet<>();
    private Runnable pendingSlideSelect;
    private Runnable autoScrollSelect;
    private float lastSelectX = 0f;
    private float lastSelectY = 0f;
    private int autoScrollDirection = 0;
    private final ExecutorService loader = Executors.newSingleThreadExecutor();
    private volatile boolean loading = false;
    private volatile boolean destroyed = false;
    private final AtomicInteger loadGeneration = new AtomicInteger(0);

    private final ActivityResultLauncher<String> readPermissionLauncher = registerForActivityResult(
            new ActivityResultContracts.RequestPermission(), granted -> loadPhotosAsync());
    private final ActivityResultLauncher<IntentSenderRequest> deletePermissionLauncher =
            registerForActivityResult(new ActivityResultContracts.StartIntentSenderForResult(), result -> {
                if (result.getResultCode() == RESULT_OK) {
                    Toast.makeText(this, "Selected photos deleted.", Toast.LENGTH_SHORT).show();
                    adapter.setSelecting(false);
                    loadPhotosAsync();
                } else {
                    Toast.makeText(this, "Delete cancelled.", Toast.LENGTH_SHORT).show();
                }
            });

    @Override protected void onCreate(Bundle savedInstanceState) {
        AppCompatDelegate.setDefaultNightMode(AppCompatDelegate.MODE_NIGHT_FOLLOW_SYSTEM);
        super.onCreate(savedInstanceState);
        setContentView(R.layout.activity_gallery);
        enterImmersiveFullScreen();
        recyclerView = findViewById(R.id.recyclerView);
        emptyText = findViewById(R.id.emptyText);
        titleText = findViewById(R.id.titleText);
        touchSlop = ViewConfiguration.get(this).getScaledTouchSlop();
        ImageButton backButton = findViewById(R.id.backButton);
        ImageButton refreshButton = findViewById(R.id.refreshButton);
        ImageButton gridButton = findViewById(R.id.gridButton);
        ImageButton moreButton = findViewById(R.id.moreButton);
        Button selectAllButton = findViewById(R.id.selectAllButton);
        Button sendButton = findViewById(R.id.sendButton);
        bottomSyncButton = findViewById(R.id.bottomSyncButton);
        ImageButton shareButton = findViewById(R.id.shareButton);
        ImageButton deleteButton = findViewById(R.id.deleteButton);
        selectionBar = findViewById(R.id.selectionBar);
        selectAllButton.setAllCaps(false);
        selectAllButton.setSingleLine(true);
        selectAllButton.setTextColor(ContextCompat.getColor(this, R.color.colorAccentBlue));

        recyclerView.setHasFixedSize(true);
        recyclerView.setItemViewCacheSize(18);
        spanCount = getSharedPreferences(GeoUtils.PREFS, MODE_PRIVATE).getInt("gallery_grid_span", 3);
        gridLayoutManager = new GridLayoutManager(this, spanCount);
        recyclerView.setLayoutManager(gridLayoutManager);
        adapter = new PhotoAdapter(new PhotoAdapter.Listener() {
            @Override public void onClick(PhotoItem item, int position) {
                if (adapter.isSelecting()) {
                    if (suppressNextClick) {
                        suppressNextClick = false;
                        updateSelectionUi(sendButton);
                        return;
                    }
                    adapter.toggle(item);
                    updateSelectionUi(sendButton);
                    return;
                }
                Intent i = new Intent(GalleryActivity.this, PhotoViewerActivity.class);
                i.putExtra("startPosition", Math.max(0, position));
                i.putExtra("uri", item.uri.toString());
                startActivity(i);
            }

            @Override public void onLongClick(PhotoItem item, int position) {
                if (suppressNextClick) return;
                adapter.setSelecting(true);
                adapter.toggle(item);
                updateSelectionUi(sendButton);
            }
        });
        recyclerView.setAdapter(adapter);
        recyclerView.setItemAnimator(null);
        gridLayoutManager.setSpanSizeLookup(new GridLayoutManager.SpanSizeLookup() {
            @Override public int getSpanSize(int position) {
                return adapter != null && !adapter.isPhotoPosition(position) ? spanCount : 1;
            }
        });
        applyGridSpan(gridButton, spanCount);
        scaleDetector = new ScaleGestureDetector(this, new ScaleGestureDetector.SimpleOnScaleGestureListener() {
            @Override public boolean onScale(ScaleGestureDetector detector) {
                if (detector.getScaleFactor() > 1.08f) return changeGridSpan(gridButton, -1);
                if (detector.getScaleFactor() < 0.92f) return changeGridSpan(gridButton, 1);
                return false;
            }
        });
        recyclerView.addOnItemTouchListener(new RecyclerView.SimpleOnItemTouchListener() {
            @Override public boolean onInterceptTouchEvent(RecyclerView rv, MotionEvent event) {
                return handleSlideSelect(event, sendButton);
            }

            @Override public void onTouchEvent(RecyclerView rv, MotionEvent event) {
                handleSlideSelect(event, sendButton);
            }
        });
        recyclerView.setOnTouchListener((v, event) -> {
            scaleDetector.onTouchEvent(event);
            if (event.getPointerCount() > 1) resetSlideSelect();
            return event.getPointerCount() > 1 && event.getActionMasked() != MotionEvent.ACTION_UP;
        });
        backButton.setOnClickListener(v -> {
            if (adapter.isSelecting()) {
                adapter.setSelecting(false);
                updateSelectionUi(sendButton);
            } else finish();
        });
        refreshButton.setOnClickListener(v -> ensurePermissionAndLoad());
        gridButton.setOnClickListener(v -> changeGridSpan(gridButton, spanCount >= 6 ? -4 : 1));
        moreButton.setOnClickListener(v -> showMoreMenu(v, sendButton));
        selectAllButton.setOnClickListener(v -> {
            if (adapter.selectedCount() >= adapter.totalCount()) adapter.clearSelection();
            else adapter.selectItems(adapter.allItems());
            updateSelectionUi(sendButton);
        });
        sendButton.setOnClickListener(v -> confirmSendToAbeArc());
        bottomSyncButton.setOnClickListener(v -> confirmSendToAbeArc());
        shareButton.setOnClickListener(v -> shareSelected());
        deleteButton.setOnClickListener(v -> confirmDeleteSelected());
        ensurePermissionAndLoad();
    }

    private boolean changeGridSpan(ImageButton gridButton, int delta) {
        int next = Math.max(2, Math.min(6, spanCount + delta));
        if (next == spanCount) return false;
        applyGridSpan(gridButton, next);
        return true;
    }

    private void applyGridSpan(ImageButton gridButton, int next) {
        spanCount = Math.max(2, Math.min(6, next));
        if (gridLayoutManager != null) gridLayoutManager.setSpanCount(spanCount);
        if (adapter != null) adapter.setThumbHeightDp(thumbHeightForSpan(spanCount));
        if (gridButton != null) gridButton.setContentDescription(spanCount + " column grid");
        getSharedPreferences(GeoUtils.PREFS, MODE_PRIVATE).edit().putInt("gallery_grid_span", spanCount).apply();
    }

    private int thumbHeightForSpan(int span) {
        return Math.max(58, (getResources().getConfiguration().screenWidthDp - 4) / Math.max(1, span));
    }

    private void updateSelectionUi(Button sendButton) {
        Button selectAllButton = findViewById(R.id.selectAllButton);
        updateSelectionUi(selectAllButton, sendButton);
    }

    private void updateSelectionUi(Button selectAllButton, Button sendButton) {
        int count = adapter.selectedItems().size();
        boolean signedIn = AbeArcClient.isSignedIn(this);
        titleText.setText(adapter.isSelecting() && count > 0 ? count + " selected" : "");
        selectAllButton.setVisibility(adapter.isSelecting() ? View.VISIBLE : View.GONE);
        selectAllButton.setText(adapter.isSelecting() && adapter.totalCount() > 0 && count >= adapter.totalCount() ? "Deselect" : "All");
        sendButton.setVisibility(View.GONE);
        if (selectionBar != null) selectionBar.setVisibility(adapter.isSelecting() && count > 0 ? View.VISIBLE : View.GONE);
        if (bottomSyncButton != null) bottomSyncButton.setVisibility(signedIn ? View.VISIBLE : View.GONE);
    }

    private void shareSelected() {
        List<PhotoItem> selected = adapter.selectedItems();
        if (selected.isEmpty()) return;
        ArrayList<Uri> uris = new ArrayList<>();
        for (PhotoItem item : selected) uris.add(item.uri);
        Intent share = new Intent(Intent.ACTION_SEND_MULTIPLE);
        share.setType("image/jpeg");
        share.putParcelableArrayListExtra(Intent.EXTRA_STREAM, uris);
        share.addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION);
        startActivity(Intent.createChooser(share, "Share selected photos"));
    }

    private void confirmSendToAbeArc() {
        List<PhotoItem> selected = adapter.selectedItems();
        if (selected.isEmpty()) return;
        AbeArcClient.send(this, selected, uploadedPhotos -> {
            adapter.deselectItems(uploadedPhotos);
            if (adapter.selectedCount() == 0) adapter.setSelecting(false);
            updateSelectionUi(findViewById(R.id.sendButton));
        });
    }

    private void confirmDeleteSelected() {
        int count = adapter.selectedItems().size();
        if (count == 0) return;
        DialogUi.show(new AlertDialog.Builder(this)
                .setTitle("Delete selected photos?")
                .setMessage("This will remove " + count + " selected photo" + (count == 1 ? "." : "s."))
                .setNegativeButton("Cancel", null)
                .setPositiveButton("Delete", (d, w) -> deleteSelected())
                .create());
    }

    private void deleteSelected() {
        List<PhotoItem> selected = adapter.selectedItems();
        if (selected.isEmpty()) return;
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.R) {
            ArrayList<Uri> uris = new ArrayList<>();
            for (PhotoItem item : selected) uris.add(item.uri);
            PendingIntent request = MediaStore.createDeleteRequest(getContentResolver(), uris);
            deletePermissionLauncher.launch(new IntentSenderRequest.Builder(request.getIntentSender()).build());
            return;
        }
        int deleted = 0;
        for (PhotoItem item : selected) {
            try {
                if (getContentResolver().delete(item.uri, null, null) > 0) deleted++;
            } catch (Exception ignored) {
                if (item.path != null && new java.io.File(item.path).delete()) deleted++;
            }
        }
        Toast.makeText(this, deleted + " photo" + (deleted == 1 ? "" : "s") + " deleted.", Toast.LENGTH_SHORT).show();
        adapter.setSelecting(false);
        loadPhotosAsync();
    }

    private void showCategoryActionDialog(boolean move) {
        List<PhotoItem> selected = adapter.selectedItems();
        if (selected.isEmpty()) return;
        List<String> categories = FolderPreferences.getFolders(getSharedPreferences(GeoUtils.PREFS, MODE_PRIVATE));
        String[] labels = categories.toArray(new String[0]);
        DialogUi.show(new AlertDialog.Builder(this)
                .setTitle(move ? "Move to Category" : "Copy to Category")
                .setItems(labels, (dialog, which) -> copyOrMoveToCategory(labels[which], move))
                .setNegativeButton("Cancel", null)
                .create());
    }

    private void copyOrMoveToCategory(String category, boolean move) {
        List<PhotoItem> selected = adapter.selectedItems();
        if (selected.isEmpty()) return;
        loader.execute(() -> {
            int copied = 0;
            try {
                for (PhotoItem item : selected) {
                    copyToCategory(item, category);
                    copied++;
                }
                int finalCopied = copied;
                runOnUiThread(() -> {
                    Toast.makeText(this, (move ? "Moved " : "Copied ") + finalCopied + " photo(s).", Toast.LENGTH_SHORT).show();
                    if (move) deleteSelected();
                    else loadPhotosAsync();
                });
            } catch (Exception e) {
                int finalCopied = copied;
                runOnUiThread(() -> Toast.makeText(this, "Copied " + finalCopied + " before failing.", Toast.LENGTH_LONG).show());
            }
        });
    }

    private void copyToCategory(PhotoItem item, String category) throws Exception {
        String[] parts = AbeArcClient.folderLabel(item).split(" / ", -1);
        String relativePath = GeoUtils.DCIM_RELATIVE + "/"
                + GeoUtils.sanitizePathSegment(cleanGroup(parts, 0, AdminBoundaryLookup.UNKNOWN_DISTRICT), AdminBoundaryLookup.UNKNOWN_DISTRICT) + "/"
                + GeoUtils.sanitizePathSegment(cleanGroup(parts, 1, AdminBoundaryLookup.UNKNOWN_BARANGAY), AdminBoundaryLookup.UNKNOWN_BARANGAY) + "/"
                + GeoUtils.sanitizePathSegment(category, FolderPreferences.SAFE_DEFAULT) + "/"
                + GeoUtils.sanitizePathSegment(cleanGroup(parts, 3, GeoUtils.dateFolder(item.dateTaken)), GeoUtils.dateFolder(item.dateTaken));
        String name = uniqueCopyName(item.name);
        Uri outUri = GeoUtils.createMediaStoreImageAtRelativePath(this, relativePath, name, item.dateTaken);
        try {
            try (InputStream in = getContentResolver().openInputStream(item.uri);
                 OutputStream out = getContentResolver().openOutputStream(outUri, "w")) {
                if (in == null || out == null) throw new IllegalStateException("Cannot open photo stream.");
                byte[] buffer = new byte[1024 * 128];
                int read;
                while ((read = in.read(buffer)) != -1) out.write(buffer, 0, read);
            }
            GeoUtils.finishMediaStoreImage(this, outUri);
        } catch (Exception e) {
            getContentResolver().delete(outUri, null, null);
            throw e;
        }
    }

    private String uniqueCopyName(String original) {
        String safe = original == null || original.trim().isEmpty()
                ? "ABED_" + GeoUtils.fileStamp(System.currentTimeMillis()) + ".jpg"
                : original.trim();
        int dot = safe.lastIndexOf('.');
        String base = dot > 0 ? safe.substring(0, dot) : safe;
        String ext = dot > 0 ? safe.substring(dot) : ".jpg";
        return base + "_" + System.currentTimeMillis() + ext;
    }

    private void showMoreMenu(View anchor, Button sendButton) {
        LinearLayout menu = new LinearLayout(this);
        menu.setOrientation(LinearLayout.VERTICAL);
        menu.setBackgroundResource(R.drawable.dialog_rounded_bg);
        menu.setPadding(0, dp(8), 0, dp(8));

        int popupWidth = dp(196);
        PopupWindow popup = new PopupWindow(menu, popupWidth, LinearLayout.LayoutParams.WRAP_CONTENT, true);
        popup.setBackgroundDrawable(new ColorDrawable(Color.TRANSPARENT));
        popup.setOutsideTouchable(true);
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.LOLLIPOP) popup.setElevation(dp(10));

        if (adapter.isSelecting() && !adapter.selectedItems().isEmpty()) {
            addMoreMenuRow(menu, "Copy to Category", () -> {
                popup.dismiss();
                showCategoryActionDialog(false);
            });
            addMoreMenuRow(menu, "Move to Category", () -> {
                popup.dismiss();
                showCategoryActionDialog(true);
            });
            if (AbeArcClient.isSignedIn(this)) {
                addMoreMenuRow(menu, "Send to ABEARC", () -> {
                    popup.dismiss();
                    confirmSendToAbeArc();
                });
            }
        } else {
            addMoreMenuRow(menu, "Select", () -> {
                popup.dismiss();
                adapter.setSelecting(true);
                updateSelectionUi(sendButton);
            });
            addMoreMenuRow(menu, "Select by group", () -> {
                popup.dismiss();
                chooseGroup("Select by group", field -> selectByGroup(field, sendButton));
            });
            addMoreMenuRow(menu, "Group by", () -> {
                popup.dismiss();
                chooseGroup("Group by", this::groupBy);
            });
        }

        popup.showAsDropDown(anchor, anchor.getWidth() - popupWidth, dp(4));
    }

    private void addMoreMenuRow(LinearLayout menu, String label, Runnable action) {
        TextView row = new TextView(this);
        row.setText(label);
        row.setTextColor(ContextCompat.getColor(this, R.color.colorTextPrimary));
        row.setTextSize(15f);
        row.setGravity(android.view.Gravity.CENTER_VERTICAL);
        row.setPadding(dp(18), 0, dp(18), 0);
        row.setMinHeight(dp(42));
        row.setOnClickListener(v -> action.run());
        menu.addView(row, new LinearLayout.LayoutParams(LinearLayout.LayoutParams.MATCH_PARENT, dp(42)));
    }

    private interface GroupAction { void run(String field); }

    private void chooseGroup(String title, GroupAction action) {
        String[] fields = {"District", "Barangay", "Category", "Year", "Date"};
        DialogUi.show(new AlertDialog.Builder(this)
                .setTitle(title)
                .setItems(fields, (dialog, which) -> action.run(fields[which]))
                .setNegativeButton("Cancel", null)
                .create());
    }

    private void selectByGroup(String field, Button sendButton) {
        Map<String, List<PhotoItem>> groups = groupsBy(field);
        if (groups.isEmpty()) return;
        String[] labels = groups.keySet().toArray(new String[0]);
        DialogUi.show(new AlertDialog.Builder(this)
                .setTitle("Select " + field)
                .setItems(labels, (dialog, which) -> {
                    adapter.selectItems(groups.get(labels[which]));
                    updateSelectionUi(sendButton);
                })
                .setNegativeButton("Cancel", null)
                .create());
    }

    private void groupBy(String field) {
        Map<String, List<PhotoItem>> groups = groupsBy(field);
        for (List<PhotoItem> group : groups.values()) Collections.sort(group, (a, b) -> Long.compare(b.dateTaken, a.dateTaken));
        List<PhotoItem> items = new ArrayList<>();
        for (List<PhotoItem> group : groups.values()) items.addAll(group);
        adapter.submitGrouped(items, groups);
        titleText.setText("");
    }

    private Map<String, List<PhotoItem>> groupsBy(String field) {
        Map<String, List<PhotoItem>> groups = new LinkedHashMap<>();
        for (PhotoItem item : adapter.allItems()) {
            String label = groupValue(item, field);
            if (!groups.containsKey(label)) groups.put(label, new ArrayList<>());
            groups.get(label).add(item);
        }
        return groups;
    }

    private String groupValue(PhotoItem item, String field) {
        String[] parts = AbeArcClient.folderLabel(item).split(" / ", -1);
        if ("District".equals(field)) return cleanGroup(parts, 0, "Unknown District");
        if ("Barangay".equals(field)) return cleanGroup(parts, 1, "Unknown Barangay");
        if ("Category".equals(field)) return cleanGroup(parts, 2, "Default");
        if ("Date".equals(field)) return cleanGroup(parts, 3, GeoUtils.dateFolder(item.dateTaken));
        if ("Year".equals(field)) return GeoUtils.dateFolder(item.dateTaken).substring(0, 4);
        return "All";
    }

    private String cleanGroup(String[] parts, int index, String fallback) {
        String value = index < parts.length ? parts[index].trim() : "";
        return value.isEmpty() ? fallback : value;
    }

    private boolean handleSlideSelect(MotionEvent event, Button sendButton) {
        if (event.getPointerCount() > 1) {
            resetSlideSelect();
            return false;
        }
        int action = event.getActionMasked();
        if (action == MotionEvent.ACTION_DOWN) {
            slideStartX = event.getX();
            slideStartY = event.getY();
            slideStartPosition = photoPositionAt(slideStartX, slideStartY);
            lastSlidePosition = slideStartPosition;
            slideSelecting = false;
            slideChangedPositions.clear();
            slidePaintSelect = slideStartPosition == RecyclerView.NO_POSITION || !adapter.isSelectedPosition(slideStartPosition);
            if (slideStartPosition != RecyclerView.NO_POSITION) {
                pendingSlideSelect = () -> beginSlideSelect(sendButton);
                recyclerView.postDelayed(pendingSlideSelect, SLIDE_SELECT_DELAY_MS);
            }
            return false;
        }
        if (action == MotionEvent.ACTION_UP || action == MotionEvent.ACTION_CANCEL) {
            boolean wasSelecting = slideSelecting;
            if (slideSelecting) {
                suppressNextClick = true;
                recyclerView.postDelayed(() -> suppressNextClick = false, 250);
            }
            resetSlideSelect();
            return wasSelecting;
        }
        if (action != MotionEvent.ACTION_MOVE || slideStartPosition == RecyclerView.NO_POSITION) return slideSelecting;

        if (!slideSelecting) {
            float dx = event.getX() - slideStartX;
            float dy = event.getY() - slideStartY;
            if (Math.max(Math.abs(dx), Math.abs(dy)) <= touchSlop) return false;
            if (Math.abs(dy) > Math.abs(dx) * 0.85f) {
                resetSlideSelect();
                return false;
            }
            if (adapter.isSelecting()) return beginSlideSelect(sendButton);
            resetSlideSelect();
            return false;
        }

        int position = photoPositionAt(event.getX(), event.getY());
        lastSelectX = event.getX();
        lastSelectY = event.getY();
        if (position != RecyclerView.NO_POSITION && position != lastSlidePosition) selectRangeTo(position, sendButton);
        updateAutoScrollSelect(sendButton);
        return true;
    }

    private boolean beginSlideSelect(Button sendButton) {
        if (slideStartPosition == RecyclerView.NO_POSITION) return false;
        if (pendingSlideSelect != null) recyclerView.removeCallbacks(pendingSlideSelect);
        pendingSlideSelect = null;
        slideSelecting = true;
        suppressNextClick = true;
        lastSelectX = slideStartX;
        lastSelectY = slideStartY;
        recyclerView.stopScroll();
        if (recyclerView.getParent() != null) recyclerView.getParent().requestDisallowInterceptTouchEvent(true);
        if (!adapter.isSelecting()) adapter.setSelecting(true);
        if (paintPosition(slideStartPosition, true)) updateSelectionUi(sendButton);
        return true;
    }

    private void selectRangeTo(int position, Button sendButton) {
        int from = Math.min(lastSlidePosition, position);
        int to = Math.max(lastSlidePosition, position);
        boolean awayFromStart = Math.abs(position - slideStartPosition) >= Math.abs(lastSlidePosition - slideStartPosition);
        boolean changed = false;
        for (int p = from; p <= to; p++) changed |= paintPosition(p, awayFromStart);
        lastSlidePosition = position;
        if (changed) updateSelectionUi(sendButton);
    }

    private boolean paintPosition(int position, boolean awayFromStart) {
        if (awayFromStart) {
            boolean changed = adapter.setSelectedAt(position, slidePaintSelect);
            if (changed) slideChangedPositions.add(position);
            return changed;
        }
        if (!slideChangedPositions.remove(position)) return false;
        return adapter.setSelectedAt(position, !slidePaintSelect);
    }

    private void updateAutoScrollSelect(Button sendButton) {
        int edge = dp(96);
        int direction = lastSelectY < edge ? -1 : (lastSelectY > recyclerView.getHeight() - edge ? 1 : 0);
        if (direction == autoScrollDirection) return;
        stopAutoScrollSelect();
        autoScrollDirection = direction;
        if (direction == 0) return;
        autoScrollSelect = new Runnable() {
            @Override public void run() {
                if (!slideSelecting || autoScrollDirection == 0) return;
                recyclerView.scrollBy(0, autoScrollDirection * autoScrollStep());
                int position = photoPositionAt(lastSelectX, Math.max(1, Math.min(lastSelectY, recyclerView.getHeight() - 1)));
                if (position != RecyclerView.NO_POSITION && position != lastSlidePosition) selectRangeTo(position, sendButton);
                recyclerView.postOnAnimation(this);
            }
        };
        recyclerView.postOnAnimation(autoScrollSelect);
    }

    private int autoScrollStep() {
        int edge = dp(96);
        float distance = autoScrollDirection < 0 ? Math.max(0f, lastSelectY) : Math.max(0f, recyclerView.getHeight() - lastSelectY);
        float pressure = 1f - Math.min(1f, distance / Math.max(1f, edge));
        return dp(5) + Math.round(dp(13) * pressure);
    }

    private void stopAutoScrollSelect() {
        autoScrollDirection = 0;
        if (autoScrollSelect != null) recyclerView.removeCallbacks(autoScrollSelect);
        autoScrollSelect = null;
    }

    private int photoPositionAt(float x, float y) {
        View child = recyclerView.findChildViewUnder(x, y);
        if (child == null) return RecyclerView.NO_POSITION;
        int position = recyclerView.getChildAdapterPosition(child);
        return position != RecyclerView.NO_POSITION && adapter.isPhotoPosition(position) ? position : RecyclerView.NO_POSITION;
    }

    private void resetSlideSelect() {
            stopAutoScrollSelect();
            if (pendingSlideSelect != null) recyclerView.removeCallbacks(pendingSlideSelect);
            pendingSlideSelect = null;
            slideSelecting = false;
            lastSlidePosition = RecyclerView.NO_POSITION;
            slideStartPosition = RecyclerView.NO_POSITION;
            slideChangedPositions.clear();
            if (recyclerView != null && recyclerView.getParent() != null) recyclerView.getParent().requestDisallowInterceptTouchEvent(false);
    }

    private int dp(int v) {
        return Math.round(v * getResources().getDisplayMetrics().density);
    }

    @Override protected void onResume() {
        super.onResume();
        enterImmersiveFullScreen();
    }

    private void ensurePermissionAndLoad() {
        if (Build.VERSION.SDK_INT >= 33 && ContextCompat.checkSelfPermission(this, Manifest.permission.READ_MEDIA_IMAGES) != PackageManager.PERMISSION_GRANTED) {
            readPermissionLauncher.launch(Manifest.permission.READ_MEDIA_IMAGES);
        } else if (Build.VERSION.SDK_INT < 33 && ContextCompat.checkSelfPermission(this, Manifest.permission.READ_EXTERNAL_STORAGE) != PackageManager.PERMISSION_GRANTED) {
            readPermissionLauncher.launch(Manifest.permission.READ_EXTERNAL_STORAGE);
        } else loadPhotosAsync();
    }

    private void loadPhotosAsync() {
        if (loading) return;
        final int generation = loadGeneration.incrementAndGet();
        loading = true;
        emptyText.setText("Loading photos...");
        emptyText.setVisibility(View.VISIBLE);
        loader.execute(() -> {
            try {
                List<PhotoItem> items = GeoUtils.listPhotos(getApplicationContext());
                runOnUiThread(() -> {
                    if (ignoreLoadResult(generation)) return;
                    adapter.submit(items);
                    titleText.setText("");
                    emptyText.setText("No captured photos yet.");
                    emptyText.setVisibility(items.isEmpty() ? View.VISIBLE : View.GONE);
                    loading = false;
                });
            } catch (Exception e) {
                runOnUiThread(() -> {
                    if (ignoreLoadResult(generation)) return;
                    titleText.setText("");
                    emptyText.setText("Gallery failed to load. Please try Refresh.");
                    emptyText.setVisibility(View.VISIBLE);
                    loading = false;
                });
            }
        });
    }

    private boolean ignoreLoadResult(int generation) {
        if (destroyed || generation != loadGeneration.get()
                || isFinishing()
                || (Build.VERSION.SDK_INT >= Build.VERSION_CODES.JELLY_BEAN_MR1 && isDestroyed())) {
            loading = false;
            return true;
        }
        return false;
    }

    private void enterImmersiveFullScreen() {
        getWindow().setFlags(android.view.WindowManager.LayoutParams.FLAG_FULLSCREEN,
                android.view.WindowManager.LayoutParams.FLAG_FULLSCREEN);
        getWindow().getDecorView().setSystemUiVisibility(
                android.view.View.SYSTEM_UI_FLAG_FULLSCREEN
                        | android.view.View.SYSTEM_UI_FLAG_LAYOUT_FULLSCREEN
                        | android.view.View.SYSTEM_UI_FLAG_LAYOUT_STABLE);
    }

    @Override public void onWindowFocusChanged(boolean hasFocus) {
        super.onWindowFocusChanged(hasFocus);
        if (hasFocus) enterImmersiveFullScreen();
    }

    @Override protected void onDestroy() {
        destroyed = true;
        loadGeneration.incrementAndGet();
        super.onDestroy();
        loader.shutdownNow();
    }
}
