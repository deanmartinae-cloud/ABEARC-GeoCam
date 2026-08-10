package ph.gov.davaocity.geocamera;

import android.content.Context;
import android.location.Location;
import android.util.Log;

import java.nio.ByteBuffer;
import java.nio.ByteOrder;
import java.util.ArrayList;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.HashMap;

public final class DirectionalZoningDetector {
    public static final String TRANSPORTATION_ZONE = "Utilities, Transportation, and Services Zone";
    public static final double MAX_ACCURACY_METRES = 10.0;
    public static final double PERPENDICULAR_MIN_DEGREES = 60.0;
    public static final double PERPENDICULAR_MAX_DEGREES = 120.0;
    public static final double ACTIVATE_MIN_DEGREES = 60.0;
    public static final double ACTIVATE_MAX_DEGREES = 120.0;
    public static final long STABILITY_WINDOW_MS = 750L;
    public static final double MAX_DIRECTION_VARIATION_DEGREES = 15.0;
    public static final double MAX_REQUEST_MOVEMENT_METRES = 6.0;
    public static final long RECALCULATION_INTERVAL_MS = 350L;
    public static final double MAX_ADJACENT_ZONE_DISTANCE_METRES = 20.0;
    private static final String TAG = "DirectionalZoning";
    private static final double ROAD_EXIT_SCAN_METRES = 60.0;
    private static final double[] RAY_OFFSETS = {-10.0, -5.0, 0.0, 5.0, 10.0};
    private static final double MIN_ROAD_AXIS_CONFIDENCE = 0.55;

    private DirectionalZoningDetector() {}

    public static Result detect(Context context, Location loc, Double stableCameraAzimuth) {
        return detect(context, loc, stableCameraAzimuth, false);
    }

    public static Result detect(Context context, Location loc, Double stableCameraAzimuth,
                                boolean retainingFacingResult) {
        if (loc == null) return Result.location(ZoningLookup.UNAVAILABLE, null, Reason.LOCATION_UNAVAILABLE);
        if (!ZoningLookup.isWithinDavaoCoverage(loc.getLatitude(), loc.getLongitude())) {
            return Result.location(ZoningLookup.NOT_IN_DAVAO, null, Reason.OUTSIDE_COVERAGE);
        }
        double[] xy = ZoningLookup.project(loc.getLatitude(), loc.getLongitude());
        ZoningLookup.Feature locationFeature;
        try {
            locationFeature = ZoningLookup.findFeatureProjected(context, xy[0], xy[1]);
        } catch (Exception e) {
            Log.w(TAG, "Location zoning lookup failed.", e);
            return Result.location(ZoningLookup.UNAVAILABLE, null, Reason.DATABASE_ERROR);
        }
        if (locationFeature == null) {
            return Result.location(ZoningLookup.UNAVAILABLE, null, Reason.NO_POLYGON_FOUND);
        }
        String locationZone = locationFeature.displayName;
        if (!loc.hasAccuracy() || loc.getAccuracy() > MAX_ACCURACY_METRES) {
            return Result.location(locationZone, locationFeature, Reason.LOW_LOCATION_ACCURACY);
        }
        if (!isTransportation(locationZone)) {
            return Result.location(locationZone, locationFeature, Reason.NOT_IN_TRANSPORTATION_ZONE);
        }
        ZoningLookup.Feature roadFeature = locationFeature;
        if (stableCameraAzimuth == null) {
            return Result.location(locationZone, locationFeature, Reason.UNSTABLE_DIRECTION)
                    .withDirectionalEligibility();
        }

        try {
            List<ZoningLookup.Feature> candidates = corridorCandidates(context, xy[0], xy[1],
                    stableCameraAzimuth);
            Candidate candidate = consensusAdjacentZone(candidates, roadFeature.id, xy[0], xy[1],
                    stableCameraAzimuth);
            if (candidate == null) {
                return Result.location(locationZone, locationFeature, Reason.ADJACENT_ZONE_NOT_FOUND)
                        .withDirectionalEligibility();
            }
            Log.d(TAG, String.format(Locale.US,
                    "Facing zone=%s location=%s azimuth=%.1f distance=%.1f",
                    candidate.zoneName, locationZone, stableCameraAzimuth, candidate.distance));
            return Result.facing(candidate.zoneName, locationZone, locationFeature,
                    stableCameraAzimuth, null, null, candidate.distance,
                    candidate.votes / 5.0);
        } catch (Exception e) {
            Log.w(TAG, "Directional zoning failed.", e);
            return Result.location(locationZone, locationFeature, Reason.ADJACENT_ZONE_NOT_FOUND)
                    .withDirectionalEligibility();
        }
    }

