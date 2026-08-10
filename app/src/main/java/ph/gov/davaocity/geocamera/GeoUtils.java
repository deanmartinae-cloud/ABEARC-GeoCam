package ph.gov.davaocity.geocamera;

import android.content.ContentUris;
import android.content.Context;
import android.database.Cursor;
import android.graphics.Bitmap;
import android.graphics.BitmapShader;
import android.graphics.BitmapFactory;
import android.graphics.Canvas;
import android.graphics.Color;
import android.graphics.Matrix;
import android.graphics.Paint;
import android.graphics.PixelFormat;
import android.graphics.Rect;
import android.graphics.RectF;
import android.graphics.Shader;
import android.graphics.drawable.Drawable;
import android.location.Location;
import android.net.Uri;
import android.os.Build;
import android.os.Environment;
import android.provider.MediaStore;
import android.util.Log;

import androidx.exifinterface.media.ExifInterface;

import com.google.zxing.BarcodeFormat;
import com.google.zxing.EncodeHintType;
import com.google.zxing.MultiFormatWriter;
import com.google.zxing.common.BitMatrix;
import com.google.zxing.qrcode.decoder.ErrorCorrectionLevel;

import java.io.File;
import java.io.FileOutputStream;
import java.io.InputStream;
import java.io.OutputStream;
import java.text.SimpleDateFormat;
import java.util.ArrayList;
import java.util.Calendar;
import java.util.Collections;
import java.util.EnumMap;
import java.util.HashSet;
import java.util.Date;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.Locale;
import java.util.regex.Matcher;
import java.util.regex.Pattern;

public class GeoUtils {
    public static final String ROOT_FOLDER = "ABED";
    public static final String DCIM_RELATIVE = Environment.DIRECTORY_DCIM + "/" + ROOT_FOLDER;
    public static final String PREFS = "PrefManager";
    public static final String PREF_FOLDER = "FOLDER_APP";
    public static final String PREF_DIRECTIONAL_ZONING = "DIRECTIONAL_ZONING";
    public static final String PREF_DEBUG_SETTINGS_ENABLED = "DEBUG_SETTINGS_ENABLED";
    public static final String PREF_GPS_SIMULATION_ENABLED = "GPS_SIMULATION_ENABLED";
    public static final String PREF_DATE_SIMULATION_ENABLED = "DATE_SIMULATION_ENABLED";
    public static final String PREF_MAP_VIEW_ENABLED = "MAP_VIEW_ENABLED";
    public static final String PREF_TOPOGRAPHIC_MAP_ENABLED = "TOPOGRAPHIC_MAP_ENABLED";
    public static final String PREF_MAP_BASE_LAYER = "MAP_BASE_LAYER";
    public static final String PREF_GOOGLE_MAP_TILES_API_KEY = "GOOGLE_MAP_TILES_API_KEY";
    public static final String PREF_SIMULATED_YEAR = "SIMULATED_YEAR";
    public static final String PREF_SIMULATED_MONTH = "SIMULATED_MONTH";
    public static final String PREF_SIMULATED_DAY = "SIMULATED_DAY";
    public static final int ACCURACY_GREEN = 0xFF00E676;
    public static final int ACCURACY_YELLOW = 0xFFFFCC00;
    public static final int ACCURACY_RED = 0xFFFF3333;
    public static final int ACCURACY_UNAVAILABLE = 0xFFBDBDBD;
    private static final float CAPTURE_STAMP_SHORT_EDGE_PX = 3000f;

    public static String dateFolder(long millis) { return new SimpleDateFormat("yyyy-MM-dd", Locale.US).format(new Date(millis)); }
    public static String fileStamp(long millis) { return new SimpleDateFormat("yyyyMMddHHmmss", Locale.US).format(new Date(millis)); }
    public static String displayDate(long millis) { return new SimpleDateFormat("MMMM d, yyyy h:mm:ss a", Locale.US).format(new Date(millis)); }

    public static long captureTimeMillis(Context context) {
        long phoneNow = System.currentTimeMillis();
        android.content.SharedPreferences prefs = context.getSharedPreferences(PREFS, Context.MODE_PRIVATE);
        if (!prefs.getBoolean(PREF_DEBUG_SETTINGS_ENABLED, false)
                || !prefs.getBoolean(PREF_DATE_SIMULATION_ENABLED, false)) return phoneNow;
        Calendar today = Calendar.getInstance();
        today.setTimeInMillis(phoneNow);
        try {
            return combineDateAndTime(phoneNow,
                    prefs.getInt(PREF_SIMULATED_YEAR, today.get(Calendar.YEAR)),
                    prefs.getInt(PREF_SIMULATED_MONTH, today.get(Calendar.MONTH)),
                    prefs.getInt(PREF_SIMULATED_DAY, today.get(Calendar.DAY_OF_MONTH)));
        } catch (IllegalArgumentException ignored) {
            return phoneNow;
        }
    }

    public static boolean mapViewEnabled(Context context) {
        return context.getSharedPreferences(PREFS, Context.MODE_PRIVATE)
                .getBoolean(PREF_MAP_VIEW_ENABLED, false);
    }

    static long combineDateAndTime(long phoneNow, int year, int month, int day) {
        Calendar result = Calendar.getInstance();
        result.setTimeInMillis(phoneNow);
        result.setLenient(false);
        result.set(Calendar.YEAR, year);
        result.set(Calendar.MONTH, month);
        result.set(Calendar.DAY_OF_MONTH, day);
        return result.getTimeInMillis();
    }

    public static File getLegacyOutputFile(Context ctx, String folderName, long now) {
        File dir = new File(Environment.getExternalStoragePublicDirectory(Environment.DIRECTORY_DCIM), ROOT_FOLDER + "/" + dateFolder(now) + "/" + sanitizePathSegment(folderName, "Default"));
        if (!dir.exists()) dir.mkdirs();
        return new File(dir, "ABED_" + fileStamp(now) + ".jpg");
    }

    public static File getLegacyOutputFile(
            Context ctx,
            AdminBoundaryLookup.Result admin,
            String categoryName,
            long now) {
        File dir = new File(
                Environment.getExternalStoragePublicDirectory(Environment.DIRECTORY_DCIM),
                ROOT_FOLDER + "/" + adminPath(admin, categoryName, now));
        if (!dir.exists()) dir.mkdirs();
        return new File(dir, "ABED_" + fileStamp(now) + ".jpg");
    }

    public static File getLegacyOutputFileNamed(Context ctx, String folderName, long now, String displayName) {
        File dir = new File(Environment.getExternalStoragePublicDirectory(Environment.DIRECTORY_DCIM), ROOT_FOLDER + "/" + dateFolder(now) + "/" + sanitizePathSegment(folderName, "Default"));
        if (!dir.exists()) dir.mkdirs();
        return new File(dir, displayName);
    }

    public static File getLegacyOutputFileNamed(
            Context ctx,
            AdminBoundaryLookup.Result admin,
            String categoryName,
            long now,
            String displayName) {
        File dir = new File(
                Environment.getExternalStoragePublicDirectory(Environment.DIRECTORY_DCIM),
                ROOT_FOLDER + "/" + adminPath(admin, categoryName, now));
        if (!dir.exists()) dir.mkdirs();
        return new File(dir, displayName);
    }

    public static Uri createMediaStoreImage(Context ctx, String folderName, long now) throws Exception {
        return createMediaStoreImageNamed(ctx, folderName, now, "ABED_" + fileStamp(now) + ".jpg");
    }

    public static Uri createMediaStoreImage(
            Context ctx,
            AdminBoundaryLookup.Result admin,
            String categoryName,
            long now) throws Exception {
        return createMediaStoreImageNamed(ctx, admin, categoryName, now, "ABED_" + fileStamp(now) + ".jpg");
    }

    public static Uri createMediaStoreImageNamed(Context ctx, String folderName, long now, String displayName) throws Exception {
        android.content.ContentValues values = new android.content.ContentValues();
        values.put(MediaStore.Images.Media.DISPLAY_NAME, displayName);
        values.put(MediaStore.Images.Media.MIME_TYPE, "image/jpeg");
        values.put(MediaStore.Images.Media.DATE_TAKEN, now);
        values.put(MediaStore.Images.Media.RELATIVE_PATH, DCIM_RELATIVE + "/" + dateFolder(now) + "/" + sanitizePathSegment(folderName, "Default"));
        values.put(MediaStore.Images.Media.IS_PENDING, 1);
        Uri uri = ctx.getContentResolver().insert(MediaStore.Images.Media.EXTERNAL_CONTENT_URI, values);
        if (uri == null) throw new IllegalStateException("Unable to create MediaStore image.");
        return uri;
    }

    public static Uri createMediaStoreImageNamed(
            Context ctx,
            AdminBoundaryLookup.Result admin,
            String categoryName,
            long now,
            String displayName) throws Exception {
        android.content.ContentValues values = new android.content.ContentValues();
        values.put(MediaStore.Images.Media.DISPLAY_NAME, displayName);
        values.put(MediaStore.Images.Media.MIME_TYPE, "image/jpeg");
        values.put(MediaStore.Images.Media.DATE_TAKEN, now);
        values.put(MediaStore.Images.Media.RELATIVE_PATH, DCIM_RELATIVE + "/" + adminPath(admin, categoryName, now));
        values.put(MediaStore.Images.Media.IS_PENDING, 1);
        Uri uri = ctx.getContentResolver().insert(MediaStore.Images.Media.EXTERNAL_CONTENT_URI, values);
        if (uri == null) throw new IllegalStateException("Unable to create MediaStore image.");
        return uri;
    }

