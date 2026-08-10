package ph.gov.davaocity.geocamera;

import android.content.Context;
import android.content.SharedPreferences;
import android.database.Cursor;
import android.database.sqlite.SQLiteDatabase;
import android.database.sqlite.SQLiteException;
import android.util.Log;

import java.io.ByteArrayOutputStream;
import java.io.File;
import java.io.FileOutputStream;
import java.io.InputStream;
import java.nio.ByteBuffer;
import java.nio.ByteOrder;
import java.util.ArrayList;
import java.util.List;
import java.util.LinkedHashMap;
import java.util.Locale;
import java.util.Map;
import java.util.zip.GZIPInputStream;

public class ZoningLookup {
    public static final String NOT_IN_DAVAO = "Not in Davao City";
    public static final String UNAVAILABLE = "Zoning unavailable";
    private static final String TAG = "ZoningLookup";
    private static final String DB_NAME = "zones.db";
    private static final String DB_ASSET_NAME = "zones.dbz";
    private static final String DB_PREFS = "zoning_database";
    private static final String DB_VERSION_KEY = "asset_version";
    private static final int DB_VERSION = 5;
    private static final long MIN_DATABASE_SIZE = 1024L * 1024L;
    private static final int GEOMETRY_READ_CHUNK_SIZE = 256 * 1024;
    private static final int SINGLE_QUERY_GEOMETRY_LIMIT = 2 * 1024 * 1024;
    private static final int MAX_GEOMETRY_SIZE = 64 * 1024 * 1024;
    private static final int GEOMETRY_MAGIC = 0x3142445A; // ZDB1, little-endian.
    private static final double MIN_DAVAO_LATITUDE = 6.95;
    private static final double MAX_DAVAO_LATITUDE = 7.59;
    private static final double MIN_DAVAO_LONGITUDE = 125.20;
    private static final double MAX_DAVAO_LONGITUDE = 125.69;
    private static SQLiteDatabase database;
    private static final long GEOMETRY_CACHE_LIMIT_BYTES = 32L * 1024L * 1024L;
    private static final Map<Long, byte[]> geometryCache =
            new LinkedHashMap<Long, byte[]>(256, 0.75f, true);
    private static long geometryCacheBytes;

    public static boolean shouldRefresh(android.location.Location lastLookupLocation, android.location.Location newLocation) {
        if (newLocation == null) return false;
        if (lastLookupLocation == null) return true;
        return lastLookupLocation.distanceTo(newLocation) >= 10f;
    }

    public static String lookup(Context context, double latitude, double longitude) {
        if (!isWithinDavaoCoverage(latitude, longitude)) return NOT_IN_DAVAO;
        try {
            double[] xy = wgs84ToPrs92ZoneV(latitude, longitude);
            Feature feature = findFeatureProjected(context, xy[0], xy[1]);
            return feature == null ? NOT_IN_DAVAO : feature.displayName;
        } catch (Exception e) {
            Log.e(TAG, "Zoning lookup failed.", e);
            return UNAVAILABLE;
        }
    }

    public static Feature findFeature(Context context, double latitude, double longitude) {
        if (!isWithinDavaoCoverage(latitude, longitude)) return null;
        try {
            double[] xy = wgs84ToPrs92ZoneV(latitude, longitude);
            return findFeatureProjected(context, xy[0], xy[1]);
        } catch (Exception e) {
            Log.e(TAG, "Zoning lookup failed.", e);
            return null;
        }
    }

    public static Feature findFeatureProjected(Context context, double x, double y) throws Exception {
        SQLiteDatabase db = getDatabase(context.getApplicationContext());
        for (ZoneCandidate candidate : queryCandidates(db, x, y)) {
            byte[] geometry = readGeometryCached(db, candidate.id, candidate.geometrySize);
            if (containsPoint(geometry, x, y)) {
                String raw = !candidate.zoneClass.isEmpty() ? candidate.zoneClass
                        : (!candidate.landUseDescription.isEmpty()
                        ? candidate.landUseDescription
                        : candidate.zoneCode);
                return new Feature(candidate.id, candidate.zoneCode, raw,
                        ZoningNameFormatter.format(raw), geometry);
            }
        }
        return null;
    }

