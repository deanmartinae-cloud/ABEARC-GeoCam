package ph.gov.davaocity.geocamera;

import android.content.Context;
import android.content.SharedPreferences;
import android.database.Cursor;
import android.database.sqlite.SQLiteDatabase;
import android.database.sqlite.SQLiteException;
import android.graphics.Path;
import android.util.Log;

import java.io.File;
import java.io.FileOutputStream;
import java.io.InputStream;
import java.nio.ByteBuffer;
import java.nio.ByteOrder;
import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Locale;
import java.util.Map;

public class AdminBoundaryLookup {
    public static final String CHECKING_ADDRESS = "Checking address...";
    public static final String UNAVAILABLE_ADDRESS = "Barangay/District unavailable";
    public static final String OUTSIDE_DAVAO_CITY = "Outside Davao City";
    public static final String UNKNOWN_DISTRICT = "Unknown District";
    public static final String UNKNOWN_BARANGAY = "Unknown Barangay";

    private static final String TAG = "AdminBoundaryLookup";
    private static final String DB_NAME = "admin_boundaries.db";
    private static final String DB_PREFS = "admin_boundary_database";
    private static final String DB_VERSION_KEY = "asset_version";
    private static final int DB_VERSION = 1;
    private static final long MIN_DATABASE_SIZE = 64L * 1024L;
    private static final int GEOMETRY_MAGIC = 0x31424441; // ADB1, little-endian.
    private static final double MIN_DAVAO_LATITUDE = 6.95;
    private static final double MAX_DAVAO_LATITUDE = 7.59;
    private static final double MIN_DAVAO_LONGITUDE = 125.20;
    private static final double MAX_DAVAO_LONGITUDE = 125.69;

    private static SQLiteDatabase database;
    private static final Map<String, Result> projectedLookupCache =
            new LinkedHashMap<String, Result>(512, 0.75f, true) {
                @Override protected boolean removeEldestEntry(Map.Entry<String, Result> eldest) {
                    return size() > 512;
                }
            };

    public static Result lookup(Context context, double latitude, double longitude) {
        if (!isWithinDavaoCoverage(latitude, longitude)) return Result.outside();
        try {
            SQLiteDatabase db = getDatabase(context.getApplicationContext());
            double[] xy = wgs84ToPrs92ZoneV(latitude, longitude);
            double x = xy[0];
            double y = xy[1];
            for (BoundaryCandidate candidate : queryCandidates(db, x, y)) {
                if (containsPoint(candidate.geometry, x, y)) {
                    return Result.found(candidate.barangay, candidate.district);
                }
            }
            return Result.unavailable();
        } catch (Exception e) {
            Log.e(TAG, "Administrative boundary lookup failed.", e);
            return Result.unavailable();
        }
    }

    static Result lookupProjected(Context context, double x, double y) {
        String cacheKey = Math.round(x * 10.0) + ":" + Math.round(y * 10.0);
        synchronized (projectedLookupCache) {
            Result cached = projectedLookupCache.get(cacheKey);
            if (cached != null) return cached;
        }
        try {
            SQLiteDatabase db = getDatabase(context.getApplicationContext());
            for (BoundaryCandidate candidate : queryCandidates(db, x, y)) {
                if (containsPoint(candidate.geometry, x, y)) {
                    Result found = Result.found(candidate.barangay, candidate.district);
                    synchronized (projectedLookupCache) {
                        projectedLookupCache.put(cacheKey, found);
                    }
                    return found;
                }
            }
            Result unavailable = Result.unavailable();
            synchronized (projectedLookupCache) {
                projectedLookupCache.put(cacheKey, unavailable);
            }
            return unavailable;
        } catch (Exception e) {
            Log.e(TAG, "Administrative boundary lookup failed.", e);
            return Result.unavailable();
        }
    }

