package ph.gov.davaocity.geocamera;

import android.location.Location;

final class MapRenderState {
    final MapViewportState viewport;
    final Location location;
    final Double cameraBearing;
    final DirectionalZoningDetector.Result zoning;
    final String baseLayer;
    final boolean zoningLayerVisible;
    final boolean photoPinsVisible;
    final boolean locationLayerVisible;

    MapRenderState(MapViewportState viewport, Location location, Double cameraBearing,
                   DirectionalZoningDetector.Result zoning, String baseLayer,
                   boolean zoningLayerVisible, boolean photoPinsVisible,
                   boolean locationLayerVisible) {
        this.viewport = viewport;
        this.location = location == null ? null : new Location(location);
        this.cameraBearing = cameraBearing;
        this.zoning = zoning;
        this.baseLayer = baseLayer == null ? OnlineMapTileLayer.BASE_ZONING : baseLayer;
        this.zoningLayerVisible = zoningLayerVisible;
        this.photoPinsVisible = photoPinsVisible;
        this.locationLayerVisible = locationLayerVisible;
    }
}