    static List<Feature> findFeaturesProjected(
            Context context, double minX, double minY, double maxX, double maxY) throws Exception {
        SQLiteDatabase db = getDatabase(context.getApplicationContext());
        List<Feature> features = new ArrayList<>();
        for (ZoneCandidate candidate : queryCandidates(db, minX, minY, maxX, maxY)) {
            byte[] geometry = readGeometryCached(db, candidate.id, candidate.geometrySize);
            String raw = !candidate.zoneClass.isEmpty() ? candidate.zoneClass
                    : (!candidate.landUseDescription.isEmpty()
                    ? candidate.landUseDescription : candidate.zoneCode);
            features.add(new Feature(candidate.id, candidate.zoneCode, raw,
                    ZoningNameFormatter.format(raw), geometry));
        }
        return features;
    }

    static List<Feature> findDrawableFeaturesProjected(
            Context context, double minX, double minY, double maxX, double maxY) throws Exception {
        SQLiteDatabase db = getDatabase(context.getApplicationContext());
        List<Feature> features = new ArrayList<>();
        for (ZoneDrawCandidate candidate : queryDrawCandidates(db, minX, minY, maxX, maxY)) {
            byte[] geometry = readGeometryCached(db, candidate.id, candidate.geometrySize);
            String raw = !candidate.zoneClass.isEmpty() ? candidate.zoneClass
                    : (!candidate.landUseDescription.isEmpty()
                    ? candidate.landUseDescription : candidate.zoneCode);
            features.add(new Feature(candidate.id, candidate.zoneCode, raw,
                    ZoningNameFormatter.format(raw), geometry,
                    candidate.minX, candidate.minY, candidate.maxX, candidate.maxY,
                    candidate.vertexCount));
        }
        return features;
    }

    public static SearchResult search(Context context, String text) {
        String query = normalizeSearchName(text);
        if (query.isEmpty()) return null;
        try {
            SQLiteDatabase db = getDatabase(context.getApplicationContext());
            ZoneSearchCandidate best = null;
            double bestScore = Double.MAX_VALUE;
            try (Cursor cursor = db.rawQuery(
                    "SELECT _id, zone_class, lu_desc, zone_code, minx, maxx, miny, maxy, "
                            + "length(geometry) FROM zones",
                    null)) {
                while (cursor.moveToNext()) {
                    ZoneSearchCandidate candidate = new ZoneSearchCandidate(
                            cursor.getLong(0), clean(cursor.getString(1)),
                            clean(cursor.getString(2)), clean(cursor.getString(3)),
                            cursor.getDouble(4), cursor.getDouble(5),
                            cursor.getDouble(6), cursor.getDouble(7),
                            cursor.getInt(8));
                    double score = zoneSearchScore(query, candidate);
                    if (score < bestScore) {
                        bestScore = score;
                        best = candidate;
                    }
                }
            }
            if (best == null || bestScore > 0.58) return null;
            byte[] geometry = readGeometryCached(db, best.id, best.geometrySize);
            double[] point = interiorPoint(geometry, best.minX, best.maxX, best.minY, best.maxY);
            double[] latLon = AdminBoundaryLookup.prs92ToWgs84(point[0], point[1]);
            String raw = !best.zoneClass.isEmpty() ? best.zoneClass
                    : (!best.landUseDescription.isEmpty() ? best.landUseDescription : best.zoneCode);
            return new SearchResult(latLon[0], latLon[1],
                    best.zoneCode, ZoningNameFormatter.format(raw));
        } catch (Exception e) {
            Log.e(TAG, "Zone search failed.", e);
            return null;
        }
    }

    static Feature findFeatureProjected(List<Feature> features, double x, double y) {
        if (features == null) return null;
        for (Feature feature : features) {
            if (containsPoint(feature.geometry, x, y)) return feature;
        }
        return null;
    }

    public static double[] project(double latitude, double longitude) {
        return wgs84ToPrs92ZoneV(latitude, longitude);
    }

