package ph.gov.davaocity.geocamera;

final class ZoningLabelConfig {
    static final double WEB_MERCATOR_METRES_PER_PIXEL_AT_ZOOM_ZERO = 156543.03392;
    static final double HYSTERESIS_ZOOM = 0.18;
    static final long FADE_IN_MS = 220L;
    static final long FADE_OUT_MS = 180L;
    static final float COLLISION_PADDING_X_DP = 10f;
    static final float COLLISION_PADDING_Y_DP = 6f;
    static final float VIEWPORT_BUFFER_DP = 96f;
    static final float REPLACEMENT_PRIORITY_MARGIN = 18f;
    static final int MAX_ORDINARY_LABELS = 42;

    private ZoningLabelConfig() {}

    static double zoomForMetresPerPixel(double metresPerPixel) {
        if (!Double.isFinite(metresPerPixel) || metresPerPixel <= 0.0) return 0.0;
        return Math.log(WEB_MERCATOR_METRES_PER_PIXEL_AT_ZOOM_ZERO / metresPerPixel)
                / Math.log(2.0);
    }

    static double minimumZoomForArea(double areaSquareMetres) {
        if (areaSquareMetres >= 3_000_000d) return 11.0;
        if (areaSquareMetres >= 700_000d) return 12.4;
        if (areaSquareMetres >= 160_000d) return 13.2;
        if (areaSquareMetres >= 35_000d) return 14.5;
        return 16.0;
    }

    static float textSizeSp(double zoom) {
        if (zoom >= 17.0) return 14f;
        if (zoom >= 15.0) return 13f;
        if (zoom >= 13.0) return 12f;
        return 11f;
    }
}
