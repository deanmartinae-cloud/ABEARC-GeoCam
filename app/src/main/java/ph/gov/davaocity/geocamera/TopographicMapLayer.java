package ph.gov.davaocity.geocamera;

import android.content.Context;
import android.graphics.Bitmap;
import android.graphics.BitmapFactory;
import android.graphics.Canvas;
import android.graphics.Color;
import android.graphics.Matrix;
import android.graphics.Paint;
import android.util.LruCache;

import java.io.BufferedInputStream;
import java.io.BufferedOutputStream;
import java.io.File;
import java.io.FileOutputStream;
import java.io.IOException;
import java.net.HttpURLConnection;
import java.net.URL;
import java.util.Locale;
import java.util.function.BooleanSupplier;

final class TopographicMapLayer {
    interface ProgressListener {
        void onProgress(int completedTiles, int totalTiles, long downloadedBytes);
    }

    static final String COVERAGE_LABEL = "Davao City";
    static final String RESOLUTION_LABEL = "38 m terrain resolution";
    static final String DOWNLOAD_SIZE_LABEL = "About 4 MB";
    static final String ATTRIBUTION = "Mapzen terrain / SRTM data courtesy USGS";

    private static final int ZOOM = 12;
    private static final int MIN_TILE_X = 3472;
    private static final int MAX_TILE_X = 3478;
    private static final int MIN_TILE_Y = 1961;
    private static final int MAX_TILE_Y = 1968;
    private static final int TOTAL_TILES =
            (MAX_TILE_X - MIN_TILE_X + 1) * (MAX_TILE_Y - MIN_TILE_Y + 1);
    private static final String PACKAGE_FOLDER = "davao-z12-v1";
    private static final String STAGING_FOLDER = "davao-z12-v1-downloading";
    private static final String COMPLETE_MARKER = ".complete";
    private static final String TILE_URL =
            "https://s3.amazonaws.com/elevation-tiles-prod/terrarium/%d/%d/%d.png";
    private static final int CONNECT_TIMEOUT_MS = 15_000;
    private static final int READ_TIMEOUT_MS = 30_000;
    private static final int TILE_SIZE = 256;

    private final Context context;
    private final Paint bitmapPaint = new Paint(Paint.ANTI_ALIAS_FLAG | Paint.FILTER_BITMAP_FLAG);
    private final Matrix tileMatrix = new Matrix();
    private final float[] sourceTriangle = {
            0f, 0f,
            TILE_SIZE, 0f,
            0f, TILE_SIZE
    };
    private final float[] destinationTriangle = new float[6];
    private final LruCache<String, Bitmap> styledTileCache =
            new LruCache<String, Bitmap>(64) {
                @Override protected int sizeOf(String key, Bitmap value) {
                    return 1;
                }

                @Override protected void entryRemoved(boolean evicted, String key,
                                                      Bitmap oldValue, Bitmap newValue) {
                    if (newValue == null && oldValue != null && !oldValue.isRecycled()) {
                        oldValue.recycle();
                    }
                }
            };

    TopographicMapLayer(Context context) {
        this.context = context.getApplicationContext();
    }

    boolean isInstalled() {
        return isInstalled(context);
    }

    void packageChanged() {
        styledTileCache.evictAll();
    }

