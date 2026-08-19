package ph.gov.davaocity.geocamera;

import android.content.Context;
import android.content.SharedPreferences;
import android.graphics.Bitmap;
import android.graphics.BitmapFactory;
import android.graphics.Canvas;
import android.graphics.Matrix;
import android.graphics.Paint;
import android.os.Handler;
import android.os.Looper;
import android.util.LruCache;

import org.json.JSONArray;
import org.json.JSONObject;

import java.io.BufferedInputStream;
import java.io.BufferedOutputStream;
import java.io.File;
import java.io.FileOutputStream;
import java.io.OutputStream;
import java.net.HttpURLConnection;
import java.net.URL;
import java.nio.charset.StandardCharsets;
import java.util.ArrayList;
import java.util.Comparator;
import java.util.List;
import java.util.Locale;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;
import java.util.concurrent.PriorityBlockingQueue;
import java.util.concurrent.atomic.AtomicBoolean;
import java.util.function.BooleanSupplier;

final class OnlineMapTileLayer {
    static final String BASE_ZONING = "zoning";
    static final String BASE_TOPOGRAPHIC = "topographic";
    static final String BASE_OSM = "osm";
    static final String BASE_GOOGLE_ROADMAP = "google_roadmap";
    static final String BASE_GOOGLE_SATELLITE = "google_satellite";
    static final String BASE_GOOGLE_TERRAIN = "google_terrain";

    private static final int TILE_SIZE = 256;
    private static final int CONNECT_TIMEOUT_MS = 8_000;
    private static final int READ_TIMEOUT_MS = 12_000;
    private static final int DISK_CACHE_LIMIT_FILES = 900;
    private static final int MEMORY_CACHE_SIZE = 256;
    private static final int PREFETCH_ZOOM_OFFSET = 1;
    private static final int MAX_PENDING_DOWNLOADS = 6;
    private static final long STALE_TILE_AGE_MS = 30_000L;
    private static final String GOOGLE_SESSION_URL =
            "https://tile.googleapis.com/v1/createSession?key=%s";
    private static final String GOOGLE_TILE_URL =
            "https://tile.googleapis.com/v1/2dtiles/%d/%d/%d?session=%s&key=%s";
    private static final String OSM_TILE_URL =
            "https://tile.openstreetmap.org/%d/%d/%d.png";

    private final Context context;
    private final Handler mainHandler = new Handler(Looper.getMainLooper());
    private final Paint bitmapPaint = new Paint(Paint.ANTI_ALIAS_FLAG | Paint.FILTER_BITMAP_FLAG);
    private final Matrix tileMatrix = new Matrix();
    private final float[] sourceTriangle = {
            0f, 0f,
            TILE_SIZE, 0f,
            0f, TILE_SIZE
    };
    private final float[] destinationTriangle = new float[6];
    private final LruCache<String, Bitmap> memoryCache =
            new LruCache<String, Bitmap>(MEMORY_CACHE_SIZE) {
                @Override protected int sizeOf(String key, Bitmap value) {
                    return 1;
                }
            };
    private final ExecutorService downloadExecutor = Executors.newFixedThreadPool(4);
    private final PriorityBlockingQueue<TileDownloadTask> downloadQueue =
            new PriorityBlockingQueue<>(128, Comparator.comparingInt(t -> t.priority));
    private final AtomicBoolean downloadProcessorRunning = new AtomicBoolean(false);
    private String googleSessionKey = "";
    private String googleSessionBase = "";
    private String googleSessionToken = "";
    private long googleSessionExpiresAt;

    OnlineMapTileLayer(Context context) {
        this.context = context.getApplicationContext();
        ensureDownloadProcessorRunning();
    }

