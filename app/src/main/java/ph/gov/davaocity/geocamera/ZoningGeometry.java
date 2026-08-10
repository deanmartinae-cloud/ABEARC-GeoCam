package ph.gov.davaocity.geocamera;

import java.nio.ByteBuffer;
import java.nio.ByteOrder;
import java.util.ArrayList;
import java.util.Arrays;
import java.util.Collections;
import java.util.List;

final class ZoningGeometry {
    private static final int MAGIC = 0x3142445A;

    private ZoningGeometry() {}

    static List<double[]> decode(byte[] encoded) {
        if (encoded == null || encoded.length < 8) return Collections.emptyList();
        ByteBuffer buffer = ByteBuffer.wrap(encoded).order(ByteOrder.LITTLE_ENDIAN);
        if (buffer.getInt() != MAGIC) return Collections.emptyList();
        int ringCount = buffer.getInt();
        List<double[]> rings = new ArrayList<>(Math.max(0, ringCount));
        for (int ring = 0; ring < ringCount; ring++) {
            if (buffer.remaining() < 4) return Collections.emptyList();
            int pointCount = buffer.getInt();
            if (pointCount < 3 || buffer.remaining() < pointCount * 16L) {
                return Collections.emptyList();
            }
            double[] points = new double[pointCount * 2];
            for (int i = 0; i < points.length; i++) points[i] = buffer.getDouble();
            rings.add(points);
        }
        return rings;
    }

    static boolean contains(byte[] encoded, double x, double y) {
        if (encoded == null || encoded.length < 8) return false;
        ByteBuffer buffer = ByteBuffer.wrap(encoded).order(ByteOrder.LITTLE_ENDIAN);
        if (buffer.getInt() != MAGIC) return false;
        int ringCount = buffer.getInt();
        boolean inside = false;
        for (int ring = 0; ring < ringCount; ring++) {
            if (buffer.remaining() < 4) return false;
            int pointCount = buffer.getInt();
            if (pointCount < 3 || buffer.remaining() < pointCount * 16L) return false;
            if (containsRing(buffer, pointCount, x, y)) inside = !inside;
        }
        return inside;
    }

    static boolean contains(List<double[]> rings, double x, double y) {
        boolean inside = false;
        for (double[] ring : rings) if (containsRing(ring, x, y)) inside = !inside;
        return inside;
    }

    static double[] bounds(List<double[]> rings) {
        double minX = Double.MAX_VALUE, minY = Double.MAX_VALUE;
        double maxX = -Double.MAX_VALUE, maxY = -Double.MAX_VALUE;
        for (double[] ring : rings) {
            for (int i = 0; i + 1 < ring.length; i += 2) {
                minX = Math.min(minX, ring[i]); maxX = Math.max(maxX, ring[i]);
                minY = Math.min(minY, ring[i + 1]); maxY = Math.max(maxY, ring[i + 1]);
            }
        }
        return minX == Double.MAX_VALUE ? null : new double[]{minX, minY, maxX, maxY};
    }

    static double[] nearestBoundaryPoint(List<double[]> rings, double px, double py) {
        double nearestX = Double.NaN, nearestY = Double.NaN, nearestDistance = Double.MAX_VALUE;
        for (double[] ring : rings) {
            if (ring == null || ring.length < 6) continue;
            double ax = ring[ring.length - 2], ay = ring[ring.length - 1];
            for (int i = 0; i + 1 < ring.length; i += 2) {
                double bx = ring[i], by = ring[i + 1];
                double dx = bx - ax, dy = by - ay;
                double lengthSquared = dx * dx + dy * dy;
                double t = lengthSquared == 0.0 ? 0.0
                        : Math.max(0.0, Math.min(1.0,
                        ((px - ax) * dx + (py - ay) * dy) / lengthSquared));
                double x = ax + t * dx, y = ay + t * dy;
                double distance = Math.hypot(px - x, py - y);
                if (distance < nearestDistance) {
                    nearestX = x;
                    nearestY = y;
                    nearestDistance = distance;
                }
                ax = bx;
                ay = by;
            }
        }
        return Double.isFinite(nearestX)
                ? new double[]{nearestX, nearestY, nearestDistance} : null;
    }

    static double area(List<double[]> rings) {
        double total = 0.0;
        for (double[] ring : rings) total += signedRingArea(ring);
        return Math.abs(total);
    }

    static double[] labelPoint(List<double[]> rings, double[] bounds) {
        if (rings == null || rings.isEmpty() || bounds == null) return null;
        double[] largest = largestRing(rings);
        double[] centroid = ringCentroid(largest);
        if (centroid != null && contains(rings, centroid[0], centroid[1])) return centroid;
        double centerX = (bounds[0] + bounds[2]) / 2.0;
        double centerY = (bounds[1] + bounds[3]) / 2.0;
        if (contains(rings, centerX, centerY)) return new double[]{centerX, centerY};
        double[] fallback = null;
        double bestDistance = -1.0;
        for (int gy = 1; gy <= 7; gy++) {
            double y = bounds[1] + (bounds[3] - bounds[1]) * gy / 8.0;
            for (int gx = 1; gx <= 7; gx++) {
                double x = bounds[0] + (bounds[2] - bounds[0]) * gx / 8.0;
                if (!contains(rings, x, y)) continue;
                double edge = nearestBoundaryPoint(rings, x, y) == null
                        ? 0.0 : nearestBoundaryPoint(rings, x, y)[2];
                if (edge > bestDistance) {
                    bestDistance = edge;
                    fallback = new double[]{x, y};
                }
            }
        }
        if (fallback != null) return fallback;
        if (largest != null && largest.length >= 2) return new double[]{largest[0], largest[1]};
        return null;
    }