    private static List<ZoneCandidate> queryCandidates(SQLiteDatabase db, double x, double y) {
        String rtreeSql = "SELECT z._id, z.zone_class, z.lu_desc, z.zone_code, "
                + "length(z.geometry) "
                + "FROM zone_rtree r JOIN zones z ON z._id=r._id "
                + "WHERE r.minx<=? AND r.maxx>=? AND r.miny<=? AND r.maxy>=? "
                + "AND z.minx<=? AND z.maxx>=? AND z.miny<=? AND z.maxy>=? "
                + "ORDER BY z._id";
        String[] rtreeArgs = new String[]{
                d(x), d(x), d(y), d(y), d(x), d(x), d(y), d(y)
        };
        try {
            return readCandidates(db, rtreeSql, rtreeArgs);
        } catch (SQLiteException e) {
            Log.w(TAG, "RTree lookup unavailable; using zoning bounding boxes.", e);
            String bboxSql = "SELECT _id, zone_class, lu_desc, zone_code, "
                    + "length(geometry) FROM zones "
                    + "WHERE minx<=? AND maxx>=? AND miny<=? AND maxy>=? ORDER BY _id";
            String[] bboxArgs = new String[]{d(x), d(x), d(y), d(y)};
            return readCandidates(db, bboxSql, bboxArgs);
        }
    }

    private static List<ZoneCandidate> queryCandidates(
            SQLiteDatabase db, double minX, double minY, double maxX, double maxY) {
        String sql = "SELECT DISTINCT z._id, z.zone_class, z.lu_desc, z.zone_code, "
                + "length(z.geometry) FROM zone_rtree r JOIN zones z ON z._id=r._id "
                + "WHERE r.maxx>=? AND r.minx<=? AND r.maxy>=? AND r.miny<=? ORDER BY z._id";
        String[] args = new String[]{d(minX), d(maxX), d(minY), d(maxY)};
        try {
            return readCandidates(db, sql, args);
        } catch (SQLiteException e) {
            Log.w(TAG, "RTree corridor lookup unavailable; using zoning bounding boxes.", e);
            return readCandidates(db,
                    "SELECT _id, zone_class, lu_desc, zone_code, length(geometry) FROM zones "
                            + "WHERE maxx>=? AND minx<=? AND maxy>=? AND miny<=? ORDER BY _id",
                    args);
        }
    }

    private static List<ZoneDrawCandidate> queryDrawCandidates(
            SQLiteDatabase db, double minX, double minY, double maxX, double maxY) {
        String sql = "SELECT DISTINCT z._id, z.zone_class, z.lu_desc, z.zone_code, "
                + "z.minx, z.maxx, z.miny, z.maxy, z.vertex_count, length(z.geometry) "
                + "FROM zone_rtree r JOIN zones z ON z._id=r._id "
                + "WHERE r.maxx>=? AND r.minx<=? AND r.maxy>=? AND r.miny<=? ORDER BY z._id";
        String[] args = new String[]{d(minX), d(maxX), d(minY), d(maxY)};
        try {
            return readDrawCandidates(db, sql, args);
        } catch (SQLiteException e) {
            Log.w(TAG, "RTree drawable lookup unavailable; using zoning bounding boxes.", e);
            return readDrawCandidates(db,
                    "SELECT _id, zone_class, lu_desc, zone_code, minx, maxx, miny, maxy, "
                            + "vertex_count, length(geometry) FROM zones "
                            + "WHERE maxx>=? AND minx<=? AND maxy>=? AND miny<=? ORDER BY _id",
                    args);
        }
    }

    private static List<ZoneDrawCandidate> readDrawCandidates(
            SQLiteDatabase db, String sql, String[] args) {
        List<ZoneDrawCandidate> candidates = new ArrayList<>();
        try (Cursor cursor = db.rawQuery(sql, args)) {
            while (cursor.moveToNext()) {
                candidates.add(new ZoneDrawCandidate(
                        cursor.getLong(0),
                        clean(cursor.getString(1)),
                        clean(cursor.getString(2)),
                        clean(cursor.getString(3)),
                        cursor.getDouble(4),
                        cursor.getDouble(5),
                        cursor.getDouble(6),
                        cursor.getDouble(7),
                        cursor.getInt(8),
                        cursor.getInt(9)
                ));
            }
        }
        return candidates;
    }

