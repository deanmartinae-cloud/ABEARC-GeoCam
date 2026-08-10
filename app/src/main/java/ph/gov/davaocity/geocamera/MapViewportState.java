package ph.gov.davaocity.geocamera;

final class MapViewportState {
    final boolean hasCenter;
    final double centerX;
    final double centerY;
    final double metresPerPixel;
    final boolean manuallyPanned;
    final boolean headingUp;
    final double manualRotationDegrees;

    MapViewportState(boolean hasCenter, double centerX, double centerY,
                     double metresPerPixel, boolean manuallyPanned,
                     boolean headingUp, double manualRotationDegrees) {
        this.hasCenter = hasCenter;
        this.centerX = centerX;
        this.centerY = centerY;
        this.metresPerPixel = metresPerPixel;
        this.manuallyPanned = manuallyPanned;
        this.headingUp = headingUp;
        this.manualRotationDegrees = manualRotationDegrees;
    }
}