    private static double[] largestRing(List<double[]> rings) {
        double[] largest = null;
        double largestArea = -1.0;
        for (double[] ring : rings) {
            double area = Math.abs(signedRingArea(ring));
            if (area > largestArea) {
                largestArea = area;
                largest = ring;
            }
        }
        return largest;
    }

    private static double signedRingArea(double[] ring) {
        if (ring == null || ring.length < 6) return 0.0;
        double sum = 0.0;
        int last = ring.length - 2;
        double xj = ring[last], yj = ring[last + 1];
        for (int i = 0; i + 1 < ring.length; i += 2) {
            double xi = ring[i], yi = ring[i + 1];
            sum += xj * yi - xi * yj;
            xj = xi;
            yj = yi;
        }
        return sum * 0.5;
    }

    private static double[] ringCentroid(double[] ring) {
        if (ring == null || ring.length < 6) return null;
        double signedArea = 0.0;
        double cx = 0.0, cy = 0.0;
        int last = ring.length - 2;
        double xj = ring[last], yj = ring[last + 1];
        for (int i = 0; i + 1 < ring.length; i += 2) {
            double xi = ring[i], yi = ring[i + 1];
            double cross = xj * yi - xi * yj;
            signedArea += cross;
            cx += (xj + xi) * cross;
            cy += (yj + yi) * cross;
            xj = xi;
            yj = yi;
        }
        if (Math.abs(signedArea) < 1e-9) return null;
        return new double[]{cx / (3.0 * signedArea), cy / (3.0 * signedArea)};
    }

    static double[] simplifyRing(double[] points, double minimumDistance) {
        if (points == null || points.length <= 8 || minimumDistance <= 0) return points;
        double minimumDistanceSquared = minimumDistance * minimumDistance;
        double[] simplified = new double[points.length];
        int count = 2;
        simplified[0] = points[0];
        simplified[1] = points[1];
        double lastX = points[0], lastY = points[1];
        for (int i = 2; i < points.length - 2; i += 2) {
            double dx = points[i] - lastX, dy = points[i + 1] - lastY;
            if (dx * dx + dy * dy < minimumDistanceSquared) continue;
            simplified[count++] = lastX = points[i];
            simplified[count++] = lastY = points[i + 1];
        }
        simplified[count++] = points[points.length - 2];
        simplified[count++] = points[points.length - 1];
        return count < 6 ? points : Arrays.copyOf(simplified, count);
    }

    static int vertexCount(List<double[]> rings) {
        int total = 0;
        if (rings == null) return 0;
        for (double[] ring : rings) if (ring != null) total += ring.length / 2;
        return total;
    }

    private static boolean containsRing(double[] points, double px, double py) {
        if (points == null || points.length < 6) return false;
        boolean inside = false;
        int last = points.length - 2;
        double xj = points[last], yj = points[last + 1];
        for (int i = 0; i < points.length; i += 2) {
            double xi = points[i], yi = points[i + 1];
            if (pointOnSegment(px, py, xi, yi, xj, yj)) return true;
            boolean intersect = ((yi > py) != (yj > py))
                    && px < (xj - xi) * (py - yi) / (yj - yi) + xi;
            if (intersect) inside = !inside;
            xj = xi; yj = yi;
        }
        return inside;
    }

    private static boolean containsRing(ByteBuffer buffer, int pointCount, double px, double py) {
        int start = buffer.position();
        int end = start + pointCount * 16;
        int last = start + (pointCount - 1) * 16;
        double xj = buffer.getDouble(last), yj = buffer.getDouble(last + 8);
        boolean inside = false;
        for (int i = 0; i < pointCount; i++) {
            double xi = buffer.getDouble(), yi = buffer.getDouble();
            if (pointOnSegment(px, py, xi, yi, xj, yj)) {
                buffer.position(end);
                return true;
            }
            boolean intersect = ((yi > py) != (yj > py))
                    && px < (xj - xi) * (py - yi) / (yj - yi) + xi;
            if (intersect) inside = !inside;
            xj = xi; yj = yi;
        }
        return inside;
    }

    private static boolean pointOnSegment(
            double px, double py, double ax, double ay, double bx, double by) {
        double scale = Math.max(1d,
                Math.max(Math.max(Math.abs(ax), Math.abs(ay)),
                        Math.max(Math.abs(bx), Math.abs(by))));
        double epsilon = scale * 1e-12;
        double cross = (px - ax) * (by - ay) - (py - ay) * (bx - ax);
        return Math.abs(cross) <= epsilon
                && px >= Math.min(ax, bx) - epsilon && px <= Math.max(ax, bx) + epsilon
                && py >= Math.min(ay, by) - epsilon && py <= Math.max(ay, by) + epsilon;
    }
}
