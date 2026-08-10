package ph.gov.davaocity.geocamera;

import android.Manifest;
import android.app.AlertDialog;
import android.app.PendingIntent;
import android.app.RecoverableSecurityException;
import android.content.Intent;
import android.content.SharedPreferences;
import android.content.pm.PackageManager;
import android.content.pm.PackageInfo;
import android.graphics.Bitmap;
import android.graphics.Color;
import android.graphics.drawable.ColorDrawable;
import android.media.MediaScannerConnection;
import android.net.Uri;
import android.os.Build;
import android.os.Bundle;
import android.provider.MediaStore;
import android.util.TypedValue;
import android.view.Gravity;
import android.view.View;
import android.view.Window;
import android.view.WindowManager;
import android.widget.ImageButton;
import android.widget.LinearLayout;
import android.widget.PopupWindow;
import android.widget.RadioButton;
import android.widget.ScrollView;
import android.widget.TextView;
import android.widget.Toast;

import androidx.activity.result.ActivityResultLauncher;
import androidx.activity.result.IntentSenderRequest;
import androidx.activity.result.contract.ActivityResultContracts;
import androidx.appcompat.app.AppCompatActivity;
import androidx.appcompat.app.AppCompatDelegate;
import androidx.annotation.RequiresApi;
import androidx.core.content.ContextCompat;
import androidx.print.PrintHelper;
import androidx.recyclerview.widget.LinearLayoutManager;
import androidx.recyclerview.widget.LinearSmoothScroller;
import androidx.recyclerview.widget.LinearSnapHelper;
import androidx.recyclerview.widget.RecyclerView;
import androidx.recyclerview.widget.SnapHelper;

import java.io.File;
import java.io.FileOutputStream;
import java.io.InputStream;
import java.io.OutputStream;
import java.text.SimpleDateFormat;
import java.util.ArrayList;
import java.util.Collections;
import java.util.Date;
import java.util.List;
import java.util.Locale;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;
import java.util.concurrent.atomic.AtomicInteger;

public class PhotoViewerActivity extends AppCompatActivity {
    private ZoomableImageView mainImage;
    private RecyclerView stripView;
    private TextView emptyText;
    private PhotoStripAdapter stripAdapter;
    private final ExecutorService loader = Executors.newSingleThreadExecutor();
    private final List<PhotoItem> photos = new ArrayList<>();
    private final AtomicInteger photoListLoadGeneration = new AtomicInteger(0);
    private volatile boolean destroyed = false;
    private int currentPosition = 0;
    private boolean centeringStripFromMain = false;
    private boolean committingFromStrip = false;
    private SnapHelper stripSnapHelper;
    private String currentLoadKey = "";
    private int lastObservedCenterPosition = RecyclerView.NO_POSITION;
    private Uri pendingDeleteUri;
    private boolean pendingDeleteHandledBySystem;

    private final ActivityResultLauncher<String> readPermissionLauncher = registerForActivityResult(
            new ActivityResultContracts.RequestPermission(), granted -> loadPhotosAsync());

    private final ActivityResultLauncher<IntentSenderRequest> deletePermissionLauncher =
            registerForActivityResult(
                    new ActivityResultContracts.StartIntentSenderForResult(), result -> {
                        Uri uri = pendingDeleteUri;
                        boolean handledBySystem = pendingDeleteHandledBySystem;
                        pendingDeleteUri = null;
                        pendingDeleteHandledBySystem = false;
                        if (result.getResultCode() != RESULT_OK || uri == null) {
                            Toast.makeText(this, "Delete cancelled.", Toast.LENGTH_SHORT).show();
                            return;
                        }
                        if (handledBySystem) {
                            onPhotoDeleted();
                        } else {
                            deleteUriAfterPermission(uri);
                        }
                    });

    @Override protected void onCreate(Bundle savedInstanceState) {
        AppCompatDelegate.setDefaultNightMode(AppCompatDelegate.MODE_NIGHT_FOLLOW_SYSTEM);
        super.onCreate(savedInstanceState);
        setContentView(R.layout.activity_photo_viewer);
        enterImmersiveFullScreen();

        currentPosition = Math.max(0, getIntent().getIntExtra("startPosition", 0));
        mainImage = findViewById(R.id.mainImage);
        stripView = findViewById(R.id.stripView);
        emptyText = findViewById(R.id.emptyText);
        ImageButton backButton = findViewById(R.id.backButton);
        ImageButton moreButton = findViewById(R.id.moreButton);
        ImageButton mapsButton = findViewById(R.id.mapsButton);
        ImageButton shareButton = findViewById(R.id.shareButton);
        ImageButton deleteButton = findViewById(R.id.deleteButton);

        stripAdapter = new PhotoStripAdapter(position -> selectPhoto(position, true, true));
        LinearLayoutManager lm = new LinearLayoutManager(this, LinearLayoutManager.HORIZONTAL, false);
        stripView.setLayoutManager(lm);
        stripView.setAdapter(stripAdapter);
        stripView.setHasFixedSize(true);
        stripView.setItemAnimator(null);
        stripView.post(() -> {
            int sidePadding = Math.max(0, stripView.getWidth() / 2 - dp(18));
            stripView.setPadding(sidePadding, stripView.getPaddingTop(), sidePadding, stripView.getPaddingBottom());
        });
        stripSnapHelper = new LinearSnapHelper();
        stripSnapHelper.attachToRecyclerView(stripView);

        // Stable main-image swipe. This replaces the earlier ViewPager2 gallery, which was the
        // likely source of the crash/forced return when the page and thumbnail strip changed together.
        mainImage.setSwipeListener(new ZoomableImageView.SwipeListener() {
            @Override public void onSwipeLeft() { selectPhoto(currentPosition + 1, true, true); }
            @Override public void onSwipeRight() { selectPhoto(currentPosition - 1, true, true); }
        });

        stripView.addOnScrollListener(new RecyclerView.OnScrollListener() {
            @Override public void onScrolled(RecyclerView recyclerView, int dx, int dy) {
                if (centeringStripFromMain || photos.isEmpty()) return;
                updatePreviewFromStripCenter(recyclerView);
            }

            @Override public void onScrollStateChanged(RecyclerView recyclerView, int newState) {
                if (newState == RecyclerView.SCROLL_STATE_IDLE && !centeringStripFromMain) {
                    stripView.post(() -> {
                        int center = findNearestCenterThumbnail(stripView);
                        if (center >= 0 && center < photos.size()) {
                            if (center != currentPosition) selectCenteredThumbnail(center);
                            lastObservedCenterPosition = center;
                            centerThumbnail(center, true);
                        }
                    });
                }
            }
        });

        backButton.setOnClickListener(v -> finish());
        moreButton.setOnClickListener(this::showMoreMenu);
        mapsButton.setOnClickListener(v -> openMaps());
        shareButton.setOnClickListener(v -> sharePhoto());
        deleteButton.setOnClickListener(v -> confirmDelete());
        ensurePermissionAndLoad();
    }

    private int findCenteredThumbnail(LinearLayoutManager lm) {
        try {
            if (stripSnapHelper != null) {
                View snap = stripSnapHelper.findSnapView(lm);
                if (snap != null) {
                    int pos = lm.getPosition(snap);
                    if (pos != RecyclerView.NO_POSITION) return pos;
                }
            }
            int first = lm.findFirstVisibleItemPosition();
            int last = lm.findLastVisibleItemPosition();
            if (first == RecyclerView.NO_POSITION || last == RecyclerView.NO_POSITION) return -1;
            int centerX = stripView.getWidth() / 2;
            int best = -1;
            int bestDist = Integer.MAX_VALUE;
            for (int i = first; i <= last; i++) {
                View child = lm.findViewByPosition(i);
                if (child == null) continue;
                int childCenter = (child.getLeft() + child.getRight()) / 2;
                int dist = Math.abs(childCenter - centerX);
                if (dist < bestDist) { bestDist = dist; best = i; }
            }
            return best;
        } catch (Exception ignored) { return -1; }
    }