    void draw(Canvas canvas, String baseLayer, double centerX, double centerY,
              double metresPerPixel, double minX, double minY, double maxX, double maxY,
              BooleanSupplier cancelled) {
        if (!isOnlineBase(baseLayer)) return;
        preloadVisibleTiles(baseLayer, centerX, centerY, metresPerPixel, minX, minY, maxX, maxY);
        double[] centerLatLon = AdminBoundaryLookup.prs92ToWgs84(centerX, centerY);
        int zoom = zoomForMetresPerPixel(metresPerPixel, centerLatLon[0]);
        int minTileX = longitudeToTileX(projectedBoundsLongitude(minX, minY, minX, maxY), zoom);
        int maxTileX = longitudeToTileX(projectedBoundsLongitude(maxX, minY, maxX, maxY), zoom);
        int minTileY = latitudeToTileY(projectedBoundsLatitude(minX, maxY, maxX, maxY), zoom);
        int maxTileY = latitudeToTileY(projectedBoundsLatitude(minX, minY, maxX, minY), zoom);
        int maxIndex = (1 << zoom) - 1;
        minTileX = clampInt(minTileX, 0, maxIndex);
        maxTileX = clampInt(maxTileX, 0, maxIndex);
        minTileY = clampInt(minTileY, 0, maxIndex);
        maxTileY = clampInt(maxTileY, 0, maxIndex);

        for (int tileY = minTileY; tileY <= maxTileY; tileY++) {
            for (int tileX = minTileX; tileX <= maxTileX; tileX++) {
                if (cancelled != null && cancelled.getAsBoolean()) return;
                Bitmap tile = tile(baseLayer, zoom, tileX, tileY);
                if (tile == null || tile.isRecycled()) continue;
                drawTile(canvas, tile, zoom, tileX, tileY);
            }
        }
    }

    static boolean isOnlineBase(String baseLayer) {
        return BASE_OSM.equals(baseLayer)
                || BASE_GOOGLE_ROADMAP.equals(baseLayer)
                || BASE_GOOGLE_SATELLITE.equals(baseLayer)
                || BASE_GOOGLE_TERRAIN.equals(baseLayer);
    }

    static boolean isGoogleBase(String baseLayer) {
        return BASE_GOOGLE_ROADMAP.equals(baseLayer)
                || BASE_GOOGLE_SATELLITE.equals(baseLayer)
                || BASE_GOOGLE_TERRAIN.equals(baseLayer);
    }

    static String attribution(String baseLayer) {
        if (BASE_OSM.equals(baseLayer)) return "© OpenStreetMap contributors";
        if (isGoogleBase(baseLayer)) return "Google Maps";
        return "";
    }

    static boolean hasGoogleApiKey(Context context) {
        return !googleApiKey(context).isEmpty();
    }

    static String googleApiKey(Context context) {
        SharedPreferences prefs = context.getSharedPreferences(GeoUtils.PREFS, Context.MODE_PRIVATE);
        return prefs.getString(GeoUtils.PREF_GOOGLE_MAP_TILES_API_KEY, "").trim();
    }

    void packageChanged() {
        memoryCache.evictAll();
        googleSessionToken = "";
        googleSessionBase = "";
        downloadQueue.clear();
        try {
            downloadExecutor.shutdownNow();
        } catch (Exception ignored) {}
    }

    private Bitmap tile(String baseLayer, int zoom, int tileX, int tileY) {
        String key = baseLayer + "/" + zoom + "/" + tileX + "/" + tileY;
        Bitmap cached = memoryCache.get(key);
        if (cached != null && !cached.isRecycled()) return cached;
        File file = tileFile(baseLayer, zoom, tileX, tileY);
        if (!file.isFile()) {
            try {
                downloadTile(baseLayer, zoom, tileX, tileY, file);
                trimDiskCache(new File(context.getFilesDir(), "online-map-tiles"));
            } catch (Exception ignored) {
                return null;
            }
        }
        Bitmap decoded = BitmapFactory.decodeFile(file.getAbsolutePath());
        if (decoded == null || decoded.getWidth() != TILE_SIZE || decoded.getHeight() != TILE_SIZE) {
            if (decoded != null) decoded.recycle();
            file.delete();
            return null;
        }
        memoryCache.put(key, decoded);
        return decoded;
    }

    private void downloadTile(String baseLayer, int zoom, int tileX, int tileY, File destination)
            throws Exception {
        File parent = destination.getParentFile();
        if (parent != null && !parent.exists() && !parent.mkdirs()) {
            throw new IllegalStateException("Unable to create online map tile cache.");
        }
        String url = tileUrl(baseLayer, zoom, tileX, tileY);
        HttpURLConnection connection = (HttpURLConnection) new URL(url).openConnection();
        connection.setConnectTimeout(CONNECT_TIMEOUT_MS);
        connection.setReadTimeout(READ_TIMEOUT_MS);
        connection.setRequestProperty("User-Agent", "ABEDGEOCAM/1.0 online-map-layer");
        try {
            int status = connection.getResponseCode();
            if (status < 200 || status >= 300) throw new IllegalStateException("HTTP " + status);
            File temp = new File(destination.getAbsolutePath() + ".tmp");
            try (BufferedInputStream input = new BufferedInputStream(connection.getInputStream());
                 BufferedOutputStream output =
                         new BufferedOutputStream(new FileOutputStream(temp))) {
                byte[] buffer = new byte[16 * 1024];
                int read;
                while ((read = input.read(buffer)) != -1) output.write(buffer, 0, read);
            }
            if (!temp.renameTo(destination)) {
                temp.delete();
                throw new IllegalStateException("Unable to save online map tile.");
            }
        } finally {
            connection.disconnect();
        }
    }