    public static SearchResult search(Context context, String text) {
        String query = normalizeSearchName(text);
        if (query.isEmpty()) return null;
        try {
            SQLiteDatabase db = getDatabase(context.getApplicationContext());
            List<AreaRow> rows = new ArrayList<>();
            try (Cursor cursor = db.rawQuery(
                    "SELECT barangay, district, minx, maxx, miny, maxy, geometry FROM boundaries",
                    null)) {
                while (cursor.moveToNext()) {
                    rows.add(new AreaRow(
                            clean(cursor.getString(0)), clean(cursor.getString(1)),
                            cursor.getDouble(2), cursor.getDouble(3),
                            cursor.getDouble(4), cursor.getDouble(5), cursor.getBlob(6)));
                }
            }
            AreaRow best = null;
            boolean districtMatch = false;
            double bestScore = Double.MAX_VALUE;
            boolean asksForDistrict = text.toLowerCase(Locale.US).contains("district");
            boolean asksForBarangay = text.toLowerCase(Locale.US).contains("barangay")
                    || text.toLowerCase(Locale.US).contains("brgy");
            for (AreaRow row : rows) {
                double barangayScore = fuzzyScore(query, normalizeSearchName(row.barangay))
                        + (asksForDistrict ? 0.25 : 0.0);
                if (barangayScore < bestScore) {
                    best = row;
                    districtMatch = false;
                    bestScore = barangayScore;
                }
                double districtScore = fuzzyScore(query, normalizeSearchName(row.district))
                        + (asksForBarangay ? 0.25 : 0.0);
                if (districtScore < bestScore) {
                    best = row;
                    districtMatch = true;
                    bestScore = districtScore;
                }
            }
            if (best == null || bestScore > 0.55) return null;
            List<AreaRow> matchedRows = new ArrayList<>();
            for (AreaRow row : rows) {
                if (districtMatch
                        ? row.district.equalsIgnoreCase(best.district)
                        : row.barangay.equalsIgnoreCase(best.barangay)) matchedRows.add(row);
            }
            AreaRow representative = districtMatch
                    ? districtRepresentative(matchedRows, best.district) : best;
            double[] point = interiorPoint(representative);
            double[] latLon = prs92ToWgs84(point[0], point[1]);
            double minX = Double.MAX_VALUE, maxX = -Double.MAX_VALUE;
            double minY = Double.MAX_VALUE, maxY = -Double.MAX_VALUE;
            List<byte[]> geometries = new ArrayList<>();
            for (AreaRow row : matchedRows) {
                minX = Math.min(minX, row.minX); maxX = Math.max(maxX, row.maxX);
                minY = Math.min(minY, row.minY); maxY = Math.max(maxY, row.maxY);
                geometries.add(row.geometry);
            }
            return new SearchResult(latLon[0], latLon[1],
                    Result.found(representative.barangay, representative.district),
                    districtMatch ? displayName(best.district) : displayName(best.barangay),
                    districtMatch, geometries, minX, maxX, minY, maxY);
        } catch (Exception e) {
            Log.e(TAG, "Administrative area search failed.", e);
            return null;
        }
    }

    private static AreaRow districtRepresentative(List<AreaRow> rows, String district) {
        double minX = Double.MAX_VALUE, maxX = -Double.MAX_VALUE;
        double minY = Double.MAX_VALUE, maxY = -Double.MAX_VALUE;
        for (AreaRow row : rows) {
            if (!row.district.equalsIgnoreCase(district)) continue;
            minX = Math.min(minX, row.minX); maxX = Math.max(maxX, row.maxX);
            minY = Math.min(minY, row.minY); maxY = Math.max(maxY, row.maxY);
        }
        double centerX = (minX + maxX) / 2.0, centerY = (minY + maxY) / 2.0;
        AreaRow closest = null;
        double closestDistance = Double.MAX_VALUE;
        for (AreaRow row : rows) {
            if (!row.district.equalsIgnoreCase(district)) continue;
            if (containsPoint(row.geometry, centerX, centerY)) return row;
            double dx = (row.minX + row.maxX) / 2.0 - centerX;
            double dy = (row.minY + row.maxY) / 2.0 - centerY;
            double distance = dx * dx + dy * dy;
            if (distance < closestDistance) {
                closest = row;
                closestDistance = distance;
            }
        }
        return closest;
    }

