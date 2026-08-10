package ph.gov.davaocity.geocamera;

final class TopographicTileMath {
    private TopographicTileMath() {}

    static double elevationMetres(int red, int green, int blue) {
        return red * 256.0 + green + blue / 256.0 - 32768.0;
    }

    static double tileLongitude(int tileX, int zoom) {
        return tileX / Math.pow(2.0, zoom) * 360.0 - 180.0;
    }

    static double tileLatitude(int tileY, int zoom) {
        double mercator = Math.PI * (1.0 - 2.0 * tileY / Math.pow(2.0, zoom));
        return Math.toDegrees(Math.atan(Math.sinh(mercator)));
    }
}