    private String tileUrl(String baseLayer, int zoom, int tileX, int tileY) throws Exception {
        if (BASE_OSM.equals(baseLayer)) {
            return String.format(Locale.US, OSM_TILE_URL, zoom, tileX, tileY);
        }
        String apiKey = googleApiKey(context);
        if (apiKey.isEmpty()) throw new IllegalStateException("Google Map Tiles API key missing.");
        String session = googleSession(baseLayer, apiKey);
        return String.format(Locale.US, GOOGLE_TILE_URL, zoom, tileX, tileY, session, apiKey);
    }

    private String googleSession(String baseLayer, String apiKey) throws Exception {
        long now = System.currentTimeMillis();
        if (apiKey.equals(googleSessionKey)
                && baseLayer.equals(googleSessionBase)
                && !googleSessionToken.isEmpty()
                && now + 60_000L < googleSessionExpiresAt) {
            return googleSessionToken;
        }
        JSONObject body = new JSONObject();
        body.put("mapType", googleMapType(baseLayer));
        body.put("language", "en-US");
        body.put("region", "PH");
        if (BASE_GOOGLE_TERRAIN.equals(baseLayer)) {
            body.put("layerTypes", new JSONArray().put("layerRoadmap"));
        }
        byte[] payload = body.toString().getBytes(StandardCharsets.UTF_8);
        HttpURLConnection connection = (HttpURLConnection) new URL(
                String.format(Locale.US, GOOGLE_SESSION_URL, apiKey)).openConnection();
        connection.setConnectTimeout(CONNECT_TIMEOUT_MS);
        connection.setReadTimeout(READ_TIMEOUT_MS);
        connection.setRequestMethod("POST");
        connection.setDoOutput(true);
        connection.setRequestProperty("Content-Type", "application/json");
        try (OutputStream output = connection.getOutputStream()) {
            output.write(payload);
        }
        try {
            int status = connection.getResponseCode();
            if (status < 200 || status >= 300) throw new IllegalStateException("HTTP " + status);
            String response = readText(connection);
            JSONObject json = new JSONObject(response);
            String session = json.optString("session", "");
            if (session.isEmpty()) session = json.optString("sessionToken", "");
            if (session.isEmpty()) throw new IllegalStateException("Google session missing.");
            googleSessionKey = apiKey;
            googleSessionBase = baseLayer;
            googleSessionToken = session;
            googleSessionExpiresAt = now + 13L * 24L * 60L * 60L * 1000L;
            return session;
        } finally {
            connection.disconnect();
        }
    }

    private static String readText(HttpURLConnection connection) throws Exception {
        try (BufferedInputStream input = new BufferedInputStream(connection.getInputStream())) {
            byte[] buffer = new byte[8 * 1024];
            StringBuilder text = new StringBuilder();
            int read;
            while ((read = input.read(buffer)) != -1) {
                text.append(new String(buffer, 0, read, StandardCharsets.UTF_8));
            }
            return text.toString();
        }
    }

    private static String googleMapType(String baseLayer) {
        if (BASE_GOOGLE_SATELLITE.equals(baseLayer)) return "satellite";
        if (BASE_GOOGLE_TERRAIN.equals(baseLayer)) return "terrain";
        return "roadmap";
    }

    private void drawTile(Canvas canvas, Bitmap tile, int zoom, int tileX, int tileY) {
        double west = tileLongitude(tileX, zoom);
        double east = tileLongitude(tileX + 1, zoom);
        double north = tileLatitude(tileY, zoom);
        double south = tileLatitude(tileY + 1, zoom);
        double[] northWest = ZoningLookup.project(north, west);
        double[] northEast = ZoningLookup.project(north, east);
        double[] southWest = ZoningLookup.project(south, west);
        destinationTriangle[0] = (float) northWest[0];
        destinationTriangle[1] = (float) northWest[1];
        destinationTriangle[2] = (float) northEast[0];
        destinationTriangle[3] = (float) northEast[1];
        destinationTriangle[4] = (float) southWest[0];
        destinationTriangle[5] = (float) southWest[1];
        tileMatrix.reset();
        tileMatrix.setPolyToPoly(sourceTriangle, 0, destinationTriangle, 0, 3);
        canvas.drawBitmap(tile, tileMatrix, bitmapPaint);
    }