    private int findNearestCenterThumbnail(RecyclerView recyclerView) {
        try {
            if (recyclerView == null || recyclerView.getChildCount() == 0) return -1;
            int centerX = recyclerView.getWidth() / 2;
            int best = -1;
            int bestDist = Integer.MAX_VALUE;
            for (int i = 0; i < recyclerView.getChildCount(); i++) {
                View child = recyclerView.getChildAt(i);
                if (child == null) continue;
                int pos = recyclerView.getChildAdapterPosition(child);
                if (pos == RecyclerView.NO_POSITION) continue;
                int childCenter = (child.getLeft() + child.getRight()) / 2;
                int dist = Math.abs(childCenter - centerX);
                if (dist < bestDist) {
                    bestDist = dist;
                    best = pos;
                }
            }
            return best;
        } catch (Exception ignored) {
            return -1;
        }
    }

    private void updatePreviewFromStripCenter(RecyclerView recyclerView) {
        int center = findNearestCenterThumbnail(recyclerView);
        if (center < 0 || center >= photos.size()) return;
        if (lastObservedCenterPosition == RecyclerView.NO_POSITION) {
            lastObservedCenterPosition = currentPosition;
        }
        int previous = lastObservedCenterPosition;
        lastObservedCenterPosition = center;
        if (center == currentPosition) return;
        if (previous == RecyclerView.NO_POSITION || Math.abs(center - previous) <= 1) {
            selectCenteredThumbnail(center);
            return;
        }
        int step = center > previous ? 1 : -1;
        for (int pos = previous + step; pos != center + step; pos += step) {
            if (pos >= 0 && pos < photos.size()) selectCenteredThumbnail(pos);
        }
    }

    private void selectPhoto(int position, boolean animate, boolean centerStrip) {
        if (committingFromStrip) return;
        if (position < 0 || position >= photos.size()) return;
        committingFromStrip = true;
        currentPosition = position;
        lastObservedCenterPosition = position;
        stripView.post(() -> {
            try { stripAdapter.setSelected(position); } catch (Exception ignored) { }
            if (centerStrip) centerThumbnail(position, true);
            loadMainImage(position, animate);
            stripView.postDelayed(() -> committingFromStrip = false, 90);
        });
    }

    private void selectCenteredThumbnail(int position) {
        if (position < 0 || position >= photos.size() || position == currentPosition) return;
        currentPosition = position;
        lastObservedCenterPosition = position;
        try {
            stripAdapter.setSelected(position);
        } catch (Exception ignored) { }
        loadMainImage(position, false);
    }

    private void centerThumbnail(int position, boolean smooth) {
        if (position < 0 || position >= photos.size()) return;
        centeringStripFromMain = true;
        stripView.post(() -> {
            try {
                RecyclerView.LayoutManager m = stripView.getLayoutManager();
                if (m instanceof LinearLayoutManager) {
                    LinearLayoutManager lm = (LinearLayoutManager) m;
                    if (smooth) {
                        LinearSmoothScroller scroller = new LinearSmoothScroller(this) {
                            @Override public int calculateDtToFit(int viewStart, int viewEnd, int boxStart, int boxEnd, int snapPreference) {
                                int viewCenter = viewStart + (viewEnd - viewStart) / 2;
                                int boxCenter = boxStart + (boxEnd - boxStart) / 2;
                                return boxCenter - viewCenter;
                            }
                        };
                        scroller.setTargetPosition(position);
                        lm.startSmoothScroll(scroller);
                    } else {
                        int offset = Math.max(0, stripView.getWidth() / 2 - dp(18));
                        lm.scrollToPositionWithOffset(position, offset);
                    }
                } else stripView.scrollToPosition(position);
            } catch (Exception ignored) { }
            stripView.postDelayed(() -> centeringStripFromMain = false, smooth ? 180 : 80);
        });
    }

    private void loadMainImage(int position, boolean animate) {
        if (position < 0 || position >= photos.size()) return;
        PhotoItem item = photos.get(position);
        String key = item.uri.toString() + "#" + System.nanoTime();
        currentLoadKey = key;
        mainImage.animate().cancel();
        loader.execute(() -> {
            if (!key.equals(currentLoadKey)) return;
            Bitmap bmp = null;
            String error = null;
            try {
                int w = Math.max(900, getResources().getDisplayMetrics().widthPixels);
                int h = Math.max(900, getResources().getDisplayMetrics().heightPixels);
                bmp = GeoUtils.loadScaledBitmap(this, item.uri, w, h);
            } catch (Exception e) {
                error = e.getMessage();
            }
            Bitmap finalBmp = bmp;
            String finalError = error;
            runOnUiThread(() -> {
                if (!key.equals(currentLoadKey) || isFinishing() || isDestroyed()) return;
                if (finalBmp != null) {
                    mainImage.setImageBitmapInstant(finalBmp);
                    mainImage.setVisibility(View.VISIBLE);
                    emptyText.setVisibility(View.GONE);
                } else {
                    mainImage.setImageBitmap(null);
                    emptyText.setText("Unable to load this photo" + (finalError == null ? "." : ": " + finalError));
                    emptyText.setVisibility(View.VISIBLE);
                }
            });
        });
    }

    private int dp(int v) { return Math.round(v * getResources().getDisplayMetrics().density); }

    private void ensurePermissionAndLoad() {
        if (Build.VERSION.SDK_INT >= 33 && ContextCompat.checkSelfPermission(this, Manifest.permission.READ_MEDIA_IMAGES) != PackageManager.PERMISSION_GRANTED) readPermissionLauncher.launch(Manifest.permission.READ_MEDIA_IMAGES);
        else if (Build.VERSION.SDK_INT < 33 && ContextCompat.checkSelfPermission(this, Manifest.permission.READ_EXTERNAL_STORAGE) != PackageManager.PERMISSION_GRANTED) readPermissionLauncher.launch(Manifest.permission.READ_EXTERNAL_STORAGE);
        else loadPhotosAsync();
    }

    private void loadPhotosAsync() {
        final int generation = photoListLoadGeneration.incrementAndGet();
        emptyText.setVisibility(View.VISIBLE);
        emptyText.setText("Loading photos...");
        loader.execute(() -> {
            List<PhotoItem> items = GeoUtils.listPhotos(getApplicationContext());
            String requested = getIntent().getStringExtra("uri");
            int start = currentPosition;
            if (requested != null) {
                for (int i = 0; i < items.size(); i++) {
                    if (requested.equals(items.get(i).uri.toString())) { start = i; break; }
                }
            }
            int finalStart = Math.max(0, Math.min(start, Math.max(0, items.size() - 1)));
            runOnUiThread(() -> {
                if (ignorePhotoListLoadResult(generation)) return;
                photos.clear(); photos.addAll(items);
                stripAdapter.submit(items);
                if (items.isEmpty()) {
                    emptyText.setText("No captured photos yet.");
                    emptyText.setVisibility(View.VISIBLE);
                    mainImage.setVisibility(View.GONE);
                    stripView.setVisibility(View.GONE);
                } else {
                    emptyText.setVisibility(View.GONE);
                    mainImage.setVisibility(View.VISIBLE);
                    stripView.setVisibility(View.VISIBLE);
                    currentPosition = finalStart;
                    lastObservedCenterPosition = finalStart;
                    stripAdapter.setSelected(finalStart);
                    centerThumbnail(finalStart, false);
                    loadMainImage(finalStart, false);
                }
            });
        });
    }

    private boolean ignorePhotoListLoadResult(int generation) {
        return destroyed
                || generation != photoListLoadGeneration.get()
                || isFinishing()
                || (Build.VERSION.SDK_INT >= Build.VERSION_CODES.JELLY_BEAN_MR1 && isDestroyed());
    }

