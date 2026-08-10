package ph.gov.davaocity.geocamera;

import android.location.Location;
import android.view.View;

import java.util.List;

final class NativeGeoCamMapSurface implements GeoCamMapSurface {
    private final ZoningMapView view;

    NativeGeoCamMapSurface(ZoningMapView view) {
        this.view = view;
    }

    @Override public View asView() { return view; }
    @Override public void onResume() {}
    @Override public void onPause() {}
    @Override public void destroy() {}

    @Override public void setLiveState(Location location, Double stableCameraBearing,
                                       DirectionalZoningDetector.Result detection,
                                       boolean continuousSimulation) {
        view.setLiveState(location, stableCameraBearing, detection, continuousSimulation);
    }

    @Override public void setCameraBearing(Double bearing) { view.setCameraBearing(bearing); }
    @Override public void setPinnedLocation(Location pin, Double bearing, boolean centerOnPin) {
        view.setPinnedLocation(pin, bearing, centerOnPin);
    }
    @Override public void clearPinnedLocation() { view.clearPinnedLocation(); }
    @Override public void showAdministrativeBoundary(AdminBoundaryLookup.SearchResult result) {
        view.showAdministrativeBoundary(result);
    }
    @Override public void clearAdministrativeBoundary() { view.clearAdministrativeBoundary(); }
    @Override public boolean hasAdministrativeBoundary() { return view.hasAdministrativeBoundary(); }
    @Override public void recenter() { view.recenter(); }
    @Override public void toggleHeadingUp() { view.toggleHeadingUp(); }
    @Override public void zoomIn() { view.zoomIn(); }
    @Override public void zoomOut() { view.zoomOut(); }
    @Override public void fitDavaoCity() { view.fitDavaoCity(); }
    @Override public void setOnManualViewportChangedListener(Runnable listener) {
        view.setOnManualViewportChangedListener(listener);
    }
    @Override public void setOnMapTapListener(ZoningMapView.MapTapListener listener) {
        view.setOnMapTapListener(listener);
    }
    @Override public void setOnMapLongPressListener(ZoningMapView.MapLongPressListener listener) {
        view.setOnMapLongPressListener(listener);
    }
    @Override public void setOnPhotoPinClickListener(ZoningMapView.PhotoPinClickListener listener) {
        view.setOnPhotoPinClickListener(listener);
    }
    @Override public void setPhotoPins(List<ZoningMapView.MapPhotoPin> pins) {
        view.setPhotoPins(pins);
    }
    @Override public void setPhotoPinsVisible(boolean visible) { view.setPhotoPinsVisible(visible); }
    @Override public boolean isPhotoPinsVisible() { return view.isPhotoPinsVisible(); }
    @Override public void setBaseLayer(String layer) { view.setBaseLayer(layer); }
    @Override public void setZoningLayerVisible(boolean visible) {
        view.setZoningLayerVisible(visible);
    }
    @Override public void setTopographicLayerVisible(boolean visible) {
        view.setTopographicLayerVisible(visible);
    }
    @Override public void onTopographicPackageChanged() { view.onTopographicPackageChanged(); }
    @Override public void setMapLabelTypeVisibility(boolean zoning, boolean barangay,
                                                     boolean district) {
        view.setMapLabelTypeVisibility(zoning, barangay, district);
    }
    @Override public void setAdminPolygonLayersVisible(boolean barangay, boolean district) {
        view.setAdminPolygonLayersVisible(barangay, district);
    }
    @Override public void setAdministrativeBoundaryVisible(boolean visible) {
        view.setAdministrativeBoundaryVisible(visible);
    }
    @Override public void setLocationLayerVisible(boolean visible) {
        view.setLocationLayerVisible(visible);
    }
    @Override public void setOverlayInsets(int left, int right, int top) {
        view.setOverlayInsets(left, right, top);
    }
    @Override public void setUiExclusionRects(List<ScreenCollisionRect> exclusions) {
        view.setUiExclusionRects(exclusions);
    }
    @Override public void setMeasurementMode(boolean enabled) { view.setMeasurementMode(enabled); }
    @Override public void setDistanceMeasurementMode() { view.setDistanceMeasurementMode(); }
    @Override public void setMultiPointMeasurementMode() { view.setMultiPointMeasurementMode(); }
    @Override public void setAreaMeasurementMode() { view.setAreaMeasurementMode(); }
    @Override public boolean isMeasurementMode() { return view.isMeasurementMode(); }
    @Override public boolean isDistanceMeasurementMode() { return view.isDistanceMeasurementMode(); }
    @Override public boolean isMultiPointMeasurementMode() { return view.isMultiPointMeasurementMode(); }
    @Override public boolean isAreaMeasurementMode() { return view.isAreaMeasurementMode(); }
    @Override public String measurementModeLabel() { return view.measurementModeLabel(); }
    @Override public void clearMeasurement() { view.clearMeasurement(); }

    @Override public void restoreViewport(MapViewportState state) {
        if (state == null || !state.hasCenter) return;
        view.restoreViewport(state.centerX, state.centerY, state.metresPerPixel,
                state.manuallyPanned, state.headingUp, state.manualRotationDegrees);
    }

    @Override public MapViewportState exportViewportState() {
        return new MapViewportState(view.hasMapCenter(), view.getMapCenterX(),
                view.getMapCenterY(), view.getMetresPerPixel(), view.isManuallyPanned(),
                view.isHeadingUp(), view.getManualRotationDegrees());
    }

    @Override public boolean hasMapCenter() { return view.hasMapCenter(); }
    @Override public double getScreenUpBearingDegrees() { return view.getScreenUpBearingDegrees(); }
}