    private File tileFile(String baseLayer, int zoom, int tileX, int tileY) {
        return new File(new File(new File(new File(context.getFilesDir(), "online-map-tiles"),
                safeFolder(baseLayer)), Integer.toString(zoom)),
                tileX + "-" + tileY + ".png");
    }

    private static String safeFolder(String value) {
        return value == null ? "unknown" : value.replaceAll("[^a-zA-Z0-9_-]", "_");
    }

    private static void trimDiskCache(File root) {
        File[] files = root == null ? null : root.listFiles();
        List<File> tiles = new java.util.ArrayList<>();
        collectTiles(files, tiles);
        if (tiles.size() <= DISK_CACHE_LIMIT_FILES) return;
        tiles.sort((a, b) -> Long.compare(a.lastModified(), b.lastModified()));
        int remove = tiles.size() - DISK_CACHE_LIMIT_FILES;
        for (int i = 0; i < remove; i++) tiles.get(i).delete();
    }

    private static void collectTiles(File[] files, List<File> output) {
        if (files == null) return;
        for (File file : files) {
            if (file.isDirectory()) collectTiles(file.listFiles(), output);
            else if (file.getName().endsWith(".png")) output.add(file);
        }
    }

    private static int zoomForMetresPerPixel(double metresPerPixel, double latitude) {
        double cos = Math.cos(Math.toRadians(latitude));
        int zoom = (int) Math.round(Math.log(156543.03392 * cos / metresPerPixel) / Math.log(2));
        return clampInt(zoom, 5, 20);
    }

    private static int longitudeToTileX(double longitude, int zoom) {
        double normalized = (longitude + 180.0) / 360.0;
        return (int) Math.floor(normalized * (1 << zoom));
    }

    private static int latitudeToTileY(double latitude, int zoom) {
        double radians = Math.toRadians(Math.max(-85.05112878, Math.min(85.05112878, latitude)));
        double normalized = (1.0 - Math.log(Math.tan(radians) + 1.0 / Math.cos(radians)) / Math.PI) / 2.0;
        return (int) Math.floor(normalized * (1 << zoom));
    }

    private static double tileLongitude(int tileX, int zoom) {
        return tileX / (double) (1 << zoom) * 360.0 - 180.0;
    }

    private static double tileLatitude(int tileY, int zoom) {
        double n = Math.PI - 2.0 * Math.PI * tileY / (double) (1 << zoom);
        return Math.toDegrees(Math.atan(Math.sinh(n)));
    }

    private static double projectedBoundsLongitude(double x1, double y1, double x2, double y2) {
        double[] a = AdminBoundaryLookup.prs92ToWgs84(x1, y1);
        double[] b = AdminBoundaryLookup.prs92ToWgs84(x2, y2);
        return (a[1] + b[1]) / 2.0;
    }

    private static double projectedBoundsLatitude(double x1, double y1, double x2, double y2) {
        double[] a = AdminBoundaryLookup.prs92ToWgs84(x1, y1);
        double[] b = AdminBoundaryLookup.prs92ToWgs84(x2, y2);
        return (a[0] + b[0]) / 2.0;
    }

    private static int clampInt(int value, int min, int max) {
        return Math.max(min, Math.min(max, value));
    }

    private static final class TileDownloadTask {
        final String baseLayer;
        final int zoom;
        final int tileX;
        final int tileY;
        final File destination;
        final int priority;
        final long requestedAt;

        TileDownloadTask(String baseLayer, int zoom, int tileX, int tileY, File destination, int priority) {
            this.baseLayer = baseLayer;
            this.zoom = zoom;
            this.tileX = tileX;
            this.tileY = tileY;
            this.destination = destination;
            this.priority = priority;
            this.requestedAt = System.currentTimeMillis();
        }

        String cacheKey() {
            return baseLayer + "/" + zoom + "/" + tileX + "/" + tileY;
        }
    }

