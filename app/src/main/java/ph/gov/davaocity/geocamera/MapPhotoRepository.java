package ph.gov.davaocity.geocamera;

import android.content.Context;
import android.net.Uri;
import android.os.SystemClock;
import android.util.Log;

import java.util.ArrayList;
import java.util.Collections;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;

final class MapPhotoRepository {
    private static final String TAG = "MapPhotoRepository";
    private static final long CACHE_MAX_AGE_MS = 30_000L;
    private final Context appContext;
    private final Object lock = new Object();
    private final LinkedHashMap<String, ZoningMapView.MapPhotoPin> cachedPins =
            new LinkedHashMap<>();
    private long loadedAtMillis;

    MapPhotoRepository(Context context) {
        appContext = context.getApplicationContext();
    }

    List<ZoningMapView.MapPhotoPin> loadPins(int limit) {
        long now = SystemClock.elapsedRealtime();
        synchronized (lock) {
            if (!cachedPins.isEmpty() && now - loadedAtMillis <= CACHE_MAX_AGE_MS) {
                return snapshotLocked(limit);
            }
        }

        LinkedHashMap<String, ZoningMapView.MapPhotoPin> fresh = new LinkedHashMap<>();
        try {
            List<PhotoItem> photos = GeoUtils.listPhotos(appContext);
            for (PhotoItem item : photos) {
                if (fresh.size() >= limit) break;
                double[] latLon = GeoUtils.readLatLon(appContext, item.uri);
                if (latLon == null) continue;
                String key = item.uri.toString();
                fresh.put(key, new ZoningMapView.MapPhotoPin(
                        key, latLon[0], latLon[1], null, item.dateTaken));
            }
        } catch (Exception e) {
            Log.w(TAG, "Unable to build map photo index.", e);
        }

        synchronized (lock) {
            cachedPins.clear();
            cachedPins.putAll(fresh);
            loadedAtMillis = now;
            return snapshotLocked(limit);
        }
    }

    void rememberCapturedPhoto(Uri uri, double latitude, double longitude, long dateTaken) {
        if (uri == null) return;
        synchronized (lock) {
            String key = uri.toString();
            LinkedHashMap<String, ZoningMapView.MapPhotoPin> reordered = new LinkedHashMap<>();
            reordered.put(key, new ZoningMapView.MapPhotoPin(key, latitude, longitude, null, dateTaken));
            for (Map.Entry<String, ZoningMapView.MapPhotoPin> entry : cachedPins.entrySet()) {
                if (!key.equals(entry.getKey())) reordered.put(entry.getKey(), entry.getValue());
            }
            cachedPins.clear();
            cachedPins.putAll(reordered);
            loadedAtMillis = SystemClock.elapsedRealtime();
        }
    }

    void invalidate() {
        synchronized (lock) {
            loadedAtMillis = 0L;
        }
    }

    private List<ZoningMapView.MapPhotoPin> snapshotLocked(int limit) {
        if (cachedPins.isEmpty()) return Collections.emptyList();
        List<ZoningMapView.MapPhotoPin> out =
                new ArrayList<>(Math.min(limit, cachedPins.size()));
        for (ZoningMapView.MapPhotoPin pin : cachedPins.values()) {
            if (out.size() >= limit) break;
            out.add(pin);
        }
        return out;
    }
}
