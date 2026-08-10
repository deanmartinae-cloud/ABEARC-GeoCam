package ph.gov.davaocity.geocamera;

import android.location.Location;
import android.view.View;

import java.util.List;

interface GeoCamMapSurface {
    View asView();

    void onResume();
    void onPause();
    void destroy();

    void setLiveState(Location location, Double stableCameraBearing,
                      DirectionalZoningDetector.Result detection,
                      boolean continuousSimulation);
    void setCameraBearing(Double bearing);
    void setPinnedLocation(Location pin, Double bearing, boolean centerOnPin);
    void clearPinnedLocation();
    void showAdministrativeBoundary(AdminBoundaryLookup.SearchResult result);
    void clearAdministrativeBoundary();
    boolean hasAdministrativeBoundary();

    void recenter();
    void toggleHeadingUp();
    void zoomIn();
    void zoomOut();
    void fitDavaoCity();

    void setOnManualViewportChangedListener(Runnable listener);
    void setOnMapTapListener(ZoningMapView.MapTapListener listener);
    void setOnMapLongPressListener(ZoningMapView.MapLongPressListener listener);
    void setOnPhotoPinClickListener(ZoningMapView.PhotoPinClickListener listener);

    void setPhotoPins(List<ZoningMapView.MapPhotoPin> pins);
    void setPhotoPinsVisible(boolean visible);
    boolean isPhotoPinsVisible();

    void setBaseLayer(String layer);
    void setZoningLayerVisible(boolean visible);
    void setTopographicLayerVisible(boolean visible);
    void onTopographicPackageChanged();
    void setMapLabelTypeVisibility(boolean zoning, boolean barangay, boolean district);
    void setAdminPolygonLayersVisible(boolean barangay, boolean district);
    void setAdministrativeBoundaryVisible(boolean visible);
    void setLocationLayerVisible(boolean visible);

    void setOverlayInsets(int left, int right, int top);
    void setUiExclusionRects(List<ScreenCollisionRect> exclusions);

    void setMeasurementMode(boolean enabled);
    void setDistanceMeasurementMode();
    void setMultiPointMeasurementMode();
    void setAreaMeasurementMode();
    boolean isMeasurementMode();
    boolean isDistanceMeasurementMode();
    boolean isMultiPointMeasurementMode();
    boolean isAreaMeasurementMode();
    String measurementModeLabel();
    void clearMeasurement();

    void restoreViewport(MapViewportState state);
    MapViewportState exportViewportState();
    boolean hasMapCenter();
    double getScreenUpBearingDegrees();
}