    static Path boundaryPath(byte[] encoded) {
        Path path = new Path();
        path.setFillType(Path.FillType.EVEN_ODD);
        if (encoded == null || encoded.length < 8) return path;
        ByteBuffer buffer = ByteBuffer.wrap(encoded).order(ByteOrder.LITTLE_ENDIAN);
        if (buffer.getInt() != GEOMETRY_MAGIC) return path;
        int ringCount = buffer.getInt();
        for (int ring = 0; ring < ringCount; ring++) {
            if (buffer.remaining() < 4) return new Path();
            int pointCount = buffer.getInt();
            if (pointCount < 1 || buffer.remaining() < pointCount * 16L) return new Path();
            path.moveTo((float) buffer.getDouble(), (float) buffer.getDouble());
            for (int point = 1; point < pointCount; point++) {
                path.lineTo((float) buffer.getDouble(), (float) buffer.getDouble());
            }
            path.close();
        }
        return path;
    }

    static List<MapPolygon> mapPolygons(Context context, boolean districtLayer) throws Exception {
        SQLiteDatabase db = getDatabase(context.getApplicationContext());
        if (!districtLayer) {
            List<MapPolygon> out = new ArrayList<>();
            try (Cursor cursor = db.rawQuery(
                    "SELECT barangay, district, minx, maxx, miny, maxy, geometry FROM boundaries ORDER BY district, barangay",
                    null)) {
                while (cursor.moveToNext()) {
                    AreaRow row = new AreaRow(
                            clean(cursor.getString(0)), clean(cursor.getString(1)),
                            cursor.getDouble(2), cursor.getDouble(3),
                            cursor.getDouble(4), cursor.getDouble(5), cursor.getBlob(6));
                    double[] labelPoint = interiorPoint(row);
                    out.add(new MapPolygon(
                            displayName(row.barangay),
                            displayName(row.district),
                            boundaryPath(row.geometry),
                            row.minX, row.maxX, row.minY, row.maxY,
                            labelPoint[0], labelPoint[1]));
                }
            }
            return out;
        }
        Map<String, MapPolygonBuilder> districts = new LinkedHashMap<>();
        try (Cursor cursor = db.rawQuery(
                "SELECT barangay, district, minx, maxx, miny, maxy, geometry FROM boundaries ORDER BY district, barangay",
                null)) {
            while (cursor.moveToNext()) {
                AreaRow row = new AreaRow(
                        clean(cursor.getString(0)), clean(cursor.getString(1)),
                        cursor.getDouble(2), cursor.getDouble(3),
                        cursor.getDouble(4), cursor.getDouble(5), cursor.getBlob(6));
                String district = displayName(row.district);
                String key = district.toLowerCase(Locale.US);
                MapPolygonBuilder polygon = districts.get(key);
                if (polygon == null) {
                    polygon = new MapPolygonBuilder(district, district);
                    districts.put(key, polygon);
                }
                polygon.add(row, boundaryPath(row.geometry));
            }
        }
        List<MapPolygon> out = new ArrayList<>();
        for (MapPolygonBuilder builder : districts.values()) out.add(builder.build());
        return out;
    }

    private static double[] interiorPoint(AreaRow row) {
        double centerX = (row.minX + row.maxX) / 2.0;
        double centerY = (row.minY + row.maxY) / 2.0;
        if (containsPoint(row.geometry, centerX, centerY)) return new double[]{centerX, centerY};
        for (int grid = 1; grid <= 9; grid++) {
            double fraction = grid / 10.0;
            for (int xIndex = 1; xIndex <= 9; xIndex++) {
                double x = row.minX + (row.maxX - row.minX) * xIndex / 10.0;
                double y = row.minY + (row.maxY - row.minY) * fraction;
                if (containsPoint(row.geometry, x, y)) return new double[]{x, y};
            }
        }
        return new double[]{centerX, centerY};
    }