    static boolean isPerpendicular(double angle, boolean retaining) {
        double min = retaining ? PERPENDICULAR_MIN_DEGREES : ACTIVATE_MIN_DEGREES;
        double max = retaining ? PERPENDICULAR_MAX_DEGREES : ACTIVATE_MAX_DEGREES;
        return angle >= min && angle <= max;
    }

    static boolean isRequestCurrent(long requestSequence, long currentSequence,
                                    long ageMillis, double movementMetres,
                                    Double requestedBearing, Double currentBearing) {
        if (requestSequence != currentSequence || ageMillis > 2000L
                || movementMetres > MAX_REQUEST_MOVEMENT_METRES) {
            return false;
        }
        return requestedBearing == null || (currentBearing != null
                && smallestAngleDifference(requestedBearing, currentBearing)
                <= MAX_DIRECTION_VARIATION_DEGREES);
    }

    private static List<ZoningLookup.Feature> corridorCandidates(
            Context context, double x, double y, double bearing) throws Exception {
        double minX = x, maxX = x, minY = y, maxY = y;
        double distance = ROAD_EXIT_SCAN_METRES + MAX_ADJACENT_ZONE_DISTANCE_METRES;
        for (double offset : RAY_OFFSETS) {
            double radians = Math.toRadians(bearing + offset);
            double endX = x + Math.sin(radians) * distance;
            double endY = y + Math.cos(radians) * distance;
            minX = Math.min(minX, endX); maxX = Math.max(maxX, endX);
            minY = Math.min(minY, endY); maxY = Math.max(maxY, endY);
        }
        return ZoningLookup.findFeaturesProjected(context, minX - 2, minY - 2, maxX + 2, maxY + 2);
    }

    static Candidate consensusAdjacentZone(
            List<ZoningLookup.Feature> features, long roadId, double x, double y, double bearing) {
        Map<String, Integer> votes = new HashMap<>();
        Map<String, Double> distances = new HashMap<>();
        Candidate center = null;
        for (double offset : RAY_OFFSETS) {
            Candidate candidate = firstAdjacentZone(features, roadId, x, y, bearing + offset);
            if (offset == 0.0) center = candidate;
            if (candidate == null) continue;
            Integer voteCount = votes.get(candidate.zoneName);
            Double nearestDistance = distances.get(candidate.zoneName);
            votes.put(candidate.zoneName, voteCount == null ? 1 : voteCount + 1);
            distances.put(candidate.zoneName, nearestDistance == null
                    ? candidate.distance : Math.min(nearestDistance, candidate.distance));
        }
        if (center != null) {
            return new Candidate(center.zoneName, center.distance, votes.get(center.zoneName));
        }
        String winner = null;
        int winnerVotes = 0;
        for (Map.Entry<String, Integer> entry : votes.entrySet()) {
            if (entry.getValue() > winnerVotes) {
                winner = entry.getKey();
                winnerVotes = entry.getValue();
            }
        }
        return winnerVotes < 3 ? null
                : new Candidate(winner, distances.get(winner), winnerVotes);
    }

    public static boolean isTransportation(String zone) {
        return TRANSPORTATION_ZONE.equalsIgnoreCase(ZoningNameFormatter.format(zone));
    }