    public static Uri createMediaStoreImageAtRelativePath(
            Context ctx,
            String relativePath,
            String displayName,
            long dateTaken) {
        android.content.ContentValues values = new android.content.ContentValues();
        values.put(MediaStore.Images.Media.DISPLAY_NAME, displayName);
        values.put(MediaStore.Images.Media.MIME_TYPE, "image/jpeg");
        values.put(MediaStore.Images.Media.DATE_TAKEN, dateTaken);
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.Q) {
            values.put(MediaStore.Images.Media.RELATIVE_PATH, normalizeRelativePath(relativePath));
            values.put(MediaStore.Images.Media.IS_PENDING, 1);
        }
        Uri uri = ctx.getContentResolver().insert(MediaStore.Images.Media.EXTERNAL_CONTENT_URI, values);
        if (uri == null) throw new IllegalStateException("Unable to create MediaStore image.");
        return uri;
    }

    public static String normalizeRelativePath(String relativePath) {
        String path = relativePath == null ? "" : relativePath.trim().replace('\\', '/');
        path = path.replaceAll("/+", "/");
        path = path.replaceAll("^/+|/+$", "");
        return path.isEmpty() ? DCIM_RELATIVE : path;
    }

    public static String adminPath(
            AdminBoundaryLookup.Result admin,
            String categoryName,
            long now) {
        String district = admin == null
                ? AdminBoundaryLookup.UNKNOWN_DISTRICT
                : admin.districtFolderName();
        String barangay = admin == null
                ? AdminBoundaryLookup.UNKNOWN_BARANGAY
                : admin.barangayFolderName();
        return sanitizePathSegment(district, AdminBoundaryLookup.UNKNOWN_DISTRICT) + "/"
                + sanitizePathSegment(barangay, AdminBoundaryLookup.UNKNOWN_BARANGAY) + "/"
                + sanitizePathSegment(categoryName, "Default") + "/"
                + sanitizePathSegment(dateFolder(now), dateFolder(now));
    }

    public static String sanitizePathSegment(String raw, String fallback) {
        String value = raw == null ? "" : raw.trim();
        value = value.replaceAll("[\\\\/:*?\"<>|]", "_");
        value = value.replaceAll("\\s+", " ");
        value = value.replaceAll("^[. ]+|[. ]+$", "");
        if (value.isEmpty()) value = fallback == null ? "Unknown" : fallback.trim();
        if (value.isEmpty()) value = "Unknown";
        return value;
    }

    public static void finishMediaStoreImage(Context ctx, Uri uri) {
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.Q) {
            android.content.ContentValues values = new android.content.ContentValues();
            values.put(MediaStore.Images.Media.IS_PENDING, 0);
            ctx.getContentResolver().update(uri, values, null, null);
        }
    }

    public static Bitmap loadCorrectedBitmap(File file) throws Exception {
        Bitmap original = BitmapFactory.decodeFile(file.getAbsolutePath());
        if (original == null) throw new IllegalStateException("Captured image could not be decoded.");
        ExifInterface exif = new ExifInterface(file.getAbsolutePath());
        int orientation = exif.getAttributeInt(ExifInterface.TAG_ORIENTATION, ExifInterface.ORIENTATION_NORMAL);
        Matrix matrix = new Matrix();
        if (orientation == ExifInterface.ORIENTATION_ROTATE_90) matrix.postRotate(90);
        else if (orientation == ExifInterface.ORIENTATION_ROTATE_180) matrix.postRotate(180);
        else if (orientation == ExifInterface.ORIENTATION_ROTATE_270) matrix.postRotate(270);
        Bitmap corrected = original;
        if (!matrix.isIdentity()) corrected = Bitmap.createBitmap(original, 0, 0, original.getWidth(), original.getHeight(), matrix, true);
        return cropTo4x3(corrected);
    }

    public static Bitmap cropTo4x3(Bitmap src) {
        if (src == null) return null;
        int w = src.getWidth(), h = src.getHeight();
        float target = 4f / 3f;
        float current = w / (float) h;
        if (Math.abs(current - target) < 0.01f) return src;
        int nw = w, nh = h;
        if (current > target) nw = Math.round(h * target);
        else nh = Math.round(w / target);
        int x = Math.max(0, (w - nw) / 2);
        int y = Math.max(0, (h - nh) / 2);
        return Bitmap.createBitmap(src, x, y, nw, nh);
    }

    public static Bitmap makeQr(String text, int size) throws Exception {
        String qrText = (text == null || text.trim().isEmpty()) ? "GeoCamera" : text.trim();
        int qrSize = Math.max(96, size);
        Map<EncodeHintType, Object> hints = new EnumMap<>(EncodeHintType.class);
        hints.put(EncodeHintType.CHARACTER_SET, "UTF-8");
        hints.put(EncodeHintType.ERROR_CORRECTION, ErrorCorrectionLevel.H);
        // Keep a real quiet zone so the saved stamp can be scanned reliably.
        hints.put(EncodeHintType.MARGIN, 1);
        BitMatrix matrix = new MultiFormatWriter().encode(qrText, BarcodeFormat.QR_CODE, qrSize, qrSize, hints);
        Bitmap bmp = Bitmap.createBitmap(qrSize, qrSize, Bitmap.Config.ARGB_8888);
        for (int x = 0; x < qrSize; x++) {
            for (int y = 0; y < qrSize; y++) {
                bmp.setPixel(x, y, matrix.get(x, y) ? Color.BLACK : Color.WHITE);
            }
        }
        return bmp;
    }

    public static String buildStampText(Location loc, long now, String addressText, Float bearing, String zoning) {
        return buildStampText(loc, now, addressText, bearing, zoning, true);
    }

    public static String buildStampText(Location loc, long now, String addressText,
                                        Float bearing, String zoning,
                                        boolean includeGpsQualityRows) {
        return buildStampText(loc, now, addressText, "", "", bearing, zoning, includeGpsQualityRows);
    }

    public static String buildStampText(Location loc, long now,
                                        AdminBoundaryLookup.Result admin,
                                        Float bearing, String zoning) {
        return buildStampText(loc, now, admin, bearing, zoning, true);
    }

    public static String buildStampText(Location loc, long now,
                                        AdminBoundaryLookup.Result admin,
                                        Float bearing, String zoning,
                                        boolean includeGpsQualityRows) {
        String address = admin == null ? "" : admin.addressText;
        String barangay = admin == null ? "" : admin.barangayFolderName();
        String district = admin == null ? "" : admin.districtFolderName();
        return buildStampText(loc, now, address, barangay, district, bearing, zoning,
                includeGpsQualityRows);
    }

    private static String buildStampText(Location loc, long now, String addressText,
                                         String barangay, String district,
                                         Float bearing, String zoning,
                                         boolean includeGpsQualityRows) {
        // This visible stamp text is stored in EXIF and shown in Details.
        // The QR code separately encodes a short geo URI for reliable map opening.
        String address = addressText == null || addressText.trim().isEmpty()
                ? AdminBoundaryLookup.UNAVAILABLE_ADDRESS
                : addressText.trim();
        StringBuilder sb = new StringBuilder();
        sb.append("Date/Time: ").append(displayDate(now)).append("\n");
        sb.append("Address: ").append(address).append("\n");
        if (barangay != null && !barangay.trim().isEmpty()) {
            sb.append("Barangay: ").append(barangay.trim()).append("\n");
        }
        if (district != null && !district.trim().isEmpty()) {
            sb.append("District: ").append(district.trim()).append("\n");
        }
        sb.append(String.format(Locale.US, "Coordinates: %.6f, %.7f", loc.getLatitude(), loc.getLongitude())).append("\n");
        if (includeGpsQualityRows) {
            if (loc.hasAccuracy()) {
                sb.append(String.format(Locale.US, "Accuracy: %.1f m \u00B1", loc.getAccuracy())).append("\n");
            }
            String elevation = elevationText(loc);
            if (elevation != null && !elevation.isEmpty()) sb.append("Elevation: ").append(elevation).append("\n");
            if (bearing != null) sb.append("Bearing: ").append(bearingText(bearing)).append("\n");
        }
        if (zoning != null && !zoning.trim().isEmpty()) appendZoningLines(sb, zoning);
        return sb.toString().trim();
    }

    private static void appendZoningLines(StringBuilder out, String zoning) {
        for (String raw : zoning.trim().split("\\n")) {
            String line = raw.trim();
            if (line.isEmpty()) continue;
            if (out.length() > 0 && out.charAt(out.length() - 1) != '\n') out.append('\n');
            if (line.startsWith("Facing Zoning:")) {
                out.append("Facing Zoning: ").append(ZoningNameFormatter.format(
                        line.substring("Facing Zoning:".length())));
            } else if (line.startsWith("Location Zoning:")) {
                out.append("Location Zoning: ").append(ZoningNameFormatter.format(
                        line.substring("Location Zoning:".length())));
            } else if (line.startsWith("Zoning:")) {
                out.append("Zoning: ").append(ZoningNameFormatter.format(
                        line.substring("Zoning:".length())));
            } else {
                out.append("Zoning: ").append(ZoningNameFormatter.format(line));
            }
        }
    }

    public static String elevationText(Location loc) {
        if (loc == null || !loc.hasAltitude()) return null;
        String base = String.format(Locale.US, "%.0f m", loc.getAltitude());
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.O && loc.hasVerticalAccuracy()) {
            base += String.format(Locale.US, " \u00B1%.0f", loc.getVerticalAccuracyMeters());
        }
        return base;
    }

    public static int coordinateAccuracyColor(Location loc) {
        if (loc == null || !loc.hasAccuracy()) return ACCURACY_UNAVAILABLE;
        return accuracyColor(loc.getAccuracy());
    }

    public static int verticalAccuracyColor(Location loc) {
        if (loc == null
                || Build.VERSION.SDK_INT < Build.VERSION_CODES.O
                || !loc.hasVerticalAccuracy()) {
            return ACCURACY_UNAVAILABLE;
        }
        return accuracyColor(loc.getVerticalAccuracyMeters());
    }

    private static int accuracyColor(float accuracyMeters) {
        if (Float.isNaN(accuracyMeters)
                || Float.isInfinite(accuracyMeters)
                || accuracyMeters < 0f) {
            return ACCURACY_UNAVAILABLE;
        }
        if (accuracyMeters <= 5f) return ACCURACY_GREEN;
        if (accuracyMeters <= 15f) return ACCURACY_YELLOW;
        return ACCURACY_RED;
    }

    public static Bitmap stampBitmap(Context ctx, Bitmap src, String stampText) throws Exception {
        Bitmap base = cropTo4x3(src);
        Bitmap mutable = base.copy(Bitmap.Config.ARGB_8888, true);
        Canvas canvas = new Canvas(mutable);
        int w = mutable.getWidth(), h = mutable.getHeight();

        String finalStampText = (stampText == null || stampText.trim().isEmpty()) ? "GeoCamera" : stampText.trim();
        Log.d("GeoUtils", "Stamp text: " + finalStampText.replace("\n", " | "));
        String[] sourceLines = finalStampText.split("\n");

        // Top-right branding. Same logic for portrait and landscape; fit-center, never crop.
        try {
            Bitmap brand = BitmapFactory.decodeResource(ctx.getResources(), ctx.getResources().getIdentifier("logo_stamp_top_right", "drawable", ctx.getPackageName()));
            if (brand != null) {
                float topMargin = Math.max(10f, Math.min(w, h) * 0.008f);
                float rightMargin = Math.max(10f, Math.min(w, h) * 0.008f);
                float maxW = Math.max(150f, w * 0.16f);
                float maxH = Math.max(75f, h * 0.10f);
                float ratio = Math.min(maxW / (float) brand.getWidth(), maxH / (float) brand.getHeight());
                int bw = Math.max(1, Math.round(brand.getWidth() * ratio));
                int bh = Math.max(1, Math.round(brand.getHeight() * ratio));
                RectF logoDst = new RectF(w - rightMargin - bw, topMargin, w - rightMargin, topMargin + bh);
                Paint logoPaint = new Paint(Paint.ANTI_ALIAS_FLAG | Paint.FILTER_BITMAP_FLAG | Paint.DITHER_FLAG);
                canvas.drawBitmap(brand, null, logoDst, logoPaint);
            }
        } catch (Exception e) {
            Log.w("GeoUtils", "Brand logo drawing failed", e);
        }

        // Compact bottom-left panel with a fixed capture-stamp scale so portrait
        // and landscape captures get the same QR, text, padding, and panel size.
        float stampDim = CAPTURE_STAMP_SHORT_EDGE_PX;
        float margin = Math.max(8f, stampDim * 0.006f);
        // Slightly tighter padding so the enlarged QR can better use the taller stamp area.
        float panelPad = Math.max(6f, stampDim * 0.0058f);
        float maxPanelW = stampDim * 0.90f;
        float maxPanelH = stampDim * 0.27f;

        Paint textPaint = new Paint(Paint.ANTI_ALIAS_FLAG | Paint.SUBPIXEL_TEXT_FLAG);
        textPaint.setColor(Color.WHITE);
        textPaint.setFakeBoldText(false);

        float textSize = clamp(stampDim * 0.030f, 24f, 44f);
        textPaint.setTextSize(textSize);

        // Match the original QR box to the visible stamp details block.
        float minQrBox = clamp(stampDim * 0.170f, 170f, 285f);
        float maxQrBox = clamp(stampDim * 0.270f, 235f, 430f);
        float qrBoxSize = minQrBox;
        float zoneBoxAllowance = 0f;
        float maxTextW = 0f;
        List<String> drawLines = new ArrayList<>();
        float lineHeight = 0f;
        float requiredTextW = 0f;
        float panelH = 0f;

        for (int i = 0; i < 8; i++) {
            zoneBoxAllowance = textSize * 2.15f + panelPad;
            maxTextW = Math.min(maxPanelW - (qrBoxSize + panelPad * 3.2f + zoneBoxAllowance), stampDim * 0.56f);
            maxTextW = Math.max(92f, maxTextW);
            drawLines = wrapStampLines(sourceLines, textPaint, maxTextW);
            lineHeight = Math.max(textSize * 1.18f, 18f);
            requiredTextW = measureWidest(drawLines, textPaint);
            float textBlockH = drawLines.size() * lineHeight;
            float desiredQr = clamp(textBlockH, minQrBox, Math.min(maxQrBox, maxPanelH - panelPad * 2f));
            qrBoxSize = desiredQr;
            panelH = Math.max(qrBoxSize, textBlockH) + panelPad * 2f;

            if (panelH > maxPanelH && textSize > 19.0f) {
                textSize -= 0.9f;
                textPaint.setTextSize(textSize);
                continue;
            }
            break;
        }

        // Final pass after QR size has settled.
        zoneBoxAllowance = textSize * 2.15f + panelPad;
        maxTextW = Math.min(maxPanelW - (qrBoxSize + panelPad * 3.2f + zoneBoxAllowance), stampDim * 0.56f);
        maxTextW = Math.max(92f, maxTextW);
        drawLines = wrapStampLines(sourceLines, textPaint, maxTextW);
        lineHeight = Math.max(textSize * 1.18f, 18f);
        requiredTextW = measureWidest(drawLines, textPaint);
        float textBlockH = drawLines.size() * lineHeight;
        qrBoxSize = clamp(textBlockH, minQrBox, Math.min(maxQrBox, maxPanelH - panelPad * 2f));
        panelH = clamp(Math.max(qrBoxSize, textBlockH) + panelPad * 2f, qrBoxSize + panelPad * 2f, maxPanelH);

        // Width hugs the enlarged QR and the actual text width so the panel stays compact.
        float contentTextW = Math.min(requiredTextW, maxTextW);
        float panelW = qrBoxSize + panelPad * 2.8f + contentTextW + zoneBoxAllowance;
        panelW = clamp(panelW, qrBoxSize + panelPad * 4.2f + Math.min(contentTextW, 160f), maxPanelW);

        int stampW = Math.max(1, (int) Math.ceil(panelW));
        int stampH = Math.max(1, (int) Math.ceil(panelH));
        Bitmap stampPanel = Bitmap.createBitmap(stampW, stampH, Bitmap.Config.ARGB_8888);
        Canvas stampCanvas = new Canvas(stampPanel);
        RectF panel = new RectF(0f, 0f, panelW, panelH);
        Paint panelPaint = new Paint(Paint.ANTI_ALIAS_FLAG);
        panelPaint.setColor(Color.argb(166, 0, 0, 0));
        float radius = Math.max(4f, panelH * 0.03f);
        stampCanvas.drawRoundRect(panel, radius, radius, panelPaint);

        float qrLeft = panel.left + panelPad;
        float qrTop = panel.top + (panelH - qrBoxSize) / 2f;
        RectF qrBgRect = new RectF(qrLeft, qrTop, qrLeft + qrBoxSize, qrTop + qrBoxSize);
        Paint qrBgPaint = new Paint(Paint.ANTI_ALIAS_FLAG);
        qrBgPaint.setColor(Color.WHITE);
        stampCanvas.drawRect(qrBgRect, qrBgPaint);

        String qrContent = buildGeoMapUriFromStamp(finalStampText);
        Log.d("GeoUtils", "QR map URI: " + qrContent);
        Bitmap qr = makeQr(qrContent, Math.round(qrBoxSize));
        Paint qrPaint = new Paint(Paint.ANTI_ALIAS_FLAG);
        qrPaint.setFilterBitmap(false);
        qrPaint.setDither(false);
        stampCanvas.drawBitmap(qr, null, qrBgRect, qrPaint);
        drawQrCenterLogo(ctx, stampCanvas, qrBgRect);

        float x = qrBgRect.right + panelPad * 1.25f;
        float availableTextWidth = panel.right - x - panelPad;
        float y = panel.top + panelPad + textSize;
        String zone = extractZoningValue(finalStampText);
        boolean showZoneLegend = shouldDrawZoningLegend(zone);
        for (String line : drawLines) {
            if (line == null) continue;
            boolean isZoneLine = line.startsWith("Zoning:") || line.startsWith("Facing Zoning:");
            float reserved = isZoneLine && showZoneLegend ? textSize * 2.1f : 0f;
            String drawLine = ellipsize(line, textPaint, Math.max(30f, availableTextWidth - reserved));
            stampCanvas.drawText(drawLine, x, y, textPaint);
            if (isZoneLine && showZoneLegend) {
                float textW = textPaint.measureText(drawLine);
                float boxH = textSize * 0.92f;
                float boxW = boxH * 1.55f;
                float bx = Math.min(x + textW + panelPad, panel.right - panelPad - boxW);
                float by = y - textSize * 0.78f;
                drawZoningLegend(stampCanvas, new RectF(bx, by, bx + boxW, by + boxH), zone);
            }
            y += lineHeight;
            if (y > panel.bottom - panelPad * 0.1f) break;
        }

        float outputScale = Math.min(w, h) / CAPTURE_STAMP_SHORT_EDGE_PX;
        float destW = panelW * outputScale;
        float destH = panelH * outputScale;
        float destMargin = margin * outputScale;
        RectF panelDst = new RectF(destMargin, h - destMargin - destH, destMargin + destW, h - destMargin);
        Paint stampPaint = new Paint(Paint.ANTI_ALIAS_FLAG | Paint.FILTER_BITMAP_FLAG | Paint.DITHER_FLAG);
        canvas.drawBitmap(stampPanel, null, panelDst, stampPaint);
        return mutable;
    }

    private static float measureWidest(List<String> lines, Paint paint) {
        float widest = 0f;
        if (lines == null) return widest;
        for (String line : lines) {
            if (line == null) continue;
            widest = Math.max(widest, paint.measureText(line));
        }
        return widest;
    }

    private static List<String> stampLinesWithoutWrapping(String[] sourceLines) {
        List<String> out = new ArrayList<>();
        if (sourceLines == null) return out;
        for (String line : sourceLines) out.add(line == null ? "" : line.trim());
        return out;
    }

    private static List<String> wrapStampLines(String[] sourceLines, Paint paint, float maxWidth) {
        List<String> out = new ArrayList<>();
        if (sourceLines == null) return out;
        for (String line : sourceLines) out.addAll(wrapStampLine(line, paint, maxWidth));
        return out;
    }

    private static List<String> wrapStampLine(String line, Paint paint, float maxWidth) {
        List<String> out = new ArrayList<>();
        if (line == null) { out.add(""); return out; }
        String clean = line.trim();
        if (clean.isEmpty()) { out.add(""); return out; }
        if (paint.measureText(clean) <= maxWidth) { out.add(clean); return out; }

        String prefix = "";
        String indent = "  ";
        String body = clean;
        int colon = clean.indexOf(':');
        if (colon >= 0 && colon < clean.length() - 1) {
            prefix = clean.substring(0, colon + 1).trim();
            body = clean.substring(colon + 1).trim();
        }
        if (body.isEmpty()) { out.add(clean); return out; }

        String[] words = body.split("\\s+");
        String current = prefix.isEmpty() ? "" : prefix + " ";
        String continuationPrefix = indent;
        for (String word : words) {
            String candidate = current.isEmpty() ? word : current + word;
            if (paint.measureText(candidate) <= maxWidth || current.trim().isEmpty()) {
                current = candidate + " ";
            } else {
                out.add(current.trim());
                current = continuationPrefix + word + " ";
            }
        }
        if (!current.trim().isEmpty()) out.add(current.trim());
        if (out.isEmpty()) out.add(clean);
        return out;
    }

    private static float clamp(float v, float min, float max) {
        return Math.max(min, Math.min(max, v));
    }

    public static String buildMapsUrl(double lat, double lon) {
        return String.format(Locale.US, "https://maps.google.com/?q=%.7f,%.7f", lat, lon);
    }

    public static String buildGeoMapUri(double lat, double lon) {
        return String.format(Locale.US, "geo:%.7f,%.7f?q=%.7f,%.7f(GeoCamera%%20Photo)", lat, lon, lat, lon);
    }

    public static String buildGeoMapUri(double lat, double lon, Double bearing) {
        return buildGeoMapUri(lat, lon, bearing, null, null, null);
    }

    public static String buildGeoMapUri(double lat, double lon, Double bearing,
                                        Double accuracy, Double elevation,
                                        Double verticalAccuracy) {
        StringBuilder uri = new StringBuilder(buildGeoMapUri(lat, lon));
        if (bearing != null && Double.isFinite(bearing)) {
            uri.append(String.format(Locale.US, "&bearing=%.1f",
                    DirectionalZoningDetector.normalizeDegrees(bearing)));
        }
        if (accuracy != null && Double.isFinite(accuracy) && accuracy >= 0) {
            uri.append(String.format(Locale.US, "&accuracy=%.1f", accuracy));
        }
        if (elevation != null && Double.isFinite(elevation)) {
            uri.append(String.format(Locale.US, "&elevation=%.1f", elevation));
        }
        if (verticalAccuracy != null && Double.isFinite(verticalAccuracy)
                && verticalAccuracy >= 0) {
            uri.append(String.format(Locale.US, "&v=%.1f", verticalAccuracy));
        }
        return uri.toString();
    }

    public static String buildMapsUrlFromStamp(String stampText) {
        double[] latLon = parseLatLonFromDescription(stampText);
        if (latLon != null) return buildMapsUrl(latLon[0], latLon[1]);
        return "https://maps.google.com";
    }

    public static String buildGeoMapUriFromStamp(String stampText) {
        double[] latLon = parseLatLonFromDescription(stampText);
        if (latLon != null) return buildGeoMapUri(latLon[0], latLon[1],
                parseBearingFromDescription(stampText),
                parseDoubleLine(stampText, "Accuracy:"),
                parseDoubleLine(stampText, "Elevation:"),
                parseVerticalAccuracyFromDescription(stampText));
        return "geo:0,0?q=GeoCamera%20Photo";
    }

    static MapPinData parseMapPinData(String text) {
        if (text == null) return null;
        String value = text.trim();
        if (value.isEmpty()) return null;
        Matcher geo = Pattern.compile(
                "(?i)^geo:\\s*([-+]?\\d{1,3}(?:\\.\\d+)?)\\s*,\\s*([-+]?\\d{1,3}(?:\\.\\d+)?)")
                .matcher(value);
        double[] latLon = null;
        boolean geoCamera = false;
        if (geo.find()) {
            latLon = parseLatLon(geo.group(1), geo.group(2));
            geoCamera = value.toLowerCase(Locale.US).contains("geocamera");
        } else {
            latLon = parseLatLonFromDescription(value);
            if (latLon == null) {
                Matcher plain = Pattern.compile(
                        "^\\s*([-+]?\\d{1,3}(?:\\.\\d+)?)\\s*,\\s*([-+]?\\d{1,3}(?:\\.\\d+)?)(?:\\s*,\\s*([-+]?\\d{1,3}(?:\\.\\d+)?))?\\s*$")
                        .matcher(value);
                if (plain.matches()) {
                    latLon = parseLatLon(plain.group(1), plain.group(2));
                    if (latLon != null && plain.group(3) != null) {
                        return new MapPinData(latLon[0], latLon[1],
                                DirectionalZoningDetector.normalizeDegrees(
                                        Double.parseDouble(plain.group(3))),
                                null, null, null, false);
                    }
                }
            } else {
                geoCamera = value.toLowerCase(Locale.US).contains("geocamera")
                        || value.toLowerCase(Locale.US).contains("coordinates:");
            }
        }
        if (!isValidLatLon(latLon)) return null;
        Double bearing = parseQueryNumber(value, "bearing");
        if (bearing == null) bearing = parseBearingFromDescription(value);
        if (bearing != null) bearing = DirectionalZoningDetector.normalizeDegrees(bearing);
        Double accuracy = parseQueryNumber(value, "accuracy");
        if (accuracy == null) accuracy = parseDoubleLine(value, "Accuracy:");
        if (accuracy != null && (!Double.isFinite(accuracy) || accuracy < 0)) accuracy = null;
        Double elevation = parseQueryNumber(value, "elevation");
        if (elevation == null) elevation = parseDoubleLine(value, "Elevation:");
        if (elevation != null && !Double.isFinite(elevation)) elevation = null;
        Double verticalAccuracy = parseQueryNumber(value, "verticalAccuracy");
        if (verticalAccuracy == null) verticalAccuracy = parseQueryNumber(value, "v");
        if (verticalAccuracy == null) {
            verticalAccuracy = parseVerticalAccuracyFromDescription(value);
        }
        if (verticalAccuracy != null
                && (!Double.isFinite(verticalAccuracy) || verticalAccuracy < 0)) {
            verticalAccuracy = null;
        }
        return new MapPinData(latLon[0], latLon[1], bearing, accuracy, elevation,
                verticalAccuracy, geoCamera);
    }

    private static double[] parseLatLon(String latitude, String longitude) {
        try {
            double[] result = {Double.parseDouble(latitude), Double.parseDouble(longitude)};
            return isValidLatLon(result) ? result : null;
        } catch (NumberFormatException e) {
            return null;
        }
    }

    private static Double parseQueryNumber(String text, String key) {
        Matcher matcher = Pattern.compile("(?i)(?:[?&])" + Pattern.quote(key)
                + "=([-+]?\\d+(?:\\.\\d+)?)").matcher(text);
        if (!matcher.find()) return null;
        try { return Double.parseDouble(matcher.group(1)); }
        catch (NumberFormatException e) { return null; }
    }

    private static Double parseBearingFromDescription(String text) {
        if (text == null) return null;
        Matcher matcher = Pattern.compile(
                "(?im)^\\s*Bearing\\s*:\\s*([-+]?\\d+(?:\\.\\d+)?)")
                .matcher(text);
        if (!matcher.find()) return null;
        try { return Double.parseDouble(matcher.group(1)); }
        catch (NumberFormatException e) { return null; }
    }

    private static Double parseVerticalAccuracyFromDescription(String text) {
        if (text == null) return null;
        Matcher matcher = Pattern.compile(
                "(?im)^\\s*Elevation\\s*:\\s*[-+]?\\d+(?:\\.\\d+)?\\s*m\\s*\\u00B1\\s*(\\d+(?:\\.\\d+)?)")
                .matcher(text);
        if (!matcher.find()) return null;
        try { return Double.parseDouble(matcher.group(1)); }
        catch (NumberFormatException e) { return null; }
    }

    static final class MapPinData {
        final double latitude;
        final double longitude;
        final Double bearing;
        final Double accuracy;
        final Double elevation;
        final Double verticalAccuracy;
        final boolean geoCamera;

        MapPinData(double latitude, double longitude, Double bearing,
                   Double accuracy, Double elevation, Double verticalAccuracy,
                   boolean geoCamera) {
            this.latitude = latitude;
            this.longitude = longitude;
            this.bearing = bearing;
            this.accuracy = accuracy;
            this.elevation = elevation;
            this.verticalAccuracy = verticalAccuracy;
            this.geoCamera = geoCamera;
        }
    }

    private static Double parseDoubleLine(String text, String label) {
        try {
            String v = extractLineValue(text, label);
            if (v == null || v.trim().isEmpty()) return null;
            v = v.trim().split("\\s+")[0];
            return Double.parseDouble(v);
        } catch (Exception e) {
            return null;
        }
    }

    private static void drawQrCenterLogo(Context ctx, Canvas canvas, RectF qrRect) {
        try {
            BitmapFactory.Options options = new BitmapFactory.Options();
            options.inScaled = false;
            options.inPreferredConfig = Bitmap.Config.ARGB_8888;
            Bitmap logo = BitmapFactory.decodeResource(
                    ctx.getResources(),
                    R.drawable.lungsod_ng_davao_logo,
                    options);
            if (logo == null) return;
            drawQrCenterBitmapLogo(canvas, qrRect, logo);
        } catch (Exception e) {
            Log.w("GeoUtils", "QR center logo drawing failed", e);
        }
    }

    private static void drawQrCenterBitmapLogo(Canvas canvas, RectF qrRect, Bitmap logo) {
        float logoSize = Math.min(qrRect.width(), qrRect.height()) * 0.18f;
        float bgSize = logoSize * 1.42f;
        float cx = qrRect.centerX();
        float cy = qrRect.centerY();

        Paint bgPaint = new Paint(Paint.ANTI_ALIAS_FLAG);
        bgPaint.setColor(Color.WHITE);
        RectF bg = new RectF(cx - bgSize / 2f, cy - bgSize / 2f, cx + bgSize / 2f, cy + bgSize / 2f);
        float r = Math.max(2f, bgSize * 0.12f);
        canvas.drawRoundRect(bg, r, r, bgPaint);

        float ratio = Math.min(logoSize / (float) logo.getWidth(), logoSize / (float) logo.getHeight());
        float lw = logo.getWidth() * ratio;
        float lh = logo.getHeight() * ratio;
        RectF dst = new RectF(cx - lw / 2f, cy - lh / 2f, cx + lw / 2f, cy + lh / 2f);
        Paint logoPaint = new Paint(Paint.ANTI_ALIAS_FLAG | Paint.FILTER_BITMAP_FLAG | Paint.DITHER_FLAG);
        canvas.drawBitmap(logo, null, dst, logoPaint);
    }

    private static String extractLineValue(String text, String label) {
        if (text == null || label == null) return "";
        int start = text.indexOf(label);
        if (start < 0) return "";
        start += label.length();
        int end = text.indexOf('\n', start);
        if (end < 0) end = text.length();
        return text.substring(start, end).trim();
    }

    private static String extractZoningValue(String text) {
        String facing = extractLineValue(text, "Facing Zoning:");
        return facing.isEmpty() ? extractLineValue(text, "Zoning:") : facing;
    }

    private static void drawZoningLegend(Canvas canvas, RectF box, String zone) {
        Paint p = new Paint(Paint.ANTI_ALIAS_FLAG);
        p.setStyle(Paint.Style.FILL);
        p.setColor(zoningColor(zone));
        canvas.drawRect(box, p);
        drawZoningPattern(canvas, box, zone);
        p.setStyle(Paint.Style.STROKE);
        p.setStrokeWidth(Math.max(1f, box.height() / 12f));
        p.setColor(isMangroveZone(zone) ? Color.rgb(86, 199, 88) : Color.WHITE);
        canvas.drawRect(box, p);
    }

    private static boolean shouldDrawZoningLegend(String zone) {
        return zone != null
                && !zone.trim().isEmpty()
                && !ZoningLookup.NOT_IN_DAVAO.equalsIgnoreCase(zone.trim());
    }

    public static int zoningColor(String zone) {
        if (zone == null) return Color.rgb(180, 180, 180);
        String z = zone.toLowerCase(Locale.US);
        if (z.contains("marine protected area buffer")) return Color.rgb(105, 216, 239);
        if (z.contains("marine protected")) return Color.rgb(8, 143, 174);
        if (z.contains("mangrove")) return Color.WHITE;
        if (z.contains("protection forest")) return Color.rgb(0, 128, 0);
        if (z.contains("production forest")) return Color.rgb(0, 105, 0);
        if (z.contains("protected agricultural")) return Color.rgb(0, 168, 0);
        if (z.contains("production agricultural")) return Color.rgb(0, 154, 0);
        if (z.contains("watershed")) return Color.rgb(103, 139, 0);
        if (z.contains("residential") || z.contains("housing")) return Color.rgb(255, 246, 0);
        if (z.contains("commercial")) return Color.rgb(255, 36, 36);
        if (z.contains("industrial") && z.contains("agri")) return Color.rgb(211, 99, 239);
        if (z.contains("industrial")) return Color.rgb(151, 0, 205);
        if (z.contains("institutional")) return Color.rgb(20, 20, 235);
        if (z.contains("parks") || z.contains("recreation")) return Color.rgb(94, 218, 99);
        if (z.contains("waste")) return Color.rgb(211, 255, 194);
        if (z.contains("cemetery") || z.contains("memorial")) return Color.rgb(96, 222, 102);
        if (z.contains("open space") || z.contains("easement")) return Color.rgb(157, 255, 18);
        if (z.contains("buffer") || z.contains("greenbelt")) return Color.rgb(101, 169, 0);
        if (z.contains("ecological")) return Color.rgb(6, 174, 146);
        if (z.contains("utilities") || z.contains("transportation") || z.contains("services")) return Color.rgb(185, 185, 185);
        if (z.contains("tourism")) return Color.rgb(255, 153, 0);
        if (z.contains("river") || z.contains("creek") || z.contains("lake")) return Color.rgb(164, 195, 220);
        if (z.contains("wetland")) return Color.rgb(174, 203, 225);
        if (z.contains("aquaculture")) return Color.rgb(169, 199, 224);
        if (z.contains("municipal fishing")) return Color.rgb(174, 221, 245);
        if (z.contains("agricultural") || z.contains("agriculture")) return Color.rgb(0, 154, 0);
        if (z.contains("forest")) return Color.rgb(0, 105, 0);
        if (z.contains("not in davao")) return Color.rgb(160, 160, 160);
        return Color.rgb(180, 180, 180);
    }

    public static Drawable zoningLegendDrawable(String zone) {
        return new Drawable() {
            private final Paint paint = new Paint(Paint.ANTI_ALIAS_FLAG);

            @Override public void draw(Canvas canvas) {
                Rect bounds = getBounds();
                RectF box = new RectF(bounds);
                paint.setStyle(Paint.Style.FILL);
                paint.setColor(zoningColor(zone));
                canvas.drawRect(box, paint);
                drawZoningPattern(canvas, box, zone);
                if (isMangroveZone(zone)) {
                    paint.setStyle(Paint.Style.STROKE);
                    paint.setStrokeWidth(Math.max(1f, box.height() / 12f));
                    paint.setColor(Color.rgb(86, 199, 88));
                    canvas.drawRect(box, paint);
                }
            }

            @Override public void setAlpha(int alpha) { paint.setAlpha(alpha); }
            @Override public void setColorFilter(android.graphics.ColorFilter colorFilter) {
                paint.setColorFilter(colorFilter);
            }
            @Override public int getOpacity() { return PixelFormat.TRANSLUCENT; }
        };
    }

    private static void drawZoningPattern(Canvas canvas, RectF box, String zone) {
        if (zone == null) return;
        String z = zone.toLowerCase(Locale.US);
        if (z.contains("residential-3") || z.contains("marine protected area buffer")) {
            drawDotPattern(canvas, box, Color.BLACK, false);
            return;
        }
        if (isMangroveZone(zone)) {
            drawDotPattern(canvas, box, Color.rgb(86, 199, 88), true);
            return;
        }

        int direction = zoningPatternDirection(zone);
        if (direction == 0) return;

        int base = zoningColor(zone);
        int brightness = (Color.red(base) * 299 + Color.green(base) * 587 + Color.blue(base) * 114) / 1000;
        Paint hatch = new Paint(Paint.ANTI_ALIAS_FLAG);
        boolean whiteHatch = z.contains("commercial-2")
                || z.contains("commercial-3")
                || z.contains("industrial-2")
                || z.contains("industrial-3")
                || z.contains("special institutional");
        hatch.setColor(whiteHatch
                ? Color.WHITE
                : (brightness > 175 ? Color.BLACK : Color.rgb(18, 18, 18)));
        hatch.setStrokeWidth(Math.max(1.2f, box.height() / 12f));
        float step = Math.max(5f, box.height() / 2.25f);
        int save = canvas.save();
        canvas.clipRect(box);
        for (float x = box.left - box.height(); x < box.right + box.height(); x += step) {
            if (direction > 0) canvas.drawLine(x, box.bottom, x + box.height(), box.top, hatch);
            else canvas.drawLine(x, box.top, x + box.height(), box.bottom, hatch);
        }
        canvas.restoreToCount(save);
    }

    private static void drawDotPattern(
            Canvas canvas, RectF box, int color, boolean edgeWeighted) {
        Paint dots = new Paint(Paint.ANTI_ALIAS_FLAG);
        dots.setColor(color);
        float radius = Math.max(1.2f, box.height() / 9f);
        float stepX = Math.max(radius * 4.2f, box.width() / 3.2f);
        float stepY = Math.max(radius * 4.2f, box.height() / 2.2f);
        int save = canvas.save();
        canvas.clipRect(box);
        if (edgeWeighted) {
            for (float x = box.left; x <= box.right; x += stepX) {
                canvas.drawCircle(x, box.top, radius, dots);
                canvas.drawCircle(x + stepX / 2f, box.bottom, radius, dots);
            }
            canvas.drawCircle(box.left + box.width() * 0.28f,
                    box.centerY(), radius, dots);
            canvas.drawCircle(box.right - box.width() * 0.22f,
                    box.centerY(), radius, dots);
        } else {
            int row = 0;
            for (float y = box.top + radius; y < box.bottom; y += stepY) {
                float offset = row++ % 2 == 0 ? radius : stepX / 2f;
                for (float x = box.left + offset; x < box.right; x += stepX) {
                    canvas.drawCircle(x, y, radius, dots);
                }
            }
        }
        canvas.restoreToCount(save);
    }

    private static boolean isMangroveZone(String zone) {
        return zone != null && zone.toLowerCase(Locale.US).contains("mangrove");
    }

    private static int zoningPatternDirection(String zone) {
        if (zone == null) return 0;
        String z = zone.toLowerCase(Locale.US);
        if (z.contains("commercial-3") || z.contains("industrial-3") || z.contains("wetland")) return -1;
        if (z.contains("protection forest")
                || z.contains("protected agricultural")
                || z.contains("watershed")
                || z.contains("socialized housing")
                || z.contains("commercial-2")
                || z.contains("industrial-2")
                || z.contains("special institutional")
                || z.contains("cemetery")
                || z.contains("river")
                || z.contains("creek")
                || z.contains("lake")) return 1;
        return 0;
    }

    private static String ellipsize(String text, Paint paint, float maxWidth) {
        if (text == null || paint.measureText(text) <= maxWidth) return text;
        String suffix = "...";
        int end = text.length();
        while (end > 0 && paint.measureText(text.substring(0, end) + suffix) > maxWidth) end--;
        return text.substring(0, Math.max(0, end)) + suffix;
    }

    public static String bearingText(float degrees) {
        degrees = (degrees % 360 + 360) % 360;
        String[] dirs = {"N", "NE", "E", "SE", "S", "SW", "W", "NW"};
        int idx = Math.round(degrees / 45f) % 8;
        return String.format(Locale.US, "%.0f\u00B0 %s", degrees, dirs[idx]);
    }

    public static void writeJpegWithExif(Context ctx, Bitmap bitmap, Uri uri, Location loc, String description) throws Exception {
        try (OutputStream os = ctx.getContentResolver().openOutputStream(uri, "w")) {
            if (os == null) throw new IllegalStateException("Cannot open output stream.");
            bitmap.compress(Bitmap.CompressFormat.JPEG, 92, os);
        }
        try (android.os.ParcelFileDescriptor pfd = ctx.getContentResolver().openFileDescriptor(uri, "rw")) {
            if (pfd != null) {
                ExifInterface exif = new ExifInterface(pfd.getFileDescriptor());
                exif.setLatLong(loc.getLatitude(), loc.getLongitude());
                if (loc.hasAltitude()) exif.setAltitude(loc.getAltitude());
                exif.setAttribute(ExifInterface.TAG_IMAGE_DESCRIPTION, description);
                exif.saveAttributes();
            }
        }
    }

    public static void writeJpegWithExif(Bitmap bitmap, File file, Location loc, String description) throws Exception {
        try (OutputStream os = new FileOutputStream(file)) { bitmap.compress(Bitmap.CompressFormat.JPEG, 92, os); }
        ExifInterface exif = new ExifInterface(file.getAbsolutePath());
        exif.setLatLong(loc.getLatitude(), loc.getLongitude());
        if (loc.hasAltitude()) exif.setAltitude(loc.getAltitude());
        exif.setAttribute(ExifInterface.TAG_IMAGE_DESCRIPTION, description);
        exif.saveAttributes();
    }

    public static List<PhotoItem> listPhotos(Context ctx) {
        List<PhotoItem> items = new ArrayList<>();
        Set<String> seen = new HashSet<>();

        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.Q) {
            // Method 1: normal MediaStore lookup using RELATIVE_PATH, but allow nested date/folder paths.
            queryMediaStore(ctx, items, seen,
                    MediaStore.Images.Media.RELATIVE_PATH + " LIKE ?",
                    new String[] { DCIM_RELATIVE + "/%" },
                    true);

            // Method 2: fallback by CITC filename pattern. Some devices/indexers do not return the exact RELATIVE_PATH.
            if (items.isEmpty()) {
                queryMediaStore(ctx, items, seen,
                        MediaStore.Images.Media.DISPLAY_NAME + " LIKE ?",
                        new String[] { "ABED_%.jpg" },
                        false);
            }

            // Method 3: broad fallback. Still filter in Java to avoid showing unrelated images.
            if (items.isEmpty()) {
                queryMediaStore(ctx, items, seen, null, null, false);
            }
        }

        // Direct-file fallback is intentionally skipped once MediaStore returns results on modern
        // Android. Recursing through deeply nested DCIM/ABED folders can be slow on some devices,
        // especially during a rotation while the gallery is still loading.
        if (items.isEmpty() || Build.VERSION.SDK_INT < Build.VERSION_CODES.Q) {
            try {
                File root = new File(Environment.getExternalStoragePublicDirectory(Environment.DIRECTORY_DCIM), ROOT_FOLDER);
                listLegacyFiles(ctx, root, items, seen);
            } catch (Exception e) {
                Log.w("GeoUtils", "Direct gallery scan failed", e);
            }
        }

        Collections.sort(items, (a, b) -> Long.compare(b.dateTaken, a.dateTaken));
        return items;
    }

    private static void queryMediaStore(Context ctx, List<PhotoItem> out, Set<String> seen,
                                        String selection, String[] args, boolean trustRelativePath) {
        String[] projection;
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.Q) {
            projection = new String[] {
                    MediaStore.Images.Media._ID,
                    MediaStore.Images.Media.DISPLAY_NAME,
                    MediaStore.Images.Media.DATE_TAKEN,
                    MediaStore.Images.Media.DATE_ADDED,
                    MediaStore.Images.Media.RELATIVE_PATH
            };
        } else {
            projection = new String[] {
                    MediaStore.Images.Media._ID,
                    MediaStore.Images.Media.DISPLAY_NAME,
                    MediaStore.Images.Media.DATE_TAKEN,
                    MediaStore.Images.Media.DATE_ADDED,
                    MediaStore.Images.Media.DATA
            };
        }
        try (Cursor c = ctx.getContentResolver().query(
                MediaStore.Images.Media.EXTERNAL_CONTENT_URI,
                projection,
                selection,
                args,
                MediaStore.Images.Media.DATE_ADDED + " DESC")) {
            if (c == null) return;
            int idCol = c.getColumnIndexOrThrow(MediaStore.Images.Media._ID);
            int nameCol = c.getColumnIndexOrThrow(MediaStore.Images.Media.DISPLAY_NAME);
            int takenCol = c.getColumnIndex(MediaStore.Images.Media.DATE_TAKEN);
            int addedCol = c.getColumnIndex(MediaStore.Images.Media.DATE_ADDED);
            int relCol = Build.VERSION.SDK_INT >= Build.VERSION_CODES.Q ? c.getColumnIndex(MediaStore.Images.Media.RELATIVE_PATH) : -1;
            int dataCol = c.getColumnIndex(MediaStore.Images.Media.DATA);
            while (c.moveToNext()) {
                String name = nameCol >= 0 ? c.getString(nameCol) : "";
                String rel = relCol >= 0 ? c.getString(relCol) : null;
                String data = dataCol >= 0 ? c.getString(dataCol) : null;
                if (!isAppPhotoCandidate(name, rel, data, trustRelativePath)) continue;
                long id = c.getLong(idCol);
                Uri uri = ContentUris.withAppendedId(MediaStore.Images.Media.EXTERNAL_CONTENT_URI, id);
                long date = takenCol >= 0 ? c.getLong(takenCol) : 0L;
                if (date <= 0 && addedCol >= 0) date = c.getLong(addedCol) * 1000L;
                String key = uri.toString();
                if (seen.add(key) && seen.add("name:" + String.valueOf(name).toLowerCase(Locale.US))) out.add(new PhotoItem(uri, name, data != null ? data : rel, date));
            }
        } catch (Exception e) {
            Log.w("GeoUtils", "MediaStore gallery query failed", e);
        }
    }

    private static boolean isAppPhotoCandidate(String name, String rel, String data, boolean trustRelativePath) {
        String n = name == null ? "" : name.toLowerCase(Locale.US);
        String r = rel == null ? "" : rel.toLowerCase(Locale.US).replace('\\', '/');
        String d = data == null ? "" : data.toLowerCase(Locale.US).replace('\\', '/');
        boolean pathMatches = r.contains("dcim/abed")
                || r.equals("abed")
                || r.contains("/abed/")
                || d.contains("/dcim/abed/");
        boolean nameMatches = (n.startsWith("abed_") || n.startsWith("citc_")) && (n.endsWith(".jpg") || n.endsWith(".jpeg"));
        return pathMatches || (!trustRelativePath && nameMatches);
    }

    private static void listLegacyFiles(Context ctx, File dir, List<PhotoItem> out, Set<String> seen) {
        if (dir == null || !dir.exists()) return;
        File[] files = dir.listFiles();
        if (files == null) return;
        for (File f : files) {
            if (f.isDirectory()) {
                listLegacyFiles(ctx, f, out, seen);
            } else if (f.getName().toLowerCase(Locale.US).endsWith(".jpg") || f.getName().toLowerCase(Locale.US).endsWith(".jpeg")) {
                try {
                    String key = f.getAbsolutePath();
                    String nameKey = "name:" + f.getName().toLowerCase(Locale.US);
                    if (!seen.add(key) || !seen.add(nameKey)) continue;
                    Uri uri = androidx.core.content.FileProvider.getUriForFile(ctx, ctx.getPackageName() + ".fileprovider", f);
                    out.add(new PhotoItem(uri, f.getName(), f.getAbsolutePath(), f.lastModified()));
                } catch (Exception e) {
                    Log.w("GeoUtils", "Adding direct file failed: " + f.getAbsolutePath(), e);
                }
            }
        }
    }

    public static Bitmap loadThumbnail(Context context, Uri uri, int target) {
        try {
            if (Build.VERSION.SDK_INT >= 29) {
                Bitmap thumb = context.getContentResolver().loadThumbnail(uri, new android.util.Size(target, target), null);
                return applyExifOrientation(context, uri, thumb);
            }
        } catch (Exception ignored) {}
        return applyExifOrientation(context, uri, loadScaledBitmap(context, uri, target, target));
    }

    public static Bitmap roundedBitmap(Bitmap source, float radiusPx) {
        if (source == null || source.isRecycled()) return source;
        int width = source.getWidth();
        int height = source.getHeight();
        if (width <= 0 || height <= 0) return source;
        Bitmap rounded = Bitmap.createBitmap(width, height, Bitmap.Config.ARGB_8888);
        Canvas canvas = new Canvas(rounded);
        Paint paint = new Paint(Paint.ANTI_ALIAS_FLAG | Paint.FILTER_BITMAP_FLAG | Paint.DITHER_FLAG);
        paint.setShader(new BitmapShader(source, Shader.TileMode.CLAMP, Shader.TileMode.CLAMP));
        float radius = Math.max(0f, radiusPx);
        canvas.drawRoundRect(new RectF(0f, 0f, width, height), radius, radius, paint);
        return rounded;
    }

    private static Bitmap applyExifOrientation(Context context, Uri uri, Bitmap bitmap) {
        if (bitmap == null) return null;
        try (android.os.ParcelFileDescriptor pfd = context.getContentResolver().openFileDescriptor(uri, "r")) {
            if (pfd == null) return bitmap;
            ExifInterface exif = new ExifInterface(pfd.getFileDescriptor());
            int orientation = exif.getAttributeInt(ExifInterface.TAG_ORIENTATION, ExifInterface.ORIENTATION_NORMAL);
            Matrix matrix = new Matrix();
            if (orientation == ExifInterface.ORIENTATION_ROTATE_90) matrix.postRotate(90);
            else if (orientation == ExifInterface.ORIENTATION_ROTATE_180) matrix.postRotate(180);
            else if (orientation == ExifInterface.ORIENTATION_ROTATE_270) matrix.postRotate(270);
            else return bitmap;
            return Bitmap.createBitmap(bitmap, 0, 0, bitmap.getWidth(), bitmap.getHeight(), matrix, true);
        } catch (Exception ignored) {
            return bitmap;
        }
    }

    public static Bitmap loadScaledBitmap(Context context, Uri uri, int reqW, int reqH) {
        try {
            BitmapFactory.Options bounds = new BitmapFactory.Options();
            bounds.inJustDecodeBounds = true;
            try (InputStream in = context.getContentResolver().openInputStream(uri)) { BitmapFactory.decodeStream(in, null, bounds); }
            int sample = 1;
            int max = Math.max(bounds.outWidth, bounds.outHeight);
            int target = Math.max(reqW, reqH);
            while (max / sample > target * 2) sample *= 2;
            BitmapFactory.Options opts = new BitmapFactory.Options();
            opts.inSampleSize = Math.max(1, sample);
            opts.inPreferredConfig = Bitmap.Config.RGB_565;
            try (InputStream in = context.getContentResolver().openInputStream(uri)) { return BitmapFactory.decodeStream(in, null, opts); }
        } catch (Exception e) { return null; }
    }

    public static double[] readLatLon(Context ctx, Uri uri) {
        try (android.os.ParcelFileDescriptor pfd = ctx.getContentResolver().openFileDescriptor(uri, "r")) {
            if (pfd != null) {
                ExifInterface exif = new ExifInterface(pfd.getFileDescriptor());
                double[] latLon = exif.getLatLong();
                if (isValidLatLon(latLon)) return latLon;
                latLon = parseLatLonFromDescription(
                        exif.getAttribute(ExifInterface.TAG_IMAGE_DESCRIPTION));
                if (isValidLatLon(latLon)) return latLon;
            }
        } catch (Exception e) {
            Log.w("GeoUtils", "Unable to read photo location metadata.", e);
        }
        String description = readImageDescription(ctx, uri);
        double[] latLon = parseLatLonFromDescription(description);
        if (isValidLatLon(latLon)) return latLon;
        return null;
    }

    private static double[] parseLatLonFromDescription(String description) {
        if (description == null || description.trim().isEmpty()) return null;
        double[] coordinates = extractCoordinatesLine(description);
        if (coordinates != null) return coordinates;
        Double latitude = extractCoordinate(description, "Latitude");
        Double longitude = extractCoordinate(description, "Longitude");
        if (latitude == null || longitude == null) return null;
        return new double[]{latitude, longitude};
    }

    private static double[] extractCoordinatesLine(String text) {
        Pattern pattern = Pattern.compile(
                "(?im)^\\s*Coordinates\\s*:\\s*([-+]?\\d{1,3}(?:\\.\\d+)?)\\s*,\\s*([-+]?\\d{1,3}(?:\\.\\d+)?)");
        Matcher matcher = pattern.matcher(text);
        if (!matcher.find()) return null;
        try {
            return new double[]{
                    Double.parseDouble(matcher.group(1)),
                    Double.parseDouble(matcher.group(2))
            };
        } catch (NumberFormatException ignored) {
            return null;
        }
    }

    private static Double extractCoordinate(String text, String label) {
        Pattern pattern = Pattern.compile(
                "(?im)^\\s*" + Pattern.quote(label)
                        + "\\s*:\\s*([-+]?\\d{1,3}(?:\\.\\d+)?)");
        Matcher matcher = pattern.matcher(text);
        if (!matcher.find()) return null;
        try {
            return Double.parseDouble(matcher.group(1));
        } catch (NumberFormatException ignored) {
            return null;
        }
    }

    private static boolean isValidLatLon(double[] latLon) {
        return latLon != null
                && latLon.length >= 2
                && Double.isFinite(latLon[0])
                && Double.isFinite(latLon[1])
                && latLon[0] >= -90d
                && latLon[0] <= 90d
                && latLon[1] >= -180d
                && latLon[1] <= 180d;
    }

    public static String readImageDescription(Context ctx, Uri uri) {
        try (android.os.ParcelFileDescriptor pfd = ctx.getContentResolver().openFileDescriptor(uri, "r")) {
            if (pfd != null) {
                ExifInterface exif = new ExifInterface(pfd.getFileDescriptor());
                return exif.getAttribute(ExifInterface.TAG_IMAGE_DESCRIPTION);
            }
        } catch (Exception ignored) {}
        return null;
    }


    public static class StampOptions {
        public String stampPosition = "Bottom";   // Bottom, Top, Left side, Right side
        public String qrPosition = "Left";       // Left, Right
        public String logoMode = "Default";      // Default, None, Imported
        public String logoPosition = "Top right"; // Top right, Top left, Bottom right, Bottom left, Inside panel right
        public String importedLogoPath;
    }

    public static Bitmap stampBitmapCustom(Context ctx, Bitmap src, String stampText, StampOptions options) throws Exception {
        if (options == null) options = new StampOptions();
        Bitmap base = cropTo4x3(src);
        Bitmap mutable = base.copy(Bitmap.Config.ARGB_8888, true);
        Canvas canvas = new Canvas(mutable);
        int w = mutable.getWidth(), h = mutable.getHeight();
        String finalStampText = (stampText == null || stampText.trim().isEmpty()) ? "GeoCamera" : stampText.trim();
        String[] lines = finalStampText.split("\\n");

        float pad = Math.max(8f, h * 0.008f);
        float textSize = Math.max(18f, h * 0.018f);
        Paint textPaint = new Paint(Paint.ANTI_ALIAS_FLAG);
        textPaint.setColor(Color.WHITE);
        textPaint.setTextSize(textSize);
        textPaint.setShadowLayer(2f, 1f, 1f, Color.BLACK);
        Paint.FontMetrics fm = textPaint.getFontMetrics();
        float lineH = (fm.descent - fm.ascent) * 1.12f;

        float qrBox = Math.max(130f, Math.min(w, h) * 0.145f);
        float textW = 0f;
        for (String line : lines) textW = Math.max(textW, textPaint.measureText(line));
        float panelW = qrBox + pad * 3f + textW + Math.max(18f, w * 0.018f);
        float panelH = Math.max(qrBox + pad * 2f, lineH * lines.length + pad * 2f);
        panelW = Math.min(panelW, w * 0.72f);
        panelH = Math.min(panelH, h * 0.34f);

        RectF panel;
        String stampPos = options.stampPosition == null ? "Bottom" : options.stampPosition;
        if (stampPos.toLowerCase(Locale.US).contains("top")) {
            panel = new RectF(pad, pad, pad + panelW, pad + panelH);
        } else if (stampPos.toLowerCase(Locale.US).contains("left")) {
            panel = new RectF(pad, (h - panelH) / 2f, pad + panelW, (h + panelH) / 2f);
        } else if (stampPos.toLowerCase(Locale.US).contains("right")) {
            panel = new RectF(w - pad - panelW, (h - panelH) / 2f, w - pad, (h + panelH) / 2f);
        } else {
            panel = new RectF(pad, h - pad - panelH, pad + panelW, h - pad);
        }

        Paint panelPaint = new Paint(Paint.ANTI_ALIAS_FLAG);
        panelPaint.setColor(Color.argb(218, 0, 0, 0));
        canvas.drawRoundRect(panel, Math.max(6f, h * 0.006f), Math.max(6f, h * 0.006f), panelPaint);

        boolean qrRight = options.qrPosition != null && options.qrPosition.toLowerCase(Locale.US).contains("right");
        RectF qrWhite = qrRight
                ? new RectF(panel.right - pad - qrBox, panel.top + pad, panel.right - pad, panel.top + pad + qrBox)
                : new RectF(panel.left + pad, panel.top + pad, panel.left + pad + qrBox, panel.top + pad + qrBox);
        Paint white = new Paint(Paint.ANTI_ALIAS_FLAG);
        white.setColor(Color.WHITE);
        canvas.drawRect(qrWhite, white);
        int qrSize = Math.max(120, Math.round(qrBox));
        Bitmap qr = makeQr(finalStampText, qrSize);
        canvas.drawBitmap(qr, null, qrWhite, new Paint(Paint.FILTER_BITMAP_FLAG | Paint.DITHER_FLAG));
        drawQrCenterLogo(ctx, canvas, qrWhite);

        float textX = qrRight ? panel.left + pad : qrWhite.right + pad * 1.6f;
        float maxTextWidth = qrRight ? qrWhite.left - textX - pad : panel.right - textX - pad;
        float y = panel.top + pad - fm.ascent;
        String zone = extractZoningValue(finalStampText);
        boolean showZoneLegend = shouldDrawZoningLegend(zone);
        for (String line : lines) {
            boolean isZoneLine = line.startsWith("Zoning:") || line.startsWith("Facing Zoning:");
            float reserved = isZoneLine && showZoneLegend ? lineH * 1.8f : 0f;
            String drawLine = ellipsize(line, textPaint, maxTextWidth - reserved);
            canvas.drawText(drawLine, textX, y, textPaint);
            if (isZoneLine && showZoneLegend) {
                float lx = textX + textPaint.measureText(drawLine) + pad;
                RectF swatch = new RectF(lx, y + fm.ascent * 0.78f, lx + lineH * 1.25f, y + fm.descent * 0.35f);
                drawZoningLegend(canvas, swatch, zone);
            }
            y += lineH;
        }

        if (!"None".equalsIgnoreCase(options.logoMode)) {
            Bitmap logo = null;
            if ("Imported".equalsIgnoreCase(options.logoMode) && options.importedLogoPath != null) {
                logo = BitmapFactory.decodeFile(options.importedLogoPath);
            }
            if (logo == null && !"None".equalsIgnoreCase(options.logoMode)) {
                logo = BitmapFactory.decodeResource(ctx.getResources(), ctx.getResources().getIdentifier("logo_stamp_top_right", "drawable", ctx.getPackageName()));
            }
            if (logo != null) drawLogoAt(canvas, logo, options.logoPosition, w, h, pad, panel);
        }
        return mutable;
    }

    private static void drawLogoAt(Canvas canvas, Bitmap logo, String position, int w, int h, float pad, RectF panel) {
        String pos = position == null ? "Top right" : position;
        float maxW = Math.max(130f, w * 0.16f);
        float maxH = Math.max(72f, h * 0.12f);
        if (pos.toLowerCase(Locale.US).contains("panel")) { maxW = panel.width() * 0.22f; maxH = panel.height() * 0.74f; }
        float ratio = Math.min(maxW / logo.getWidth(), maxH / logo.getHeight());
        int lw = Math.max(1, Math.round(logo.getWidth() * ratio));
        int lh = Math.max(1, Math.round(logo.getHeight() * ratio));
        RectF dst;
        String lower = pos.toLowerCase(Locale.US);
        if (lower.contains("top left")) dst = new RectF(pad, pad, pad + lw, pad + lh);
        else if (lower.contains("bottom left")) dst = new RectF(pad, h - pad - lh, pad + lw, h - pad);
        else if (lower.contains("bottom right")) dst = new RectF(w - pad - lw, h - pad - lh, w - pad, h - pad);
        else if (lower.contains("panel")) dst = new RectF(panel.right - pad - lw, panel.centerY() - lh / 2f, panel.right - pad, panel.centerY() + lh / 2f);
        else dst = new RectF(w - pad - lw, pad, w - pad, pad + lh);
        canvas.drawBitmap(logo, null, dst, new Paint(Paint.ANTI_ALIAS_FLAG | Paint.FILTER_BITMAP_FLAG | Paint.DITHER_FLAG));
    }

    public static Uri saveEditedCopy(Context ctx, Uri source, String stampText, StampOptions options) throws Exception {
        Bitmap original = loadScaledBitmap(ctx, source, 3600, 3600);
        if (original == null) throw new IllegalStateException("Unable to load selected image.");
        Bitmap edited = stampBitmapCustom(ctx, original, stampText, options);
        long now = System.currentTimeMillis();
        android.content.ContentValues values = new android.content.ContentValues();
        values.put(MediaStore.Images.Media.DISPLAY_NAME, "ABED_EDIT_" + fileStamp(now) + ".jpg");
        values.put(MediaStore.Images.Media.MIME_TYPE, "image/jpeg");
        values.put(MediaStore.Images.Media.DATE_TAKEN, now);
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.Q) {
            values.put(MediaStore.Images.Media.RELATIVE_PATH, DCIM_RELATIVE + "/Edited");
            values.put(MediaStore.Images.Media.IS_PENDING, 1);
        }
        Uri outUri = ctx.getContentResolver().insert(MediaStore.Images.Media.EXTERNAL_CONTENT_URI, values);
        if (outUri == null) throw new IllegalStateException("Unable to create edited image.");
        try (OutputStream os = ctx.getContentResolver().openOutputStream(outUri, "w")) {
            if (os == null) throw new IllegalStateException("Cannot open edited image output.");
            edited.compress(Bitmap.CompressFormat.JPEG, 93, os);
        }
        try (android.os.ParcelFileDescriptor pfd = ctx.getContentResolver().openFileDescriptor(outUri, "rw")) {
            if (pfd != null) {
                ExifInterface exif = new ExifInterface(pfd.getFileDescriptor());
                double[] ll = readLatLon(ctx, source);
                if (ll != null) exif.setLatLong(ll[0], ll[1]);
                exif.setAttribute(ExifInterface.TAG_IMAGE_DESCRIPTION, stampText);
                exif.saveAttributes();
            }
        }
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.Q) {
            android.content.ContentValues done = new android.content.ContentValues();
            done.put(MediaStore.Images.Media.IS_PENDING, 0);
            ctx.getContentResolver().update(outUri, done, null, null);
        }
        return outUri;
    }


    public static long getSize(Context ctx, PhotoItem item) {
        if (item == null) return 0L;
        try {
            if (item.path != null && item.path.startsWith("/")) {
                File f = new File(item.path);
                if (f.exists()) return f.length();
            }
            try (android.os.ParcelFileDescriptor pfd = ctx.getContentResolver().openFileDescriptor(item.uri, "r")) {
                if (pfd != null) return pfd.getStatSize();
            }
        } catch (Exception ignored) {}
        return 0L;
    }

}