    static double fuzzyScore(String query, String candidate) {
        if (query.equals(candidate)) return 0.0;
        int maxLength = Math.max(query.length(), candidate.length());
        if (maxLength == 0) return 0.0;
        if (candidate.contains(query) || query.contains(candidate)) {
            return 0.05 + 0.2 * Math.abs(query.length() - candidate.length()) / maxLength;
        }
        return editDistance(query, candidate) / (double) maxLength;
    }

    static int editDistance(String first, String second) {
        int[] previous = new int[second.length() + 1];
        for (int j = 0; j <= second.length(); j++) previous[j] = j;
        for (int i = 1; i <= first.length(); i++) {
            int[] current = new int[second.length() + 1];
            current[0] = i;
            for (int j = 1; j <= second.length(); j++) {
                int replace = previous[j - 1]
                        + (first.charAt(i - 1) == second.charAt(j - 1) ? 0 : 1);
                current[j] = Math.min(Math.min(previous[j] + 1, current[j - 1] + 1), replace);
            }
            previous = current;
        }
        return previous[second.length()];
    }

    private static String normalizeSearchName(String value) {
        if (value == null) return "";
        return value.toLowerCase(Locale.US)
                .replaceAll("\\b(?:barangay|brgy|district)\\b", " ")
                .replaceAll("[^a-z0-9]+", " ")
                .trim().replaceAll("\\s+", " ");
    }

    private static List<BoundaryCandidate> queryCandidates(SQLiteDatabase db, double x, double y) {
        String rtreeSql = "SELECT b._id, b.barangay, b.district, b.geometry "
                + "FROM boundary_rtree r JOIN boundaries b ON b._id=r._id "
                + "WHERE r.minx<=? AND r.maxx>=? AND r.miny<=? AND r.maxy>=? "
                + "AND b.minx<=? AND b.maxx>=? AND b.miny<=? AND b.maxy>=? "
                + "ORDER BY b._id";
        String[] args = new String[]{d(x), d(x), d(y), d(y), d(x), d(x), d(y), d(y)};
        try {
            return readCandidates(db, rtreeSql, args);
        } catch (SQLiteException e) {
            Log.w(TAG, "RTree lookup unavailable; using boundary bounding boxes.", e);
            String bboxSql = "SELECT _id, barangay, district, geometry FROM boundaries "
                    + "WHERE minx<=? AND maxx>=? AND miny<=? AND maxy>=? ORDER BY _id";
            return readCandidates(db, bboxSql, new String[]{d(x), d(x), d(y), d(y)});
        }
    }

    private static List<BoundaryCandidate> readCandidates(
            SQLiteDatabase db,
            String sql,
            String[] args) {
        List<BoundaryCandidate> candidates = new ArrayList<>();
        try (Cursor cursor = db.rawQuery(sql, args)) {
            while (cursor.moveToNext()) {
                candidates.add(new BoundaryCandidate(
                        cursor.getLong(0),
                        clean(cursor.getString(1)),
                        clean(cursor.getString(2)),
                        cursor.getBlob(3)));
            }
        }
        return candidates;
    }

    private static synchronized SQLiteDatabase getDatabase(Context context) throws Exception {
        if (database != null && database.isOpen()) return database;
        File dbDir = context.getDatabasePath(DB_NAME).getParentFile();
        if (dbDir != null && !dbDir.exists() && !dbDir.mkdirs()) {
            throw new IllegalStateException("Unable to create admin boundary database directory.");
        }
        File dbFile = context.getDatabasePath(DB_NAME);
        SharedPreferences dbPrefs = context.getSharedPreferences(DB_PREFS, Context.MODE_PRIVATE);
        boolean installRequired = !dbFile.exists()
                || dbFile.length() < MIN_DATABASE_SIZE
                || dbPrefs.getInt(DB_VERSION_KEY, 0) != DB_VERSION;
        if (installRequired) {
            copyAsset(context, DB_NAME, dbFile);
        }

        try {
            database = openAndValidate(dbFile);
        } catch (Exception firstFailure) {
            Log.w(TAG, "Replacing an invalid installed admin boundary database.", firstFailure);
            closeDatabase();
            try {
                copyAsset(context, DB_NAME, dbFile);
                database = openAndValidate(dbFile);
            } catch (Exception repairFailure) {
                repairFailure.addSuppressed(firstFailure);
                throw repairFailure;
            }
        }
        dbPrefs.edit().putInt(DB_VERSION_KEY, DB_VERSION).commit();
        return database;
    }