    public static double smallestAngleDifference(double a, double b) {
        double diff = Math.abs(normalizeDegrees(a) - normalizeDegrees(b)) % 360.0;
        return diff > 180.0 ? 360.0 - diff : diff;
    }

    public static double normalizeDegrees(double degrees) {
        double v = degrees % 360.0;
        if (v < 0) v += 360.0;
        return v >= 360.0 - 1e-9 ? 0.0 : v;
    }

    private static Candidate firstAdjacentZone(
            List<ZoningLookup.Feature> features, long roadId, double x, double y, double bearing) {
        double sin = Math.sin(Math.toRadians(bearing));
        double cos = Math.cos(Math.toRadians(bearing));
        double maxDistance = ROAD_EXIT_SCAN_METRES + MAX_ADJACENT_ZONE_DISTANCE_METRES;
        double roadExit = 0.0;
        for (ZoningLookup.Feature feature : features) {
            if (feature.id == roadId) {
                roadExit = nearestRayIntersectionDistance(feature.geometry, x, y, sin, cos);
                break;
            }
        }
        if (roadExit > ROAD_EXIT_SCAN_METRES) return null;

        Candidate nearest = null;
        for (ZoningLookup.Feature feature : features) {
            if (feature.id == roadId || isTransportation(feature.displayName)) continue;
            double entry = firstRayIntersectionDistance(
                    feature.geometry, x, y, sin, cos, maxDistance);
            if (!Double.isFinite(entry)) continue;
            if (entry < roadExit) {
                if (!ZoningGeometry.contains(feature.geometry,
                        x + sin * (roadExit + 0.01), y + cos * (roadExit + 0.01))) continue;
                entry = roadExit;
            }
            double beyondRoad = entry - roadExit;
            if (beyondRoad > MAX_ADJACENT_ZONE_DISTANCE_METRES) continue;
            if (nearest == null || beyondRoad < nearest.distance) {
                nearest = new Candidate(
                        ZoningNameFormatter.format(feature.displayName), beyondRoad, 1);
            }
        }
        return nearest;
    }

    private static double firstRayIntersectionDistance(byte[] geometry, double x, double y,
                                                       double dx, double dy, double maxDistance) {
        if (ZoningGeometry.contains(geometry, x, y)) return 0.0;
        double nearest = Double.POSITIVE_INFINITY;
        for (Segment segment : readSegments(geometry)) {
            double distance = segment.rayIntersectionDistance(x, y, dx, dy);
            if (distance >= 0.0 && distance <= maxDistance) nearest = Math.min(nearest, distance);
        }
        return nearest;
    }

    private static double nearestRayIntersectionDistance(byte[] geometry, double x, double y,
                                                         double dx, double dy) {
        double nearest = Double.POSITIVE_INFINITY;
        for (Segment segment : readSegments(geometry)) {
            double distance = segment.rayIntersectionDistance(x, y, dx, dy);
            if (distance > 0.01) nearest = Math.min(nearest, distance);
        }
        return Double.isFinite(nearest) ? nearest : 0.0;
    }

    static RoadAxis localRoadAxis(byte[] geometry, double px, double py) {
        List<Segment> segments = readSegments(geometry);
        if (segments.isEmpty()) return null;
        double nearest = Double.MAX_VALUE;
        for (Segment s : segments) nearest = Math.min(nearest, s.distanceTo(px, py));
        double maxDistance = Math.max(8.0, nearest + 20.0);
        double sx = 0.0;
        double sy = 0.0;
        double total = 0.0;
        for (Segment s : segments) {
            double d = s.distanceTo(px, py);
            if (d > maxDistance || s.length() < 2.0) continue;
            double bearing = s.bearing();
            double radians = Math.toRadians(bearing * 2.0);
            double weight = s.length() / Math.max(1.0, d);
            sx += Math.sin(radians) * weight;
            sy += Math.cos(radians) * weight;
            total += weight;
        }
        if (total == 0.0) return null;
        double confidence = Math.hypot(sx, sy) / total;
        return new RoadAxis(normalizeDegrees(Math.toDegrees(Math.atan2(sx, sy)) / 2.0), confidence);
    }