    private static List<ZoneCandidate> readCandidates(
            SQLiteDatabase db, String sql, String[] args) {
        List<ZoneCandidate> candidates = new ArrayList<>();
        try (Cursor cursor = db.rawQuery(sql, args)) {
            while (cursor.moveToNext()) {
                candidates.add(new ZoneCandidate(
                        cursor.getLong(0),
                        clean(cursor.getString(1)),
                        clean(cursor.getString(2)),
                        clean(cursor.getString(3)),
                        cursor.getInt(4)
                ));
            }
        }
        return candidates;
    }

    private static byte[] readGeometry(SQLiteDatabase db, long id, int geometrySize) {
        if (geometrySize < 8 || geometrySize > MAX_GEOMETRY_SIZE) {
            throw new IllegalStateException("Invalid zoning geometry size: " + geometrySize);
        }
        if (geometrySize <= SINGLE_QUERY_GEOMETRY_LIMIT) {
            try (Cursor cursor = db.rawQuery(
                    "SELECT geometry FROM zones WHERE _id=?",
                    new String[]{Long.toString(id)})) {
                if (!cursor.moveToFirst()) {
                    throw new IllegalStateException("Missing zoning geometry: " + id);
                }
                byte[] geometry = cursor.getBlob(0);
                if (geometry == null || geometry.length != geometrySize) {
                    throw new IllegalStateException("Unexpected zoning geometry length: " + id);
                }
                return geometry;
            }
        }
        ByteArrayOutputStream output = new ByteArrayOutputStream(geometrySize);
        int offset = 1; // SQLite substr() uses one-based offsets.
        while (output.size() < geometrySize) {
            int requested = Math.min(GEOMETRY_READ_CHUNK_SIZE, geometrySize - output.size());
            String[] args = new String[]{
                    Integer.toString(offset),
                    Integer.toString(requested),
                    Long.toString(id)
            };
            try (Cursor cursor = db.rawQuery(
                    "SELECT substr(geometry, ?, ?) FROM zones WHERE _id=?", args)) {
                if (!cursor.moveToFirst()) {
                    throw new IllegalStateException("Missing zoning geometry: " + id);
                }
                byte[] chunk = cursor.getBlob(0);
                if (chunk == null || chunk.length == 0) {
                    throw new IllegalStateException("Incomplete zoning geometry: " + id);
                }
                output.write(chunk, 0, chunk.length);
                offset += chunk.length;
            }
        }
        byte[] geometry = output.toByteArray();
        if (geometry.length != geometrySize) {
            throw new IllegalStateException("Unexpected zoning geometry length: " + id);
        }
        return geometry;
    }

    private static byte[] readGeometryCached(SQLiteDatabase db, long id, int geometrySize) {
        synchronized (geometryCache) {
            byte[] cached = geometryCache.get(id);
            if (cached != null) return cached;
        }
        byte[] geometry = readGeometry(db, id, geometrySize);
        synchronized (geometryCache) {
            if (geometry.length <= GEOMETRY_CACHE_LIMIT_BYTES / 4) {
                byte[] previous = geometryCache.put(id, geometry);
                if (previous != null) geometryCacheBytes -= previous.length;
                geometryCacheBytes += geometry.length;
                trimGeometryCacheLocked();
            }
        }
        return geometry;
    }

    private static void trimGeometryCacheLocked() {
        while (geometryCacheBytes > GEOMETRY_CACHE_LIMIT_BYTES && !geometryCache.isEmpty()) {
            Map.Entry<Long, byte[]> eldest = geometryCache.entrySet().iterator().next();
            byte[] removed = eldest.getValue();
            geometryCacheBytes -= removed == null ? 0 : removed.length;
            geometryCache.remove(eldest.getKey());
        }
    }