    private static SQLiteDatabase openAndValidate(File dbFile) {
        SQLiteDatabase db = SQLiteDatabase.openDatabase(
                dbFile.getAbsolutePath(),
                null,
                SQLiteDatabase.OPEN_READONLY | SQLiteDatabase.NO_LOCALIZED_COLLATORS);
        try {
            try (Cursor cursor = db.rawQuery(
                    "SELECT value FROM metadata WHERE key='schema_version'", null)) {
                if (!cursor.moveToFirst() || !"1".equals(cursor.getString(0))) {
                    throw new IllegalStateException("Unsupported admin boundary database schema.");
                }
            }
            try (Cursor cursor = db.rawQuery(
                    "SELECT substr(geometry, 1, 8) FROM boundaries LIMIT 1", null)) {
                if (!cursor.moveToFirst()) {
                    throw new IllegalStateException("Admin boundary database contains no geometry.");
                }
                byte[] geometry = cursor.getBlob(0);
                if (geometry == null || geometry.length < 8
                        || ByteBuffer.wrap(geometry).order(ByteOrder.LITTLE_ENDIAN).getInt()
                        != GEOMETRY_MAGIC) {
                    throw new IllegalStateException("Invalid admin boundary geometry encoding.");
                }
            }
            return db;
        } catch (RuntimeException e) {
            db.close();
            throw e;
        }
    }

    private static void closeDatabase() {
        if (database != null) {
            if (database.isOpen()) database.close();
            database = null;
        }
        synchronized (projectedLookupCache) {
            projectedLookupCache.clear();
        }
    }

    private static void copyAsset(Context context, String assetName, File outFile) throws Exception {
        File tempFile = new File(outFile.getParentFile(), outFile.getName() + ".tmp");
        if (tempFile.exists() && !tempFile.delete()) {
            throw new IllegalStateException("Unable to replace temporary admin boundary database.");
        }
        try (InputStream is = context.getAssets().open(assetName);
             FileOutputStream os = new FileOutputStream(tempFile)) {
            byte[] buffer = new byte[1024 * 128];
            int read;
            while ((read = is.read(buffer)) != -1) os.write(buffer, 0, read);
            os.flush();
            os.getFD().sync();
        } catch (Exception e) {
            tempFile.delete();
            throw e;
        }
        if (tempFile.length() < MIN_DATABASE_SIZE) {
            tempFile.delete();
            throw new IllegalStateException("Copied admin boundary database is incomplete.");
        }
        if (outFile.exists() && !outFile.delete()) {
            tempFile.delete();
            throw new IllegalStateException("Unable to replace admin boundary database.");
        }
        if (!tempFile.renameTo(outFile)) {
            tempFile.delete();
            throw new IllegalStateException("Unable to install admin boundary database.");
        }
    }

    private static String d(double v) { return Double.toString(v); }

    private static boolean isWithinDavaoCoverage(double latitude, double longitude) {
        return Double.isFinite(latitude)
                && Double.isFinite(longitude)
                && latitude >= MIN_DAVAO_LATITUDE
                && latitude <= MAX_DAVAO_LATITUDE
                && longitude >= MIN_DAVAO_LONGITUDE
                && longitude <= MAX_DAVAO_LONGITUDE;
    }

    private static String clean(String s) {
        if (s == null) return "";
        s = s.trim();
        if (s.equalsIgnoreCase("null")) return "";
        return s;
    }