    static double distanceToGeometry(byte[] geometry, double x, double y) {
        double nearest = Double.MAX_VALUE;
        for (Segment segment : readSegments(geometry)) {
            nearest = Math.min(nearest, segment.distanceTo(x, y));
        }
        return nearest;
    }

    private static List<Segment> readSegments(byte[] encoded) {
        List<Segment> out = new ArrayList<>();
        if (encoded == null || encoded.length < 8) return out;
        ByteBuffer b = ByteBuffer.wrap(encoded).order(ByteOrder.LITTLE_ENDIAN);
        if (b.getInt() != 0x3142445A) return out;
        int rings = b.getInt();
        for (int r = 0; r < rings; r++) {
            if (b.remaining() < 4) return out;
            int count = b.getInt();
            if (count < 2 || b.remaining() < count * 16L) return out;
            double firstX = b.getDouble();
            double firstY = b.getDouble();
            double prevX = firstX;
            double prevY = firstY;
            for (int i = 1; i < count; i++) {
                double x = b.getDouble();
                double y = b.getDouble();
                out.add(new Segment(prevX, prevY, x, y));
                prevX = x;
                prevY = y;
            }
            out.add(new Segment(prevX, prevY, firstX, firstY));
        }
        return out;
    }

    static final class Candidate {
        final String zoneName;
        final double distance;
        final int votes;
        Candidate(String zoneName, double distance, int votes) {
            this.zoneName = zoneName;
            this.distance = distance;
            this.votes = votes;
        }
    }

    static final class RoadAxis {
        final double directionDegrees;
        final double confidence;
        RoadAxis(double directionDegrees, double confidence) {
            this.directionDegrees = directionDegrees;
            this.confidence = confidence;
        }
    }

    private static final class Segment {
        final double ax, ay, bx, by;
        Segment(double ax, double ay, double bx, double by) {
            this.ax = ax; this.ay = ay; this.bx = bx; this.by = by;
        }
        double length() { return Math.hypot(bx - ax, by - ay); }
        double bearing() { return normalizeDegrees(Math.toDegrees(Math.atan2(bx - ax, by - ay))); }
        double distanceTo(double px, double py) {
            double dx = bx - ax;
            double dy = by - ay;
            double len2 = dx * dx + dy * dy;
            if (len2 == 0.0) return Math.hypot(px - ax, py - ay);
            double t = Math.max(0.0, Math.min(1.0, ((px - ax) * dx + (py - ay) * dy) / len2));
            return Math.hypot(px - (ax + t * dx), py - (ay + t * dy));
        }
        double rayIntersectionDistance(double px, double py, double dx, double dy) {
            double sx = bx - ax;
            double sy = by - ay;
            double cross = dx * sy - dy * sx;
            if (Math.abs(cross) < 1e-9) return -1.0;
            double qx = ax - px;
            double qy = ay - py;
            double distance = (qx * sy - qy * sx) / cross;
            double segmentPosition = (qx * dy - qy * dx) / cross;
            return distance >= 0.0 && segmentPosition >= 0.0 && segmentPosition <= 1.0
                    ? distance : -1.0;
        }
    }

    public enum Mode { LOCATION_BASED, FACING_ZONE }
    public enum Reason {
        NORMAL_LOCATION_ZONING,
        FACING_ZONE_DETECTED,
        NOT_IN_TRANSPORTATION_ZONE,
        FACING_ALONG_ROAD,
        LOW_LOCATION_ACCURACY,
        UNSTABLE_DIRECTION,
        ROAD_DIRECTION_UNAVAILABLE,
        ADJACENT_ZONE_NOT_FOUND,
        LOCATION_UNAVAILABLE,
        ZONING_UNAVAILABLE,
        OUTSIDE_COVERAGE,
        NO_POLYGON_FOUND,
        DATABASE_ERROR
    }