    private PhotoItem currentItem() {
        if (currentPosition < 0 || currentPosition >= photos.size()) return null;
        return photos.get(currentPosition);
    }

    private void openMaps() {
        PhotoItem item = currentItem();
        if (item == null) return;
        double[] latLon = GeoUtils.readLatLon(this, item.uri);
        if (latLon == null) { Toast.makeText(this, "Location not available for this photo.", Toast.LENGTH_SHORT).show(); return; }
        String description = GeoUtils.readImageDescription(this, item.uri);
        GeoUtils.MapPinData data = GeoUtils.parseMapPinData(description);
        String payload = data == null
                ? GeoUtils.buildGeoMapUri(latLon[0], latLon[1])
                : GeoUtils.buildGeoMapUriFromStamp(description);
        if (!GeoUtils.mapViewEnabled(this)) {
            openExternalMaps(payload, latLon);
            return;
        }
        DialogUi.showLocationChooser(this, () -> {
            Intent intent = new Intent(this, MainActivity.class)
                    .addFlags(Intent.FLAG_ACTIVITY_CLEAR_TOP | Intent.FLAG_ACTIVITY_SINGLE_TOP)
                    .putExtra(MainActivity.EXTRA_OPEN_MAP_LOCATION, true)
                    .putExtra(MainActivity.EXTRA_MAP_LOCATION_DATA, payload);
            startActivity(intent);
        }, () -> openExternalMaps(payload, latLon));
    }

    private void openExternalMaps(String payload, double[] latLon) {
        Uri geo = Uri.parse(payload);
        Intent mapIntent = new Intent(Intent.ACTION_VIEW, geo);
        try {
            startActivity(Intent.createChooser(mapIntent, "Open location with"));
        } catch (Exception e) {
            try {
                Intent browser = new Intent(Intent.ACTION_VIEW, Uri.parse(GeoUtils.buildMapsUrl(latLon[0], latLon[1])));
                startActivity(Intent.createChooser(browser, "Open location with"));
            } catch (Exception ex) {
                Toast.makeText(this, "No map app/browser found.", Toast.LENGTH_SHORT).show();
            }
        }
    }