    private static boolean containsPoint(byte[] encoded, double px, double py) {
        if (encoded == null || encoded.length < 8) return false;
        ByteBuffer buffer = ByteBuffer.wrap(encoded).order(ByteOrder.LITTLE_ENDIAN);
        if (buffer.getInt() != GEOMETRY_MAGIC) return false;
        int ringCount = buffer.getInt();
        boolean inside = false;
        for (int ring = 0; ring < ringCount; ring++) {
            if (buffer.remaining() < 4) return false;
            int pointCount = buffer.getInt();
            if (pointCount < 0 || buffer.remaining() < pointCount * 16L) return false;
            if (pointInRing(buffer, pointCount, px, py)) inside = !inside;
        }
        return inside;
    }

    private static boolean pointInRing(ByteBuffer buffer, int pointCount, double px, double py) {
        if (pointCount < 4) {
            buffer.position(buffer.position() + pointCount * 16);
            return false;
        }
        int start = buffer.position();
        int end = start + pointCount * 16;
        int last = start + (pointCount - 1) * 16;
        double xj = buffer.getDouble(last);
        double yj = buffer.getDouble(last + 8);
        boolean inside = false;
        for (int i = 0; i < pointCount; i++) {
            double xi = buffer.getDouble();
            double yi = buffer.getDouble();
            if (pointOnSegment(px, py, xi, yi, xj, yj)) {
                buffer.position(end);
                return true;
            }
            boolean intersect = ((yi > py) != (yj > py))
                    && (px < (xj - xi) * (py - yi) / (yj - yi) + xi);
            if (intersect) inside = !inside;
            xj = xi;
            yj = yi;
        }
        return inside;
    }

    private static boolean pointOnSegment(
            double px,
            double py,
            double ax,
            double ay,
            double bx,
            double by) {
        double scale = Math.max(1d,
                Math.max(Math.max(Math.abs(ax), Math.abs(ay)),
                        Math.max(Math.abs(bx), Math.abs(by))));
        double epsilon = scale * 1e-12;
        double cross = (px - ax) * (by - ay) - (py - ay) * (bx - ax);
        return Math.abs(cross) <= epsilon
                && px >= Math.min(ax, bx) - epsilon
                && px <= Math.max(ax, bx) + epsilon
                && py >= Math.min(ay, by) - epsilon
                && py <= Math.max(ay, by) + epsilon;
    }

    private static String displayName(String value) {
        value = clean(value).replace('_', ' ').replaceAll("\\s+", " ");
        if (value.isEmpty()) return "";
        StringBuilder out = new StringBuilder();
        String[] words = value.split(" ");
        for (int i = 0; i < words.length; i++) {
            if (i > 0) out.append(' ');
            out.append(displayWord(words[i]));
        }
        return out.toString();
    }

    private static String displayWord(String word) {
        String[] parts = word.split("-", -1);
        StringBuilder out = new StringBuilder();
        for (int i = 0; i < parts.length; i++) {
            if (i > 0) out.append('-');
            String part = parts[i];
            if (part.isEmpty()) continue;
            if (containsDigit(part)) {
                out.append(part.toUpperCase(Locale.US));
            } else {
                String lower = part.toLowerCase(Locale.US);
                out.append(Character.toUpperCase(lower.charAt(0)));
                if (lower.length() > 1) out.append(lower.substring(1));
            }
        }
        return out.toString();
    }

    private static boolean containsDigit(String value) {
        for (int i = 0; i < value.length(); i++) {
            if (Character.isDigit(value.charAt(i))) return true;
        }
        return false;
    }