    void preloadVisibleTiles(String baseLayer, double centerX, double centerY,
                             double metresPerPixel, double minX, double minY, double maxX, double maxY) {
        if (!isOnlineBase(baseLayer)) return;
        ensureDownloadProcessorRunning();
        double[] centerLatLon = AdminBoundaryLookup.prs92ToWgs84(centerX, centerY);
        int zoom = zoomForMetresPerPixel(metresPerPixel, centerLatLon[0]);
        int prefetchZoom = Math.max(5, zoom - PREFETCH_ZOOM_OFFSET);
        int minTileX = longitudeToTileX(projectedBoundsLongitude(minX, minY, minX, maxY), prefetchZoom);
        int maxTileX = longitudeToTileX(projectedBoundsLongitude(maxX, minY, maxX, maxY), prefetchZoom);
        int minTileY = latitudeToTileY(projectedBoundsLatitude(minX, maxY, maxX, maxY), prefetchZoom);
        int maxTileY = latitudeToTileY(projectedBoundsLatitude(minX, minY, maxX, minY), prefetchZoom);
        int maxIndex = (1 << prefetchZoom) - 1;
        minTileX = clampInt(minTileX, 0, maxIndex);
        maxTileX = clampInt(maxTileX, 0, maxIndex);
        minTileY = clampInt(minTileY, 0, maxIndex);
        maxTileY = clampInt(maxTileY, 0, maxIndex);
        double centerLat = centerLatLon[0];
        double centerLon = centerLatLon[1];
        List<TileDownloadTask> tasks = new ArrayList<>();
        for (int tileY = minTileY; tileY <= maxTileY; tileY++) {
            for (int tileX = minTileX; tileX <= maxTileX; tileX++) {
                String key = baseLayer + "/" + prefetchZoom + "/" + tileX + "/" + tileY;
                if (memoryCache.get(key) != null) continue;
                File file = tileFile(baseLayer, prefetchZoom, tileX, tileY);
                if (file.isFile()) continue;
                double tileLon = tileLongitude(tileX, prefetchZoom);
                double tileLat = tileLatitude(tileY, prefetchZoom);
                double distSq = (tileLat - centerLat) * (tileLat - centerLat)
                        + (tileLon - centerLon) * (tileLon - centerLon);
                int priority = (int) Math.round(distSq * 1000);
                tasks.add(new TileDownloadTask(baseLayer, prefetchZoom, tileX, tileY, file, priority));
            }
        }
        tasks.sort(Comparator.comparingInt(t -> t.priority));
        int maxQueued = MAX_PENDING_DOWNLOADS * 3;
        for (int i = 0; i < Math.min(tasks.size(), maxQueued); i++) {
            TileDownloadTask task = tasks.get(i);
            if (!downloadQueue.contains(task)) {
                downloadQueue.offer(task);
            }
        }
    }

    private void ensureDownloadProcessorRunning() {
        if (downloadProcessorRunning.compareAndSet(false, true)) {
            downloadExecutor.submit(this::processDownloadQueue);
        }
    }

    private void processDownloadQueue() {
        try {
            while (!Thread.currentThread().isInterrupted()) {
                TileDownloadTask task = downloadQueue.take();
                if (task == null) continue;
                String key = task.cacheKey();
                if (memoryCache.get(key) != null) continue;
                if (task.destination.isFile()) continue;
                try {
                    downloadTileDirect(task.baseLayer, task.zoom, task.tileX, task.tileY, task.destination);
                    trimDiskCache(new File(context.getFilesDir(), "online-map-tiles"));
                } catch (Exception ignored) {
                }
            }
        } catch (InterruptedException e) {
            Thread.currentThread().interrupt();
        } finally {
            downloadProcessorRunning.set(false);
        }
    }

    private void downloadTileDirect(String baseLayer, int zoom, int tileX, int tileY, File destination)
            throws Exception {
        File parent = destination.getParentFile();
        if (parent != null && !parent.exists() && !parent.mkdirs()) {
            throw new IllegalStateException("Unable to create online map tile cache.");
        }
        String url = tileUrl(baseLayer, zoom, tileX, tileY);
        HttpURLConnection connection = (HttpURLConnection) new URL(url).openConnection();
        connection.setConnectTimeout(CONNECT_TIMEOUT_MS);
        connection.setReadTimeout(READ_TIMEOUT_MS);
        connection.setRequestProperty("User-Agent", "ABEDGEOCAM/1.0 online-map-layer");
        try {
            int status = connection.getResponseCode();
            if (status < 200 || status >= 300) throw new IllegalStateException("HTTP " + status);
            File temp = new File(destination.getAbsolutePath() + ".tmp");
            try (BufferedInputStream input = new BufferedInputStream(connection.getInputStream());
                 BufferedOutputStream output =
                         new BufferedOutputStream(new FileOutputStream(temp))) {
                byte[] buffer = new byte[16 * 1024];
                int read;
                while ((read = input.read(buffer)) != -1) output.write(buffer, 0, read);
            }
            if (!temp.renameTo(destination)) {
                temp.delete();
                throw new IllegalStateException("Unable to save online map tile.");
            }
        } finally {
            connection.disconnect();
        }
    }
}
