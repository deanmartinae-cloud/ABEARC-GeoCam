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

public class PhotoPagerAdapter extends RecyclerView.Adapter<PhotoPagerAdapter.Holder> {
    private final List<PhotoItem> items = new ArrayList<>();
    private final ExecutorService loader = Executors.newFixedThreadPool(2);

    public void submit(List<PhotoItem> newItems) {
        items.clear();
        if (newItems != null) items.addAll(newItems);
        notifyDataSetChanged();
    }
    public PhotoItem getItem(int position) { return position >= 0 && position < items.size() ? items.get(position) : null; }
    public List<PhotoItem> getItems() { return items; }

    @NonNull @Override public Holder onCreateViewHolder(@NonNull ViewGroup parent, int viewType) {
        View v = LayoutInflater.from(parent.getContext()).inflate(R.layout.item_photo_page, parent, false);
        return new Holder(v);
    }

    @Override public void onBindViewHolder(@NonNull Holder h, int position) {
        PhotoItem item = items.get(position);
        String key = item.uri.toString();
        h.boundKey = key;
        h.image.setImageBitmap(null);
        h.image.setBackgroundColor(0xFF000000);
        try {
            loader.execute(() -> {
                int w = Math.max(720, h.itemView.getResources().getDisplayMetrics().widthPixels);
                int hh = Math.max(720, h.itemView.getResources().getDisplayMetrics().heightPixels);
                Bitmap bmp = GeoUtils.loadScaledBitmap(h.itemView.getContext(), item.uri, w, hh);
                h.itemView.post(() -> { if (key.equals(h.boundKey) && bmp != null) h.image.setImageBitmap(bmp); });
            });
        } catch (Exception ignored) { }
    }

    @Override public int getItemCount() { return items.size(); }

    @Override public void onDetachedFromRecyclerView(@NonNull RecyclerView recyclerView) {
        super.onDetachedFromRecyclerView(recyclerView);
        // Do not shut down here. ViewPager2 can detach/reattach its internal RecyclerView during UI changes.
    }

    static class Holder extends RecyclerView.ViewHolder {
        ZoomableImageView image;
        String boundKey;
        Holder(@NonNull View itemView) {
            super(itemView);
            image = itemView.findViewById(R.id.pageImage);
        }
    }
}