    private static double[] wgs84ToPrs92ZoneV(double latDeg, double lonDeg) {
        double a = 6378206.4;
        double b = 6356583.8;
        double f = (a - b) / a;
        double e2 = 2 * f - f * f;
        double ep2 = e2 / (1 - e2);
        double lat = Math.toRadians(latDeg);
        double lon = Math.toRadians(lonDeg);
        double lon0 = Math.toRadians(125.0);
        double k0 = 0.99995;
        double fe = 500000.0;
        double fn = 0.0;
        double sin = Math.sin(lat);
        double cos = Math.cos(lat);
        double tan = Math.tan(lat);
        double N = a / Math.sqrt(1 - e2 * sin * sin);
        double T = tan * tan;
        double C = ep2 * cos * cos;
        double A = cos * (lon - lon0);
        double M = a * ((1 - e2 / 4 - 3 * e2 * e2 / 64 - 5 * e2 * e2 * e2 / 256) * lat
                - (3 * e2 / 8 + 3 * e2 * e2 / 32 + 45 * e2 * e2 * e2 / 1024) * Math.sin(2 * lat)
                + (15 * e2 * e2 / 256 + 45 * e2 * e2 * e2 / 1024) * Math.sin(4 * lat)
                - (35 * e2 * e2 * e2 / 3072) * Math.sin(6 * lat));
        double x = fe + k0 * N * (A + (1 - T + C) * Math.pow(A, 3) / 6
                + (5 - 18 * T + T * T + 72 * C - 58 * ep2) * Math.pow(A, 5) / 120);
        double y = fn + k0 * (M + N * tan * (A * A / 2
                + (5 - T + 9 * C + 4 * C * C) * Math.pow(A, 4) / 24
                + (61 - 58 * T + T * T + 600 * C - 330 * ep2) * Math.pow(A, 6) / 720));
        x -= 169.5;
        y += 96.0;
        return new double[]{x, y};
    }

    static double[] prs92ToWgs84(double x, double y) {
        double latitude = (y - 96.0) / 110600.0;
        double longitude = 125.0 + (x - 500000.0 + 169.5)
                / (111000.0 * Math.cos(Math.toRadians(latitude)));
        double step = 0.000001;
        for (int i = 0; i < 6; i++) {
            double[] current = wgs84ToPrs92ZoneV(latitude, longitude);
            double[] latitudeStep = wgs84ToPrs92ZoneV(latitude + step, longitude);
            double[] longitudeStep = wgs84ToPrs92ZoneV(latitude, longitude + step);
            double a = (latitudeStep[0] - current[0]) / step;
            double b = (longitudeStep[0] - current[0]) / step;
            double c = (latitudeStep[1] - current[1]) / step;
            double d = (longitudeStep[1] - current[1]) / step;
            double determinant = a * d - b * c;
            if (Math.abs(determinant) < 1e-9) break;
            double dx = x - current[0], dy = y - current[1];
            latitude += (dx * d - b * dy) / determinant;
            longitude += (a * dy - dx * c) / determinant;
        }
        return new double[]{latitude, longitude};
    }

    private static final class AreaRow {
        final String barangay;
        final String district;
        final double minX, maxX, minY, maxY;
        final byte[] geometry;

        AreaRow(String barangay, String district, double minX, double maxX,
                double minY, double maxY, byte[] geometry) {
            this.barangay = barangay;
            this.district = district;
            this.minX = minX;
            this.maxX = maxX;
            this.minY = minY;
            this.maxY = maxY;
            this.geometry = geometry;
        }
    }

    private static final class BoundaryCandidate {
        final long id;
        final String barangay;
        final String district;
        final byte[] geometry;

        BoundaryCandidate(long id, String barangay, String district, byte[] geometry) {
            this.id = id;
            this.barangay = barangay;
            this.district = district;
            this.geometry = geometry;
        }
    }

    public static final class Result {
        public final String barangayName;
        public final String districtName;
        public final String addressText;
        public final boolean outsideDavaoCity;
        public final boolean foundBoundary;

        private Result(
                String barangayName,
                String districtName,
                String addressText,
                boolean outsideDavaoCity,
                boolean foundBoundary) {
            this.barangayName = barangayName;
            this.districtName = districtName;
            this.addressText = addressText;
            this.outsideDavaoCity = outsideDavaoCity;
            this.foundBoundary = foundBoundary;
        }

        public static Result checking() {
            return new Result("", "", CHECKING_ADDRESS, false, false);
        }

        public static Result unavailable() {
            return new Result("", "", UNAVAILABLE_ADDRESS, false, false);
        }

        public static Result outside() {
            return new Result(
                    OUTSIDE_DAVAO_CITY,
                    OUTSIDE_DAVAO_CITY,
                    OUTSIDE_DAVAO_CITY,
                    true,
                    false);
        }

