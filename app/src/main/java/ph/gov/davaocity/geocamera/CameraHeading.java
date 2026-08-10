package ph.gov.davaocity.geocamera;

import java.util.ArrayDeque;

final class CameraHeading {
    static final int MIN_SAMPLES = 5;
    static final long MIN_SAMPLE_SPAN_MS = 500L;
    private static final double MIN_OPTICAL_HORIZONTAL_COMPONENT = 0.5;

    private CameraHeading() {}

    static Double rearCameraBearing(float[] rotationMatrix, float declinationDegrees) {
        if (rotationMatrix == null || rotationMatrix.length < 9) return null;

        // The rear camera looks along device -Z. Project that optical axis onto east/north.
        double east = -rotationMatrix[2];
        double north = -rotationMatrix[5];
        double horizontal = Math.hypot(east, north);
        if (horizontal < MIN_OPTICAL_HORIZONTAL_COMPONENT) {
            // Near the ground-facing singularity, camera direction is defined by
            // the phone's top edge so portrait and landscape remain meaningful.
            east = rotationMatrix[1];
            north = rotationMatrix[4];
            horizontal = Math.hypot(east, north);
        }
        if (horizontal < 0.01) return null;
        return DirectionalZoningDetector.normalizeDegrees(
                Math.toDegrees(Math.atan2(east, north)) + declinationDegrees);
    }

    static Double addSample(ArrayDeque<Sample> samples, long now, float bearing) {
        samples.addLast(new Sample(now, bearing));
        while (!samples.isEmpty()
                && now - samples.peekFirst().timeMillis
                > DirectionalZoningDetector.STABILITY_WINDOW_MS) {
            samples.removeFirst();
        }
        if (samples.size() < MIN_SAMPLES
                || now - samples.peekFirst().timeMillis < MIN_SAMPLE_SPAN_MS) return null;
        double sin = 0.0;
        double cos = 0.0;
        for (Sample sample : samples) {
            double radians = Math.toRadians(sample.degrees);
            sin += Math.sin(radians);
            cos += Math.cos(radians);
        }
        double average = DirectionalZoningDetector.normalizeDegrees(
                Math.toDegrees(Math.atan2(sin, cos)));
        for (Sample sample : samples) {
            if (DirectionalZoningDetector.smallestAngleDifference(sample.degrees, average)
                    > DirectionalZoningDetector.MAX_DIRECTION_VARIATION_DEGREES) return null;
        }
        return average;
    }

    static double smoothBearing(Double previous, double next, double factor) {
        if (previous == null) return DirectionalZoningDetector.normalizeDegrees(next);
        double delta = (next - previous + 540.0) % 360.0 - 180.0;
        return DirectionalZoningDetector.normalizeDegrees(previous + delta * factor);
    }

    static final class Sample {
        final long timeMillis;
        final float degrees;
        Sample(long timeMillis, float degrees) {
            this.timeMillis = timeMillis;
            this.degrees = degrees;
        }
    }
}
