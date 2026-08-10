package ph.gov.davaocity.geocamera;

import android.content.Context;
import android.graphics.Bitmap;
import android.graphics.BitmapFactory;
import android.net.Uri;
import android.provider.MediaStore;
import android.util.LruCache;
import android.graphics.Color;
import android.graphics.Typeface;
import android.view.LayoutInflater;
import android.view.View;
import android.view.ViewGroup;
import android.widget.TextView;
import android.widget.CheckBox;

import androidx.annotation.NonNull;
import androidx.recyclerview.widget.RecyclerView;

import java.io.InputStream;
import java.util.ArrayList;
import java.util.HashSet;
import java.util.List;
import java.util.Set;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;

public class PhotoAdapter extends RecyclerView.Adapter<RecyclerView.ViewHolder> {
    private static final int TYPE_PHOTO = 0;
    private static final int TYPE_HEADER = 1;
    public interface Listener {
        void onClick(PhotoItem item, int position);
        void onLongClick(PhotoItem item, int position);
    }
    private final Listener listener;
    private final List<PhotoItem> items = new ArrayList<>();
    private final List<Object> rows = new ArrayList<>();
    private final Set<String> selected = new HashSet<>();
    private boolean selecting = false;
    private int thumbHeightDp = 130;
    private final ExecutorService thumbs = Executors.newFixedThreadPool(2);
    private final LruCache<String, Bitmap> cache = new LruCache<String, Bitmap>(40) {
        @Override protected int sizeOf(String key, Bitmap value) { return 1; }
    };

    public PhotoAdapter(Listener listener) { this.listener = listener; }
    public void submit(List<PhotoItem> newItems) {
        items.clear();
        if (newItems != null) items.addAll(newItems);
        rows.clear();
        rows.addAll(items);
        notifyDataSetChanged();
    }

    public void submitGrouped(List<PhotoItem> newItems, java.util.Map<String, List<PhotoItem>> groups) {
        items.clear();
        if (newItems != null) items.addAll(newItems);
        rows.clear();
        if (groups != null) {
            for (java.util.Map.Entry<String, List<PhotoItem>> entry : groups.entrySet()) {
                rows.add(entry.getKey());
                rows.addAll(entry.getValue());
            }
        } else rows.addAll(items);
        notifyDataSetChanged();
    }

    @Override public int getItemViewType(int position) {
        return rows.get(position) instanceof String ? TYPE_HEADER : TYPE_PHOTO;
    }

    @NonNull @Override public RecyclerView.ViewHolder onCreateViewHolder(@NonNull ViewGroup parent, int viewType) {
        if (viewType == TYPE_HEADER) {
            TextView header = new TextView(parent.getContext());
            header.setTextColor(Color.WHITE);
            header.setTextSize(17f);
            header.setTypeface(Typeface.DEFAULT_BOLD);
            header.setPadding(dp(parent, 14), dp(parent, 18), dp(parent, 8), dp(parent, 8));
            return new HeaderHolder(header);
        }
        View v = LayoutInflater.from(parent.getContext()).inflate(R.layout.item_photo, parent, false);
        return new Holder(v);
    }

    @Override public void onBindViewHolder(@NonNull RecyclerView.ViewHolder holder, int position) {
        if (holder instanceof HeaderHolder) {
            ((HeaderHolder) holder).text.setText(String.valueOf(rows.get(position)));
            return;
        }
        Holder h = (Holder) holder;
        PhotoItem item = (PhotoItem) rows.get(position);
        String key = item.uri.toString();
        h.boundKey = key;
        h.thumbView.setImageBitmap(null);
        h.thumbView.setCornerRadiusDp(0f);
        h.thumbView.setBackgroundResource(R.drawable.thumbnail_bg);
        ViewGroup.LayoutParams lp = h.thumbView.getLayoutParams();
        lp.height = Math.round(thumbHeightDp * h.itemView.getResources().getDisplayMetrics().density);
        h.thumbView.setLayoutParams(lp);
        Bitmap cached = cache.get(key);
        if (cached != null) {
            h.thumbView.setImageBitmap(cached);
        } else {
            thumbs.execute(() -> {
                Bitmap bmp = loadThumbnail(h.itemView.getContext(), item.uri, 240);
                if (bmp != null) cache.put(key, bmp);
                h.itemView.post(() -> {
                    if (key.equals(h.boundKey) && bmp != null) h.thumbView.setImageBitmap(bmp);
                });
            });
        }
        h.nameText.setText(item.name == null ? "Photo" : item.name);
        boolean checked = selected.contains(key);
        h.selectedOverlay.setVisibility(checked ? View.VISIBLE : View.GONE);
        h.checkBox.setVisibility(selecting ? View.VISIBLE : View.GONE);
        h.checkBox.setChecked(checked);
        h.checkBox.setClickable(false);
        h.itemView.setOnClickListener(v -> {
            int p = h.getBindingAdapterPosition();
            if (p != RecyclerView.NO_POSITION && rows.get(p) instanceof PhotoItem) listener.onClick((PhotoItem) rows.get(p), items.indexOf(rows.get(p)));
        });
        h.itemView.setOnLongClickListener(null);
    }

