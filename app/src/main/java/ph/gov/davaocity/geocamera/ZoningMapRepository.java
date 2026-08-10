package ph.gov.davaocity.geocamera;

import android.content.Context;
import android.graphics.Path;

import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;

final class ZoningMapRepository {
    private static final long FEATURE_CACHE_LIMIT_BYTES = 64L * 1024L * 1024L;
    private static final int VIEWPORT_CACHE_LIMIT = 12;
    private static final double LIGHTWEIGHT_DRAW_METRES_PER_PIXEL = 2.0;
    private static final Object CACHE_LOCK = new Object();
    private static final Map<Long, ZoningMapFeature> cache =
            new LinkedHashMap<Long, ZoningMapFeature>(256, 0.75f, true);
    private static final Map<String, ViewportCacheEntry> viewportCache =
            new LinkedHashMap<String, ViewportCacheEntry>(16, 0.75f, true);
    private static long cacheBytes;
    private static long viewportCacheSequence;
    private final Context context;

    ZoningMapRepository(Context context) {
        this.context = context.getApplicationContext();
    }

    List<ZoningMapFeature> queryVisibleFeatures(
            double minX, double minY, double maxX, double maxY) throws Exception {
        return queryVisibleFeatures(minX, minY, maxX, maxY, 0.0);
    }

    List<ZoningMapFeature> queryVisibleFeatures(
            double minX, double minY, double maxX, double maxY,
            double metresPerPixel) throws Exception {
        return queryVisibleFeatures(minX, minY, maxX, maxY, metresPerPixel, true);
    }

    List<ZoningMapFeature> queryVisibleFeatures(
            double minX, double minY, double maxX, double maxY,
            double metresPerPixel, boolean includeLabelMetadata) throws Exception {
        boolean lightweight = metresPerPixel >= LIGHTWEIGHT_DRAW_METRES_PER_PIXEL
                || !includeLabelMetadata;
        int scaleBucket = scaleBucket(metresPerPixel);
        boolean requiresLabelMetadata =
                includeLabelMetadata && metresPerPixel < LIGHTWEIGHT_DRAW_METRES_PER_PIXEL;
        List<ZoningMapFeature> cached =
                cachedViewport(minX, minY, maxX, maxY, scaleBucket, requiresLabelMetadata);
        if (cached != null) return cached;
        List<ZoningMapFeature> result = new ArrayList<>();
        List<ZoningLookup.Feature> source = lightweight
                ? ZoningLookup.findDrawableFeaturesProjected(context, minX, minY, maxX, maxY)
                : ZoningLookup.findFeaturesProjected(context, minX, minY, maxX, maxY);
        for (ZoningLookup.Feature feature : source) {
            ZoningMapFeature mapped = null;
            if (!lightweight) {
                synchronized (CACHE_LOCK) { mapped = cache.get(feature.id); }
            }
            if (mapped == null || (includeLabelMetadata && !mapped.labelMetadataComplete)) {
                List<double[]> rings = ZoningGeometry.decode(feature.geometry);
                double[] bounds = feature.hasBounds()
                        ? new double[]{feature.minX, feature.minY, feature.maxX, feature.maxY}
                        : ZoningGeometry.bounds(rings);
                if (bounds == null) continue;
                double area = lightweight
                        ? Math.max(0.0, (bounds[2] - bounds[0]) * (bounds[3] - bounds[1]))
                        : ZoningGeometry.area(rings);
                double[] labelPoint = lightweight
                        ? new double[]{(bounds[0] + bounds[2]) / 2.0,
                        (bounds[1] + bounds[3]) / 2.0}
                        : ZoningGeometry.labelPoint(rings, bounds);
                if (labelPoint == null) continue;
                AdminBoundaryLookup.Result admin = lightweight ? null
                        : AdminBoundaryLookup.lookupProjected(context, labelPoint[0], labelPoint[1]);
                int vertexCount = feature.vertexCount > 0
                        ? feature.vertexCount : ZoningGeometry.vertexCount(rings);
                if (lightweight) {
                    Path displayPath = projectedPath(rings,
                            simplificationForMetresPerPixel(metresPerPixel));
                    mapped = new ZoningMapFeature(feature.id, feature.displayName,
                            new ArrayList<>(),
                            displayPath, displayPath, displayPath, displayPath, displayPath,
                            bounds, labelPoint, area, "", "",
                            ZoningLabelConfig.minimumZoomForArea(area),
                            Math.max(1024L, vertexCount * 12L),
                            false);
                } else {
                    mapped = new ZoningMapFeature(feature.id, feature.displayName, rings,
                            projectedPath(rings, 0), projectedPath(rings, 1.5),
                            projectedPath(rings, 5), projectedPath(rings, 12),
                            projectedPath(rings, 30), bounds,
                            labelPoint, area,
                            admin == null ? "" : admin.barangayName,
                            admin == null ? "" : admin.districtName,
                            ZoningLabelConfig.minimumZoomForArea(area),
                            Math.max(feature.geometry == null ? 0 : feature.geometry.length,
                                    vertexCount * 96L),
                            includeLabelMetadata);
                    synchronized (CACHE_LOCK) { putCachedFeature(mapped); }
                }
            }
            result.add(mapped);
        }
        synchronized (CACHE_LOCK) {
            putCachedViewport(new ViewportCacheEntry(nextViewportCacheKey(),
                    minX, minY, maxX, maxY, scaleBucket,
                    requiresLabelMetadata && !lightweight, result));
        }
        return result;
    }