    public static final class Result {
        public final String displayedZoningName;
        public final String locationZoningName;
        public final String facingZoningName;
        public final Mode mode;
        public final Double cameraAzimuthDegrees;
        public final Double localRoadDirectionDegrees;
        public final Double angleFromRoadDegrees;
        public final Double distanceToFacingZoneMetres;
        public final boolean reliable;
        public final boolean directionalLocationEligible;
        public final double directionalZoningConfidence;
        public final Reason reason;
        public final ZoningLookup.Feature locationFeature;

        private Result(String displayedZoningName, String locationZoningName,
                       String facingZoningName, Mode mode, Double cameraAzimuthDegrees,
                       Double localRoadDirectionDegrees, Double angleFromRoadDegrees,
                       Double distanceToFacingZoneMetres, boolean reliable,
                       boolean directionalLocationEligible,
                       double directionalZoningConfidence, Reason reason,
                       ZoningLookup.Feature locationFeature) {
            this.displayedZoningName = displayedZoningName;
            this.locationZoningName = locationZoningName;
            this.facingZoningName = facingZoningName;
            this.mode = mode;
            this.cameraAzimuthDegrees = cameraAzimuthDegrees;
            this.localRoadDirectionDegrees = localRoadDirectionDegrees;
            this.angleFromRoadDegrees = angleFromRoadDegrees;
            this.distanceToFacingZoneMetres = distanceToFacingZoneMetres;
            this.reliable = reliable;
            this.directionalLocationEligible = directionalLocationEligible;
            this.directionalZoningConfidence = directionalZoningConfidence;
            this.reason = reason;
            this.locationFeature = locationFeature;
        }

        static Result location(String zone, ZoningLookup.Feature feature, Reason reason) {
            String name = ZoningNameFormatter.format(zone);
            return new Result(name, name, null, Mode.LOCATION_BASED, null, null,
                    null, null, false, false, 0.0, reason, feature);
        }

        Result withAngles(double camera, double road, double angle) {
            return new Result(displayedZoningName, locationZoningName, facingZoningName,
                    mode, camera, road, angle, distanceToFacingZoneMetres, reliable,
                    directionalLocationEligible, directionalZoningConfidence, reason, locationFeature);
        }

        Result withDirectionalEligibility() {
            return new Result(displayedZoningName, locationZoningName, facingZoningName,
                    mode, cameraAzimuthDegrees, localRoadDirectionDegrees, angleFromRoadDegrees,
                    distanceToFacingZoneMetres, reliable, true, directionalZoningConfidence,
                    reason, locationFeature);
        }

        Result withoutFacing(Reason newReason) {
            return location(locationZoningName, locationFeature, newReason)
                    .withDirectionalEligibility();
        }

        static Result facing(String facingZone, String locationZone,
                             ZoningLookup.Feature locationFeature, double camera,
                             Double road, Double angle, double distance, double confidence) {
            String facing = ZoningNameFormatter.format(facingZone);
            String location = ZoningNameFormatter.format(locationZone);
            return new Result(facing, location, facing, Mode.FACING_ZONE, camera,
                    road, angle, distance, true, true, confidence,
                    Reason.FACING_ZONE_DETECTED, locationFeature);
        }

        static Result restored(String locationZone, String facingZone,
                               boolean reliable, double confidence) {
            if (reliable && facingZone != null && !facingZone.trim().isEmpty()) {
                return facing(facingZone, locationZone, null, 0.0, null, null, 0.0, confidence);
            }
            return location(locationZone, null, Reason.NORMAL_LOCATION_ZONING);
        }

        public String stampZoningText() {
            if (mode == Mode.FACING_ZONE && reliable) {
                return "Facing Zoning: " + facingZoningName;
            }
            return "Zoning: " + displayedZoningName;
        }

        public String metadataZoningText() {
            if (mode == Mode.FACING_ZONE && reliable) {
                return "Facing Zoning: " + facingZoningName
                        + "\nLocation Zoning: " + locationZoningName;
            }
            return "Zoning: " + displayedZoningName;
        }
    }
}