    @Override public int getItemCount() { return rows.size(); }

    public void setSelecting(boolean selecting) {
        this.selecting = selecting;
        if (!selecting) selected.clear();
        notifyDataSetChanged();
    }

    public void setThumbHeightDp(int thumbHeightDp) {
        this.thumbHeightDp = thumbHeightDp;
        notifyDataSetChanged();
    }

    public boolean isSelecting() { return selecting; }

    public int selectedCount() { return selected.size(); }

    public int totalCount() { return items.size(); }

    public void clearSelection() {
        selected.clear();
        notifyDataSetChanged();
    }

    public void deselectItems(List<PhotoItem> itemsToDeselect) {
        if (itemsToDeselect == null || itemsToDeselect.isEmpty()) return;
        boolean changed = false;
        for (PhotoItem item : itemsToDeselect) {
            if (item != null) changed |= selected.remove(item.uri.toString());
        }
        if (changed) notifyDataSetChanged();
    }

    public void toggle(PhotoItem item) {
        if (item == null) return;
        String key = item.uri.toString();
        if (!selected.remove(key)) selected.add(key);
        int position = rows.indexOf(item);
        if (position >= 0) notifyItemChanged(position);
    }

    public boolean selectAt(int position) {
        if (position < 0 || position >= rows.size() || !(rows.get(position) instanceof PhotoItem)) return false;
        String key = ((PhotoItem) rows.get(position)).uri.toString();
        if (!selected.add(key)) return false;
        notifyItemChanged(position);
        return true;
    }

    public boolean setSelectedAt(int position, boolean value) {
        if (position < 0 || position >= rows.size() || !(rows.get(position) instanceof PhotoItem)) return false;
        String key = ((PhotoItem) rows.get(position)).uri.toString();
        boolean changed = value ? selected.add(key) : selected.remove(key);
        if (changed) notifyItemChanged(position);
        return changed;
    }

    public boolean isSelectedPosition(int position) {
        return position >= 0 && position < rows.size()
                && rows.get(position) instanceof PhotoItem
                && selected.contains(((PhotoItem) rows.get(position)).uri.toString());
    }

    public boolean isPhotoPosition(int position) {
        return position >= 0 && position < rows.size() && rows.get(position) instanceof PhotoItem;
    }

    public void selectItems(List<PhotoItem> picked) {
        selecting = true;
        selected.clear();
        if (picked != null) for (PhotoItem item : picked) selected.add(item.uri.toString());
        notifyDataSetChanged();
    }

    public List<PhotoItem> selectedItems() {
        List<PhotoItem> out = new ArrayList<>();
        for (PhotoItem item : items) if (selected.contains(item.uri.toString())) out.add(item);
        return out;
    }

    public List<PhotoItem> allItems() { return new ArrayList<>(items); }

    private int dp(ViewGroup parent, int value) {
        return Math.round(value * parent.getResources().getDisplayMetrics().density);
    }

    private Bitmap loadThumbnail(Context context, Uri uri, int target) {
        return GeoUtils.loadThumbnail(context, uri, target);
    }

    @Override public void onDetachedFromRecyclerView(@NonNull RecyclerView recyclerView) {
        super.onDetachedFromRecyclerView(recyclerView);
        thumbs.shutdown();
    }

    static class Holder extends RecyclerView.ViewHolder {
        RoundedThumbnailImageView thumbView;
        TextView nameText;
        CheckBox checkBox;
        View selectedOverlay;
        String boundKey;
        Holder(@NonNull View itemView) {
            super(itemView);
            thumbView = itemView.findViewById(R.id.thumbView);
            nameText = itemView.findViewById(R.id.nameText);
            checkBox = itemView.findViewById(R.id.checkBox);
            selectedOverlay = itemView.findViewById(R.id.selectedOverlay);
        }
    }

    static class HeaderHolder extends RecyclerView.ViewHolder {
        TextView text;
        HeaderHolder(@NonNull TextView itemView) {
            super(itemView);
            text = itemView;
        }
    }
}