        public static Result found(String barangay, String district) {
            String displayBarangay = displayName(barangay);
            String displayDistrict = displayName(district);
            String directoryBarangay = displayBarangay.isEmpty() ? UNKNOWN_BARANGAY : displayBarangay;
            String directoryDistrict = displayDistrict.isEmpty() ? UNKNOWN_DISTRICT : displayDistrict;
            String address;
            if (displayBarangay.isEmpty() && displayDistrict.isEmpty()) {
                address = UNAVAILABLE_ADDRESS;
            } else {
                address = "Brgy. " + directoryBarangay + ", " + directoryDistrict;
            }
            return new Result(directoryBarangay, directoryDistrict, address, false, true);
        }

        public String districtFolderName() {
            if (outsideDavaoCity) return OUTSIDE_DAVAO_CITY;
            return districtName == null || districtName.trim().isEmpty()
                    ? UNKNOWN_DISTRICT
                    : districtName.trim();
        }

        public String barangayFolderName() {
            if (outsideDavaoCity) return OUTSIDE_DAVAO_CITY;
            return barangayName == null || barangayName.trim().isEmpty()
                    ? UNKNOWN_BARANGAY
                    : barangayName.trim();
        }
    }

    public static final class SearchResult {
        public final double latitude;
        public final double longitude;
        public final Result address;
        public final String matchedName;
        public final boolean district;
        public final List<byte[]> geometries;
        public final double minX, maxX, minY, maxY;

        SearchResult(double latitude, double longitude, Result address,
                     String matchedName, boolean district, List<byte[]> geometries,
                     double minX, double maxX, double minY, double maxY) {
            this.latitude = latitude;
            this.longitude = longitude;
            this.address = address;
            this.matchedName = matchedName;
            this.district = district;
            this.geometries = geometries;
            this.minX = minX;
            this.maxX = maxX;
            this.minY = minY;
            this.maxY = maxY;
        }
    }

    static final class MapPolygon {
        final String name;
        final String group;
        final Path path;
        final double minX, maxX, minY, maxY;
        final double labelX, labelY;

        MapPolygon(String name, String group, Path path, double minX, double maxX,
                   double minY, double maxY, double labelX, double labelY) {
            this.name = name == null ? "" : name;
            this.group = group == null ? "" : group;
            this.path = path == null ? new Path() : path;
            this.minX = minX;
            this.maxX = maxX;
            this.minY = minY;
            this.maxY = maxY;
            this.labelX = labelX;
            this.labelY = labelY;
        }
    }

    private static final class MapPolygonBuilder {
        final String name;
        final String group;
        final Path path = new Path();
        double minX = Double.POSITIVE_INFINITY;
        double maxX = Double.NEGATIVE_INFINITY;
        double minY = Double.POSITIVE_INFINITY;
        double maxY = Double.NEGATIVE_INFINITY;

        MapPolygonBuilder(String name, String group) {
            this.name = name == null ? "" : name;
            this.group = group == null ? "" : group;
            this.path.setFillType(Path.FillType.EVEN_ODD);
        }

        void add(AreaRow row, Path next) {
            if (next != null) path.addPath(next);
            minX = Math.min(minX, row.minX);
            maxX = Math.max(maxX, row.maxX);
            minY = Math.min(minY, row.minY);
            maxY = Math.max(maxY, row.maxY);
        }

        MapPolygon build() {
            double safeMinX = Double.isFinite(minX) ? minX : 0.0;
            double safeMaxX = Double.isFinite(maxX) ? maxX : safeMinX;
            double safeMinY = Double.isFinite(minY) ? minY : 0.0;
            double safeMaxY = Double.isFinite(maxY) ? maxY : safeMinY;
            return new MapPolygon(name, group, path, safeMinX, safeMaxX, safeMinY, safeMaxY,
                    (safeMinX + safeMaxX) / 2.0, (safeMinY + safeMaxY) / 2.0);
        }
    }
}