    private static double simplificationForMetresPerPixel(double metresPerPixel) {
        if (metresPerPixel >= 18.0) return 30.0;
        if (metresPerPixel >= 7.0) return 12.0;
        if (metresPerPixel >= 2.0) return 5.0;
        if (metresPerPixel >= 0.75) return 1.5;
        return 0.0;
    }

    private void putCachedFeature(ZoningMapFeature feature) {
        ZoningMapFeature previous = cache.put(feature.id, feature);
        if (previous != null) cacheBytes -= previous.estimatedBytes;
        cacheBytes += feature.estimatedBytes;
        while (cacheBytes > FEATURE_CACHE_LIMIT_BYTES && !cache.isEmpty()) {
            Map.Entry<Long, ZoningMapFeature> eldest = cache.entrySet().iterator().next();
            cacheBytes -= eldest.getValue().estimatedBytes;
            cache.remove(eldest.getKey());
        }
    }

    private static String nextViewportCacheKey() {
        viewportCacheSequence++;
        return Long.toString(viewportCacheSequence);
    }

    private static void putCachedViewport(ViewportCacheEntry entry) {
        viewportCache.put(entry.key, entry);
        while (viewportCache.size() > VIEWPORT_CACHE_LIMIT && !viewportCache.isEmpty()) {
            String eldest = viewportCache.keySet().iterator().next();
            viewportCache.remove(eldest);
        }
    }

    private static List<ZoningMapFeature> cachedViewport(
            double minX, double minY, double maxX, double maxY,
            int scaleBucket, boolean includeLabelMetadata) {
        synchronized (CACHE_LOCK) {
            String foundKey = null;
            for (Map.Entry<String, ViewportCacheEntry> entry : viewportCache.entrySet()) {
                ViewportCacheEntry viewport = entry.getValue();
                if (viewport.covers(minX, minY, maxX, maxY, scaleBucket,
                        includeLabelMetadata)) {
                    foundKey = entry.getKey();
                    break;
                }
            }
            if (foundKey == null) return null;
            ViewportCacheEntry viewport = viewportCache.get(foundKey);
            return viewport == null ? null : viewport.featuresWithin(minX, minY, maxX, maxY);
        }
    }

    private static int scaleBucket(double metresPerPixel) {
        if (metresPerPixel >= 18.0) return 4;
        if (metresPerPixel >= 7.0) return 3;
        if (metresPerPixel >= 2.0) return 2;
        if (metresPerPixel >= 0.75) return 1;
        return 0;
    }

    private static boolean intersects(double[] bounds,
                                      double minX, double minY,
                                      double maxX, double maxY) {
        return bounds != null
                && bounds[0] <= maxX && bounds[2] >= minX
                && bounds[1] <= maxY && bounds[3] >= minY;
    }