    private void sharePhoto() {
        PhotoItem item = currentItem();
        if (item == null) return;
        Intent share = new Intent(Intent.ACTION_SEND);
        share.setType("image/jpeg");
        share.putExtra(Intent.EXTRA_STREAM, item.uri);
        share.addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION);
        startActivity(Intent.createChooser(share, "Share geotagged photo"));
    }

    private void confirmDelete() {
        if (currentItem() == null) return;
        AlertDialog dialog = new AlertDialog.Builder(this)
                .setTitle("Delete this photo?")
                .setPositiveButton("Delete", (d, w) -> deleteCurrentPhoto())
                .setNegativeButton("Cancel", null)
                .create();
        DialogUi.show(dialog);
    }

    private void deleteCurrentPhoto() {
        PhotoItem item = currentItem();
        if (item == null) return;
        try {
            boolean deleted = false;
            if (item.path != null && item.path.startsWith("/")) {
                File f = new File(item.path);
                deleted = f.exists() && f.delete();
            }
            if (deleted) {
                onPhotoDeleted();
                return;
            }
            try {
                deleted = getContentResolver().delete(item.uri, null, null) > 0;
            } catch (SecurityException e) {
                if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.Q
                        && requestRecoverableDelete(item.uri, e)) {
                    return;
                }
                if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.R) {
                    requestMediaStoreDelete(item.uri);
                    return;
                }
                throw e;
            }
            if (deleted) {
                onPhotoDeleted();
            } else if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.R
                    && "content".equalsIgnoreCase(item.uri.getScheme())) {
                requestMediaStoreDelete(item.uri);
            } else {
                Toast.makeText(
                        this, "Delete failed or file not accessible.", Toast.LENGTH_LONG).show();
            }
        } catch (Exception e) {
            Toast.makeText(this, "Delete failed: " + e.getMessage(), Toast.LENGTH_LONG).show();
        }
    }

    @RequiresApi(Build.VERSION_CODES.Q)
    private boolean requestRecoverableDelete(Uri uri, SecurityException exception) {
        if (!(exception instanceof RecoverableSecurityException)) return false;
        RecoverableSecurityException recoverable = (RecoverableSecurityException) exception;
        requestDeletePermission(
                uri, recoverable.getUserAction().getActionIntent(), false);
        return true;
    }

    @RequiresApi(Build.VERSION_CODES.R)
    private void requestMediaStoreDelete(Uri uri) {
        try {
            PendingIntent request = MediaStore.createDeleteRequest(
                    getContentResolver(), Collections.singletonList(uri));
            requestDeletePermission(uri, request, true);
        } catch (Exception e) {
            Toast.makeText(this, "Delete authorization failed.", Toast.LENGTH_LONG).show();
        }
    }

    private void requestDeletePermission(
            Uri uri, PendingIntent request, boolean handledBySystem) {
        pendingDeleteUri = uri;
        pendingDeleteHandledBySystem = handledBySystem;
        IntentSenderRequest senderRequest =
                new IntentSenderRequest.Builder(request.getIntentSender()).build();
        deletePermissionLauncher.launch(senderRequest);
    }

    private void deleteUriAfterPermission(Uri uri) {
        try {
            if (getContentResolver().delete(uri, null, null) > 0) {
                onPhotoDeleted();
            } else {
                Toast.makeText(this, "Delete failed.", Toast.LENGTH_LONG).show();
            }
        } catch (Exception e) {
            Toast.makeText(this, "Delete failed: " + e.getMessage(), Toast.LENGTH_LONG).show();
        }
    }

    private void onPhotoDeleted() {
        Toast.makeText(this, "Photo deleted.", Toast.LENGTH_SHORT).show();
        int next = Math.min(currentPosition, Math.max(0, photos.size() - 2));
        currentPosition = next;
        loadPhotosAsync();
    }

    private void showMoreMenu(View anchor) {
        LinearLayout menu = new LinearLayout(this);
        menu.setOrientation(LinearLayout.VERTICAL);
        menu.setBackgroundResource(R.drawable.dialog_rounded_bg);
        menu.setPadding(0, dp(8), 0, dp(8));

        int popupWidth = dp(176);
        PopupWindow popup = new PopupWindow(menu, popupWidth, LinearLayout.LayoutParams.WRAP_CONTENT, true);
        popup.setBackgroundDrawable(new ColorDrawable(Color.TRANSPARENT));
        popup.setOutsideTouchable(true);
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.LOLLIPOP) popup.setElevation(dp(10));

        addMoreMenuRow(menu, "Details", () -> {
            popup.dismiss();
            showDetails();
        });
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
                PhotoItem item = currentItem();
                if (item != null) AbeArcClient.send(this, Collections.singletonList(item));
            });
        }
        addMoreMenuRow(menu, "Print", () -> {
            popup.dismiss();
            printPhoto();
        });

        int xOffset = anchor.getWidth() - popupWidth;
        popup.showAsDropDown(anchor, xOffset, dp(4));
    }

    private void openGridGallery() {
        startActivity(new Intent(this, GalleryActivity.class));
    }

    private void addMoreMenuRow(LinearLayout menu, String label, Runnable action) {
        TextView row = new TextView(this);
        row.setText(label);
        row.setTextColor(themeTextColor());
        row.setTextSize(15f);
        row.setGravity(android.view.Gravity.CENTER_VERTICAL);
        row.setPadding(dp(18), 0, dp(18), 0);
        row.setMinHeight(dp(42));
        row.setOnClickListener(v -> action.run());
        menu.addView(row, new LinearLayout.LayoutParams(
                LinearLayout.LayoutParams.MATCH_PARENT,
                dp(42)));
    }

    private void showDetails() {
        PhotoItem item = currentItem();
        if (item == null) return;
        double[] ll = GeoUtils.readLatLon(this, item.uri);
        String desc = GeoUtils.readImageDescription(this, item.uri);
        long size = GeoUtils.getSize(this, item);
        String date = new SimpleDateFormat("MMM dd, yyyy hh:mm:ss a", Locale.US).format(new Date(item.dateTaken));
        StringBuilder sb = new StringBuilder();
        sb.append("File name: ").append(item.name).append('\n');
        sb.append("Date taken: ").append(date).append('\n');
        sb.append("File path: ").append(item.path == null ? item.uri : item.path).append('\n');
        sb.append("File size: ").append(size > 0 ? formatBytes(size) : "Unknown").append('\n');
        String address = extractField(desc, "Address:", "Coordinates:", "Accuracy:", "Elevation:", "Bearing:", "Facing Zoning:", "Location Zoning:", "Zoning:");
        if (address != null && !address.isEmpty()) sb.append("Address: ").append(address).append('\n');
        if (ll != null) {
            sb.append(String.format(Locale.US, "Coordinates: %.6f, %.7f\n", ll[0], ll[1]));
        }
        String accuracy = cleanAccuracy(extractField(desc, "Accuracy:", "Elevation:", "Bearing:", "Facing Zoning:", "Location Zoning:", "Zoning:"));
        String elevation = cleanElevation(extractField(desc, "Elevation:", "Bearing:", "Facing Zoning:", "Location Zoning:", "Zoning:"));
        String bearing = cleanBearing(extractField(desc, "Bearing:", "Facing Zoning:", "Location Zoning:", "Zoning:"));
        ZoningMetadata zoningMetadata = ZoningMetadata.parse(desc);
        String facingZoning = cleanZoning(zoningMetadata.facingZoning);
        String locationZoning = cleanZoning(zoningMetadata.locationZoning);
        String zoning = cleanZoning(zoningMetadata.zoning);
        if (isEmpty(facingZoning) && isEmpty(locationZoning) && isEmpty(zoning) && ll != null) {
            String recovered = cleanZoning(ZoningLookup.lookup(this, ll[0], ll[1]));
            if (!isUnavailableZoning(recovered)) zoning = recovered;
        }
        if (accuracy != null && !accuracy.isEmpty()) sb.append("Accuracy: ").append(accuracy).append('\n');
        if (elevation != null && !elevation.isEmpty()) sb.append("Elevation: ").append(elevation).append('\n');
        if (bearing != null && !bearing.isEmpty()) sb.append("Bearing: ").append(bearing).append('\n');
        String effectiveZoning = !isEmpty(facingZoning)
                ? facingZoning
                : (!isEmpty(zoning) ? zoning : locationZoning);
        if (!isEmpty(effectiveZoning)) {
            sb.append('\n');
            sb.append("Zoning: ").append(effectiveZoning).append('\n');
            sb.append("Details: ")
                    .append(ZoningDescriptions.describe(effectiveZoning)).append('\n');
        }
        AlertDialog dialog = new AlertDialog.Builder(this)
                .setTitle("Details")
                .setMessage(sb.toString().trim())
                .setPositiveButton("OK", null)
                .create();
        DialogUi.show(dialog);
    }

    private void applyRoundedDialogBackground(AlertDialog dialog) {
        DialogUi.apply(dialog);
    }

    private String extractField(String text, String label, String... nextLabels) {
        if (text == null || label == null) return null;
        int s = text.indexOf(label);
        if (s < 0) return null;
        s += label.length();
        int e = text.length();
        int nl = text.indexOf('\n', s);
        if (nl >= 0) e = Math.min(e, nl);
        if (nextLabels != null) {
            for (String next : nextLabels) {
                int n = text.indexOf(next, s);
                if (n >= 0) e = Math.min(e, n);
            }
        }
        return text.substring(s, e).trim();
    }

    private String cleanAccuracy(String v) {
        if (v == null) return null;
        v = v.replace("?", "").replace("\u00B1", "").trim();
        if (!v.endsWith("m")) v = v.replaceAll("\\s+", " ").trim();
        return (v + " \u00B1").replaceAll("\\s+", " ").trim();
    }

    private String cleanElevation(String v) {
        if (v == null) return null;
        v = v.replace("?", "").replace("\u00B1", "±").trim();
        return v.replaceAll("\\s+", " ").trim();
    }

    private String cleanBearing(String v) {
        if (v == null) return null;
        v = v.replace("?", "").replace("\u00B0", "°").trim();
        if (!v.contains("°")) v = v.replaceFirst("^(\\d+(?:\\.\\d+)?)", "$1°");
        return v.replaceAll("\\s+", " ").trim();
    }

    private String cleanZoning(String v) {
        if (v == null) return null;
        v = v.replace("?", "").trim();
        int duplicate = v.indexOf("\nZoning:");
        if (duplicate >= 0) v = v.substring(0, duplicate).trim();
        return v.replaceAll("\\s+", " ").trim();
    }

    private boolean isEmpty(String value) {
        return value == null || value.trim().isEmpty();
    }

    private boolean isUnavailableZoning(String value) {
        if (isEmpty(value)) return true;
        String normalized = value.trim().toLowerCase(Locale.US);
        return normalized.contains("unavailable")
                || normalized.contains("not in davao")
                || normalized.contains("unknown");
    }

    private void showAppDetails() {
        String version = "Unknown";
        try {
            PackageInfo info = getPackageManager().getPackageInfo(getPackageName(), 0);
            long code = Build.VERSION.SDK_INT >= 28 ? info.getLongVersionCode() : info.versionCode;
            version = info.versionName + " (" + code + ")";
        } catch (Exception ignored) { }
        String message = "Version:\n" + version + "\n\n" +
                "Developed by:\n" +
                "Agricultural and Biosystems Engineering Division\n" +
                "City Agriculturist’s Office\n" +
                "City Government of Davao\n\n" +
                "Administrative Boundary Data Source:\n" +
                "City Planning and Development Office (CPDO), Davao City\n\n" +
                "Boundary Layer:\n" +
                "Barangay Boundary with Administrative District\n\n" +
                "About:\n" +
                "This application is developed for geotagging and documenting agricultural production areas, agricultural machineries, agricultural infrastructure, irrigation systems, and other agricultural related field activities in Davao City. It captures location-based photos with date/time, address, coordinates, accuracy, bearing, zoning information, QR map link, and official office branding.";
        DialogUi.show(new AlertDialog.Builder(this)
                .setTitle("City Agriculturist's Office GeoCamera")
                .setMessage(message)
                .setPositiveButton("OK", null)
                .create());
    }

    private void showZoningDetails() {
        ScrollView scroll = new ScrollView(this);
        LinearLayout list = new LinearLayout(this);
        list.setOrientation(LinearLayout.VERTICAL);
        int pad = dp(16);
        list.setPadding(pad, dp(10), pad, dp(10));
        scroll.addView(list);

        addLegendSectionTitle(list, "Specific Zone Classes / Zone Codes");
        addZoneLegendRow(list, "AgIZ", "Agri-Industrial Zone", zoneDefinition("Agri-Industrial Zone"));
        addZoneLegendRow(list, "Aq-SZ", "Aquaculture Sub-Zone", zoneDefinition("Aquaculture Sub-Zone"));
        addZoneLegendRow(list, "B/GZ", "Buffer/Greenbelt Zone", zoneDefinition("Buffer/Greenbelt Zone"));
        addZoneLegendRow(list, "C-1", "Commercial-1 Zone", zoneDefinition("Commercial-1 Zone"));
        addZoneLegendRow(list, "C-2", "Commercial-2 Zone", zoneDefinition("Commercial-2 Zone"));
        addZoneLegendRow(list, "C-3", "Commercial-3 Zone", zoneDefinition("Commercial-3 Zone"));
        addZoneLegendRow(list, "C/MPZ", "Cemetery/Memorial Park Zone", zoneDefinition("Cemetery/Memorial Park Zone"));
        addZoneLegendRow(list, "CWZ", "Critical Watershed Zone", zoneDefinition("Critical Watershed Zone"));
        addZoneLegendRow(list, "I-1", "Industrial-1 Zone", zoneDefinition("Industrial-1 Zone"));
        addZoneLegendRow(list, "I-2", "Industrial-2 Zone", zoneDefinition("Industrial-2 Zone"));
        addZoneLegendRow(list, "I-3", "Industrial-3 Zone", zoneDefinition("Industrial-3 Zone"));
        addZoneLegendRow(list, "InsZ", "Institutional Zone", zoneDefinition("Institutional Zone"));
        addZoneLegendRow(list, "Mn-SZ", "Mangrove Sub-Zone", zoneDefinition("Mangrove Sub-Zone"));
        addZoneLegendRow(list, "OS/EZ", "Open Space/Easement Zone", zoneDefinition("Open Space/Easement Zone"));
        addZoneLegendRow(list, "PRZ", "Parks and Recreation Zone", zoneDefinition("Parks and Recreation Zone"));
        addZoneLegendRow(list, "PdA-SZ", "Production Agricultural Sub-Zone", zoneDefinition("Production Agricultural Sub-Zone"));
        addZoneLegendRow(list, "PdF-SZ", "Production Forest Sub-Zone", zoneDefinition("Production Forest Sub-Zone"));
        addZoneLegendRow(list, "PtA-SZ", "Protected Agricultural Sub-Zone", zoneDefinition("Protected Agricultural Sub-Zone"));
        addZoneLegendRow(list, "PtF-SZ", "Protection Forest Sub-Zone", zoneDefinition("Protection Forest Sub-Zone"));
        addZoneLegendRow(list, "R-1", "Residential-1 Zone", zoneDefinition("Residential-1 Zone"));
        addZoneLegendRow(list, "R-3", "Residential-3 Zone", zoneDefinition("Residential-3 Zone"));
        addZoneLegendRow(list, "RCL-SZ", "Rivers, Creeks, and Lakes Sub-Zone", zoneDefinition("Rivers, Creeks, and Lakes Sub-Zone"));
        addZoneLegendRow(list, "SHZ", "Socialized Housing Zone", zoneDefinition("Socialized Housing Zone"));
        addZoneLegendRow(list, "SInsZ", "Special Institutional Zone", zoneDefinition("Special Institutional Zone"));
        addZoneLegendRow(list, "TDZ", "Tourism Development Zone", zoneDefinition("Tourism Development Zone"));
        addZoneLegendRow(list, "UEESZ", "Urban Ecological Enhancement Zone", zoneDefinition("Urban Ecological Enhancement Zone"));
        addZoneLegendRow(list, "", "Utilities, Transportation, and Services Zone", zoneDefinition("Utilities, Transportation, and Services Zone"));
        addZoneLegendRow(list, "WL-SZ", "Wetlands Sub-Zone", zoneDefinition("Wetlands Sub-Zone"));
        addZoneLegendRow(list, "WMZ", "Waste Management, Treatment, Utilization, Disposal Zone", zoneDefinition("Waste Management, Treatment, Utilization, Disposal Zone"));

        addLegendSectionTitle(list, "Main Land Use Categories");
        addZoneLegendRow(list, "", "Agricultural Zone", zoneDefinition("Agricultural Zone"));
        addZoneLegendRow(list, "", "Buffer/Greenbelt Zone", zoneDefinition("Buffer/Greenbelt Zone"));
        addZoneLegendRow(list, "", "Cemetery/Memorial Park Zone", zoneDefinition("Cemetery/Memorial Park Zone"));
        addZoneLegendRow(list, "", "Critical Watershed Zone", zoneDefinition("Critical Watershed Zone"));
        addZoneLegendRow(list, "", "Forest and Forestland Zone", zoneDefinition("Forest and Forestland Zone"));
        addZoneLegendRow(list, "", "General Commercial Zone", zoneDefinition("General Commercial Zone"));
        addZoneLegendRow(list, "", "General Industrial Zone", zoneDefinition("General Industrial Zone"));
        addZoneLegendRow(list, "", "General Institutional Zone", zoneDefinition("General Institutional Zone"));
        addZoneLegendRow(list, "", "General Residential Zone", zoneDefinition("General Residential Zone"));
        addZoneLegendRow(list, "", "Open Space/Easement Zone", zoneDefinition("Open Space/Easement Zone"));
        addZoneLegendRow(list, "", "Parks and Recreation Zone", zoneDefinition("Parks and Recreation Zone"));
        addZoneLegendRow(list, "", "Production Water Sub-Zone", zoneDefinition("Production Water Sub-Zone"));
        addZoneLegendRow(list, "", "Protected Water Sub-Zone", zoneDefinition("Protected Water Sub-Zone"));
        addZoneLegendRow(list, "", "Tourism Development Zone", zoneDefinition("Tourism Development Zone"));
        addZoneLegendRow(list, "", "Urban Ecological Enhancement Zone", zoneDefinition("Urban Ecological Enhancement Zone"));
        addZoneLegendRow(list, "", "Utilities, Transportation, and Services Zone", zoneDefinition("Utilities, Transportation, and Services Zone"));
        addZoneLegendRow(list, "", "Waste Management, Treatment, Utilization, Disposal Zone", zoneDefinition("Waste Management, Treatment, Utilization, Disposal Zone"));
        addZoneLegendRow(list, "", "Unknown/Unclassified", zoneDefinition("Unknown/Unclassified"));

        DialogUi.show(new AlertDialog.Builder(this)
                .setTitle("Zoning Details")
                .setView(scroll)
                .setPositiveButton("OK", null)
                .create());
    }

    private void addLegendSectionTitle(LinearLayout list, String title) {
        TextView tv = new TextView(this);
        tv.setText(title);
        tv.setTextColor(themeTextColor());
        tv.setTextSize(16f);
        tv.setTypeface(android.graphics.Typeface.DEFAULT_BOLD);
        tv.setPadding(0, dp(14), 0, dp(6));
        list.addView(tv);
    }

    private void addZoneLegendRow(LinearLayout list, String code, String name, String definition) {
        LinearLayout row = new LinearLayout(this);
        row.setOrientation(LinearLayout.HORIZONTAL);
        row.setPadding(0, dp(6), 0, dp(6));
        TextView box = new TextView(this);
        LinearLayout.LayoutParams boxLp = new LinearLayout.LayoutParams(dp(22), dp(22));
        boxLp.setMargins(0, dp(2), dp(12), 0);
        box.setLayoutParams(boxLp);
        box.setBackground(GeoUtils.zoningLegendDrawable(name));
        TextView text = new TextView(this);
        String label = (code == null || code.trim().isEmpty()) ? name : (code + " — " + name);
        text.setText(label + "\n" + definition);
        text.setTextColor(themeTextColor());
        text.setTextSize(14f);
        text.setLayoutParams(new LinearLayout.LayoutParams(0, LinearLayout.LayoutParams.WRAP_CONTENT, 1f));
        row.addView(box);
        row.addView(text);
        list.addView(row);
    }

    private String zoneDefinition(String zone) {
        if (zone == null) return "Location is outside the loaded zoning data or classification is unavailable.";
        String z = zone.trim().toLowerCase(Locale.US);
        z = z.replace("–", "-").replace("—", "-");
        if (z.contains("agri-industrial")) return "Areas intended for agriculture-related industries such as processing, packing, storage, cold chain, consolidation, and value-adding of agricultural products.";
        if (z.contains("aquaculture")) return "Water or coastal/inland areas intended for fishponds, fish cages, aquaculture, mariculture, and related fisheries production.";
        if (z.contains("buffer") || z.contains("greenbelt")) return "Open or vegetated areas used as separation, protection, transition, or environmental buffer between incompatible land uses or sensitive areas.";
        if (z.contains("commercial-1")) return "Low-intensity or neighborhood commercial areas intended for small-scale retail, services, convenience stores, and daily community needs.";
        if (z.contains("commercial-2")) return "Medium-intensity commercial areas intended for district-level trade, offices, services, markets, restaurants, and mixed commercial activity.";
        if (z.contains("commercial-3")) return "High-intensity commercial areas intended for major business centers, large commercial establishments, offices, malls, hotels, and intensive urban commerce.";
        if (z.contains("general commercial") || (z.contains("commercial") && !z.contains("-") && !z.contains("agri"))) return "Areas intended for business, trade, retail, offices, services, markets, and commercial activities.";
        if (z.contains("cemetery") || z.contains("memorial")) return "Areas intended for cemeteries, memorial parks, columbaria, burial grounds, and related facilities.";
        if (z.contains("critical watershed")) return "Environmentally critical watershed areas intended for strict protection, water resource conservation, and restriction of incompatible development.";
        if (z.contains("industrial-1")) return "Light industrial areas intended for low-impact manufacturing, assembly, repair, warehousing, and production activities with minimal nuisance.";
        if (z.contains("industrial-2")) return "Medium industrial areas intended for moderate-impact manufacturing, processing, fabrication, storage, logistics, and related industrial uses.";
        if (z.contains("industrial-3")) return "Heavy industrial areas intended for large-scale, high-impact, or intensive manufacturing and processing activities requiring greater separation from sensitive uses.";
        if (z.contains("general industrial")) return "Areas intended for manufacturing, processing, warehousing, fabrication, and other industrial activities.";
        if (z.contains("special institutional")) return "Areas intended for special institutional uses with citywide or special functions, such as large campuses, major government facilities, or specialized public institutions.";
        if (z.contains("institutional")) return "Areas intended for government, education, health, religious, civic, cultural, and institutional facilities.";
        if (z.contains("mangrove")) return "Coastal or estuarine mangrove areas intended for mangrove protection, rehabilitation, conservation, and compatible ecological activities.";
        if (z.contains("open space") || z.contains("easement")) return "Areas reserved for legal easements, waterways, drainage, public open spaces, setbacks, and areas where development is limited.";
        if (z.contains("parks") || z.contains("recreation")) return "Areas intended for parks, playgrounds, sports, recreation, leisure, public green spaces, and related facilities.";
        if (z.contains("production agricultural")) return "Agricultural production areas intended for crops, livestock, poultry, orchards, plantations, nurseries, and other productive agricultural uses.";
        if (z.contains("production forest")) return "Forestland areas intended for regulated production forestry, agroforestry, timber/non-timber forest products, and compatible forest-based livelihood.";
        if (z.contains("protected agricultural")) return "Agricultural areas with protection value, where agricultural use may continue but conversion or incompatible development is restricted.";
        if (z.contains("protection forest")) return "Forest areas intended mainly for conservation, biodiversity protection, watershed protection, slope stabilization, and restricted development.";
        if (z.contains("forest and forestland")) return "Forestlands and forest-related areas intended for forest protection, conservation, production forestry, and ecological management.";
        if (z.contains("residential-1")) return "Low-density residential areas intended mainly for single-detached dwellings and low-intensity neighborhood residential use.";
        if (z.contains("residential-3")) return "High-density residential areas intended for apartments, multi-family dwellings, townhouses, dormitories, and more intensive residential development.";
        if (z.contains("socialized housing")) return "Areas intended for socialized housing, resettlement, and housing programs for low-income, underprivileged, or homeless beneficiaries.";
        if (z.contains("general residential") || z.contains("residential")) return "Areas intended mainly for dwelling, housing, subdivision, apartments, and neighborhood-level support uses.";
        if (z.contains("river") || z.contains("creek") || z.contains("lake")) return "Rivers, creeks, lakes, and associated water bodies intended for water flow, drainage, ecological protection, easement control, and compatible uses.";
        if (z.contains("production water")) return "Water-related areas intended for productive uses such as aquaculture, fisheries, and other water-based livelihood activities.";
        if (z.contains("protected water")) return "Water bodies and water-related areas intended for conservation, protection, ecological preservation, and restricted use.";
        if (z.contains("wetlands") || z.contains("wetland")) return "Wetland areas intended for conservation, flood storage, habitat protection, water retention, ecological services, and restricted compatible use.";
        if (z.contains("tourism")) return "Areas identified for tourism activities, tourism facilities, attractions, accommodations, and related support development.";
        if (z.contains("urban ecological")) return "Areas intended for urban greening, ecological improvement, climate adaptation, flood mitigation, and environmental enhancement.";
        if (z.contains("utilities") || z.contains("transportation") || z.contains("services")) return "Areas intended for roads, terminals, utilities, power, water, communication, transport, service facilities, and related infrastructure.";
        if (z.contains("waste")) return "Areas intended for solid waste management, treatment, recovery, recycling, utilization, disposal, and related environmental facilities.";
        if (z.contains("agricultural")) return "Areas intended primarily for crop production, livestock, poultry, fisheries-related agriculture, agroforestry, and other farming activities.";
        if (z.contains("unknown") || z.contains("unclassified") || z.contains("not in davao")) return "Location is outside the loaded zoning data or classification is unavailable.";
        return "General zoning classification used for land use guidance under the Davao City zoning system.";
    }

    private String formatBytes(long b) {
        if (b < 1024) return b + " B";
        double kb = b / 1024d;
        if (kb < 1024) return String.format(Locale.US, "%.1f KB", kb);
        return String.format(Locale.US, "%.1f MB", kb / 1024d);
    }

    private int themeTextColor() {
        TypedValue value = new TypedValue();
        if (getTheme().resolveAttribute(android.R.attr.textColorPrimary, value, true)) {
            if (value.resourceId != 0) return ContextCompat.getColor(this, value.resourceId);
            return value.data;
        }
        return Color.WHITE;
    }

    private int themeSecondaryTextColor() {
        return ContextCompat.getColor(this, R.color.colorTextSecondary);
    }

    private int themeDividerColor() {
        return ContextCompat.getColor(this, R.color.colorDivider);
    }

    private int themeAccentColor() {
        return ContextCompat.getColor(this, R.color.colorAccentBlue);
    }

    private void showCategoryActionDialog(boolean move) {
        PhotoItem item = currentItem();
        if (item == null) return;
        SharedPreferences prefs = getSharedPreferences(GeoUtils.PREFS, MODE_PRIVATE);
        List<String> categories = FolderPreferences.getFolders(prefs);
        String currentCategory = currentCategory(item);
        String title = move ? "Move to Category" : "Copy to Category";
        String subtitle = move
                ? "Select the category where this photo will be moved."
                : "Select the category where this photo will be copied.";

        LinearLayout content = new LinearLayout(this);
        content.setOrientation(LinearLayout.VERTICAL);
        content.setPadding(dp(18), dp(14), dp(18), dp(12));

        TextView subtitleView = new TextView(this);
        subtitleView.setText(subtitle);
        subtitleView.setTextColor(themeSecondaryTextColor());
        subtitleView.setTextSize(14f);
        subtitleView.setPadding(0, 0, 0, dp(12));
        content.addView(subtitleView);

        LinearLayout card = new LinearLayout(this);
        card.setOrientation(LinearLayout.VERTICAL);
        card.setBackgroundResource(R.drawable.settings_card_bg);
        content.addView(card, new LinearLayout.LayoutParams(
                LinearLayout.LayoutParams.MATCH_PARENT,
                LinearLayout.LayoutParams.WRAP_CONTENT));

        final AlertDialog[] dialogRef = new AlertDialog[1];
        for (int i = 0; i < categories.size(); i++) {
            String category = categories.get(i);
            LinearLayout row = new LinearLayout(this);
            row.setOrientation(LinearLayout.HORIZONTAL);
            row.setGravity(Gravity.CENTER_VERTICAL);
            row.setMinimumHeight(dp(52));
            row.setPadding(dp(4), dp(4), dp(12), dp(4));
            row.setBackgroundResource(category.equalsIgnoreCase(currentCategory)
                    ? R.drawable.category_selected_card_bg
                    : android.R.color.transparent);
            row.setClickable(true);

            RadioButton radio = new RadioButton(this);
            radio.setChecked(category.equalsIgnoreCase(currentCategory));
            radio.setClickable(false);
            row.addView(radio, new LinearLayout.LayoutParams(dp(52), dp(48)));

            TextView label = new TextView(this);
            label.setText(category);
            label.setTextColor(themeTextColor());
            label.setTextSize(16f);
            row.addView(label, new LinearLayout.LayoutParams(
                    0, LinearLayout.LayoutParams.WRAP_CONTENT, 1f));

            row.setOnClickListener(v -> {
                if (category.equalsIgnoreCase(currentCategory)) {
                    Toast.makeText(this, "Photo is already in this category.", Toast.LENGTH_SHORT).show();
                    return;
                }
                if (dialogRef[0] != null) dialogRef[0].dismiss();
                copyOrMoveToCategory(category, move);
            });
            card.addView(row, new LinearLayout.LayoutParams(
                    LinearLayout.LayoutParams.MATCH_PARENT,
                    LinearLayout.LayoutParams.WRAP_CONTENT));
            if (i < categories.size() - 1) addCategoryDivider(card);
        }

        TextView addCategory = new TextView(this);
        addCategory.setText("+ Add Category");
        addCategory.setTextColor(themeAccentColor());
        addCategory.setTextSize(15f);
        addCategory.setTypeface(android.graphics.Typeface.DEFAULT_BOLD);
        addCategory.setGravity(Gravity.CENTER_VERTICAL);
        addCategory.setPadding(dp(16), dp(14), dp(16), dp(4));
        content.addView(addCategory);

        AlertDialog dialog = new AlertDialog.Builder(this)
                .setTitle(title)
                .setView(content)
                .setNegativeButton("Cancel", null)
                .create();
        dialogRef[0] = dialog;
        addCategory.setOnClickListener(v -> showAddCategoryDialog(dialog, move));
        dialog.setOnShowListener(ignored -> configureCategoryActionDialog(dialog));
        dialog.show();
    }

    private void addCategoryDivider(LinearLayout card) {
        View divider = new View(this);
        divider.setBackgroundColor(themeDividerColor());
        LinearLayout.LayoutParams lp = new LinearLayout.LayoutParams(
                LinearLayout.LayoutParams.MATCH_PARENT,
                Math.max(1, Math.round(getResources().getDisplayMetrics().density)));
        lp.setMargins(dp(52), 0, 0, 0);
        card.addView(divider, lp);
    }

    private void configureCategoryActionDialog(AlertDialog dialog) {
        applyRoundedDialogBackground(dialog);
        Window window = dialog.getWindow();
        if (window == null) return;
        WindowManager.LayoutParams attrs = window.getAttributes();
        attrs.dimAmount = 0.32f;
        window.setAttributes(attrs);
        window.addFlags(WindowManager.LayoutParams.FLAG_DIM_BEHIND);
        int width = Math.min(getResources().getDisplayMetrics().widthPixels - dp(32), dp(460));
        window.setLayout(Math.max(dp(300), width), WindowManager.LayoutParams.WRAP_CONTENT);
    }

    private void showAddCategoryDialog(AlertDialog parent, boolean move) {
        final android.widget.EditText input = new android.widget.EditText(this);
        input.setSingleLine(true);
        input.setHint("Category name");
        input.setTextColor(themeTextColor());
        input.setHintTextColor(themeSecondaryTextColor());
        input.setPadding(dp(18), dp(10), dp(18), dp(10));
        AlertDialog dialog = new AlertDialog.Builder(this)
                .setTitle("Add Category")
                .setView(input)
                .setNegativeButton("Cancel", null)
                .setPositiveButton("Add", null)
                .create();
        dialog.setOnShowListener(ignored -> {
            DialogUi.apply(dialog);
            dialog.getButton(AlertDialog.BUTTON_POSITIVE).setOnClickListener(v -> {
                String name = input.getText() == null ? "" : input.getText().toString();
                SharedPreferences prefs = getSharedPreferences(GeoUtils.PREFS, MODE_PRIVATE);
                if (FolderPreferences.addFolder(prefs, name)) {
                    dialog.dismiss();
                    if (parent != null) parent.dismiss();
                    showCategoryActionDialog(move);
                } else {
                    Toast.makeText(this, "Category already exists.", Toast.LENGTH_SHORT).show();
                }
            });
        });
        dialog.show();
    }

    private void copyOrMoveToCategory(String category, boolean move) {
        PhotoItem item = currentItem();
        if (item == null) return;
        loader.execute(() -> {
            CopyDestination destination = null;
            try {
                destination = createCategoryCopy(item, category);
                if (move) {
                    if (!deletePhotoSilently(item)) {
                        getContentResolver().delete(destination.uri, null, null);
                        throw new IllegalStateException("Unable to remove original photo.");
                    }
                    getIntent().putExtra("uri", destination.uri.toString());
                }
                runOnUiThread(() -> {
                    Toast.makeText(this,
                            (move ? "Moved to category: " : "Copied to category: ") + category,
                            Toast.LENGTH_SHORT).show();
                    loadPhotosAsync();
                });
            } catch (Exception e) {
                if (move && destination != null) {
                    try {
                        getContentResolver().delete(destination.uri, null, null);
                    } catch (Exception ignored) { }
                }
                runOnUiThread(() -> Toast.makeText(this,
                        move ? "Unable to move photo to category." : "Unable to copy photo to category.",
                        Toast.LENGTH_LONG).show());
            }
        });
    }

    private CopyDestination createCategoryCopy(PhotoItem item, String category) throws Exception {
        ParsedPhotoPath parsed = parsePhotoPath(item);
        String relativePath = GeoUtils.DCIM_RELATIVE + "/"
                + GeoUtils.sanitizePathSegment(parsed.district, AdminBoundaryLookup.UNKNOWN_DISTRICT) + "/"
                + GeoUtils.sanitizePathSegment(parsed.barangay, AdminBoundaryLookup.UNKNOWN_BARANGAY) + "/"
                + GeoUtils.sanitizePathSegment(category, FolderPreferences.SAFE_DEFAULT) + "/"
                + GeoUtils.sanitizePathSegment(parsed.date, GeoUtils.dateFolder(item.dateTaken));
        String displayName = uniqueDisplayName(relativePath, item.name == null ? "ABED_" + GeoUtils.fileStamp(System.currentTimeMillis()) + ".jpg" : item.name);
        Uri outUri;
        File outFile = null;
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.Q) {
            outUri = GeoUtils.createMediaStoreImageAtRelativePath(this, relativePath, displayName, item.dateTaken);
            try {
                copyBytes(item.uri, outUri);
                GeoUtils.finishMediaStoreImage(this, outUri);
            } catch (Exception e) {
                getContentResolver().delete(outUri, null, null);
                throw e;
            }
        } else {
            File dir = new File(android.os.Environment.getExternalStoragePublicDirectory(android.os.Environment.DIRECTORY_DCIM), relativePath.substring((android.os.Environment.DIRECTORY_DCIM + "/").length()));
            if (!dir.exists() && !dir.mkdirs()) throw new IllegalStateException("Unable to create category directory.");
            outFile = uniqueFile(dir, displayName);
            try (InputStream in = getContentResolver().openInputStream(item.uri);
                 OutputStream out = new FileOutputStream(outFile)) {
                if (in == null) throw new IllegalStateException("Cannot open source photo.");
                byte[] buffer = new byte[1024 * 128];
                int read;
                while ((read = in.read(buffer)) != -1) out.write(buffer, 0, read);
            }
            MediaScannerConnection.scanFile(this, new String[]{outFile.getAbsolutePath()}, new String[]{"image/jpeg"}, null);
            outUri = Uri.fromFile(outFile);
        }
        long size = outFile != null ? outFile.length() : GeoUtils.getSize(this, new PhotoItem(outUri, displayName, relativePath, item.dateTaken));
        if (size <= 0) throw new IllegalStateException("Copied photo is empty.");
        return new CopyDestination(outUri, displayName, relativePath);
    }

    private void copyBytes(Uri source, Uri destination) throws Exception {
        try (InputStream in = getContentResolver().openInputStream(source);
             OutputStream out = getContentResolver().openOutputStream(destination, "w")) {
            if (in == null || out == null) throw new IllegalStateException("Cannot open photo stream.");
            byte[] buffer = new byte[1024 * 128];
            int read;
            while ((read = in.read(buffer)) != -1) out.write(buffer, 0, read);
        }
    }

    private boolean deletePhotoSilently(PhotoItem item) throws Exception {
        if (item.path != null && item.path.startsWith("/")) {
            File f = new File(item.path);
            return !f.exists() || f.delete();
        }
        return getContentResolver().delete(item.uri, null, null) > 0;
    }

    private String uniqueDisplayName(String relativePath, String requestedName) {
        String safe = requestedName == null || requestedName.trim().isEmpty()
                ? "ABED_" + GeoUtils.fileStamp(System.currentTimeMillis()) + ".jpg"
                : requestedName.trim();
        String base = safe;
        String ext = "";
        int dot = safe.lastIndexOf('.');
        if (dot > 0) {
            base = safe.substring(0, dot);
            ext = safe.substring(dot);
        }
        String candidate = safe;
        for (int i = 0; i < 100; i++) {
            if (!displayNameExists(relativePath, candidate)) return candidate;
            candidate = base + "_copy" + (i == 0 ? "" : "_" + (i + 1)) + ext;
        }
        return base + "_copy_" + System.currentTimeMillis() + ext;
    }

    private boolean displayNameExists(String relativePath, String displayName) {
        if (Build.VERSION.SDK_INT < Build.VERSION_CODES.Q) {
            File dir = new File(android.os.Environment.getExternalStoragePublicDirectory(android.os.Environment.DIRECTORY_DCIM), relativePath.substring((android.os.Environment.DIRECTORY_DCIM + "/").length()));
            return new File(dir, displayName).exists();
        }
        String normalized = GeoUtils.normalizeRelativePath(relativePath);
        String withSlash = normalized.endsWith("/") ? normalized : normalized + "/";
        String selection = "(" + MediaStore.Images.Media.RELATIVE_PATH + "=? OR "
                + MediaStore.Images.Media.RELATIVE_PATH + "=?) AND "
                + MediaStore.Images.Media.DISPLAY_NAME + "=?";
        String[] args = new String[]{normalized, withSlash, displayName};
        try (android.database.Cursor c = getContentResolver().query(
                MediaStore.Images.Media.EXTERNAL_CONTENT_URI,
                new String[]{MediaStore.Images.Media._ID},
                selection,
                args,
                null)) {
            return c != null && c.moveToFirst();
        } catch (Exception ignored) {
            return false;
        }
    }

    private File uniqueFile(File dir, String displayName) {
        String safe = displayName == null || displayName.trim().isEmpty()
                ? "ABED_" + GeoUtils.fileStamp(System.currentTimeMillis()) + ".jpg"
                : displayName.trim();
        String base = safe;
        String ext = "";
        int dot = safe.lastIndexOf('.');
        if (dot > 0) {
            base = safe.substring(0, dot);
            ext = safe.substring(dot);
        }
        File candidate = new File(dir, safe);
        for (int i = 0; candidate.exists() && i < 100; i++) {
            candidate = new File(dir, base + "_copy" + (i == 0 ? "" : "_" + (i + 1)) + ext);
        }
        return candidate;
    }

    private String currentCategory(PhotoItem item) {
        return parsePhotoPath(item).category;
    }

    private ParsedPhotoPath parsePhotoPath(PhotoItem item) {
        String raw = item == null ? "" : String.valueOf(item.path);
        String path = raw.replace('\\', '/').replaceAll("/+", "/").replaceAll("/$", "");
        String lower = path.toLowerCase(Locale.US);
        int abed = lower.indexOf("/dcim/abed/");
        String tail = null;
        if (abed >= 0) {
            tail = path.substring(abed + "/dcim/abed/".length());
        } else if (lower.startsWith("dcim/abed/")) {
            tail = path.substring("DCIM/ABED/".length());
        } else if (lower.startsWith("abed/")) {
            tail = path.substring("ABED/".length());
        }
        String date = GeoUtils.dateFolder(item == null ? System.currentTimeMillis() : item.dateTaken);
        ParsedPhotoPath parsed = new ParsedPhotoPath();
        parsed.district = AdminBoundaryLookup.UNKNOWN_DISTRICT;
        parsed.barangay = AdminBoundaryLookup.UNKNOWN_BARANGAY;
        parsed.category = FolderPreferences.SAFE_DEFAULT;
        parsed.date = date;
        if (tail == null || tail.trim().isEmpty()) return parsed;
        String[] parts = tail.split("/");
        if (parts.length >= 4) {
            parsed.district = parts[0];
            parsed.barangay = parts[1];
            parsed.category = parts[2];
            parsed.date = parts[3];
        } else if (parts.length >= 2) {
            parsed.date = parts[0];
            parsed.category = parts[1];
        }
        return parsed;
    }

    private static final class ParsedPhotoPath {
        String district;
        String barangay;
        String category;
        String date;
    }

    private static final class CopyDestination {
        final Uri uri;
        final String name;
        final String path;

        CopyDestination(Uri uri, String name, String path) {
            this.uri = uri;
            this.name = name;
            this.path = path;
        }
    }

    private void printPhoto() {
        PhotoItem item = currentItem();
        if (item == null) return;
        loader.execute(() -> {
            Bitmap bmp = GeoUtils.loadScaledBitmap(this, item.uri, 2200, 2200);
            runOnUiThread(() -> {
                if (bmp == null) { Toast.makeText(this, "Unable to load photo for printing.", Toast.LENGTH_SHORT).show(); return; }
                PrintHelper helper = new PrintHelper(this);
                helper.setScaleMode(PrintHelper.SCALE_MODE_FIT);
                helper.printBitmap(item.name, bmp);
            });
        });
    }

    private void enterImmersiveFullScreen() {
        getWindow().setFlags(android.view.WindowManager.LayoutParams.FLAG_FULLSCREEN, android.view.WindowManager.LayoutParams.FLAG_FULLSCREEN);
        getWindow().getDecorView().setSystemUiVisibility(android.view.View.SYSTEM_UI_FLAG_FULLSCREEN | android.view.View.SYSTEM_UI_FLAG_LAYOUT_FULLSCREEN | android.view.View.SYSTEM_UI_FLAG_LAYOUT_STABLE);
    }
    @Override public void onWindowFocusChanged(boolean hasFocus) { super.onWindowFocusChanged(hasFocus); if (hasFocus) enterImmersiveFullScreen(); }
    @Override protected void onResume() { super.onResume(); enterImmersiveFullScreen(); }
    @Override protected void onDestroy() {
        destroyed = true;
        photoListLoadGeneration.incrementAndGet();
        super.onDestroy();
        loader.shutdownNow();
    }
}