    void draw(Canvas canvas, double minX, double minY, double maxX, double maxY,
              BooleanSupplier cancelled) {
        if (!isInstalled()) return;
        File packageDirectory = packageDirectory(context);
        for (int tileY = MIN_TILE_Y; tileY <= MAX_TILE_Y; tileY++) {
            for (int tileX = MIN_TILE_X; tileX <= MAX_TILE_X; tileX++) {
                if (cancelled != null && cancelled.getAsBoolean()) return;
                double west = TopographicTileMath.tileLongitude(tileX, ZOOM);
                double east = TopographicTileMath.tileLongitude(tileX + 1, ZOOM);
                double north = TopographicTileMath.tileLatitude(tileY, ZOOM);
                double south = TopographicTileMath.tileLatitude(tileY + 1, ZOOM);
                double[] northWest = ZoningLookup.project(north, west);
                double[] northEast = ZoningLookup.project(north, east);
                double[] southWest = ZoningLookup.project(south, west);
                double tileMinX = Math.min(northWest[0], southWest[0]);
                double tileMaxX = Math.max(northEast[0],
                        ZoningLookup.project(south, east)[0]);
                double tileMinY = Math.min(southWest[1],
                        ZoningLookup.project(south, east)[1]);
                double tileMaxY = Math.max(northWest[1], northEast[1]);
                if (tileMaxX < minX || tileMinX > maxX
                        || tileMaxY < minY || tileMinY > maxY) {
                    continue;
                }

                Bitmap tile = styledTile(packageDirectory, tileX, tileY);
                if (tile == null) continue;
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
        }
    }

    private Bitmap styledTile(File packageDirectory, int tileX, int tileY) {
        String key = tileX + ":" + tileY;
        Bitmap cached = styledTileCache.get(key);
        if (cached != null && !cached.isRecycled()) return cached;
        File tileFile = tileFile(packageDirectory, tileX, tileY);
        Bitmap source = BitmapFactory.decodeFile(tileFile.getAbsolutePath());
        if (source == null || source.getWidth() != TILE_SIZE || source.getHeight() != TILE_SIZE) {
            if (source != null) source.recycle();
            return null;
        }
        Bitmap styled = styleTerrain(source);
        source.recycle();
        styledTileCache.put(key, styled);
        return styled;
    }

    private static Bitmap styleTerrain(Bitmap source) {
        int width = source.getWidth();
        int height = source.getHeight();
        int[] sourcePixels = new int[width * height];
        int[] styledPixels = new int[width * height];
        source.getPixels(sourcePixels, 0, width, 0, 0, width, height);
        for (int y = 0; y < height; y++) {
            int up = Math.max(0, y - 1);
            int down = Math.min(height - 1, y + 1);
            for (int x = 0; x < width; x++) {
                int left = Math.max(0, x - 1);
                int right = Math.min(width - 1, x + 1);
                double elevation = elevation(sourcePixels[y * width + x]);
                double eastWest = (elevation(sourcePixels[y * width + right])
                        - elevation(sourcePixels[y * width + left])) / 76.0;
                double northSouth = (elevation(sourcePixels[down * width + x])
                        - elevation(sourcePixels[up * width + x])) / 76.0;
                double normalLength = Math.sqrt(eastWest * eastWest
                        + northSouth * northSouth + 1.0);
                double shade = (-eastWest * -0.50 + -northSouth * -0.50 + 0.707)
                        / normalLength;
                double light = clamp(0.62 + shade * 0.45, 0.48, 1.18);
                int base = terrainColor(elevation);
                int red = clampColor((int) Math.round(Color.red(base) * light));
                int green = clampColor((int) Math.round(Color.green(base) * light));
                int blue = clampColor((int) Math.round(Color.blue(base) * light));
                if (isContour(sourcePixels, width, height, x, y, elevation, 100.0)) {
                    red = (int) (red * 0.45);
                    green = (int) (green * 0.45);
                    blue = (int) (blue * 0.45);
                } else if (isContour(sourcePixels, width, height, x, y, elevation, 20.0)) {
                    red = (int) (red * 0.72);
                    green = (int) (green * 0.72);
                    blue = (int) (blue * 0.72);
                }
                styledPixels[y * width + x] = Color.rgb(red, green, blue);
            }
        }
        Bitmap styled = Bitmap.createBitmap(width, height, Bitmap.Config.ARGB_8888);
        styled.setPixels(styledPixels, 0, width, 0, 0, width, height);
        return styled;
    }

    private static boolean isContour(int[] pixels, int width, int height, int x, int y,
                                     double elevation, double interval) {
        int level = (int) Math.floor(elevation / interval);
        if (x > 0 && (int) Math.floor(elevation(pixels[y * width + x - 1]) / interval) != level) {
            return true;
        }
        return y > 0
                && (int) Math.floor(elevation(pixels[(y - 1) * width + x]) / interval) != level;
    }

    private static double elevation(int color) {
        return TopographicTileMath.elevationMetres(
                Color.red(color), Color.green(color), Color.blue(color));
    }

    private static int terrainColor(double elevation) {
        if (elevation < 0.0) return Color.rgb(53, 103, 119);
        if (elevation < 80.0) return blend(0xFF5D8B72, 0xFF7A986F, elevation / 80.0);
        if (elevation < 250.0) return blend(0xFF7A986F, 0xFFA3A06F,
                (elevation - 80.0) / 170.0);
        if (elevation < 650.0) return blend(0xFFA3A06F, 0xFFB19572,
                (elevation - 250.0) / 400.0);
        return blend(0xFFB19572, 0xFFB9B8B2,
                Math.min(1.0, (elevation - 650.0) / 900.0));
    }

    private static int blend(int start, int end, double amount) {
        double value = clamp(amount, 0.0, 1.0);
        return Color.rgb(
                (int) Math.round(Color.red(start) + (Color.red(end) - Color.red(start)) * value),
                (int) Math.round(Color.green(start) + (Color.green(end) - Color.green(start)) * value),
                (int) Math.round(Color.blue(start) + (Color.blue(end) - Color.blue(start)) * value));
    }

    private static int clampColor(int value) {
        return Math.max(0, Math.min(255, value));
    }

    private static double clamp(double value, double min, double max) {
        return Math.max(min, Math.min(max, value));
    }

    static boolean isInstalled(Context context) {
        File directory = packageDirectory(context);
        if (!new File(directory, COMPLETE_MARKER).isFile()) return false;
        for (int tileY = MIN_TILE_Y; tileY <= MAX_TILE_Y; tileY++) {
            for (int tileX = MIN_TILE_X; tileX <= MAX_TILE_X; tileX++) {
                if (!tileFile(directory, tileX, tileY).isFile()) return false;
            }
        }
        return true;
    }

    static long installationSizeBytes(Context context) {
        return directorySize(packageDirectory(context));
    }

    static String formatSize(long bytes) {
        if (bytes <= 0) return "0 MB";
        return String.format(Locale.US, "%.1f MB", bytes / (1024.0 * 1024.0));
    }

    static void download(Context context, ProgressListener listener,
                         BooleanSupplier cancelled) throws IOException {
        File root = rootDirectory(context);
        if (!root.exists() && !root.mkdirs()) {
            throw new IOException("Unable to create offline map storage.");
        }
        File staging = new File(root, STAGING_FOLDER);
        deleteRecursively(staging);
        if (!staging.mkdirs()) throw new IOException("Unable to prepare offline map storage.");

        int completed = 0;
        long downloadedBytes = 0L;
        try {
            for (int tileY = MIN_TILE_Y; tileY <= MAX_TILE_Y; tileY++) {
                for (int tileX = MIN_TILE_X; tileX <= MAX_TILE_X; tileX++) {
                    checkCancelled(cancelled);
                    File destination = tileFile(staging, tileX, tileY);
                    downloadedBytes += downloadTile(tileX, tileY, destination, cancelled);
                    completed++;
                    if (listener != null) {
                        listener.onProgress(completed, TOTAL_TILES, downloadedBytes);
                    }
                }
            }
            checkCancelled(cancelled);
            File marker = new File(staging, COMPLETE_MARKER);
            if (!marker.createNewFile() && !marker.isFile()) {
                throw new IOException("Unable to finalize the offline map.");
            }
            File installed = packageDirectory(context);
            deleteRecursively(installed);
            if (!staging.renameTo(installed)) {
                throw new IOException("Unable to install the downloaded map.");
            }
        } catch (IOException | RuntimeException error) {
            deleteRecursively(staging);
            throw error;
        }
    }

    static void remove(Context context) {
        deleteRecursively(packageDirectory(context));
        deleteRecursively(new File(rootDirectory(context), STAGING_FOLDER));
    }

    private static long downloadTile(int tileX, int tileY, File destination,
                                     BooleanSupplier cancelled) throws IOException {
        URL url = new URL(String.format(Locale.US, TILE_URL, ZOOM, tileX, tileY));
        HttpURLConnection connection = (HttpURLConnection) url.openConnection();
        connection.setConnectTimeout(CONNECT_TIMEOUT_MS);
        connection.setReadTimeout(READ_TIMEOUT_MS);
        connection.setRequestProperty("User-Agent", "ABEDGEOCAM/1.0 offline-topographic-map");
        try {
            int status = connection.getResponseCode();
            if (status < 200 || status >= 300) {
                throw new IOException("Terrain server returned HTTP " + status + ".");
            }
            long total = 0L;
            try (BufferedInputStream input =
                         new BufferedInputStream(connection.getInputStream());
                 BufferedOutputStream output =
                         new BufferedOutputStream(new FileOutputStream(destination))) {
                byte[] buffer = new byte[16 * 1024];
                int read;
                while ((read = input.read(buffer)) != -1) {
                    checkCancelled(cancelled);
                    output.write(buffer, 0, read);
                    total += read;
                }
            }
            BitmapFactory.Options bounds = new BitmapFactory.Options();
            bounds.inJustDecodeBounds = true;
            BitmapFactory.decodeFile(destination.getAbsolutePath(), bounds);
            if (bounds.outWidth != TILE_SIZE || bounds.outHeight != TILE_SIZE) {
                throw new IOException("Terrain server returned an invalid tile.");
            }
            return total;
        } finally {
            connection.disconnect();
        }
    }

    private static void checkCancelled(BooleanSupplier cancelled) throws IOException {
        if (cancelled != null && cancelled.getAsBoolean()) {
            throw new IOException("Download cancelled.");
        }
    }

    private static File rootDirectory(Context context) {
        return new File(context.getFilesDir(), "topographic");
    }

    private static File packageDirectory(Context context) {
        return new File(rootDirectory(context), PACKAGE_FOLDER);
    }

    private static File tileFile(File directory, int tileX, int tileY) {
        return new File(directory, tileX + "-" + tileY + ".png");
    }

    private static long directorySize(File file) {
        if (file == null || !file.exists()) return 0L;
        if (file.isFile()) return file.length();
        long total = 0L;
        File[] children = file.listFiles();
        if (children != null) {
            for (File child : children) total += directorySize(child);
        }
        return total;
    }

    private static void deleteRecursively(File file) {
        if (file == null || !file.exists()) return;
        if (file.isDirectory()) {
            File[] children = file.listFiles();
            if (children != null) {
                for (File child : children) deleteRecursively(child);
            }
        }
        file.delete();
    }
}