    private static Path projectedPath(List<double[]> rings, double minimumDistance) {
        Path path = new Path();
        path.setFillType(Path.FillType.EVEN_ODD);
        for (double[] source : rings) {
            double[] ring = ZoningGeometry.simplifyRing(source, minimumDistance);
            if (ring.length < 6) continue;
            path.moveTo((float) ring[0], (float) ring[1]);
            for (int i = 2; i + 1 < ring.length; i += 2) {
                path.lineTo((float) ring[i], (float) ring[i + 1]);
            }
            path.close();
        }
        return path;
    }

    static final class ZoningMapFeature {
        final long id;
        final String zoneName;
        final List<double[]> rings;
        final Path detailPath;
        final Path localPath;
        final Path barangayPath;
        final Path districtPath;
        final Path cityPath;
        final double[] bounds;
        final double[] labelPoint;
        final double areaSquareMetres;
        final String barangayName;
        final String districtName;
        final double minimumLabelZoom;
        final long estimatedBytes;
        final boolean labelMetadataComplete;

        ZoningMapFeature(long id, String zoneName, List<double[]> rings,
                         Path detailPath, Path localPath, Path barangayPath,
                         Path districtPath, Path cityPath, double[] bounds,
                         double[] labelPoint, double areaSquareMetres,
                         String barangayName, String districtName,
                         double minimumLabelZoom, long estimatedBytes,
                         boolean labelMetadataComplete) {
            this.id = id;
            this.zoneName = zoneName;
            this.rings = rings;
            this.detailPath = detailPath;
            this.localPath = localPath;
            this.barangayPath = barangayPath;
            this.districtPath = districtPath;
            this.cityPath = cityPath;
            this.bounds = bounds;
            this.labelPoint = labelPoint;
            this.areaSquareMetres = areaSquareMetres;
            this.barangayName = barangayName == null ? "" : barangayName;
            this.districtName = districtName == null ? "" : districtName;
            this.minimumLabelZoom = minimumLabelZoom;
            this.estimatedBytes = Math.max(1024L, estimatedBytes);
            this.labelMetadataComplete = labelMetadataComplete;
        }

        Path pathForMetresPerPixel(double metresPerPixel) {
            if (metresPerPixel >= 18.0) return cityPath;
            if (metresPerPixel >= 7.0) return districtPath;
            if (metresPerPixel >= 2.0) return barangayPath;
            if (metresPerPixel >= 0.75) return localPath;
            return detailPath;
        }
    }

    private static final class ViewportCacheEntry {
        final String key;
        final double minX;
        final double minY;
        final double maxX;
        final double maxY;
        final int scaleBucket;
        final boolean labelMetadataComplete;
        final List<ZoningMapFeature> features;

        ViewportCacheEntry(String key, double minX, double minY, double maxX, double maxY,
                           int scaleBucket, boolean labelMetadataComplete,
                           List<ZoningMapFeature> features) {
            this.key = key;
            this.minX = minX;
            this.minY = minY;
            this.maxX = maxX;
            this.maxY = maxY;
            this.scaleBucket = scaleBucket;
            this.labelMetadataComplete = labelMetadataComplete;
            this.features = new ArrayList<>(features);
        }

        boolean covers(double queryMinX, double queryMinY, double queryMaxX, double queryMaxY,
                       int queryScaleBucket, boolean requiresLabelMetadata) {
            return scaleBucket == queryScaleBucket
                    && (!requiresLabelMetadata || labelMetadataComplete)
                    && queryMinX >= minX && queryMaxX <= maxX
                    && queryMinY >= minY && queryMaxY <= maxY;
        }

        List<ZoningMapFeature> featuresWithin(
                double queryMinX, double queryMinY, double queryMaxX, double queryMaxY) {
            List<ZoningMapFeature> visible = new ArrayList<>();
            for (ZoningMapFeature feature : features) {
                if (intersects(feature.bounds, queryMinX, queryMinY, queryMaxX, queryMaxY)) {
                    visible.add(feature);
                }
            }
            return visible;
        }
    }
}
