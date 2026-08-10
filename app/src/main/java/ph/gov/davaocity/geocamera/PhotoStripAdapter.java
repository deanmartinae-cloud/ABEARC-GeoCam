package ph.gov.davaocity.geocamera;

import android.graphics.Bitmap;
import android.view.LayoutInflater;
import android.view.View;
import android.view.ViewGroup;

import androidx.annotation.NonNull;
import androidx.recyclerview.widget.RecyclerView;

import java.util.ArrayList;
import java.util.List;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;

public class PhotoStripAdapter extends RecyclerView.Adapter<PhotoStripAdapter.Holder> {
    public interface Listener { void onClick(int position); }
    private final Listener listener;
    private final List<PhotoItem> items = new ArrayList<>();
    private final ExecutorService thumbs = Executors.newFixedThreadPool(2);
    private int selected = 0;

    public PhotoStripAdapter(Listener listener) { this.listener = listener; }
    public void submit(List<PhotoItem> newItems) { items.clear(); if (newItems != null) items.addAll(newItems); notifyDataSetChanged(); }
    public void setSelected(int position) {
        if (position < 0 || position >= items.size()) return;
        int old = selected;
        selected = position;
        if (old >= 0 && old < items.size()) notifyItemChanged(old);
        notifyItemChanged(selected);
    }

    @NonNull @Override public Holder onCreateViewHolder(@NonNull ViewGroup parent, int viewType) {
        View v = LayoutInflater.from(parent.getContext()).inflate(R.layout.item_thumb_strip, parent, false);
        return new Holder(v);
    }

    @Override public void onBindViewHolder(@NonNull Holder h, int position) {
        PhotoItem item = items.get(position);
        String key = item.uri.toString();
        h.boundKey = key;
        h.thumb.setImageBitmap(null);
        boolean sel = position == selected;

        int itemW = dp(h.itemView, 35);
        int itemH = dp(h.itemView, 54);
        RecyclerView.LayoutParams lp = (RecyclerView.LayoutParams) h.itemView.getLayoutParams();
        lp.width = itemW;
        lp.height = itemH;
        h.itemView.setLayoutParams(lp);

        ViewGroup.LayoutParams tlp = h.thumb.getLayoutParams();
        tlp.width = dp(h.itemView, sel ? 34 : 28);
        tlp.height = dp(h.itemView, sel ? 48 : 38);
        h.thumb.setLayoutParams(tlp);

        h.thumb.setCornerRadiusDp(4f);
        h.thumb.setBackgroundResource(sel ? R.drawable.thumbnail_strip_selected_bg : R.drawable.thumbnail_strip_bg);
        int frame = sel ? dp(h.itemView, 1) : 0;
        h.thumb.setPadding(frame, frame, frame, frame);
        h.itemView.setSelected(sel);
        h.itemView.animate().cancel();
        h.itemView.setAlpha(sel ? 1f : 0.78f);
        h.itemView.setScaleX(1f);
        h.itemView.setScaleY(1f);
        h.itemView.setOnClickListener(v -> {
            int pos = h.getBindingAdapterPosition();
            if (pos != RecyclerView.NO_POSITION && pos >= 0 && pos < items.size()) listener.onClick(pos);
        });
        try {
            thumbs.execute(() -> {
                Bitmap bmp = GeoUtils.loadThumbnail(h.itemView.getContext(), item.uri, 96);
                Bitmap rounded = GeoUtils.roundedBitmap(bmp, dp(h.itemView, 4));
                h.itemView.post(() -> { if (key.equals(h.boundKey) && rounded != null) h.thumb.setImageBitmap(rounded); });
            });
        } catch (Exception ignored) { }
    }

    private int dp(View v, int value) { return Math.round(value * v.getResources().getDisplayMetrics().density); }
    @Override public int getItemCount() { return items.size(); }
    @Override public void onDetachedFromRecyclerView(@NonNull RecyclerView recyclerView) { super.onDetachedFromRecyclerView(recyclerView); }
    static class Holder extends RecyclerView.ViewHolder {
        RoundedThumbnailImageView thumb; String boundKey;
        Holder(@NonNull View itemView) { super(itemView); thumb = itemView.findViewById(R.id.stripThumb); }
    }
}