    private static synchronized SQLiteDatabase getDatabase(Context context) throws Exception {
        if (database != null && database.isOpen()) return database;
        File dbDir = context.getDatabasePath(DB_NAME).getParentFile();
        if (dbDir != null && !dbDir.exists() && !dbDir.mkdirs()) {
            throw new IllegalStateException("Unable to create zoning database directory.");
        }
        File dbFile = context.getDatabasePath(DB_NAME);
        SharedPreferences dbPrefs = context.getSharedPreferences(DB_PREFS, Context.MODE_PRIVATE);
        boolean installRequired = !dbFile.exists()
                || dbFile.length() < MIN_DATABASE_SIZE
                || dbPrefs.getInt(DB_VERSION_KEY, 0) != DB_VERSION;
        if (installRequired) {
            copyCompressedAsset(context, dbFile);
        }

        try {
            database = openAndValidate(dbFile);
        } catch (Exception firstFailure) {
            Log.w(TAG, "Replacing an invalid installed zoning database.", firstFailure);
            closeDatabase();
            try {
                copyCompressedAsset(context, dbFile);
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
                dbFile.getAbsolutePath(), null,
                SQLiteDatabase.OPEN_READONLY | SQLiteDatabase.NO_LOCALIZED_COLLATORS);
        try {
            try (Cursor cursor = db.rawQuery(
                    "SELECT value FROM metadata WHERE key='schema_version'", null)) {
                if (!cursor.moveToFirst() || !"2".equals(cursor.getString(0))) {
                    throw new IllegalStateException("Unsupported zoning database schema.");
                }
            }
            try (Cursor cursor = db.rawQuery(
                    "SELECT substr(geometry, 1, 8) FROM zones LIMIT 1", null)) {
                if (!cursor.moveToFirst()) {
                    throw new IllegalStateException("Zoning database contains no geometry.");
                }
                byte[] geometry = cursor.getBlob(0);
                if (geometry == null || geometry.length < 8
                        || ByteBuffer.wrap(geometry).order(ByteOrder.LITTLE_ENDIAN).getInt()
                        != GEOMETRY_MAGIC) {
                    throw new IllegalStateException("Invalid zoning geometry encoding.");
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
        synchronized (geometryCache) {
            geometryCache.clear();
            geometryCacheBytes = 0;
        }
    }

    private static void copyCompressedAsset(Context context, File outFile) throws Exception {
        File tempFile = new File(outFile.getParentFile(), outFile.getName() + ".tmp");
        if (tempFile.exists() && !tempFile.delete()) {
            throw new IllegalStateException("Unable to replace temporary zoning database.");
        }
        try (InputStream asset = context.getAssets().open(DB_ASSET_NAME);
             GZIPInputStream is = new GZIPInputStream(asset, 1024 * 128);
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
            throw new IllegalStateException("Copied zoning database is incomplete.");
        }
        if (outFile.exists() && !outFile.delete()) {
            tempFile.delete();
            throw new IllegalStateException("Unable to replace zoning database.");
        }
        if (!tempFile.renameTo(outFile)) {
            tempFile.delete();
            throw new IllegalStateException("Unable to install zoning database.");
        }
    }

    private static String d(double v) { return Double.toString(v); }

    static boolean isWithinDavaoCoverage(double latitude, double longitude) {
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

    private static double zoneSearchScore(String query, ZoneSearchCandidate candidate) {
        double code = AdminBoundaryLookup.fuzzyScore(query, normalizeSearchName(candidate.zoneCode));
        double zoneClass = AdminBoundaryLookup.fuzzyScore(query, normalizeSearchName(candidate.zoneClass));
        double description = AdminBoundaryLookup.fuzzyScore(
                query, normalizeSearchName(candidate.landUseDescription));
        return Math.min(code * 0.8, Math.min(zoneClass, description + 0.05));
    }

    private static String normalizeSearchName(String value) {
        if (value == null) return "";
        return value.toLowerCase(Locale.US)
                .replaceAll("\\b(?:zone|zoning|land|use)\\b", " ")
                .replaceAll("[^a-z0-9]+", " ")
                .trim().replaceAll("\\s+", " ");
    }

    private static double[] interiorPoint(byte[] geometry, double minX, double maxX,
                                          double minY, double maxY) {
        double centerX = (minX + maxX) / 2.0;
        double centerY = (minY + maxY) / 2.0;
        if (containsPoint(geometry, centerX, centerY)) return new double[]{centerX, centerY};
        for (int grid = 1; grid <= 9; grid++) {
            double fraction = grid / 10.0;
            for (int xIndex = 1; xIndex <= 9; xIndex++) {
                double x = minX + (maxX - minX) * xIndex / 10.0;
                double y = minY + (maxY - minY) * fraction;
                if (containsPoint(geometry, x, y)) return new double[]{x, y};
            }
        }
        return new double[]{centerX, centerY};
    }

    static boolean containsPoint(byte[] encoded, double px, double py) {
        return ZoningGeometry.contains(encoded, px, py);
    }

    private static final class ZoneCandidate {
        final long id;
        final String zoneClass;
        final String landUseDescription;
        final String zoneCode;
        final int geometrySize;

        ZoneCandidate(
                long id,
                String zoneClass,
                String landUseDescription,
                String zoneCode,
                int geometrySize) {
            this.id = id;
            this.zoneClass = zoneClass;
            this.landUseDescription = landUseDescription;
            this.zoneCode = zoneCode;
            this.geometrySize = geometrySize;
        }
    }

    private static final class ZoneSearchCandidate {
        final long id;
        final String zoneClass;
        final String landUseDescription;
        final String zoneCode;
        final double minX, maxX, minY, maxY;
        final int geometrySize;

        ZoneSearchCandidate(long id, String zoneClass, String landUseDescription,
                            String zoneCode, double minX, double maxX,
                            double minY, double maxY, int geometrySize) {
            this.id = id;
            this.zoneClass = zoneClass;
            this.landUseDescription = landUseDescription;
            this.zoneCode = zoneCode;
            this.minX = minX;
            this.maxX = maxX;
            this.minY = minY;
            this.maxY = maxY;
            this.geometrySize = geometrySize;
        }
    }

    public static final class Feature {
        public final long id;
        public final String zoneCode;
        public final String rawName;
        public final String displayName;
        public final byte[] geometry;
        public final double minX, minY, maxX, maxY;
        public final int vertexCount;

        Feature(long id, String zoneCode, String rawName, String displayName, byte[] geometry) {
            this(id, zoneCode, rawName, displayName, geometry,
                    Double.NaN, Double.NaN, Double.NaN, Double.NaN, 0);
        }

        Feature(long id, String zoneCode, String rawName, String displayName, byte[] geometry,
                double minX, double minY, double maxX, double maxY, int vertexCount) {
            this.id = id;
            this.zoneCode = zoneCode == null ? "" : zoneCode;
            this.rawName = rawName == null ? "" : rawName;
            this.displayName = displayName == null ? UNAVAILABLE : displayName;
            this.geometry = geometry;
            this.minX = minX;
            this.minY = minY;
            this.maxX = maxX;
            this.maxY = maxY;
            this.vertexCount = vertexCount;
        }

        boolean hasBounds() {
            return Double.isFinite(minX) && Double.isFinite(minY)
                    && Double.isFinite(maxX) && Double.isFinite(maxY);
        }
    }

    private static final class ZoneDrawCandidate {
        final long id;
        final String zoneClass;
        final String landUseDescription;
        final String zoneCode;
        final double minX, maxX, minY, maxY;
        final int vertexCount;
        final int geometrySize;

        ZoneDrawCandidate(long id, String zoneClass, String landUseDescription,
                          String zoneCode, double minX, double maxX,
                          double minY, double maxY, int vertexCount, int geometrySize) {
            this.id = id;
            this.zoneClass = zoneClass;
            this.landUseDescription = landUseDescription;
            this.zoneCode = zoneCode;
            this.minX = minX;
            this.maxX = maxX;
            this.minY = minY;
            this.maxY = maxY;
            this.vertexCount = vertexCount;
            this.geometrySize = geometrySize;
        }
    }

    public static final class SearchResult {
        public final double latitude;
        public final double longitude;
        public final String zoneCode;
        public final String zoneName;

        SearchResult(double latitude, double longitude, String zoneCode, String zoneName) {
            this.latitude = latitude;
            this.longitude = longitude;
            this.zoneCode = zoneCode == null ? "" : zoneCode;
            this.zoneName = zoneName == null ? UNAVAILABLE : zoneName;
        }
    }

    // Fast local approximation of EPSG:3125 (PRS92 / Philippines Zone V).
    // It uses the Clarke 1866 Transverse Mercator parameters and a Davao-area datum correction
    // equivalent to the standard PRS92 <-> WGS84 transform within a few meters for city field use.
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
        // Davao-area WGS84 -> PRS92 correction derived from EPSG:15708 transformation.
        x -= 169.5;
        y += 96.0;
        return new double[]{x, y};
    }
}
