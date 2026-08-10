package ph.gov.davaocity.geocamera;

import android.animation.Animator;
import android.animation.AnimatorListenerAdapter;
import android.animation.ValueAnimator;
import android.content.Context;
import android.graphics.Canvas;
import android.graphics.Color;
import android.graphics.Bitmap;
import android.graphics.Paint;
import android.graphics.Path;
import android.graphics.PointF;
import android.graphics.RectF;
import android.graphics.Typeface;
import android.location.Location;
import android.net.Uri;
import android.os.SystemClock;
import android.util.AttributeSet;
import android.util.Log;
import android.util.LruCache;
import android.view.GestureDetector;
import android.view.HapticFeedbackConstants;
import android.view.MotionEvent;
import android.view.ScaleGestureDetector;
import android.view.View;

import java.util.ArrayList;
import java.util.Collections;
import java.util.HashMap;
import java.util.HashSet;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.Set;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;

public class ZoningMapView extends View {
    private static final String TAG = "ZoningMapView";
    private static final boolean MAP_PERF_LOGS = false;
    interface MapTapListener { boolean onMapTap(double latitude, double longitude); }
    interface MapLongPressListener { void onMapLongPress(double latitude, double longitude); }
    interface PhotoPinClickListener { void onPhotoPinClick(String uri); }
    private static final double MIN_METRES_PER_PIXEL = 0.02;
    private static final double ABSOLUTE_MAX_METRES_PER_PIXEL = 64.0;
    private static final double DEFAULT_METRES_PER_PIXEL = 0.5;
    private static final double DAVAO_MIN_LATITUDE = 6.95;
    private static final double DAVAO_MAX_LATITUDE = 7.59;
    private static final double DAVAO_MIN_LONGITUDE = 125.20;
    private static final double DAVAO_MAX_LONGITUDE = 125.69;
    private static final double MAP_LAYER_OVERSCAN = 1.28;
    private static final double ROTATED_MAP_LAYER_OVERSCAN = 1.34;
    private static final double MAP_QUERY_OVERSCAN = 1.42;
    private static final double ROTATED_MAP_QUERY_OVERSCAN = 1.50;
    private static final double MAP_REFRESH_OVERSCAN = 1.08;
    private static final double ROTATED_MAP_REFRESH_OVERSCAN = 1.05;
    private static final double MOVING_MAP_QUERY_OVERSCAN = 3.10;
    private static final double MOVING_ROTATED_MAP_QUERY_OVERSCAN = 3.35;
    private static final double MOVING_MAP_REFRESH_OVERSCAN = 1.78;
    private static final double MOVING_ROTATED_MAP_REFRESH_OVERSCAN = 1.92;
    private static final long CONTINUOUS_MOVEMENT_SETTLE_MS = 260L;
    private static final long CONTINUOUS_GEOMETRY_REFRESH_MS = 260L;
    private static final double PREDICTIVE_LOAD_SHIFT = 0.34;
    private static final double PREDICTIVE_REFRESH_SHIFT = 0.24;
    private static final double MOVING_PREDICTIVE_LOAD_SHIFT = 1.15;
    private static final double MOVING_PREDICTIVE_REFRESH_SHIFT = 0.88;
    private static final double PHOTO_CLUSTER_EXPLODE_SCALE_METRES = 100.0;
    private static final double PHOTO_CLUSTER_MAX_METRES_PER_PIXEL = 2.0;
    private static final int PHOTO_THUMBNAIL_TARGET_PX = 120;
    private static final int PHOTO_THUMBNAIL_CACHE_ITEMS = 96;
    private static final int PHOTO_PIN_VIEWPORT_MARGIN_DP = 96;
    private static final long PHOTO_EXPLOSION_ANIMATION_MS = 220L;
    private static final double BARANGAY_LABEL_MIN_SCALE_METRES = 1000.0;
    private static final double DISTRICT_LABEL_MIN_SCALE_METRES = 2000.0;
    private static final long LABEL_LAYOUT_MIN_INTERVAL_MS = 180L;
    private static final int LABEL_LAYOUT_PAN_THRESHOLD_DP = 72;
    private static final double LABEL_LAYOUT_SCALE_THRESHOLD = 0.08;
    private static final double LABEL_LAYOUT_ROTATION_THRESHOLD_DEGREES = 8.0;
    private static final int MEASURE_OFF = 0;
    private static final int MEASURE_BOUNDARY = 1;
    private static final int MEASURE_DISTANCE = 2;
    private static final int MEASURE_AREA = 3;
    private static final int MAP_BACKGROUND_COLOR = 0xFF1F2326;
    private final Paint paint = new Paint(Paint.ANTI_ALIAS_FLAG);
    private final ZoningMapRepository repository;
    private final TopographicMapLayer topographicLayer;
    private final OnlineMapTileLayer onlineMapTileLayer;
    private final ExecutorService loader = Executors.newSingleThreadExecutor();
    private final ExecutorService thumbnailLoader = Executors.newFixedThreadPool(2);
    private final LruCache<String, Bitmap> thumbnailCache =
            new LruCache<String, Bitmap>(PHOTO_THUMBNAIL_CACHE_ITEMS) {
                @Override protected int sizeOf(String key, Bitmap value) {
                    return 1;
                }
            };
    private final Set<String> thumbnailRequestsInFlight = new HashSet<>();
    private final GestureDetector gestures;
    private final ScaleGestureDetector scaling;
    private final Runnable delayedLoad = () -> {
        mapLayerDirty = true;
        requestGeometry(false);
        postInvalidateOnAnimation();
    };
    private List<ZoningMapRepository.ZoningMapFeature> features = new ArrayList<>();
    private Location location;
    private Location lastProcessedLiveLocation;
    private DirectionalZoningDetector.Result lastProcessedZoning;
    private double displayedLocationX;
    private double displayedLocationY;
    private boolean hasDisplayedLocation;
    private Double cameraBearing;
    private Double targetCameraBearing;
    private boolean bearingFramePosted;
    private long lastBearingFrameNanos;
    private Location pinnedLocation;
    private Double pinnedBearing;
    private DirectionalZoningDetector.Result zoning;
    private double centerX;
    private double centerY;
    private double metresPerPixel = DEFAULT_METRES_PER_PIXEL;
    private boolean hasCenter;
    private boolean manuallyPanned;
    private boolean headingUp;
    private double manualRotationDegrees;
    private boolean rotatingGesture;
    private float previousGestureAngle;
    private int measurementMode = MEASURE_OFF;
    private ZoningMapRepository.ZoningMapFeature measuredFeature;
    private double[] measuredBoundaryPoint;
    private final List<double[]> measurementPoints = new ArrayList<>();
    private final List<String> measurementPhotoKeys = new ArrayList<>();
    private int draggingMeasurementPointIndex = -1;
    private boolean loading;
    private long querySequence;
    private double loadedMinX, loadedMinY, loadedMaxX, loadedMaxY;
    private Runnable manualViewportChangedListener;
    private MapTapListener mapTapListener;
    private MapLongPressListener mapLongPressListener;
    private ZoningMapRepository.ZoningMapFeature highlightedFeature;
    private Path administrativeBoundaryPath;
    private double[] administrativeBoundaryBounds;
    private String highlightKey = "";
    private Bitmap mapLayer;
    private Bitmap spareMapLayer;
    private boolean mapLayerDirty = true;
    private boolean mapLayerRendering;
    private long renderGeneration;
    private long geometryGeneration;
    private long lastContinuousGeometryRefreshAt;
    private double layerCenterX;
    private double layerCenterY;
    private double layerMetresPerPixel;
    private boolean continuousMovementActive;
    private int overlayInsetLeft;
    private int overlayInsetRight;
    private int overlayInsetTop;
    private final List<ScreenCollisionRect> uiExclusions = new ArrayList<>();
    private final Map<Long, LabelVisualState> labelStates = new HashMap<>();
    private boolean labelLayoutDirty = true;
    private long lastLabelLayoutAt;
    private double labelLayoutCenterX;
    private double labelLayoutCenterY;
    private double labelLayoutMetresPerPixel;
    private double labelLayoutRotationDegrees;
    private float labelLayoutTextSize;
    private int labelLayoutWidth;
    private int labelLayoutHeight;
    private int labelLayoutMode = -1;
    private double[] fullMapBounds;
    private List<MapPhotoPin> photoPins = new ArrayList<>();
    private List<PhotoPinVisual> cachedPhotoVisuals = new ArrayList<>();
    private String cachedPhotoVisualSignature = "";
    private boolean zoningLayerVisible = true;
    private boolean topographicLayerVisible;
    private String baseLayer = OnlineMapTileLayer.BASE_ZONING;
    private boolean zoningLabelsVisible = true;
    private boolean barangayLabelsVisible = true;
    private boolean districtLabelsVisible = true;
    private boolean labelMetadataUpgradePending;
    private boolean barangayPolygonsVisible;
    private boolean districtPolygonsVisible;
    private boolean administrativeBoundaryVisible = true;
    private boolean locationLayerVisible = true;
    private boolean photoPinsVisible = true;
    private List<AdminBoundaryLookup.MapPolygon> barangayPolygons = new ArrayList<>();
    private List<AdminBoundaryLookup.MapPolygon> districtPolygons = new ArrayList<>();
    private boolean barangayPolygonsLoading;
    private boolean districtPolygonsLoading;
    private PhotoPinClickListener photoPinClickListener;
    private final List<String> explodedPhotoKeys = new ArrayList<>();
    private String explodedPhotoSignature = "";
    private ValueAnimator centerAnimator;
    private ValueAnimator locationAnimator;
    private ValueAnimator photoExplosionAnimator;
    private float photoExplosionProgress = 1f;
    private boolean photoExplosionCollapsing;
    private final Runnable delayedLabelLayout = () -> {
        labelLayoutDirty = true;
        postInvalidateOnAnimation();
    };
    private final Runnable continuousMovementSettled = () -> {
        continuousMovementActive = false;
        mapLayerDirty = true;
        requestGeometry(false);
        postInvalidateOnAnimation();
    };
    private final Runnable bearingFrame = new Runnable() {
        @Override public void run() {
            bearingFramePosted = false;
            if (targetCameraBearing == null || cameraBearing == null || !isShown()) return;
            long now = System.nanoTime();
            double elapsedSeconds = lastBearingFrameNanos == 0L
                    ? 1.0 / 60.0
                    : Math.min(0.05, (now - lastBearingFrameNanos) / 1_000_000_000.0);
            lastBearingFrameNanos = now;
            double delta = normalizeRotationDelta(targetCameraBearing - cameraBearing);
            if (Math.abs(delta) <= 0.05) {
                cameraBearing = targetCameraBearing;
                postInvalidateOnAnimation();
                return;
            }
            double factor = 1.0 - Math.exp(-elapsedSeconds / 0.07);
            cameraBearing = CameraHeading.smoothBearing(
                    cameraBearing, targetCameraBearing, factor);
            postInvalidateOnAnimation();
            postBearingFrame();
        }
    };

    public ZoningMapView(Context context) { this(context, null); }

    public ZoningMapView(Context context, AttributeSet attrs) {
        super(context, attrs);
        repository = new ZoningMapRepository(context);
        topographicLayer = new TopographicMapLayer(context);
        onlineMapTileLayer = new OnlineMapTileLayer(context);
        setBackgroundColor(MAP_BACKGROUND_COLOR);
        setContentDescription("Offline zoning map with current location and camera direction");
        setFocusable(true);
        setClickable(false);
        gestures = new GestureDetector(context, new GestureDetector.SimpleOnGestureListener() {
            @Override public boolean onDown(MotionEvent e) { return true; }
            @Override public boolean onScroll(MotionEvent first, MotionEvent current,
                                              float distanceX, float distanceY) {
                if (!hasCenter || current.getPointerCount() > 1) return false;
                collapseExplodedPhotoPins();
                cancelCenterAnimation();
                leaveHeadingUpPreservingRotation();
                double[] worldDelta = screenDeltaToWorld(
                        distanceX, distanceY, metresPerPixel, mapRotationDegrees());
                centerX += worldDelta[0];
                centerY += worldDelta[1];
                manuallyPanned = true;
                notifyManualViewportChanged();
                scheduleGeometryLoad();
                invalidate();
                return true;
            }
            @Override public boolean onDoubleTap(MotionEvent e) {
                if (measurementMode != MEASURE_OFF && deleteMeasurementPointAt(e.getX(), e.getY())) {
                    performClick();
                    return true;
                }
                zoomAt(e.getX(), e.getY(), 0.5);
                return true;
            }
            @Override public boolean onSingleTapConfirmed(MotionEvent e) {
                float compassX = compassCenterX(), compassY = compassCenterY();
                if (isCompassTap(e.getX(), e.getY(), compassX, compassY, dp(24))) {
                    resetNorthUpKeepingCenter();
                    performClick();
                    return true;
                }
                if (handlePhotoPinTap(e.getX(), e.getY())) {
                    performClick();
                    return true;
                }
                if (measurementMode != MEASURE_OFF && handleMeasurementTap(e.getX(), e.getY())) {
                    return true;
                }
                if (!explodedPhotoKeys.isEmpty()) {
                    collapseExplodedPhotoPins();
                    performClick();
                    return true;
                }
                if (mapTapListener != null && hasCenter) {
                    double[] world = screenToWorld(e.getX(), e.getY());
                    double[] latLon = AdminBoundaryLookup.prs92ToWgs84(world[0], world[1]);
                    if (!isCoveredWorldPoint(world, latLon)) return false;
                    if (mapTapListener.onMapTap(latLon[0], latLon[1])) {
                        performClick();
                        return true;
                    }
                }
                return false;
            }
            @Override public void onLongPress(MotionEvent e) {
                if (measurementMode != MEASURE_OFF) {
                    draggingMeasurementPointIndex = measurementPointAt(e.getX(), e.getY());
                    if (draggingMeasurementPointIndex >= 0) {
                        performHapticFeedback(HapticFeedbackConstants.LONG_PRESS);
                    }
                    return;
                }
                if (mapLongPressListener == null || !hasCenter) return;
                double[] world = screenToWorld(e.getX(), e.getY());
                double[] latLon = AdminBoundaryLookup.prs92ToWgs84(world[0], world[1]);
                if (!isCoveredWorldPoint(world, latLon)) return;
                mapLongPressListener.onMapLongPress(latLon[0], latLon[1]);
                performLongClick();
            }
        });
        scaling = new ScaleGestureDetector(context, new ScaleGestureDetector.SimpleOnScaleGestureListener() {
            @Override public boolean onScale(ScaleGestureDetector detector) {
                zoomAt(detector.getFocusX(), detector.getFocusY(), 1.0 / detector.getScaleFactor());
                return true;
            }
        });
    }

    public void setLiveState(Location newLocation, Double stableCameraBearing,
                             DirectionalZoningDetector.Result detection,
                             boolean continuousSimulation) {
        boolean zoningChanged = lastProcessedZoning != detection;
        boolean locationChanged = !sameLiveLocation(lastProcessedLiveLocation, newLocation, 0.25f);
        location = newLocation == null ? null : new Location(newLocation);
        if (location == null) {
            cancelLocationAnimation();
            hasDisplayedLocation = false;
        }
        setCameraBearing(stableCameraBearing);
        zoning = detection;
        if (zoningChanged || locationChanged) {
            updateHighlightedFeature();
            updateMeasurement();
            lastProcessedZoning = detection;
            lastProcessedLiveLocation = newLocation == null ? null : new Location(newLocation);
        }
        if (location != null) {
            double[] xy = ZoningLookup.project(location.getLatitude(), location.getLongitude());
            if (continuousSimulation) {
                cancelLocationAnimation();
                displayedLocationX = xy[0];
                displayedLocationY = xy[1];
                hasDisplayedLocation = true;
            } else {
                animateLocationTo(xy[0], xy[1]);
            }
            if (!hasCenter) {
                centerX = xy[0]; centerY = xy[1]; hasCenter = true;
                requestGeometry(true);
            } else if (!manuallyPanned
                    && (Double.compare(centerX, xy[0]) != 0 || Double.compare(centerY, xy[1]) != 0)) {
                if (continuousSimulation) {
                    cancelCenterAnimation();
                    centerX = xy[0];
                    centerY = xy[1];
                    scheduleContinuousMovementLoad();
                } else {
                    scheduleContinuousMovementLoad();
                    requestGeometryAt(xy[0], xy[1], false);
                    animateCenterTo(xy[0], xy[1]);
                }
            }
        }
        postInvalidateOnAnimation();
    }

    private static boolean sameLiveLocation(Location previous, Location next, float toleranceMetres) {
        if (previous == null || next == null) return previous == next;
        return previous.distanceTo(next) <= toleranceMetres;
    }

    public void setCameraBearing(Double bearing) {
        targetCameraBearing = bearing == null ? null
                : DirectionalZoningDetector.normalizeDegrees(bearing);
        if (targetCameraBearing == null || cameraBearing == null || !isShown()) {
            cameraBearing = targetCameraBearing;
            lastBearingFrameNanos = 0L;
            postInvalidateOnAnimation();
            return;
        }
        postBearingFrame();
    }

    private void postBearingFrame() {
        if (bearingFramePosted) return;
        bearingFramePosted = true;
        postOnAnimation(bearingFrame);
    }

    public void setPinnedLocation(Location pin, Double bearing) {
        setPinnedLocation(pin, bearing, true);
    }

    public void setPinnedLocation(Location pin, Double bearing, boolean centerOnPin) {
        clearAdministrativeBoundary();
        pinnedLocation = pin == null ? null : new Location(pin);
        pinnedBearing = bearing;
        if (pinnedLocation == null) {
            postInvalidateOnAnimation();
            return;
        }
        if (centerOnPin || !hasCenter) {
            cancelCenterAnimation();
            double[] xy = ZoningLookup.project(
                    pinnedLocation.getLatitude(), pinnedLocation.getLongitude());
            centerX = xy[0];
            centerY = xy[1];
            hasCenter = true;
            manuallyPanned = true;
            mapLayerDirty = true;
            requestGeometry(true);
        }
        postInvalidateOnAnimation();
    }

    public void clearPinnedLocation() {
        pinnedLocation = null;
        pinnedBearing = null;
        postInvalidateOnAnimation();
    }

    public void showAdministrativeBoundary(AdminBoundaryLookup.SearchResult result) {
        clearPinnedLocation();
        Path combined = new Path();
        boolean hasPath = false;
        for (byte[] geometry : result.geometries) {
            Path next = AdminBoundaryLookup.boundaryPath(geometry);
            if (!hasPath) {
                combined.set(next);
                hasPath = true;
            } else {
                combined.addPath(next);
            }
        }
        administrativeBoundaryPath = hasPath ? combined : null;
        administrativeBoundaryBounds = new double[]{
                result.minX, result.minY, result.maxX, result.maxY};
        fitAdministrativeBoundary();
        postInvalidateOnAnimation();
    }

    public void clearAdministrativeBoundary() {
        administrativeBoundaryPath = null;
        administrativeBoundaryBounds = null;
        postInvalidateOnAnimation();
    }

    public boolean hasAdministrativeBoundary() { return administrativeBoundaryPath != null; }

    public void recenter() {
        headingUp = false;
        manualRotationDegrees = 0.0;
        centerOnLocation();
    }

    public void toggleHeadingUp() {
        headingUp = !headingUp && location != null;
        manualRotationDegrees = 0.0;
        centerOnLocation();
        mapLayerDirty = true;
        postInvalidateOnAnimation();
    }

    public void zoomIn() {
        animateZoomAt(getWidth() / 2f, getHeight() / 2f, 0.65);
    }

    public void zoomOut() {
        animateZoomAt(getWidth() / 2f, getHeight() / 2f, 1.55);
    }

    public void fitDavaoCity() {
        double[] bounds = fullMapBounds();
        if (bounds == null || getWidth() <= 0 || getHeight() <= 0) return;
        cancelCenterAnimation();
        headingUp = false;
        manualRotationDegrees = 0.0;
        centerX = (bounds[0] + bounds[2]) / 2.0;
        centerY = (bounds[1] + bounds[3]) / 2.0;
        metresPerPixel = clampZoom(fitMetresPerPixelRaw(
                bounds[2] - bounds[0], bounds[3] - bounds[1],
                getWidth(), getHeight()));
        hasCenter = true;
        manuallyPanned = true;
        mapLayerDirty = true;
        cachedPhotoVisualSignature = "";
        notifyManualViewportChanged();
        requestGeometry(true);
        postInvalidateOnAnimation();
    }

    private void resetNorthUpKeepingCenter() {
        headingUp = false;
        manualRotationDegrees = 0.0;
        mapLayerDirty = true;
        notifyManualViewportChanged();
        postInvalidateOnAnimation();
    }

    public void setOnManualViewportChangedListener(Runnable listener) {
        manualViewportChangedListener = listener;
    }

    public void setOnMapTapListener(MapTapListener listener) {
        mapTapListener = listener;
    }

    public void setOnMapLongPressListener(MapLongPressListener listener) {
        mapLongPressListener = listener;
    }

    public void setPhotoPins(List<MapPhotoPin> pins) {
        photoPins = pins == null ? new ArrayList<>() : new ArrayList<>(pins);
        cachedPhotoVisualSignature = "";
        cachedPhotoVisuals = new ArrayList<>();
        postInvalidateOnAnimation();
    }

    public void setOnPhotoPinClickListener(PhotoPinClickListener listener) {
        photoPinClickListener = listener;
    }

    public void setPhotoPinsVisible(boolean visible) {
        photoPinsVisible = visible;
        if (!visible) {
            cancelPhotoExplosionAnimation();
            explodedPhotoKeys.clear();
            explodedPhotoSignature = "";
            cachedPhotoVisualSignature = "";
            cachedPhotoVisuals = new ArrayList<>();
            photoExplosionProgress = 1f;
            photoExplosionCollapsing = false;
        }
        postInvalidateOnAnimation();
    }

    public boolean isPhotoPinsVisible() { return photoPinsVisible; }

    public void setZoningLayerVisible(boolean visible) {
        if (zoningLayerVisible == visible) return;
        zoningLayerVisible = visible;
        renderGeneration++;
        mapLayerDirty = true;
        postInvalidateOnAnimation();
    }

    public void setTopographicLayerVisible(boolean visible) {
        if (topographicLayerVisible == visible) return;
        topographicLayerVisible = visible;
        renderGeneration++;
        mapLayerDirty = true;
        postInvalidateOnAnimation();
    }

    public void setBaseLayer(String layer) {
        String next = layer == null || layer.trim().isEmpty()
                ? OnlineMapTileLayer.BASE_ZONING : layer.trim();
        if (next.equals(baseLayer)) return;
        baseLayer = next;
        topographicLayerVisible = OnlineMapTileLayer.BASE_TOPOGRAPHIC.equals(baseLayer);
        renderGeneration++;
        mapLayerDirty = true;
        postInvalidateOnAnimation();
    }

    public void onTopographicPackageChanged() {
        renderGeneration++;
        topographicLayer.packageChanged();
        onlineMapTileLayer.packageChanged();
        mapLayerDirty = true;
        postInvalidateOnAnimation();
    }

    public void setZoningLabelsVisible(boolean visible) {
        if (zoningLabelsVisible == visible) return;
        zoningLabelsVisible = visible;
        if (!visible) labelStates.clear();
        labelLayoutDirty = true;
        postInvalidateOnAnimation();
    }

    public void setMapLabelTypeVisibility(boolean zoning, boolean barangay, boolean district) {
        if (zoningLabelsVisible == zoning
                && barangayLabelsVisible == barangay
                && districtLabelsVisible == district) return;
        zoningLabelsVisible = zoning;
        barangayLabelsVisible = barangay;
        districtLabelsVisible = district;
        labelStates.clear();
        labelLayoutDirty = true;
        postInvalidateOnAnimation();
    }

    public void setAdminPolygonLayersVisible(boolean barangay, boolean district) {
        boolean changed = barangayPolygonsVisible != barangay
                || districtPolygonsVisible != district;
        barangayPolygonsVisible = barangay;
        districtPolygonsVisible = district;
        if (barangay) requestAdminPolygons(false);
        if (district) requestAdminPolygons(true);
        if (changed) postInvalidateOnAnimation();
    }

    public void setAdministrativeBoundaryVisible(boolean visible) {
        if (administrativeBoundaryVisible == visible) return;
        administrativeBoundaryVisible = visible;
        postInvalidateOnAnimation();
    }

    public void setLocationLayerVisible(boolean visible) {
        if (locationLayerVisible == visible) return;
        locationLayerVisible = visible;
        postInvalidateOnAnimation();
    }

    @Override public boolean performLongClick() {
        super.performLongClick();
        return true;
    }

    public void setOverlayInsets(int left, int right, int top) {
        overlayInsetLeft = Math.max(0, left);
        overlayInsetRight = Math.max(0, right);
        overlayInsetTop = Math.max(0, top);
        labelLayoutDirty = true;
        postInvalidateOnAnimation();
    }

    public void setUiExclusionRects(List<ScreenCollisionRect> exclusions) {
        uiExclusions.clear();
        if (exclusions != null) uiExclusions.addAll(exclusions);
        labelLayoutDirty = true;
        postInvalidateOnAnimation();
    }

    public void setMeasurementMode(boolean enabled) {
        measurementMode = enabled ? MEASURE_BOUNDARY : MEASURE_OFF;
        if (!enabled) {
            measuredFeature = null;
            measuredBoundaryPoint = null;
            measurementPoints.clear();
            measurementPhotoKeys.clear();
            draggingMeasurementPointIndex = -1;
        }
        postInvalidateOnAnimation();
    }

    public void advanceMeasurementMode() {
        measurementMode = (measurementMode + 1) % 4;
        measuredFeature = null;
        measuredBoundaryPoint = null;
        measurementPoints.clear();
        measurementPhotoKeys.clear();
        postInvalidateOnAnimation();
    }

    public void setDistanceMeasurementMode() {
        setMeasurementModeInternal(MEASURE_BOUNDARY);
    }

    public void setMultiPointMeasurementMode() {
        setMeasurementModeInternal(MEASURE_DISTANCE);
    }

    public void setAreaMeasurementMode() {
        setMeasurementModeInternal(MEASURE_AREA);
    }

    private void setMeasurementModeInternal(int mode) {
        measurementMode = mode;
        measuredFeature = null;
        measuredBoundaryPoint = null;
        measurementPoints.clear();
        measurementPhotoKeys.clear();
        draggingMeasurementPointIndex = -1;
        postInvalidateOnAnimation();
    }

    public boolean isMeasurementMode() { return measurementMode != MEASURE_OFF; }
    public boolean isDistanceMeasurementMode() { return measurementMode == MEASURE_BOUNDARY; }
    public boolean isMultiPointMeasurementMode() { return measurementMode == MEASURE_DISTANCE; }
    public boolean isAreaMeasurementMode() { return measurementMode == MEASURE_AREA; }

    public String measurementModeLabel() {
        if (measurementMode == MEASURE_BOUNDARY) return "Distance ruler";
        if (measurementMode == MEASURE_DISTANCE) return "Multi-point distance";
        if (measurementMode == MEASURE_AREA) return "Area measurement";
        return "Ruler off";
    }

    public void clearMeasurement() {
        measuredFeature = null;
        measuredBoundaryPoint = null;
        measurementPoints.clear();
        measurementPhotoKeys.clear();
        postInvalidateOnAnimation();
    }

    public void restoreViewport(double x, double y, double zoom, boolean panned,
                                boolean restoredHeadingUp, double restoredRotation) {
        if (!Double.isFinite(x) || !Double.isFinite(y)) return;
        centerX = x;
        centerY = y;
        metresPerPixel = clampZoom(zoom);
        manuallyPanned = panned;
        headingUp = restoredHeadingUp && !panned;
        manualRotationDegrees = headingUp ? 0.0 : normalizeRotation(restoredRotation);
        hasCenter = true;
        requestGeometry(true);
    }

    public boolean hasMapCenter() { return hasCenter; }
    public double getMapCenterX() { return centerX; }
    public double getMapCenterY() { return centerY; }
    public double getMetresPerPixel() { return metresPerPixel; }
    public boolean isManuallyPanned() { return manuallyPanned; }
    public boolean isHeadingUp() { return headingUp; }
    public double getManualRotationDegrees() { return manualRotationDegrees; }
    public double getScreenUpBearingDegrees() {
        return DirectionalZoningDetector.normalizeDegrees(-mapRotationDegrees());
    }

    @Override protected void onSizeChanged(int w, int h, int oldw, int oldh) {
        super.onSizeChanged(w, h, oldw, oldh);
        mapLayerDirty = true;
        if (hasCenter) metresPerPixel = clampZoom(metresPerPixel);
        if (administrativeBoundaryPath != null) fitAdministrativeBoundary();
        else if (hasCenter) requestGeometry(true);
    }

    @android.annotation.SuppressLint("ClickableViewAccessibility")
    @Override public boolean onTouchEvent(MotionEvent event) {
        if (handleMeasurementPointDrag(event)) return true;
        handleRotationGesture(event);
        boolean scaled = scaling.onTouchEvent(event);
        boolean gestured = gestures.onTouchEvent(event);
        return scaled || gestured || super.onTouchEvent(event);
    }

    private boolean handleMeasurementPointDrag(MotionEvent event) {
        if (draggingMeasurementPointIndex < 0) return false;
        int action = event.getActionMasked();
        if (action == MotionEvent.ACTION_MOVE || action == MotionEvent.ACTION_UP) {
            updateDraggedMeasurementPoint(event.getX(), event.getY());
            if (action == MotionEvent.ACTION_UP) draggingMeasurementPointIndex = -1;
            return true;
        }
        if (action == MotionEvent.ACTION_CANCEL || action == MotionEvent.ACTION_POINTER_DOWN) {
            draggingMeasurementPointIndex = -1;
            return true;
        }
        return true;
    }

    private void handleRotationGesture(MotionEvent event) {
        int action = event.getActionMasked();
        if (action == MotionEvent.ACTION_POINTER_DOWN && event.getPointerCount() >= 2) {
            collapseExplodedPhotoPins();
            previousGestureAngle = twoFingerAngle(event);
            rotatingGesture = true;
            return;
        }
        if (action == MotionEvent.ACTION_MOVE && event.getPointerCount() >= 2) {
            float angle = twoFingerAngle(event);
            if (!rotatingGesture) {
                previousGestureAngle = angle;
                rotatingGesture = true;
                return;
            }
            double delta = normalizeRotationDelta(angle - previousGestureAngle);
            previousGestureAngle = angle;
            if (Math.abs(delta) < 0.05) return;
            collapseExplodedPhotoPins();
            leaveHeadingUpPreservingRotation();
            manualRotationDegrees = normalizeRotation(manualRotationDegrees + delta);
            manuallyPanned = true;
            notifyManualViewportChanged();
            postInvalidateOnAnimation();
            return;
        }
        if (action == MotionEvent.ACTION_POINTER_UP || action == MotionEvent.ACTION_UP
                || action == MotionEvent.ACTION_CANCEL) {
            if (rotatingGesture) {
                mapLayerDirty = true;
                scheduleGeometryLoad();
                postInvalidateOnAnimation();
            }
            rotatingGesture = false;
        }
    }

    private static float twoFingerAngle(MotionEvent event) {
        return (float) Math.toDegrees(Math.atan2(
                event.getY(1) - event.getY(0), event.getX(1) - event.getX(0)));
    }

    @Override public boolean performClick() {
        super.performClick();
        return true;
    }

    @Override protected void onDraw(Canvas canvas) {
        super.onDraw(canvas);
        if (!hasCenter) {
            drawCenteredText(canvas, "Waiting for a valid GPS location...");
            drawNorth(canvas);
            return;
        }
        if (zoningLayerVisible || topographicLayerVisible
                || OnlineMapTileLayer.isOnlineBase(baseLayer)) drawMapLayer(canvas);
        drawFacingHighlight(canvas);
        drawAdminPolygonLayers(canvas);
        if (administrativeBoundaryVisible) drawAdministrativeBoundary(canvas);
        if (anyMapLabelsVisible() && !continuousMovementActive) drawLabels(canvas);
        drawMeasurement(canvas);
        drawMeasurementModeHint(canvas);
        drawPhotoPins(canvas);
        if (locationLayerVisible) {
            drawMarker(canvas);
            drawPinnedMarker(canvas);
        }
        drawNorth(canvas);
        drawScale(canvas);
        if (topographicLayerVisible && topographicLayer.isInstalled()) {
            drawTopographicAttribution(canvas);
        } else if (OnlineMapTileLayer.isOnlineBase(baseLayer)) {
            drawOnlineMapAttribution(canvas);
        }
        if (loading && features.isEmpty()) drawCenteredText(canvas, "Loading zoning polygons...");
    }

    private void drawMapLayer(Canvas canvas) {
        refreshMapLayerIfNearEdge();
        if ((mapLayer == null || mapLayerDirty) && !mapLayerRendering) renderMapLayerAsync();
        if (mapLayer == null) return;
        canvas.save();
        canvas.rotate(mapRotationDegrees(), getWidth() / 2f, getHeight() / 2f);
        canvas.translate((float) (getWidth() / 2.0 + (layerCenterX - centerX) / metresPerPixel),
                (float) (getHeight() / 2.0 - (layerCenterY - centerY) / metresPerPixel));
        float scale = (float) (layerMetresPerPixel / metresPerPixel);
        canvas.scale(scale, scale);
        canvas.translate(-mapLayer.getWidth() / 2f, -mapLayer.getHeight() / 2f);
        canvas.drawBitmap(mapLayer, 0, 0, paint);
        canvas.restore();
    }

    private void renderMapLayerAsync() {
        if (getWidth() <= 0 || getHeight() <= 0) return;
        final long generation = ++renderGeneration;
        boolean rotated = isMapRotated();
        final int layerWidth = rotated
                ? (int) Math.ceil(rotationSafeLayerSize(getWidth(), getHeight())
                        * ROTATED_MAP_LAYER_OVERSCAN)
                : (int) Math.ceil(getWidth() * MAP_LAYER_OVERSCAN);
        final int layerHeight = rotated ? layerWidth
                : (int) Math.ceil(getHeight() * MAP_LAYER_OVERSCAN);
        final double renderCenterX = centerX;
        final double renderCenterY = centerY;
        final double renderMetresPerPixel = metresPerPixel;
        final float density = getResources().getDisplayMetrics().density;
        final boolean renderTopographic =
                topographicLayerVisible && topographicLayer.isInstalled();
        final String renderBaseLayer = baseLayer;
        final boolean renderOnlineBase = OnlineMapTileLayer.isOnlineBase(renderBaseLayer);
        final boolean renderZoning = zoningLayerVisible;
        final List<ZoningMapRepository.ZoningMapFeature> renderFeatures =
                new ArrayList<>(features);
        mapLayerRendering = true;
        mapLayerDirty = false;
        loader.execute(() -> {
            Bitmap rendered = null;
            try {
                long started = MAP_PERF_LOGS ? SystemClock.elapsedRealtimeNanos() : 0L;
                if (generation != renderGeneration) {
                    post(() -> mapLayerRendering = false);
                    return;
                }
                rendered = acquireMapLayerBitmap(layerWidth, layerHeight);
                rendered.eraseColor(MAP_BACKGROUND_COLOR);
                Canvas layerCanvas = new Canvas(rendered);
                Paint layerPaint = new Paint(Paint.ANTI_ALIAS_FLAG);
                layerCanvas.translate(
                        (float) (layerWidth / 2.0 - renderCenterX / renderMetresPerPixel),
                        (float) (layerHeight / 2.0 + renderCenterY / renderMetresPerPixel));
                layerCanvas.scale((float) (1.0 / renderMetresPerPixel),
                        (float) (-1.0 / renderMetresPerPixel));
                if (renderTopographic) {
                    double halfWidthMetres = layerWidth * renderMetresPerPixel / 2.0;
                    double halfHeightMetres = layerHeight * renderMetresPerPixel / 2.0;
                    topographicLayer.draw(layerCanvas,
                            renderCenterX - halfWidthMetres,
                            renderCenterY - halfHeightMetres,
                            renderCenterX + halfWidthMetres,
                            renderCenterY + halfHeightMetres,
                            () -> generation != renderGeneration
                                    || Thread.currentThread().isInterrupted());
                }
                if (renderOnlineBase) {
                    double halfWidthMetres = layerWidth * renderMetresPerPixel / 2.0;
                    double halfHeightMetres = layerHeight * renderMetresPerPixel / 2.0;
                    onlineMapTileLayer.draw(layerCanvas, renderBaseLayer,
                            renderCenterX, renderCenterY, renderMetresPerPixel,
                            renderCenterX - halfWidthMetres,
                            renderCenterY - halfHeightMetres,
                            renderCenterX + halfWidthMetres,
                            renderCenterY + halfHeightMetres,
                            () -> generation != renderGeneration
                                    || Thread.currentThread().isInterrupted());
                }
                if (renderZoning) {
                    for (ZoningMapRepository.ZoningMapFeature feature : renderFeatures) {
                        if (generation != renderGeneration || Thread.currentThread().isInterrupted()) {
                            releaseUnusedMapLayerBitmap(rendered);
                            post(() -> mapLayerRendering = false);
                            return;
                        }
                        drawFeaturePath(layerCanvas, feature, false, layerPaint,
                                renderMetresPerPixel, density);
                    }
                }
                if (MAP_PERF_LOGS) {
                    Log.d(TAG, "static render ms="
                            + ((SystemClock.elapsedRealtimeNanos() - started) / 1_000_000L)
                            + " features=" + renderFeatures.size()
                            + " mpp=" + renderMetresPerPixel
                            + " bitmap=" + layerWidth + "x" + layerHeight);
                }
                final Bitmap completed = rendered;
                post(() -> installRenderedMapLayer(completed, renderCenterX, renderCenterY,
                        renderMetresPerPixel, generation));
            } catch (RuntimeException e) {
                if (rendered != null) releaseUnusedMapLayerBitmap(rendered);
                post(() -> mapLayerRendering = false);
            }
        });
    }

    private Bitmap acquireMapLayerBitmap(int width, int height) {
        Bitmap reusable = spareMapLayer;
        spareMapLayer = null;
        if (reusable != null && !reusable.isRecycled()
                && reusable.getWidth() == width && reusable.getHeight() == height) {
            return reusable;
        }
        if (reusable != null && !reusable.isRecycled()) reusable.recycle();
        return Bitmap.createBitmap(width, height, Bitmap.Config.ARGB_8888);
    }

    private void releaseUnusedMapLayerBitmap(Bitmap bitmap) {
        if (bitmap == null || bitmap.isRecycled()) return;
        if (spareMapLayer == null) spareMapLayer = bitmap;
        else if (spareMapLayer != bitmap) bitmap.recycle();
    }

    private void drawFeaturePath(Canvas canvas, ZoningMapRepository.ZoningMapFeature feature,
                                 boolean highlighted, Paint layerPaint,
                                 double renderMetresPerPixel, float density) {
        Path path = feature.pathForMetresPerPixel(renderMetresPerPixel);
        layerPaint.setStyle(Paint.Style.FILL);
        layerPaint.setColor(withAlpha(
                GeoUtils.zoningColor(feature.zoneName), highlighted ? 165 : 105));
        canvas.drawPath(path, layerPaint);
        layerPaint.setStyle(Paint.Style.STROKE);
        float strokeDensity = boundaryStrokeDensity(renderMetresPerPixel, density);
        layerPaint.setStrokeWidth((float) (renderMetresPerPixel
                * (highlighted ? 2.2f : 1f) * strokeDensity));
        layerPaint.setColor(highlighted ? Color.WHITE : withAlpha(Color.WHITE, 150));
        canvas.drawPath(path, layerPaint);
    }

    private void drawFacingHighlight(Canvas canvas) {
        if (highlightedFeature == null || getWidth() <= 0 || getHeight() <= 0) return;
        canvas.save();
        canvas.rotate(mapRotationDegrees(), getWidth() / 2f, getHeight() / 2f);
        canvas.translate((float) (getWidth() / 2.0 - centerX / metresPerPixel),
                (float) (getHeight() / 2.0 + centerY / metresPerPixel));
        canvas.scale((float) (1.0 / metresPerPixel), (float) (-1.0 / metresPerPixel));
        drawFeaturePath(canvas, highlightedFeature, true, paint,
                metresPerPixel, getResources().getDisplayMetrics().density);
        canvas.restore();
    }

    private void installRenderedMapLayer(Bitmap rendered, double renderedCenterX,
                                         double renderedCenterY,
                                         double renderedMetresPerPixel,
                                         long generation) {
        mapLayerRendering = false;
        if (generation != renderGeneration || !isAttachedToWindow()) {
            releaseUnusedMapLayerBitmap(rendered);
            return;
        }
        Bitmap previousLayer = mapLayer;
        mapLayer = rendered;
        layerCenterX = renderedCenterX;
        layerCenterY = renderedCenterY;
        layerMetresPerPixel = renderedMetresPerPixel;
        if (previousLayer != null && previousLayer != rendered) {
            if (spareMapLayer == null && !previousLayer.isRecycled()
                    && previousLayer.getWidth() == rendered.getWidth()
                    && previousLayer.getHeight() == rendered.getHeight()) {
                spareMapLayer = previousLayer;
            } else {
                postDelayed(() -> {
                    if (!previousLayer.isRecycled()) previousLayer.recycle();
                }, 250L);
            }
        }
        postInvalidateOnAnimation();
    }

    private void refreshMapLayerIfNearEdge() {
        if (mapLayer == null || mapLayerDirty || mapLayerRendering
                || getWidth() <= 0 || getHeight() <= 0 || layerMetresPerPixel <= 0) return;
        double scaleChange = Math.abs(layerMetresPerPixel / metresPerPixel - 1.0);
        if (scaleChange > 0.18) {
            mapLayerDirty = true;
            requestGeometry(false);
            return;
        }
        double xPixels = Math.abs((centerX - layerCenterX) / metresPerPixel);
        double yPixels = Math.abs((centerY - layerCenterY) / metresPerPixel);
        double xLimit = Math.max(1.0, (mapLayer.getWidth() - getWidth()) * 0.48);
        double yLimit = Math.max(1.0, (mapLayer.getHeight() - getHeight()) * 0.48);
        if (xPixels > xLimit || yPixels > yLimit) {
            mapLayerDirty = true;
            requestGeometry(false);
        }
    }

    private void drawAdministrativeBoundary(Canvas canvas) {
        if (administrativeBoundaryPath == null) return;
        canvas.save();
        canvas.rotate(mapRotationDegrees(), getWidth() / 2f, getHeight() / 2f);
        canvas.translate((float) (getWidth() / 2.0 - centerX / metresPerPixel),
                (float) (getHeight() / 2.0 + centerY / metresPerPixel));
        canvas.scale((float) (1.0 / metresPerPixel), (float) (-1.0 / metresPerPixel));
        paint.setStyle(Paint.Style.FILL);
        paint.setColor(Color.argb(65, 0, 188, 212));
        canvas.drawPath(administrativeBoundaryPath, paint);
        paint.setStyle(Paint.Style.STROKE);
        paint.setStrokeWidth((float) (metresPerPixel * dp(4)));
        paint.setColor(Color.rgb(0, 229, 255));
        canvas.drawPath(administrativeBoundaryPath, paint);
        canvas.restore();
    }

    private void drawTopographicAttribution(Canvas canvas) {
        drawAttribution(canvas, TopographicMapLayer.ATTRIBUTION);
    }

    private void drawOnlineMapAttribution(Canvas canvas) {
        drawAttribution(canvas, OnlineMapTileLayer.attribution(baseLayer));
    }

    private void drawAttribution(Canvas canvas, String attribution) {
        if (attribution == null || attribution.trim().isEmpty()) return;
        paint.setTypeface(Typeface.DEFAULT);
        paint.setTextSize(dp(9));
        paint.setTextAlign(Paint.Align.RIGHT);
        Paint.FontMetrics metrics = paint.getFontMetrics();
        float padding = dp(5);
        float textWidth = paint.measureText(attribution);
        float right = getWidth() - dp(8);
        float bottom = getHeight() - dp(7);
        RectF background = new RectF(
                right - textWidth - padding * 2,
                bottom + metrics.ascent - padding,
                right,
                bottom + metrics.descent + padding);
        paint.setStyle(Paint.Style.FILL);
        paint.setColor(0xB81F2326);
        canvas.drawRoundRect(background, dp(3), dp(3), paint);
        paint.setColor(Color.WHITE);
        canvas.drawText(attribution, right - padding, bottom, paint);
        paint.setTextAlign(Paint.Align.LEFT);
    }

    private void drawAdminPolygonLayers(Canvas canvas) {
        if (!barangayPolygonsVisible && !districtPolygonsVisible) return;
        try {
            if (districtPolygonsVisible) drawAdminPolygons(canvas, districtPolygons, true);
            if (barangayPolygonsVisible) drawAdminPolygons(canvas, barangayPolygons, false);
        } catch (RuntimeException e) {
            if (districtPolygonsVisible) districtPolygonsVisible = false;
            if (barangayPolygonsVisible) barangayPolygonsVisible = false;
            districtPolygons = new ArrayList<>();
            barangayPolygons = new ArrayList<>();
        }
    }

    private void drawAdminPolygons(Canvas canvas, List<AdminBoundaryLookup.MapPolygon> polygons,
                                   boolean district) {
        if (polygons == null || polygons.isEmpty()) {
            requestAdminPolygons(district);
            return;
        }
        List<AdminBoundaryLookup.MapPolygon> visible = visibleAdminPolygons(polygons);
        if (visible.isEmpty()) return;
        canvas.save();
        canvas.rotate(mapRotationDegrees(), getWidth() / 2f, getHeight() / 2f);
        canvas.translate((float) (getWidth() / 2.0 - centerX / metresPerPixel),
                (float) (getHeight() / 2.0 + centerY / metresPerPixel));
        canvas.scale((float) (1.0 / metresPerPixel), (float) (-1.0 / metresPerPixel));
        if (!district) {
            paint.setStyle(Paint.Style.FILL);
            for (AdminBoundaryLookup.MapPolygon polygon : visible) {
                if (polygon == null || polygon.path == null) continue;
                paint.setColor(adminPolygonFillColor(polygon.group, false));
                canvas.drawPath(polygon.path, paint);
            }
        }
        paint.setStyle(Paint.Style.STROKE);
        paint.setStrokeWidth((float) (metresPerPixel * dp(district ? 3 : 1)));
        paint.setStrokeCap(district ? Paint.Cap.ROUND : Paint.Cap.BUTT);
        paint.setStrokeJoin(district ? Paint.Join.ROUND : Paint.Join.MITER);
        for (AdminBoundaryLookup.MapPolygon polygon : visible) {
            if (polygon == null || polygon.path == null) continue;
            paint.setColor(district ? adminPolygonStrokeColor(polygon.group)
                    : Color.argb(180, 0, 229, 255));
            canvas.drawPath(polygon.path, paint);
        }
        paint.setStrokeCap(Paint.Cap.BUTT);
        paint.setStrokeJoin(Paint.Join.MITER);
        canvas.restore();
        drawAdminPolygonLabels(canvas, visible, district);
    }

    private List<AdminBoundaryLookup.MapPolygon> visibleAdminPolygons(
            List<AdminBoundaryLookup.MapPolygon> polygons) {
        if (getWidth() <= 0 || getHeight() <= 0) return Collections.emptyList();
        List<AdminBoundaryLookup.MapPolygon> out = new ArrayList<>();
        float margin = dp(80);
        for (AdminBoundaryLookup.MapPolygon polygon : polygons) {
            if (polygon == null || polygon.path == null) continue;
            if (adminPolygonBoundsOnScreen(polygon, margin)) out.add(polygon);
        }
        return out;
    }

    private boolean adminPolygonBoundsOnScreen(AdminBoundaryLookup.MapPolygon polygon,
                                               float margin) {
        float[] a = worldToScreen(polygon.minX, polygon.minY);
        float[] b = worldToScreen(polygon.minX, polygon.maxY);
        float[] c = worldToScreen(polygon.maxX, polygon.minY);
        float[] d = worldToScreen(polygon.maxX, polygon.maxY);
        float minScreenX = Math.min(Math.min(a[0], b[0]), Math.min(c[0], d[0]));
        float maxScreenX = Math.max(Math.max(a[0], b[0]), Math.max(c[0], d[0]));
        float minScreenY = Math.min(Math.min(a[1], b[1]), Math.min(c[1], d[1]));
        float maxScreenY = Math.max(Math.max(a[1], b[1]), Math.max(c[1], d[1]));
        return maxScreenX >= -margin && minScreenX <= getWidth() + margin
                && maxScreenY >= -margin && minScreenY <= getHeight() + margin;
    }

    private void drawAdminPolygonLabels(Canvas canvas,
                                        List<AdminBoundaryLookup.MapPolygon> polygons,
                                        boolean district) {
        double zoom = ZoningLabelConfig.zoomForMetresPerPixel(metresPerPixel);
        float textSize = sp(district ? 13f : 10.5f);
        paint.setTypeface(Typeface.create(Typeface.SANS_SERIF,
                district ? Typeface.BOLD : Typeface.NORMAL));
        paint.setTextSize(textSize);
        paint.setTextAlign(Paint.Align.CENTER);
        for (AdminBoundaryLookup.MapPolygon polygon : polygons) {
            String label = polygon.name == null ? "" : polygon.name.trim();
            if (label.isEmpty()) continue;
            float[] point = worldToScreen(polygon.labelX, polygon.labelY);
            float margin = dp(60);
            if (point[0] < -margin || point[0] > getWidth() + margin
                    || point[1] < -margin || point[1] > getHeight() + margin) continue;
            drawOutlinedAdminLabel(canvas, labelLines(label, textSize, zoom),
                    point[0], point[1], textSize, district);
        }
    }

    private void drawOutlinedAdminLabel(Canvas canvas, String[] lines, float x, float y,
                                        float textSize, boolean district) {
        if (lines == null || lines.length == 0) return;
        float lineHeight = textSize * 1.12f;
        float totalHeight = lines.length * lineHeight;
        float baseline = y - totalHeight / 2f - (paint.ascent() + paint.descent()) / 2f;
        paint.setStyle(Paint.Style.STROKE);
        paint.setStrokeWidth(dp(district ? 3 : 2));
        paint.setColor(Color.argb(district ? 225 : 205, 0, 0, 0));
        for (int i = 0; i < lines.length; i++) {
            canvas.drawText(lines[i], x, baseline + i * lineHeight, paint);
        }
        paint.setStyle(Paint.Style.FILL);
        paint.setColor(district ? Color.rgb(255, 245, 157) : Color.WHITE);
        for (int i = 0; i < lines.length; i++) {
            canvas.drawText(lines[i], x, baseline + i * lineHeight, paint);
        }
    }

    private void requestAdminPolygons(boolean district) {
        if (district) {
            if (districtPolygonsLoading || !districtPolygons.isEmpty()) return;
            districtPolygonsLoading = true;
        } else {
            if (barangayPolygonsLoading || !barangayPolygons.isEmpty()) return;
            barangayPolygonsLoading = true;
        }
        loader.execute(() -> {
            try {
                List<AdminBoundaryLookup.MapPolygon> loaded =
                        AdminBoundaryLookup.mapPolygons(getContext(), district);
                post(() -> {
                    if (district) {
                        districtPolygons = loaded;
                        districtPolygonsLoading = false;
                    } else {
                        barangayPolygons = loaded;
                        barangayPolygonsLoading = false;
                    }
                    postInvalidateOnAnimation();
                });
            } catch (Throwable e) {
                post(() -> {
                    if (district) districtPolygons = new ArrayList<>();
                    else barangayPolygons = new ArrayList<>();
                    if (district) districtPolygonsLoading = false;
                    else barangayPolygonsLoading = false;
                });
            }
        });
    }

    private static int adminPolygonFillColor(String key, boolean district) {
        int hash = key == null ? 0 : key.hashCode();
        int[] palette = district
                ? new int[]{0xFF1565C0, 0xFF2E7D32, 0xFF6A1B9A, 0xFF00838F, 0xFFAD1457}
                : new int[]{0xFF1976D2, 0xFF388E3C, 0xFF7B1FA2, 0xFF0097A7, 0xFFC2185B};
        int color = palette[(hash & 0x7fffffff) % palette.length];
        return Color.argb(district ? 42 : 28,
                Color.red(color), Color.green(color), Color.blue(color));
    }

    private static int adminPolygonStrokeColor(String key) {
        int hash = key == null ? 0 : key.hashCode();
        int[] palette = {
                0xFFFFEB3B, 0xFF80DEEA, 0xFFFFAB91, 0xFFA5D6A7,
                0xFFCE93D8, 0xFFFFCC80, 0xFF90CAF9, 0xFFEF9A9A
        };
        int color = palette[(hash & 0x7fffffff) % palette.length];
        return Color.argb(220, Color.red(color), Color.green(color), Color.blue(color));
    }

    private void drawLabels(Canvas canvas) {
        if (features.isEmpty() || getWidth() <= 0 || getHeight() <= 0) return;
        double zoom = ZoningLabelConfig.zoomForMetresPerPixel(metresPerPixel);
        float textSize = sp(ZoningLabelConfig.textSizeSp(zoom));
        paint.setTypeface(Typeface.create(Typeface.SANS_SERIF,
                zoom >= 15.0 ? Typeface.BOLD : Typeface.NORMAL));
        paint.setTextSize(textSize);
        paint.setTextAlign(Paint.Align.CENTER);
        long now = SystemClock.uptimeMillis();
        if (shouldRebuildLabelLayout(now, textSize)) {
            rebuildLabelLayout(zoom, textSize, now);
        } else {
            updateLabelScreenPositions();
        }
        drawLabelStates(canvas, now);
    }

    private boolean anyMapLabelsVisible() {
        return zoningLabelsVisible || barangayLabelsVisible || districtLabelsVisible;
    }

    private boolean shouldRebuildLabelLayout(long now, float textSize) {
        if (labelStates.isEmpty()) {
            if (lastLabelLayoutAt == 0L || labelLayoutDirty
                    || now - lastLabelLayoutAt >= LABEL_LAYOUT_MIN_INTERVAL_MS) return true;
            removeCallbacks(delayedLabelLayout);
            postDelayed(delayedLabelLayout,
                    LABEL_LAYOUT_MIN_INTERVAL_MS - (now - lastLabelLayoutAt));
            return false;
        }
        boolean viewportChanged = labelLayoutWidth != getWidth()
                || labelLayoutHeight != getHeight()
                || Math.abs(textSize - labelLayoutTextSize) > 0.1f;
        int labelMode = labelModeForScale(scaleDistanceMetres(metresPerPixel, dp(110)));
        double panPixels = Math.hypot(centerX - labelLayoutCenterX,
                centerY - labelLayoutCenterY) / Math.max(0.01, metresPerPixel);
        double scaleDelta = labelLayoutMetresPerPixel <= 0.0
                ? 1.0 : Math.abs(metresPerPixel / labelLayoutMetresPerPixel - 1.0);
        double rotationDelta = Math.abs(normalizeRotationDelta(
                mapRotationDegrees() - labelLayoutRotationDegrees));
        boolean movedEnough = panPixels > dp(LABEL_LAYOUT_PAN_THRESHOLD_DP)
                || scaleDelta > LABEL_LAYOUT_SCALE_THRESHOLD
                || rotationDelta > LABEL_LAYOUT_ROTATION_THRESHOLD_DEGREES
                || labelMode != labelLayoutMode;
        if (!(labelLayoutDirty || viewportChanged || movedEnough)) return false;
        long elapsed = now - lastLabelLayoutAt;
        if (lastLabelLayoutAt == 0L || elapsed >= LABEL_LAYOUT_MIN_INTERVAL_MS) return true;
        removeCallbacks(delayedLabelLayout);
        postDelayed(delayedLabelLayout, LABEL_LAYOUT_MIN_INTERVAL_MS - elapsed);
        return false;
    }

    private void rebuildLabelLayout(double zoom, float textSize, long now) {
        List<ZoningLabelCandidate> candidates = buildLabelCandidates(zoom, textSize);
        Set<Long> previouslyVisible = new HashSet<>();
        for (Map.Entry<Long, LabelVisualState> entry : labelStates.entrySet()) {
            if (entry.getValue().targetVisible) previouslyVisible.add(entry.getKey());
        }
        List<ZoningLabelCandidate> accepted = ZoningLabelLayoutEngine.layout(
                candidates, labelExclusions(), zoom, previouslyVisible, getWidth(), getHeight());
        Set<Long> acceptedIds = ZoningLabelLayoutEngine.idsOf(accepted);
        for (ZoningLabelCandidate candidate : accepted) {
            LabelVisualState state = labelStates.get(candidate.id);
            if (state == null) {
                state = new LabelVisualState(candidate);
                state.opacity = 0f;
                labelStates.put(candidate.id, state);
            }
            state.update(candidate);
            state.setTarget(true, now);
        }
        for (LabelVisualState state : new ArrayList<>(labelStates.values())) {
            if (!acceptedIds.contains(state.id)) state.setTarget(false, now);
        }
        labelLayoutDirty = false;
        lastLabelLayoutAt = now;
        labelLayoutCenterX = centerX;
        labelLayoutCenterY = centerY;
        labelLayoutMetresPerPixel = metresPerPixel;
        labelLayoutRotationDegrees = mapRotationDegrees();
        labelLayoutTextSize = textSize;
        labelLayoutWidth = getWidth();
        labelLayoutHeight = getHeight();
        labelLayoutMode = labelModeForScale(scaleDistanceMetres(metresPerPixel, dp(110)));
    }

    private void updateLabelScreenPositions() {
        for (LabelVisualState state : labelStates.values()) {
            float[] point = worldToScreen(state.labelX, state.labelY);
            state.screenX = point[0];
            state.screenY = point[1];
        }
    }

    private void drawLabelStates(Canvas canvas, long now) {
        boolean animating = false;
        for (LabelVisualState state : new ArrayList<>(labelStates.values())) {
            float opacity = state.opacityAt(now);
            if (opacity <= 0.01f && !state.targetVisible) {
                labelStates.remove(state.id);
                continue;
            }
            drawDynamicLabel(canvas, state, opacity);
            if (state.animating(now)) animating = true;
        }
        paint.setTextAlign(Paint.Align.LEFT);
        paint.setTypeface(Typeface.DEFAULT);
        if (animating) postInvalidateOnAnimation();
    }

    private List<ZoningLabelCandidate> buildLabelCandidates(double zoom, float textSize) {
        List<ZoningLabelCandidate> candidates = new ArrayList<>();
        double scaleDistance = scaleDistanceMetres(metresPerPixel, dp(110));
        int labelMode = labelModeForScale(scaleDistance);
        Set<String> acceptedAdminLabels = new HashSet<>();
        long facingId = highlightedFeature == null ? Long.MIN_VALUE : highlightedFeature.id;
        long currentId = zoning == null || zoning.locationFeature == null
                ? Long.MIN_VALUE : zoning.locationFeature.id;
        long selectedId = measuredFeature == null ? Long.MIN_VALUE : measuredFeature.id;
        float centerScreenX = getWidth() / 2f;
        float centerScreenY = getHeight() / 2f;
        float buffer = dp(Math.round(ZoningLabelConfig.VIEWPORT_BUFFER_DP));
        for (ZoningMapRepository.ZoningMapFeature feature : features) {
            if (feature.labelPoint == null) continue;
            float[] point = worldToScreen(feature.labelPoint[0], feature.labelPoint[1]);
            if (point[0] < -buffer || point[0] > getWidth() + buffer
                    || point[1] < -buffer || point[1] > getHeight() + buffer) continue;
            String label = labelForScale(feature, scaleDistance);
            if (label.isEmpty()) continue;
            if (labelMode != 0) {
                String key = label.toLowerCase(Locale.US);
                if (acceptedAdminLabels.contains(key)) continue;
                acceptedAdminLabels.add(key);
            }
            String[] lines = labelLines(label, textSize, zoom);
            float lineHeight = textSize * 1.12f;
            float textWidth = 0f;
            for (String line : lines) textWidth = Math.max(textWidth, paint.measureText(line));
            float halfWidth = textWidth / 2f + dp((int) ZoningLabelConfig.COLLISION_PADDING_X_DP);
            float halfHeight = lines.length * lineHeight / 2f
                    + dp((int) ZoningLabelConfig.COLLISION_PADDING_Y_DP);
            ScreenCollisionRect rect = new ScreenCollisionRect(
                    point[0] - halfWidth, point[1] - halfHeight,
                    point[0] + halfWidth, point[1] + halfHeight);
            double featureWidth = Math.max(0d, feature.bounds[2] - feature.bounds[0]) / metresPerPixel;
            double featureHeight = Math.max(0d, feature.bounds[3] - feature.bounds[1]) / metresPerPixel;
            float visibleAreaScore = (float) Math.min(80_000d, featureWidth * featureHeight);
            float distanceToCenter = (float) Math.hypot(point[0] - centerScreenX, point[1] - centerScreenY);
            boolean centerFeature = centerX >= feature.bounds[0] && centerX <= feature.bounds[2]
                    && centerY >= feature.bounds[1] && centerY <= feature.bounds[3]
                    && ZoningGeometry.contains(feature.rings, centerX, centerY);
            candidates.add(new ZoningLabelCandidate(feature.id, label, lines, label,
                    feature.labelPoint[0], feature.labelPoint[1], feature.areaSquareMetres,
                    feature.minimumLabelZoom, null, point[0], point[1], rect, textSize,
                    feature.id == selectedId, feature.id == facingId, feature.id == currentId,
                    centerFeature, visibleAreaScore, distanceToCenter,
                    labelStates.containsKey(feature.id)));
        }
        return candidates;
    }

    private String labelForScale(ZoningMapRepository.ZoningMapFeature feature,
                                 double scaleDistanceMetres) {
        if (feature == null) return "";
        int mode = labelModeForScale(scaleDistanceMetres);
        if (mode == 2) {
            if (!districtLabelsVisible) return "";
            return cleanMapLabel(feature.districtName, feature.zoneName);
        }
        if (mode == 1) {
            if (!barangayLabelsVisible) return "";
            return cleanMapLabel(feature.barangayName, feature.zoneName);
        }
        if (!zoningLabelsVisible) return "";
        return cleanMapLabel(ZoningNameFormatter.format(feature.zoneName), feature.zoneName);
    }

    private static int labelModeForScale(double scaleDistanceMetres) {
        if (scaleDistanceMetres > DISTRICT_LABEL_MIN_SCALE_METRES) return 2;
        if (scaleDistanceMetres >= BARANGAY_LABEL_MIN_SCALE_METRES) return 1;
        return 0;
    }

    private static String cleanMapLabel(String preferred, String fallback) {
        String label = preferred == null ? "" : preferred.trim();
        if (label.isEmpty()
                || AdminBoundaryLookup.UNKNOWN_BARANGAY.equalsIgnoreCase(label)
                || AdminBoundaryLookup.UNKNOWN_DISTRICT.equalsIgnoreCase(label)
                || AdminBoundaryLookup.UNAVAILABLE_ADDRESS.equalsIgnoreCase(label)) {
            label = fallback == null ? "" : fallback.trim();
        }
        return label;
    }

    private List<ScreenCollisionRect> labelExclusions() {
        List<ScreenCollisionRect> out = new ArrayList<>();
        out.addAll(uiExclusions);
        out.add(new ScreenCollisionRect(
                compassCenterX() - dp(32), compassCenterY() - dp(32),
                compassCenterX() + dp(32), compassCenterY() + dp(32)));
        out.add(new ScreenCollisionRect(overlayInsetLeft, getHeight() - dp(62),
                overlayInsetLeft + dp(180), getHeight()));
        return out;
    }

    private void drawDynamicLabel(Canvas canvas, LabelVisualState state, float opacity) {
        if (state.lines == null || state.lines.length == 0) return;
        int alpha = Math.max(0, Math.min(255, Math.round(opacity * 255f)));
        if (alpha <= 0) return;
        float margin = dp(220);
        if (state.screenX < -margin || state.screenX > getWidth() + margin
                || state.screenY < -margin || state.screenY > getHeight() + margin) return;
        paint.setTypeface(Typeface.create(Typeface.SANS_SERIF,
                state.emphasis ? Typeface.BOLD : Typeface.NORMAL));
        paint.setTextSize(state.textSize);
        paint.setTextAlign(Paint.Align.CENTER);
        float lineHeight = state.textSize * 1.12f;
        float totalHeight = state.lines.length * lineHeight;
        float baseline = state.screenY - totalHeight / 2f - (paint.ascent() + paint.descent()) / 2f;
        paint.setStyle(Paint.Style.STROKE);
        paint.setStrokeWidth(dp(state.emphasis ? 3 : 2));
        paint.setColor(Color.argb(Math.round(alpha * 0.82f), 0, 0, 0));
        for (int i = 0; i < state.lines.length; i++) {
            canvas.drawText(state.lines[i], state.screenX, baseline + i * lineHeight, paint);
        }
        paint.setStyle(Paint.Style.FILL);
        paint.setColor(Color.argb(alpha, 255, 255, 255));
        for (int i = 0; i < state.lines.length; i++) {
            canvas.drawText(state.lines[i], state.screenX, baseline + i * lineHeight, paint);
        }
    }

    private String[] labelLines(String label, float textSize, double zoom) {
        float maxWidth = dp(zoom >= 15.0 ? 190 : zoom >= 13.0 ? 160 : 135);
        if (paint.measureText(label) <= maxWidth) return new String[]{label};
        String[] words = label.split("\\s+");
        StringBuilder first = new StringBuilder();
        StringBuilder second = new StringBuilder();
        for (String word : words) {
            StringBuilder target = first.length() == 0
                    || paint.measureText(first + " " + word) <= maxWidth ? first : second;
            if (target.length() > 0) target.append(' ');
            target.append(word);
        }
        if (second.length() == 0) return new String[]{ellipsize(label, maxWidth)};
        return new String[]{ellipsize(first.toString(), maxWidth),
                ellipsize(second.toString(), maxWidth)};
    }

    private String ellipsize(String text, float maxWidth) {
        if (paint.measureText(text) <= maxWidth) return text;
        String suffix = "...";
        int end = text.length();
        while (end > 0 && paint.measureText(text.substring(0, end) + suffix) > maxWidth) {
            end--;
        }
        return text.substring(0, Math.max(0, end)) + suffix;
    }

    private float sp(float value) {
        return value * getResources().getDisplayMetrics().scaledDensity;
    }

    private static final class LabelVisualState {
        final long id;
        String[] lines;
        double labelX;
        double labelY;
        float screenX;
        float screenY;
        float textSize;
        boolean emphasis;
        boolean targetVisible;
        float opacity;
        long animationStartAt;
        float animationStartOpacity;

        LabelVisualState(ZoningLabelCandidate candidate) {
            id = candidate.id;
            update(candidate);
        }

        void update(ZoningLabelCandidate candidate) {
            lines = candidate.lines;
            labelX = candidate.labelX;
            labelY = candidate.labelY;
            screenX = candidate.screenX;
            screenY = candidate.screenY;
            textSize = candidate.textSize;
            emphasis = candidate.highPriority();
        }

        void setTarget(boolean visible, long now) {
            if (targetVisible == visible && animationStartAt != 0L) return;
            targetVisible = visible;
            animationStartAt = now;
            animationStartOpacity = opacity;
        }

        float opacityAt(long now) {
            long duration = targetVisible ? ZoningLabelConfig.FADE_IN_MS : ZoningLabelConfig.FADE_OUT_MS;
            float t = duration <= 0L ? 1f : Math.min(1f, (now - animationStartAt) / (float) duration);
            float eased = targetVisible ? (1f - (1f - t) * (1f - t)) : (t * t);
            float target = targetVisible ? 1f : 0f;
            opacity = animationStartOpacity + (target - animationStartOpacity) * eased;
            return opacity;
        }

        boolean animating(long now) {
            long duration = targetVisible ? ZoningLabelConfig.FADE_IN_MS : ZoningLabelConfig.FADE_OUT_MS;
            return now - animationStartAt < duration;
        }
    }

    private void drawMarker(Canvas canvas) {
        if (location == null) return;
        float[] point;
        if (hasDisplayedLocation) {
            point = worldToScreen(displayedLocationX, displayedLocationY);
        } else {
            double[] xy = ZoningLookup.project(location.getLatitude(), location.getLongitude());
            point = worldToScreen(xy[0], xy[1]);
        }
        float x = point[0], y = point[1];
        if (location.hasAccuracy()) {
            paint.setStyle(Paint.Style.FILL);
            paint.setColor(Color.argb(35, 33, 150, 243));
            canvas.drawCircle(x, y, (float) (location.getAccuracy() / metresPerPixel), paint);
            paint.setStyle(Paint.Style.STROKE);
            paint.setStrokeWidth(dp(1));
            paint.setColor(Color.argb(140, 100, 181, 246));
            canvas.drawCircle(x, y, (float) (location.getAccuracy() / metresPerPixel), paint);
        }
        if (cameraBearing != null) {
            double screenBearing = cameraBearing + mapRotationDegrees();
            double radians = Math.toRadians(screenBearing);
            float tipX = x + (float) Math.sin(radians) * dp(32);
            float tipY = y - (float) Math.cos(radians) * dp(32);
            Path cone = new Path();
            double left = Math.toRadians(screenBearing - 22);
            double right = Math.toRadians(screenBearing + 22);
            cone.moveTo(x, y);
            cone.lineTo(x + (float) Math.sin(left) * dp(58), y - (float) Math.cos(left) * dp(58));
            cone.lineTo(x + (float) Math.sin(right) * dp(58), y - (float) Math.cos(right) * dp(58));
            cone.close();
            paint.setStyle(Paint.Style.FILL);
            paint.setColor(Color.argb(48, 255, 235, 59));
            canvas.drawPath(cone, paint);

            Path arrow = new Path();
            arrow.moveTo(tipX, tipY);
            arrow.lineTo(x + (float) Math.sin(radians - 0.55) * dp(13),
                    y - (float) Math.cos(radians - 0.55) * dp(13));
            arrow.lineTo(x + (float) Math.sin(radians + 0.55) * dp(13),
                    y - (float) Math.cos(radians + 0.55) * dp(13));
            arrow.close();
            paint.setColor(Color.rgb(255, 235, 59));
            canvas.drawPath(arrow, paint);
        }
        paint.setStyle(Paint.Style.FILL);
        paint.setColor(Color.WHITE);
        canvas.drawCircle(x, y, dp(7), paint);
        paint.setColor(Color.rgb(25, 118, 210));
        canvas.drawCircle(x, y, dp(4), paint);
    }

    private void drawPinnedMarker(Canvas canvas) {
        if (pinnedLocation == null) return;
        double[] xy = ZoningLookup.project(
                pinnedLocation.getLatitude(), pinnedLocation.getLongitude());
        float[] point = worldToScreen(xy[0], xy[1]);
        float x = point[0], y = point[1];
        if (pinnedLocation.hasAccuracy()) {
            paint.setStyle(Paint.Style.FILL);
            paint.setColor(Color.argb(35, 0, 188, 212));
            canvas.drawCircle(x, y, (float) (pinnedLocation.getAccuracy() / metresPerPixel), paint);
            paint.setStyle(Paint.Style.STROKE);
            paint.setStrokeWidth(dp(1));
            paint.setColor(Color.argb(170, 0, 229, 255));
            canvas.drawCircle(x, y, (float) (pinnedLocation.getAccuracy() / metresPerPixel), paint);
        }
        if (pinnedBearing != null) {
            double screenBearing = pinnedBearing + mapRotationDegrees();
            double radians = Math.toRadians(screenBearing);
            Path direction = new Path();
            direction.moveTo(x + (float) Math.sin(radians) * dp(38),
                    y - dp(16) - (float) Math.cos(radians) * dp(38));
            double left = Math.toRadians(screenBearing - 24);
            double right = Math.toRadians(screenBearing + 24);
            direction.lineTo(x + (float) Math.sin(left) * dp(17),
                    y - dp(16) - (float) Math.cos(left) * dp(17));
            direction.lineTo(x + (float) Math.sin(right) * dp(17),
                    y - dp(16) - (float) Math.cos(right) * dp(17));
            direction.close();
            paint.setStyle(Paint.Style.FILL);
            paint.setColor(Color.rgb(255, 193, 7));
            paint.setShadowLayer(dp(2), 0, dp(1), Color.BLACK);
            canvas.drawPath(direction, paint);
            paint.clearShadowLayer();
        }
        Path pin = new Path();
        pin.moveTo(x, y);
        pin.cubicTo(x - dp(3), y - dp(5), x - dp(12), y - dp(13), x - dp(12), y - dp(23));
        pin.cubicTo(x - dp(12), y - dp(39), x + dp(12), y - dp(39), x + dp(12), y - dp(23));
        pin.cubicTo(x + dp(12), y - dp(13), x + dp(3), y - dp(5), x, y);
        paint.setStyle(Paint.Style.FILL);
        paint.setColor(Color.rgb(0, 188, 212));
        paint.setShadowLayer(dp(3), 0, dp(2), Color.BLACK);
        canvas.drawPath(pin, paint);
        paint.clearShadowLayer();
        paint.setColor(Color.WHITE);
        canvas.drawCircle(x, y - dp(24), dp(5), paint);
        paint.setColor(Color.rgb(38, 50, 56));
        canvas.drawCircle(x, y - dp(24), dp(2), paint);
    }

    private void drawMeasurement(Canvas canvas) {
        if (measurementMode == MEASURE_BOUNDARY
                || measurementMode == MEASURE_DISTANCE
                || measurementMode == MEASURE_AREA) {
            drawPointMeasurement(canvas);
            return;
        }
        if (location == null || measuredBoundaryPoint == null) return;
        double[] origin = ZoningLookup.project(location.getLatitude(), location.getLongitude());
        float[] start = worldToScreen(origin[0], origin[1]);
        float[] end = worldToScreen(measuredBoundaryPoint[0], measuredBoundaryPoint[1]);
        paint.setStyle(Paint.Style.STROKE);
        paint.setStrokeWidth(dp(2));
        paint.setColor(Color.rgb(255, 235, 59));
        paint.setShadowLayer(dp(2), 0, dp(1), Color.BLACK);
        canvas.drawLine(start[0], start[1], end[0], end[1], paint);
        paint.clearShadowLayer();

        String label = String.format(Locale.US, "%.1f m", measuredBoundaryPoint[2]);
        paint.setTextSize(dp(11));
        paint.setStyle(Paint.Style.FILL);
        float textWidth = paint.measureText(label);
        float textPadding = dp(6);
        float labelHeight = dp(19);
        float labelHalfWidth = textWidth / 2f + textPadding;
        PointF labelPoint = visibleLineLabelPoint(start[0], start[1], end[0], end[1],
                labelHalfWidth + dp(4), labelHeight + dp(4),
                getWidth() - labelHalfWidth - dp(4), getHeight() - dp(8));
        float x = labelPoint.x;
        float y = labelPoint.y;
        paint.setColor(Color.argb(225, 32, 36, 40));
        canvas.drawRoundRect(x - labelHalfWidth, y - labelHeight,
                x + labelHalfWidth, y + dp(4), dp(5), dp(5), paint);
        paint.setColor(Color.WHITE);
        canvas.drawText(label, x - textWidth / 2f, y, paint);
    }

    private void drawPointMeasurement(Canvas canvas) {
        if (measurementPoints.isEmpty()) return;
        paint.setStyle(Paint.Style.STROKE);
        paint.setStrokeWidth(dp(2));
        paint.setColor(Color.rgb(255, 235, 59));
        paint.setShadowLayer(dp(2), 0, dp(1), Color.BLACK);
        Path path = new Path();
        float[] first = worldToScreen(measurementPoints.get(0)[0], measurementPoints.get(0)[1]);
        path.moveTo(first[0], first[1]);
        for (int i = 1; i < measurementPoints.size(); i++) {
            float[] point = worldToScreen(measurementPoints.get(i)[0], measurementPoints.get(i)[1]);
            path.lineTo(point[0], point[1]);
        }
        boolean closedArea = measurementMode == MEASURE_AREA && measurementPoints.size() >= 3;
        if (closedArea) {
            path.close();
            paint.setStyle(Paint.Style.FILL);
            paint.setColor(Color.argb(54, 255, 235, 59));
            paint.clearShadowLayer();
            canvas.drawPath(path, paint);
            paint.setStyle(Paint.Style.STROKE);
            paint.setStrokeWidth(dp(2));
            paint.setColor(Color.rgb(255, 235, 59));
            paint.setShadowLayer(dp(2), 0, dp(1), Color.BLACK);
        }
        canvas.drawPath(path, paint);
        paint.clearShadowLayer();

        paint.setStyle(Paint.Style.FILL);
        paint.setColor(Color.rgb(255, 235, 59));
        for (double[] world : measurementPoints) {
            float[] point = worldToScreen(world[0], world[1]);
            canvas.drawCircle(point[0], point[1], dp(4), paint);
        }
        if (measurementPoints.size() < 2) return;
        boolean area = measurementMode == MEASURE_AREA && measurementPoints.size() >= 3;
        List<RectF> segmentLabelBounds = new ArrayList<>();
        if (area || measurementMode == MEASURE_DISTANCE) {
            segmentLabelBounds = drawMeasurementSegmentLabels(canvas, area);
        }
        String label = area ? formatArea(polygonArea(measurementPoints))
                : formatDistance(polylineDistance(measurementPoints));
        if (measurementMode == MEASURE_DISTANCE && measurementPoints.size() > 2) {
            label = "Total: " + label;
        }
        paint.setTextSize(dp(11));
        float labelHalfWidth = paint.measureText(label) / 2f + dp(6);
        float labelHeight = dp(19);
        if (area) {
            double[] center = polygonLabelCenter(measurementPoints);
            float[] labelPoint = worldToScreen(center[0], center[1]);
            if (labelPoint[0] + labelHalfWidth < 0 || labelPoint[0] - labelHalfWidth > getWidth()
                    || labelPoint[1] + dp(4) < 0 || labelPoint[1] - labelHeight > getHeight()) {
                return;
            }
            drawMeasurementLabel(canvas, label, labelPoint[0], labelPoint[1], false);
            return;
        }
        PointF labelPoint = measurementTotalLabelPoint(labelHalfWidth + dp(4),
                labelHeight + dp(4), getWidth() - labelHalfWidth - dp(4),
                getHeight() - dp(8), labelHalfWidth, labelHeight, segmentLabelBounds);
        if (labelPoint == null) return;
        drawMeasurementLabel(canvas, label, labelPoint.x, labelPoint.y, true);
    }

    private List<RectF> drawMeasurementSegmentLabels(Canvas canvas, boolean closedArea) {
        List<RectF> bounds = new ArrayList<>();
        if (measurementPoints.size() < 2) return bounds;
        int count = closedArea ? measurementPoints.size() : measurementPoints.size() - 1;
        for (int i = 0; i < count; i++) {
            double[] aWorld = measurementPoints.get(i);
            double[] bWorld = measurementPoints.get((i + 1) % measurementPoints.size());
            String label = formatDistance(Math.hypot(bWorld[0] - aWorld[0],
                    bWorld[1] - aWorld[1]));
            paint.setTextSize(dp(10));
            float labelHalfWidth = paint.measureText(label) / 2f + dp(5);
            float labelHeight = dp(17);
            float[] a = worldToScreen(aWorld[0], aWorld[1]);
            float[] b = worldToScreen(bWorld[0], bWorld[1]);
            PointF point = segmentLabelPoint(a[0], a[1], b[0], b[1],
                    labelHalfWidth + dp(4), labelHeight + dp(4),
                    getWidth() - labelHalfWidth - dp(4), getHeight() - dp(8));
            if (point == null) continue;
            RectF rect = drawMeasurementLabel(canvas, label, point.x, point.y, true);
            if (rect != null) bounds.add(rect);
        }
        return bounds;
    }

    private RectF drawMeasurementLabel(Canvas canvas, String label, float x, float y,
                                      boolean clampToScreen) {
        paint.setTextSize(dp(11));
        paint.setStyle(Paint.Style.FILL);
        float textWidth = paint.measureText(label);
        float textPadding = dp(6);
        float labelHeight = dp(19);
        float labelHalfWidth = textWidth / 2f + textPadding;
        if (clampToScreen) {
            x = clampFloat(x, labelHalfWidth + dp(4), getWidth() - labelHalfWidth - dp(4));
            y = clampFloat(y, labelHeight + dp(4), getHeight() - dp(8));
        }
        RectF rect = new RectF(x - labelHalfWidth, y - labelHeight,
                x + labelHalfWidth, y + dp(4));
        paint.setColor(Color.argb(225, 32, 36, 40));
        canvas.drawRoundRect(rect, dp(5), dp(5), paint);
        paint.setColor(Color.WHITE);
        canvas.drawText(label, x - textWidth / 2f, y, paint);
        return rect;
    }

    private PointF distanceMeasurementLabelPoint(float minX, float minY, float maxX, float maxY) {
        if (measurementPoints.size() < 2) return null;
        for (int i = measurementPoints.size() - 1; i > 0; i--) {
            double[] aWorld = measurementPoints.get(i - 1);
            double[] bWorld = measurementPoints.get(i);
            float[] a = worldToScreen(aWorld[0], aWorld[1]);
            float[] b = worldToScreen(bWorld[0], bWorld[1]);
            float centerX = (a[0] + b[0]) / 2f;
            float centerY = (a[1] + b[1]) / 2f;
            if (centerX >= minX && centerX <= maxX
                    && centerY >= minY && centerY <= maxY) {
                return new PointF(centerX, centerY);
            }
            PointF visible = visibleSegmentMidpoint(a[0], a[1], b[0], b[1],
                    minX, minY, maxX, maxY);
            if (visible != null) return visible;
        }
        return null;
    }

    private PointF measurementTotalLabelPoint(float minX, float minY, float maxX, float maxY,
                                             float labelHalfWidth, float labelHeight,
                                             List<RectF> blockedLabels) {
        PointF center = polylineVisualCenter();
        if (center != null) {
            float[][] offsets = new float[][]{
                    {0f, -dp(34)}, {0f, dp(34)}, {dp(46), 0f}, {-dp(46), 0f},
                    {dp(42), -dp(30)}, {-dp(42), -dp(30)}, {dp(42), dp(30)}, {-dp(42), dp(30)},
                    {0f, 0f}
            };
            for (float[] offset : offsets) {
                PointF candidate = new PointF(center.x + offset[0], center.y + offset[1]);
                if (candidate.x < minX || candidate.x > maxX
                        || candidate.y < minY || candidate.y > maxY) continue;
                RectF rect = labelRect(candidate.x, candidate.y, labelHalfWidth, labelHeight);
                if (rectIntersectsAny(rect, blockedLabels)) continue;
                if (rectIntersectsMeasurementSegments(rect)) continue;
                return candidate;
            }
        }
        return distanceMeasurementLabelPoint(minX, minY, maxX, maxY);
    }

    private RectF labelRect(float x, float y, float labelHalfWidth, float labelHeight) {
        return new RectF(x - labelHalfWidth, y - labelHeight,
                x + labelHalfWidth, y + dp(4));
    }

    private static boolean rectIntersectsAny(RectF rect, List<RectF> others) {
        if (rect == null || others == null) return false;
        for (RectF other : others) if (other != null && RectF.intersects(rect, other)) return true;
        return false;
    }

    private boolean rectIntersectsMeasurementSegments(RectF rect) {
        if (rect == null || measurementPoints.size() < 2) return false;
        for (int i = 1; i < measurementPoints.size(); i++) {
            double[] aWorld = measurementPoints.get(i - 1);
            double[] bWorld = measurementPoints.get(i);
            float[] a = worldToScreen(aWorld[0], aWorld[1]);
            float[] b = worldToScreen(bWorld[0], bWorld[1]);
            if (lineIntersectsRect(a[0], a[1], b[0], b[1], rect)) return true;
        }
        return false;
    }

    private static boolean lineIntersectsRect(float x1, float y1, float x2, float y2, RectF rect) {
        if (rect.contains(x1, y1) || rect.contains(x2, y2)) return true;
        return linesIntersect(x1, y1, x2, y2, rect.left, rect.top, rect.right, rect.top)
                || linesIntersect(x1, y1, x2, y2, rect.right, rect.top, rect.right, rect.bottom)
                || linesIntersect(x1, y1, x2, y2, rect.right, rect.bottom, rect.left, rect.bottom)
                || linesIntersect(x1, y1, x2, y2, rect.left, rect.bottom, rect.left, rect.top);
    }

    private static float distanceToSegment(float px, float py, float ax, float ay, float bx, float by) {
        float dx = bx - ax;
        float dy = by - ay;
        float lengthSquared = dx * dx + dy * dy;
        if (lengthSquared <= 0f) return (float) Math.hypot(px - ax, py - ay);
        float t = ((px - ax) * dx + (py - ay) * dy) / lengthSquared;
        t = Math.max(0f, Math.min(1f, t));
        float x = ax + t * dx;
        float y = ay + t * dy;
        return (float) Math.hypot(px - x, py - y);
    }

    private static boolean linesIntersect(float ax, float ay, float bx, float by,
                                          float cx, float cy, float dx, float dy) {
        float abx = bx - ax, aby = by - ay;
        float acx = cx - ax, acy = cy - ay;
        float adx = dx - ax, ady = dy - ay;
        float cdx = dx - cx, cdy = dy - cy;
        float cax = ax - cx, cay = ay - cy;
        float cbx = bx - cx, cby = by - cy;
        float c1 = cross(abx, aby, acx, acy);
        float c2 = cross(abx, aby, adx, ady);
        float c3 = cross(cdx, cdy, cax, cay);
        float c4 = cross(cdx, cdy, cbx, cby);
        return c1 * c2 <= 0f && c3 * c4 <= 0f;
    }

    private static float cross(float ax, float ay, float bx, float by) {
        return ax * by - ay * bx;
    }

    private static float cross(float ax, float ay, float bx, float by, float cx, float cy) {
        return cross(bx - ax, by - ay, cx - ax, cy - ay);
    }

    private PointF polylineVisualCenter() {
        if (measurementPoints.size() < 2) return null;
        double total = 0.0;
        double sx = 0.0, sy = 0.0;
        for (int i = 1; i < measurementPoints.size(); i++) {
            double[] a = measurementPoints.get(i - 1);
            double[] b = measurementPoints.get(i);
            double length = Math.hypot(b[0] - a[0], b[1] - a[1]);
            if (length <= 0.0) continue;
            sx += ((a[0] + b[0]) / 2.0) * length;
            sy += ((a[1] + b[1]) / 2.0) * length;
            total += length;
        }
        if (total <= 0.0) {
            double[] last = measurementPoints.get(measurementPoints.size() - 1);
            float[] point = worldToScreen(last[0], last[1]);
            return new PointF(point[0], point[1]);
        }
        float[] point = worldToScreen(sx / total, sy / total);
        return new PointF(point[0], point[1]);
    }

    private PointF segmentLabelPoint(float startX, float startY, float endX, float endY,
                                     float minX, float minY, float maxX, float maxY) {
        float centerX = (startX + endX) / 2f;
        float centerY = (startY + endY) / 2f;
        if (centerX >= minX && centerX <= maxX && centerY >= minY && centerY <= maxY) {
            return new PointF(centerX, centerY);
        }
        return visibleSegmentMidpoint(startX, startY, endX, endY, minX, minY, maxX, maxY);
    }

    private PointF visibleSegmentMidpoint(float startX, float startY, float endX, float endY,
                                          float minX, float minY, float maxX, float maxY) {
        float[] range = {0f, 1f};
        float dx = endX - startX;
        float dy = endY - startY;
        boolean visible = clipLineParameter(-dx, startX - minX, range)
                && clipLineParameter(dx, maxX - startX, range)
                && clipLineParameter(-dy, startY - minY, range)
                && clipLineParameter(dy, maxY - startY, range);
        if (!visible || range[0] > range[1]) return null;
        float t = (range[0] + range[1]) / 2f;
        return new PointF(startX + dx * t, startY + dy * t);
    }

    private double[] polygonLabelCenter(List<double[]> points) {
        if (points.size() < 3) return points.get(points.size() - 1);
        double twiceArea = 0.0;
        double cx = 0.0, cy = 0.0;
        for (int i = 0; i < points.size(); i++) {
            double[] current = points.get(i);
            double[] next = points.get((i + 1) % points.size());
            double cross = current[0] * next[1] - next[0] * current[1];
            twiceArea += cross;
            cx += (current[0] + next[0]) * cross;
            cy += (current[1] + next[1]) * cross;
        }
        if (Math.abs(twiceArea) > 1e-9) {
            return new double[]{cx / (3.0 * twiceArea), cy / (3.0 * twiceArea)};
        }
        double x = 0.0, y = 0.0;
        for (double[] point : points) {
            x += point[0];
            y += point[1];
        }
        return new double[]{x / points.size(), y / points.size()};
    }

    private void drawPhotoPins(Canvas canvas) {
        if (!photoPinsVisible || photoPins.isEmpty()) return;
        float size = dp(44);
        List<PhotoPinVisual> visuals = photoPinVisuals();
        for (PhotoPinVisual visual : visuals) {
            if (!visual.exploded) continue;
            PointF link = photoLeaderTarget(visual);
            int alpha = Math.round(210f * visual.explosionProgress);
            paint.setStyle(Paint.Style.STROKE);
            paint.setStrokeWidth(dp(1));
            paint.setColor(Color.argb(alpha, 255, 255, 255));
            canvas.drawLine(visual.anchorX, visual.anchorY, link.x, link.y, paint);
            paint.setStyle(Paint.Style.FILL);
            paint.setColor(Color.argb(Math.round(255f * visual.explosionProgress), 255, 255, 255));
            canvas.drawCircle(visual.anchorX, visual.anchorY, dp(3), paint);
        }
        for (PhotoPinVisual visual : visuals) {
            MapPhotoPin pin = visual.pin;
            float[] point = {visual.displayX, visual.displayY};
            float left = point[0] - size / 2f;
            float top = point[1] - size;
            if (left > getWidth() || left + size < 0 || top > getHeight() || top + size < 0) {
                continue;
            }
            RectF dst = new RectF(left, top, left + size, top + size);
            boolean selected = isMeasurementPhotoPin(pin);
            if (visual.clusterCount > 1 && !visual.exploded && shouldClusterPhotoPins()) {
                drawPhotoCluster(canvas, visual, dst, selected);
                continue;
            }
            Bitmap thumbnail = thumbnailForPin(pin);
            paint.setStyle(Paint.Style.FILL);
            paint.setColor(Color.argb(150, 0, 0, 0));
            canvas.drawRoundRect(dst.left + dp(2), dst.top + dp(3),
                    dst.right + dp(2), dst.bottom + dp(3), dp(9), dp(9), paint);
            if (thumbnail == null || thumbnail.isRecycled()) {
                drawPhotoPlaceholder(canvas, dst);
            } else {
                Path clip = new Path();
                clip.addRoundRect(dst, dp(8), dp(8), Path.Direction.CW);
                canvas.save();
                canvas.clipPath(clip);
                canvas.drawBitmap(thumbnail, null, dst, paint);
                canvas.restore();
            }
            paint.setStyle(Paint.Style.STROKE);
            paint.setStrokeWidth(selected ? dp(3) : dp(2));
            paint.setColor(selected ? Color.rgb(255, 235, 59) : Color.WHITE);
            canvas.drawRoundRect(dst, dp(8), dp(8), paint);
            paint.setStyle(Paint.Style.FILL);
            paint.setColor(selected ? Color.rgb(255, 235, 59) : Color.WHITE);
            if (!visual.exploded) {
                canvas.drawCircle(point[0], point[1], selected ? dp(6) : dp(4), paint);
            }
            if (selected) {
                paint.setStyle(Paint.Style.STROKE);
                paint.setStrokeWidth(dp(2));
                paint.setColor(Color.rgb(38, 50, 56));
                canvas.drawCircle(visual.exploded ? visual.anchorX : point[0],
                        visual.exploded ? visual.anchorY : point[1], dp(6), paint);
            }
        }
    }

    private void drawPhotoCluster(Canvas canvas, PhotoPinVisual visual, RectF dst,
                                  boolean selected) {
        paint.setStyle(Paint.Style.FILL);
        paint.setColor(Color.argb(175, 0, 0, 0));
        canvas.drawRoundRect(dst.left + dp(2), dst.top + dp(3),
                dst.right + dp(2), dst.bottom + dp(3), dp(9), dp(9), paint);
        Bitmap thumbnail = thumbnailForPin(visual.pin);
        if (thumbnail == null || thumbnail.isRecycled()) {
            drawPhotoPlaceholder(canvas, dst);
        } else {
            Path clip = new Path();
            clip.addRoundRect(dst, dp(8), dp(8), Path.Direction.CW);
            canvas.save();
            canvas.clipPath(clip);
            canvas.drawBitmap(thumbnail, null, dst, paint);
            canvas.restore();
        }
        paint.setStyle(Paint.Style.FILL);
        paint.setColor(Color.argb(115, 0, 0, 0));
        canvas.drawRoundRect(dst, dp(8), dp(8), paint);
        paint.setStyle(Paint.Style.STROKE);
        paint.setStrokeWidth(selected ? dp(3) : dp(2));
        paint.setColor(selected ? Color.rgb(255, 235, 59) : Color.WHITE);
        canvas.drawRoundRect(dst, dp(8), dp(8), paint);
        String count = visual.clusterCount > 999 ? "999+" : String.valueOf(visual.clusterCount);
        paint.setStyle(Paint.Style.FILL);
        paint.setColor(Color.WHITE);
        paint.setTextAlign(Paint.Align.CENTER);
        paint.setTypeface(Typeface.DEFAULT_BOLD);
        paint.setTextSize(dp(count.length() > 3 ? 12 : 14));
        Paint.FontMetrics fm = paint.getFontMetrics();
        canvas.drawText(count, dst.centerX(), dst.centerY() - (fm.ascent + fm.descent) / 2f, paint);
        paint.setTypeface(Typeface.DEFAULT);
        paint.setTextAlign(Paint.Align.LEFT);
    }

    private void drawPhotoPlaceholder(Canvas canvas, RectF dst) {
        paint.setStyle(Paint.Style.FILL);
        paint.setColor(Color.rgb(68, 78, 86));
        canvas.drawRoundRect(dst, dp(8), dp(8), paint);
        paint.setColor(Color.rgb(180, 190, 196));
        canvas.drawCircle(dst.centerX(), dst.centerY() - dp(4), dp(7), paint);
        Path mountain = new Path();
        mountain.moveTo(dst.left + dp(8), dst.bottom - dp(8));
        mountain.lineTo(dst.left + dp(19), dst.top + dp(23));
        mountain.lineTo(dst.left + dp(29), dst.bottom - dp(8));
        mountain.lineTo(dst.right - dp(7), dst.bottom - dp(8));
        mountain.close();
        canvas.drawPath(mountain, paint);
    }

    private Bitmap thumbnailForPin(MapPhotoPin pin) {
        if (pin == null || pin.key == null) return null;
        if (pin.thumbnail != null && !pin.thumbnail.isRecycled()) return pin.thumbnail;
        Bitmap cached = thumbnailCache.get(pin.thumbnailCacheKey());
        if (cached != null && !cached.isRecycled()) return cached;
        requestThumbnail(pin);
        return null;
    }

    private void requestThumbnail(MapPhotoPin pin) {
        String cacheKey = pin.thumbnailCacheKey();
        synchronized (thumbnailRequestsInFlight) {
            if (!thumbnailRequestsInFlight.add(cacheKey)) return;
        }
        thumbnailLoader.execute(() -> {
            Bitmap rounded = null;
            try {
                Bitmap loaded = GeoUtils.loadThumbnail(
                        getContext().getApplicationContext(), Uri.parse(pin.key),
                        PHOTO_THUMBNAIL_TARGET_PX);
                rounded = loaded == null ? null : GeoUtils.roundedBitmap(loaded, dp(8));
            } catch (Exception ignored) {
            }
            Bitmap completed = rounded;
            post(() -> {
                synchronized (thumbnailRequestsInFlight) {
                    thumbnailRequestsInFlight.remove(cacheKey);
                }
                if (completed != null && !completed.isRecycled()) {
                    thumbnailCache.put(cacheKey, completed);
                    cachedPhotoVisualSignature = "";
                    postInvalidateOnAnimation();
                }
            });
        });
    }

    private PointF photoLeaderTarget(PhotoPinVisual visual) {
        return photoLeaderTarget(visual.anchorX, visual.anchorY, visual.bounds);
    }

    private PointF photoLeaderTarget(float anchorX, float anchorY, RectF bounds) {
        float centerX = bounds.centerX();
        float centerY = bounds.centerY();
        float dx = anchorX - centerX;
        float dy = anchorY - centerY;
        if (Math.abs(dx) > Math.abs(dy)) {
            float x = dx > 0 ? bounds.right : bounds.left;
            float y = clampFloat(anchorY, bounds.top + dp(4),
                    bounds.bottom - dp(4));
            return new PointF(x, y);
        }
        float y = dy > 0 ? bounds.bottom : bounds.top;
        float x = clampFloat(anchorX, bounds.left + dp(4),
                bounds.right - dp(4));
        return new PointF(x, y);
    }

    private boolean isMeasurementPhotoPin(MapPhotoPin pin) {
        if (measurementMode == MEASURE_OFF || pin == null || pin.key == null) return false;
        for (String key : measurementPhotoKeys) {
            if (pin.key.equals(key)) return true;
        }
        return false;
    }

    private boolean handlePhotoPinTap(float screenX, float screenY) {
        if (!photoPinsVisible || photoPins.isEmpty()) return false;
        PhotoHit hit = photoPinHit(screenX, screenY);
        if (hit == null) return false;
        if (hit.clusterKeys.size() > 1 && !hit.visual.exploded) {
            if (!canExplodePhotoClusters()) {
                zoomToPhotoPin(hit.visual.pin);
                return true;
            }
            expandPhotoPins(hit.clusterKeys);
            return true;
        }
        if (measurementMode != MEASURE_OFF) return false;
        if (photoPinClickListener != null) {
            photoPinClickListener.onPhotoPinClick(hit.visual.pin.key);
            return true;
        }
        return false;
    }

    private boolean canExplodePhotoClusters() {
        return scaleDistanceMetres(metresPerPixel, dp(110))
                <= PHOTO_CLUSTER_EXPLODE_SCALE_METRES;
    }

    private void zoomToPhotoPin(MapPhotoPin pin) {
        if (pin == null) return;
        double[] world = photoPinWorldPoint(pin);
        zoomToPhotoClusterCenter(world[0], world[1],
                PHOTO_CLUSTER_EXPLODE_SCALE_METRES / Math.max(1f, dp(110)));
    }

    private void drawMeasurementModeHint(Canvas canvas) {
        if (measurementMode == MEASURE_OFF) return;
        String label = measurementModeLabel();
        if (measurementMode == MEASURE_BOUNDARY) label += " - tap 2 points/photos";
        else if (measurementMode == MEASURE_DISTANCE) label += " - tap points/photos";
        else if (measurementMode == MEASURE_AREA) label += " - tap area/photos";
        paint.setTextSize(dp(11));
        paint.setStyle(Paint.Style.FILL);
        float textWidth = paint.measureText(label);
        float x = overlayInsetLeft + dp(20);
        float y = overlayInsetTop + dp(58);
        float right = x + textWidth + dp(16);
        paint.setColor(Color.argb(225, 32, 36, 40));
        canvas.drawRoundRect(x, y - dp(18), right, y + dp(5), dp(5), dp(5), paint);
        paint.setColor(Color.rgb(255, 235, 59));
        canvas.drawText(label, x + dp(8), y, paint);
    }

    private void drawNorth(Canvas canvas) {
        float centerX = compassCenterX(), centerY = compassCenterY();
        double radians = Math.toRadians(mapRotationDegrees());
        float northX = centerX + (float) Math.sin(radians) * dp(12);
        float northY = centerY - (float) Math.cos(radians) * dp(12);
        float southX = centerX - (float) Math.sin(radians) * dp(12);
        float southY = centerY + (float) Math.cos(radians) * dp(12);
        float sideX = (float) Math.cos(radians) * dp(4);
        float sideY = (float) Math.sin(radians) * dp(4);
        paint.setStyle(Paint.Style.FILL);
        paint.setColor(Color.argb(210, 32, 36, 40));
        canvas.drawCircle(centerX, centerY, dp(18), paint);
        paint.setStyle(Paint.Style.STROKE);
        paint.setStrokeWidth(dp(1));
        paint.setColor(Color.argb(180, 255, 255, 255));
        canvas.drawCircle(centerX, centerY, dp(18), paint);
        Path north = new Path();
        north.moveTo(northX, northY);
        north.lineTo(centerX + sideX, centerY + sideY);
        north.lineTo(centerX - sideX, centerY - sideY);
        north.close();
        paint.setStyle(Paint.Style.FILL);
        paint.setColor(Color.rgb(255, 82, 82));
        canvas.drawPath(north, paint);
        Path south = new Path();
        south.moveTo(southX, southY);
        south.lineTo(centerX + sideX, centerY + sideY);
        south.lineTo(centerX - sideX, centerY - sideY);
        south.close();
        paint.setColor(Color.WHITE);
        canvas.drawPath(south, paint);
        paint.setStyle(Paint.Style.FILL);
        paint.setColor(Color.WHITE);
        paint.setTextSize(dp(8));
        paint.setFakeBoldText(true);
        canvas.drawText("N", northX - paint.measureText("N") / 2f,
                northY - dp(3), paint);
        paint.setFakeBoldText(false);
    }

    private void drawScale(Canvas canvas) {
        double distanceMetres = scaleDistanceMetres(metresPerPixel, dp(110));
        float width = (float) (distanceMetres / metresPerPixel);
        float left = overlayInsetLeft + dp(20), bottom = getHeight() - dp(24);
        paint.setStyle(Paint.Style.STROKE);
        paint.setStrokeWidth(dp(2));
        paint.setStrokeCap(Paint.Cap.SQUARE);
        paint.setColor(Color.WHITE);
        paint.setShadowLayer(dp(2), 0, dp(1), Color.BLACK);
        canvas.drawLine(left, bottom, left + width, bottom, paint);
        canvas.drawLine(left, bottom - dp(5), left, bottom + dp(2), paint);
        canvas.drawLine(left + width, bottom - dp(5), left + width, bottom + dp(2), paint);
        paint.setStyle(Paint.Style.FILL);
        paint.setTextSize(dp(11));
        String label = distanceMetres >= 1000
                ? String.format(Locale.US, distanceMetres % 1000 == 0 ? "%.0f km" : "%.1f km",
                distanceMetres / 1000)
                : String.format(Locale.US, "%.0f m", distanceMetres);
        canvas.drawText(label, left, bottom - dp(8), paint);
        paint.clearShadowLayer();
        paint.setStrokeCap(Paint.Cap.BUTT);
    }

    private void drawCenteredText(Canvas canvas, String text) {
        paint.setStyle(Paint.Style.FILL);
        paint.setTextSize(dp(14));
        paint.setColor(Color.WHITE);
        canvas.drawText(text, (getWidth() - paint.measureText(text)) / 2f,
                getHeight() / 2f, paint);
    }

    private void centerOnLocation() {
        if (location == null) return;
        cancelCenterAnimation();
        double[] xy = ZoningLookup.project(location.getLatitude(), location.getLongitude());
        centerX = xy[0];
        centerY = xy[1];
        hasCenter = true;
        manuallyPanned = false;
        metresPerPixel = clampZoom(50.0 / dp(110));
        mapLayerDirty = true;
        requestGeometry(true);
        invalidate();
    }

    private void fitAdministrativeBoundary() {
        if (administrativeBoundaryBounds == null || getWidth() <= 0 || getHeight() <= 0) return;
        cancelCenterAnimation();
        centerX = (administrativeBoundaryBounds[0] + administrativeBoundaryBounds[2]) / 2.0;
        centerY = (administrativeBoundaryBounds[1] + administrativeBoundaryBounds[3]) / 2.0;
        metresPerPixel = fitMetresPerPixel(
                administrativeBoundaryBounds[2] - administrativeBoundaryBounds[0],
                administrativeBoundaryBounds[3] - administrativeBoundaryBounds[1],
                getWidth(), getHeight());
        hasCenter = true;
        manuallyPanned = true;
        headingUp = false;
        manualRotationDegrees = 0.0;
        mapLayerDirty = true;
        requestGeometry(true);
    }

    private double maxMetresPerPixel() {
        double[] bounds = fullMapBounds();
        if (bounds == null || getWidth() <= 0 || getHeight() <= 0) {
            return ABSOLUTE_MAX_METRES_PER_PIXEL;
        }
        return clamp(fitMetresPerPixelRaw(bounds[2] - bounds[0], bounds[3] - bounds[1],
                getWidth(), getHeight()), MIN_METRES_PER_PIXEL, ABSOLUTE_MAX_METRES_PER_PIXEL);
    }

    private double clampZoom(double value) {
        return clamp(value, MIN_METRES_PER_PIXEL, maxMetresPerPixel());
    }

    private double[] fullMapBounds() {
        if (fullMapBounds != null) return fullMapBounds;
        double[] a = ZoningLookup.project(DAVAO_MIN_LATITUDE, DAVAO_MIN_LONGITUDE);
        double[] b = ZoningLookup.project(DAVAO_MIN_LATITUDE, DAVAO_MAX_LONGITUDE);
        double[] c = ZoningLookup.project(DAVAO_MAX_LATITUDE, DAVAO_MIN_LONGITUDE);
        double[] d = ZoningLookup.project(DAVAO_MAX_LATITUDE, DAVAO_MAX_LONGITUDE);
        fullMapBounds = new double[]{
                Math.min(Math.min(a[0], b[0]), Math.min(c[0], d[0])),
                Math.min(Math.min(a[1], b[1]), Math.min(c[1], d[1])),
                Math.max(Math.max(a[0], b[0]), Math.max(c[0], d[0])),
                Math.max(Math.max(a[1], b[1]), Math.max(c[1], d[1]))
        };
        return fullMapBounds;
    }

    private void zoomAt(float focusX, float focusY, double factor) {
        if (!hasCenter) return;
        collapseExplodedPhotoPins();
        double old = metresPerPixel;
        double next = clampZoom(old * factor);
        double rotation = mapRotationDegrees();
        if (!manuallyPanned) {
            focusX = getWidth() / 2f;
            focusY = getHeight() / 2f;
        }
        double[] oldOffset = screenDeltaToWorld(
                focusX - getWidth() / 2f, focusY - getHeight() / 2f, old, rotation);
        double[] newOffset = screenDeltaToWorld(
                focusX - getWidth() / 2f, focusY - getHeight() / 2f, next, rotation);
        centerX += oldOffset[0] - newOffset[0];
        centerY += oldOffset[1] - newOffset[1];
        metresPerPixel = next;
        if (manuallyPanned) notifyManualViewportChanged();
        scheduleGeometryLoad();
        invalidate();
    }

    private void animateZoomAt(float focusX, float focusY, double factor) {
        if (!hasCenter) return;
        collapseExplodedPhotoPins();
        cancelCenterAnimation();
        double startScale = metresPerPixel;
        double targetScale = clampZoom(startScale * factor);
        if (Double.compare(startScale, targetScale) == 0 || !isShown()) {
            zoomAt(focusX, focusY, factor);
            return;
        }
        double rotation = mapRotationDegrees();
        if (!manuallyPanned) {
            focusX = getWidth() / 2f;
            focusY = getHeight() / 2f;
        }
        final float anchorX = focusX;
        final float anchorY = focusY;
        final double startCenterX = centerX;
        final double startCenterY = centerY;
        final double[] startOffset = screenDeltaToWorld(
                anchorX - getWidth() / 2f, anchorY - getHeight() / 2f, startScale, rotation);
        centerAnimator = ValueAnimator.ofFloat(0f, 1f);
        centerAnimator.setDuration(260L);
        centerAnimator.addUpdateListener(animation -> {
            float progress = (float) animation.getAnimatedValue();
            float eased = 1f - (1f - progress) * (1f - progress);
            double nextScale = clampZoom(startScale + (targetScale - startScale) * eased);
            double[] nextOffset = screenDeltaToWorld(
                    anchorX - getWidth() / 2f, anchorY - getHeight() / 2f, nextScale, rotation);
            centerX = startCenterX + startOffset[0] - nextOffset[0];
            centerY = startCenterY + startOffset[1] - nextOffset[1];
            metresPerPixel = nextScale;
            cachedPhotoVisualSignature = "";
            postInvalidateOnAnimation();
        });
        centerAnimator.start();
        if (manuallyPanned) notifyManualViewportChanged();
        scheduleGeometryLoad();
    }

    private void animateCenterTo(double targetX, double targetY) {
        if (!isShown()) {
            centerX = targetX;
            centerY = targetY;
            requestGeometry(false);
            return;
        }
        cancelCenterAnimation();
        double startX = centerX, startY = centerY;
        centerAnimator = ValueAnimator.ofFloat(0f, 1f);
        centerAnimator.setDuration(500L);
        centerAnimator.addUpdateListener(animation -> {
            float progress = (float) animation.getAnimatedValue();
            centerX = startX + (targetX - startX) * progress;
            centerY = startY + (targetY - startY) * progress;
            postInvalidateOnAnimation();
        });
        centerAnimator.start();
        scheduleGeometryLoad();
    }

    private void zoomToPhotoClusterCenter(double targetX, double targetY, double targetMetresPerPixel) {
        final double targetScale = clampZoom(targetMetresPerPixel);
        collapseExplodedPhotoPins();
        leaveHeadingUpPreservingRotation();
        manuallyPanned = true;
        notifyManualViewportChanged();
        if (!isShown()) {
            centerX = targetX;
            centerY = targetY;
            metresPerPixel = clampZoom(targetScale);
            mapLayerDirty = true;
            requestGeometry(true);
            postInvalidateOnAnimation();
            return;
        }
        cancelCenterAnimation();
        double startX = centerX;
        double startY = centerY;
        double startMetresPerPixel = metresPerPixel;
        centerAnimator = ValueAnimator.ofFloat(0f, 1f);
        centerAnimator.setDuration(360L);
        centerAnimator.addUpdateListener(animation -> {
            float progress = (float) animation.getAnimatedValue();
            float eased = 1f - (1f - progress) * (1f - progress);
            centerX = startX + (targetX - startX) * eased;
            centerY = startY + (targetY - startY) * eased;
            metresPerPixel = clampZoom(startMetresPerPixel
                    + (targetScale - startMetresPerPixel) * eased);
            postInvalidateOnAnimation();
        });
        centerAnimator.start();
        mapLayerDirty = true;
        scheduleGeometryLoad();
    }

    private void animateLocationTo(double targetX, double targetY) {
        if (!hasDisplayedLocation || !isShown()) {
            cancelLocationAnimation();
            displayedLocationX = targetX;
            displayedLocationY = targetY;
            hasDisplayedLocation = true;
            return;
        }
        cancelLocationAnimation();
        double startX = displayedLocationX, startY = displayedLocationY;
        locationAnimator = ValueAnimator.ofFloat(0f, 1f);
        locationAnimator.setDuration(500L);
        locationAnimator.addUpdateListener(animation -> {
            float progress = (float) animation.getAnimatedValue();
            displayedLocationX = startX + (targetX - startX) * progress;
            displayedLocationY = startY + (targetY - startY) * progress;
            postInvalidateOnAnimation();
        });
        locationAnimator.start();
    }

    private void cancelLocationAnimation() {
        if (locationAnimator != null) locationAnimator.cancel();
        locationAnimator = null;
    }

    private void cancelCenterAnimation() {
        if (centerAnimator != null) centerAnimator.cancel();
        centerAnimator = null;
    }

    private void scheduleGeometryLoad() {
        geometryGeneration++;
        removeCallbacks(delayedLoad);
        postDelayed(delayedLoad, continuousMovementActive ? 120L : 320L);
    }

    private void scheduleContinuousMovementLoad() {
        continuousMovementActive = true;
        removeCallbacks(continuousMovementSettled);
        postDelayed(continuousMovementSettled, CONTINUOUS_MOVEMENT_SETTLE_MS);
        long now = SystemClock.uptimeMillis();
        if (now - lastContinuousGeometryRefreshAt >= CONTINUOUS_GEOMETRY_REFRESH_MS) {
            lastContinuousGeometryRefreshAt = now;
            requestGeometry(false);
        }
    }

    private void notifyManualViewportChanged() {
        if (manualViewportChangedListener != null) manualViewportChangedListener.run();
    }

    private void requestGeometry(boolean force) {
        requestGeometryAt(centerX, centerY, force);
    }

    private void requestGeometryAt(double baseCenterX, double baseCenterY, boolean force) {
        if (!hasCenter || getWidth() <= 0 || getHeight() <= 0) return;
        boolean rotated = isMapRotated();
        double queryOverscan = continuousMovementActive ? MOVING_MAP_QUERY_OVERSCAN : MAP_QUERY_OVERSCAN;
        double refreshOverscan = continuousMovementActive ? MOVING_MAP_REFRESH_OVERSCAN : MAP_REFRESH_OVERSCAN;
        double loadHalfW = getWidth() * metresPerPixel * queryOverscan * 0.5;
        double loadHalfH = getHeight() * metresPerPixel * queryOverscan * 0.5;
        double refreshHalfW = getWidth() * metresPerPixel * refreshOverscan * 0.5;
        double refreshHalfH = getHeight() * metresPerPixel * refreshOverscan * 0.5;
        if (rotated) {
            double safeSize = rotationSafeLayerSize(getWidth(), getHeight());
            double rotatedQueryOverscan = continuousMovementActive
                    ? MOVING_ROTATED_MAP_QUERY_OVERSCAN : ROTATED_MAP_QUERY_OVERSCAN;
            double rotatedRefreshOverscan = continuousMovementActive
                    ? MOVING_ROTATED_MAP_REFRESH_OVERSCAN : ROTATED_MAP_REFRESH_OVERSCAN;
            double rotationSafeLoadHalfExtent = safeSize
                    * metresPerPixel * rotatedQueryOverscan * 0.5;
            double rotationSafeRefreshHalfExtent = safeSize
                    * metresPerPixel * rotatedRefreshOverscan * 0.5;
            loadHalfW = rotationSafeLoadHalfExtent;
            loadHalfH = rotationSafeLoadHalfExtent;
            refreshHalfW = rotationSafeRefreshHalfExtent;
            refreshHalfH = rotationSafeRefreshHalfExtent;
        }
        double predictiveBearing = predictivePreloadBearing(cameraBearing, location);
        double[] loadShift = predictivePreloadOffset(loadHalfW, loadHalfH,
                predictiveBearing, continuousMovementActive
                        ? MOVING_PREDICTIVE_LOAD_SHIFT : PREDICTIVE_LOAD_SHIFT);
        double[] refreshShift = predictivePreloadOffset(refreshHalfW, refreshHalfH,
                predictiveBearing, continuousMovementActive
                        ? MOVING_PREDICTIVE_REFRESH_SHIFT : PREDICTIVE_REFRESH_SHIFT);
        double refreshCenterX = baseCenterX + refreshShift[0];
        double refreshCenterY = baseCenterY + refreshShift[1];
        double refreshMinX = refreshCenterX - refreshHalfW, refreshMaxX = refreshCenterX + refreshHalfW;
        double refreshMinY = refreshCenterY - refreshHalfH, refreshMaxY = refreshCenterY + refreshHalfH;
        if (!force && refreshMinX >= loadedMinX && refreshMaxX <= loadedMaxX
                && refreshMinY >= loadedMinY && refreshMaxY <= loadedMaxY) return;
        if (loading && !force) {
            querySequence++;
            loading = false;
            scheduleGeometryLoad();
            return;
        }
        double loadCenterX = baseCenterX + loadShift[0];
        double loadCenterY = baseCenterY + loadShift[1];
        double minX = loadCenterX - loadHalfW, maxX = loadCenterX + loadHalfW;
        double minY = loadCenterY - loadHalfH, maxY = loadCenterY + loadHalfH;
        long sequence = ++querySequence;
        long geometrySequence = ++geometryGeneration;
        final boolean includeLabelMetadata = !features.isEmpty() || labelMetadataUpgradePending
                || !zoningLayerVisible || !anyMapLabelsVisible();
        final boolean needsLabelMetadataUpgrade =
                !includeLabelMetadata && anyMapLabelsVisible();
        if (needsLabelMetadataUpgrade) labelMetadataUpgradePending = true;
        loading = true;
        invalidate();
        loader.execute(() -> {
            try {
                long started = MAP_PERF_LOGS ? SystemClock.elapsedRealtimeNanos() : 0L;
                List<ZoningMapRepository.ZoningMapFeature> loaded =
                        repository.queryVisibleFeatures(minX, minY, maxX, maxY,
                                metresPerPixel, includeLabelMetadata);
                if (MAP_PERF_LOGS) {
                    Log.d(TAG, "viewport query ms="
                            + ((SystemClock.elapsedRealtimeNanos() - started) / 1_000_000L)
                            + " features=" + loaded.size()
                            + " seq=" + sequence);
                }
                post(() -> {
                    if (sequence != querySequence || geometrySequence != geometryGeneration) return;
                    features = loaded;
                    mapLayerDirty = true;
                    labelLayoutDirty = true;
                    highlightKey = "";
                    updateHighlightedFeature();
                    loadedMinX = minX; loadedMinY = minY;
                    loadedMaxX = maxX; loadedMaxY = maxY;
                    loading = false;
                    invalidate();
                    if (needsLabelMetadataUpgrade) {
                        postDelayed(() -> {
                            if (labelMetadataUpgradePending && hasCenter) requestGeometry(true);
                        }, 80L);
                    } else if (includeLabelMetadata) {
                        labelMetadataUpgradePending = false;
                    }
                });
            } catch (Exception e) {
                post(() -> { if (sequence == querySequence) { loading = false; invalidate(); } });
            }
        });
    }

    private void updateHighlightedFeature() {
        String key = zoning == null || !zoning.reliable || zoning.facingZoningName == null
                ? "" : zoning.facingZoningName + ":" + zoning.cameraAzimuthDegrees;
        if (key.equals(highlightKey)) return;
        highlightKey = key;
        highlightedFeature = findFacingFeature();
        postInvalidateOnAnimation();
    }

    private ZoningMapRepository.ZoningMapFeature findFacingFeature() {
        if (location == null || zoning == null || !zoning.reliable
                || zoning.facingZoningName == null || zoning.cameraAzimuthDegrees == null) return null;
        double[] origin = ZoningLookup.project(location.getLatitude(), location.getLongitude());
        double radians = Math.toRadians(zoning.cameraAzimuthDegrees);
        for (double distance = 2; distance <= 100; distance += 2) {
            double x = origin[0] + Math.sin(radians) * distance;
            double y = origin[1] + Math.cos(radians) * distance;
            for (ZoningMapRepository.ZoningMapFeature feature : features) {
                if (feature.zoneName.equalsIgnoreCase(zoning.facingZoningName)
                        && ZoningGeometry.contains(feature.rings, x, y)) return feature;
            }
        }
        return null;
    }

    private boolean handleMeasurementTap(float screenX, float screenY) {
        MapPhotoPin photoPin = photoPinAt(screenX, screenY);
        double[] world = photoPin == null ? screenToWorld(screenX, screenY)
                : photoPinWorldPoint(photoPin);
        double[] latLon = AdminBoundaryLookup.prs92ToWgs84(world[0], world[1]);
        if (photoPin == null && !isCoveredWorldPoint(world, latLon)) return false;
        if (photoPin != null && !ZoningLookup.isWithinDavaoCoverage(latLon[0], latLon[1])) return false;
        if (measurementMode == MEASURE_BOUNDARY && measurementPoints.size() >= 2) {
            double[] previousSecond = measurementPoints.get(measurementPoints.size() - 1);
            String previousSecondKey = measurementPhotoKeys.size() >= measurementPoints.size()
                    ? measurementPhotoKeys.get(measurementPoints.size() - 1) : "";
            measurementPoints.clear();
            measurementPhotoKeys.clear();
            measurementPoints.add(previousSecond);
            measurementPhotoKeys.add(previousSecondKey);
        }
        measurementPoints.add(world);
        measurementPhotoKeys.add(photoPin == null ? "" : photoPin.key);
        postInvalidateOnAnimation();
        performClick();
        return true;
    }

    private int measurementPointAt(float screenX, float screenY) {
        if (measurementPoints.isEmpty()) return -1;
        float radius = dp(18);
        float bestDistance = radius * radius;
        int best = -1;
        for (int i = measurementPoints.size() - 1; i >= 0; i--) {
            double[] world = measurementPoints.get(i);
            float[] point = worldToScreen(world[0], world[1]);
            float dx = screenX - point[0];
            float dy = screenY - point[1];
            float distance = dx * dx + dy * dy;
            if (distance <= bestDistance) {
                bestDistance = distance;
                best = i;
            }
        }
        return best;
    }

    private boolean deleteMeasurementPointAt(float screenX, float screenY) {
        int index = measurementPointAt(screenX, screenY);
        if (index < 0) return false;
        measurementPoints.remove(index);
        if (index < measurementPhotoKeys.size()) measurementPhotoKeys.remove(index);
        draggingMeasurementPointIndex = -1;
        performHapticFeedback(HapticFeedbackConstants.LONG_PRESS);
        postInvalidateOnAnimation();
        return true;
    }

    private void updateDraggedMeasurementPoint(float screenX, float screenY) {
        if (draggingMeasurementPointIndex < 0
                || draggingMeasurementPointIndex >= measurementPoints.size()) return;
        MapPhotoPin photoPin = photoPinAt(screenX, screenY);
        double[] world = photoPin == null ? screenToWorld(screenX, screenY)
                : photoPinWorldPoint(photoPin);
        double[] latLon = AdminBoundaryLookup.prs92ToWgs84(world[0], world[1]);
        if (photoPin == null && !isCoveredWorldPoint(world, latLon)) return;
        if (photoPin != null && !ZoningLookup.isWithinDavaoCoverage(latLon[0], latLon[1])) return;
        measurementPoints.set(draggingMeasurementPointIndex, world);
        while (measurementPhotoKeys.size() < measurementPoints.size()) measurementPhotoKeys.add("");
        measurementPhotoKeys.set(draggingMeasurementPointIndex,
                photoPin == null ? "" : photoPin.key);
        postInvalidateOnAnimation();
    }

    private float[] worldToScreen(double x, double y) {
        float centerScreenX = getWidth() / 2f, centerScreenY = getHeight() / 2f;
        double screenX = centerScreenX + (x - centerX) / metresPerPixel;
        double screenY = centerScreenY - (y - centerY) / metresPerPixel;
        double radians = Math.toRadians(mapRotationDegrees());
        double dx = screenX - centerScreenX, dy = screenY - centerScreenY;
        return new float[]{
                (float) (centerScreenX + dx * Math.cos(radians) - dy * Math.sin(radians)),
                (float) (centerScreenY + dx * Math.sin(radians) + dy * Math.cos(radians))
        };
    }

    private double[] screenToWorld(float x, float y) {
        double[] offset = screenDeltaToWorld(
                x - getWidth() / 2.0, y - getHeight() / 2.0,
                metresPerPixel, mapRotationDegrees());
        return new double[]{centerX + offset[0], centerY + offset[1]};
    }

    private boolean isCoveredWorldPoint(double[] world, double[] latLon) {
        return latLon != null
                && ZoningLookup.isWithinDavaoCoverage(latLon[0], latLon[1])
                && featureAtWorld(world) != null;
    }

    private ZoningMapRepository.ZoningMapFeature featureAtWorld(double[] world) {
        if (world == null) return null;
        for (int i = features.size() - 1; i >= 0; i--) {
            ZoningMapRepository.ZoningMapFeature feature = features.get(i);
            if (world[0] < feature.bounds[0] || world[0] > feature.bounds[2]
                    || world[1] < feature.bounds[1] || world[1] > feature.bounds[3]) continue;
            if (ZoningGeometry.contains(feature.rings, world[0], world[1])) return feature;
        }
        return null;
    }

    private MapPhotoPin photoPinAt(float screenX, float screenY) {
        PhotoHit hit = photoPinHit(screenX, screenY, measurementMode != MEASURE_OFF);
        return hit == null ? null : hit.visual.pin;
    }

    private static double[] photoPinWorldPoint(MapPhotoPin pin) {
        return ZoningLookup.project(pin.latitude, pin.longitude);
    }

    private PhotoHit photoPinHit(float screenX, float screenY) {
        return photoPinHit(screenX, screenY, false);
    }

    private PhotoHit photoPinHit(float screenX, float screenY, boolean includeExplodedLeaders) {
        List<PhotoPinVisual> visuals = photoPinVisuals();
        float dotRadius = dp(10);
        float lineRadius = dp(10);
        for (int i = visuals.size() - 1; i >= 0; i--) {
            PhotoPinVisual visual = visuals.get(i);
            if (visual.bounds.contains(screenX, screenY)) {
                return new PhotoHit(visual, clusterKeysFor(visual, visuals));
            }
            float dx = screenX - visual.displayX, dy = screenY - visual.displayY;
            if (dx * dx + dy * dy <= dotRadius * dotRadius) {
                return new PhotoHit(visual, clusterKeysFor(visual, visuals));
            }
            if (includeExplodedLeaders && visual.exploded) {
                float anchorDx = screenX - visual.anchorX, anchorDy = screenY - visual.anchorY;
                if (anchorDx * anchorDx + anchorDy * anchorDy <= dotRadius * dotRadius) {
                    return new PhotoHit(visual, clusterKeysFor(visual, visuals));
                }
                PointF link = photoLeaderTarget(visual);
                if (distanceToSegment(screenX, screenY, visual.anchorX, visual.anchorY,
                        link.x, link.y) <= lineRadius) {
                    return new PhotoHit(visual, clusterKeysFor(visual, visuals));
                }
            }
        }
        return null;
    }

    private List<PhotoPinVisual> photoPinVisuals() {
        String signature = photoLayoutSignature();
        if (signature.equals(cachedPhotoVisualSignature)) return cachedPhotoVisuals;
        List<PhotoPinVisual> baseVisuals = new ArrayList<>();
        float size = dp(44);
        float margin = dp(PHOTO_PIN_VIEWPORT_MARGIN_DP);
        for (MapPhotoPin pin : photoPins) {
            if (pin == null) continue;
            if (!ZoningLookup.isWithinDavaoCoverage(pin.latitude, pin.longitude)) continue;
            double[] xy = ZoningLookup.project(pin.latitude, pin.longitude);
            float[] point = worldToScreen(xy[0], xy[1]);
            if (point[0] < -margin || point[0] > getWidth() + margin
                    || point[1] < -margin || point[1] > getHeight() + margin) {
                continue;
            }
            RectF normal = new RectF(point[0] - size / 2f, point[1] - size,
                    point[0] + size / 2f, point[1]);
            baseVisuals.add(new PhotoPinVisual(pin, point[0], point[1],
                    point[0], point[1], normal, false, null, 1));
        }
        List<PhotoPinVisual> visuals = shouldClusterPhotoPins()
                ? clusteredPhotoVisuals(baseVisuals, size) : baseVisuals;
        applyExplodedPhotoPositions(visuals, size);
        cachedPhotoVisualSignature = signature;
        cachedPhotoVisuals = visuals;
        return visuals;
    }

    private boolean shouldClusterPhotoPins() {
        return metresPerPixel >= PHOTO_CLUSTER_MAX_METRES_PER_PIXEL;
    }

    private List<PhotoPinVisual> clusteredPhotoVisuals(List<PhotoPinVisual> input, float size) {
        if (input.size() < 2) return input;
        float cellSize = Math.max(dp(40), size * 1.15f);
        Map<String, List<PhotoPinVisual>> buckets = new HashMap<>();
        for (PhotoPinVisual visual : input) {
            int cellX = (int) Math.floor(visual.anchorX / cellSize);
            int cellY = (int) Math.floor(visual.anchorY / cellSize);
            String bucketKey = cellX + ":" + cellY;
            List<PhotoPinVisual> bucket = buckets.get(bucketKey);
            if (bucket == null) {
                bucket = new ArrayList<>();
                buckets.put(bucketKey, bucket);
            }
            bucket.add(visual);
        }
        List<PhotoPinVisual> out = new ArrayList<>(buckets.size());
        for (List<PhotoPinVisual> bucket : buckets.values()) {
            if (bucket.size() == 1) {
                out.add(bucket.get(0));
                continue;
            }
            float x = 0f, y = 0f;
            List<String> keys = new ArrayList<>(bucket.size());
            for (PhotoPinVisual visual : bucket) {
                x += visual.anchorX;
                y += visual.anchorY;
                if (visual.pin != null && visual.pin.key != null) keys.add(visual.pin.key);
            }
            x /= bucket.size();
            y /= bucket.size();
            RectF bounds = new RectF(x - size / 2f, y - size, x + size / 2f, y);
            Collections.sort(keys);
            out.add(new PhotoPinVisual(latestPhotoPin(bucket), x, y, x, y, bounds,
                    false, keys, bucket.size()));
        }
        return out;
    }

    private static MapPhotoPin latestPhotoPin(List<PhotoPinVisual> bucket) {
        MapPhotoPin latest = null;
        for (PhotoPinVisual visual : bucket) {
            if (visual == null || visual.pin == null) continue;
            if (latest == null || visual.pin.dateTaken > latest.dateTaken) {
                latest = visual.pin;
            }
        }
        return latest == null && bucket != null && !bucket.isEmpty() ? bucket.get(0).pin : latest;
    }

    private String photoLayoutSignature() {
        StringBuilder sb = new StringBuilder();
        sb.append(getWidth()).append('x').append(getHeight())
                .append(':').append(Math.round(centerX / 2.0))
                .append(':').append(Math.round(centerY / 2.0))
                .append(':').append(Math.round(metresPerPixel * 100.0))
                .append(':').append(Math.round(mapRotationDegrees() * 10.0f))
                .append(':').append(photoPinsVisible)
                .append(':').append(shouldClusterPhotoPins())
                .append(':').append(explodedPhotoSignature)
                .append(':').append(Math.round(photoExplosionProgress * 100.0f));
        for (MapPhotoPin pin : photoPins) {
            if (pin == null) continue;
            sb.append('|').append(pin.key)
                    .append('@').append(Math.round(pin.latitude * 1_000_000.0))
                    .append(',').append(Math.round(pin.longitude * 1_000_000.0));
        }
        return sb.toString();
    }

    private void applyExplodedPhotoPositions(List<PhotoPinVisual> visuals, float size) {
        if (explodedPhotoKeys.isEmpty() || visuals.isEmpty()) return;
        String signature = clusterSignature(explodedPhotoKeys);
        if (!signature.equals(explodedPhotoSignature)) return;
        List<PhotoPinVisual> cluster = new ArrayList<>();
        Set<String> clusterKeys = new HashSet<>(explodedPhotoKeys);
        for (PhotoPinVisual visual : visuals) {
            if (clusterKeys.contains(visual.pin.key)) cluster.add(visual);
        }
        if (cluster.size() < 2) return;
        float anchorX = 0f, anchorY = 0f;
        for (PhotoPinVisual visual : cluster) {
            anchorX += visual.anchorX;
            anchorY += visual.anchorY;
        }
        anchorX /= cluster.size();
        anchorY /= cluster.size();

        List<RectF> occupied = new ArrayList<>();
        List<float[]> leaderSegments = new ArrayList<>();
        for (PhotoPinVisual visual : visuals) {
            occupied.add(inflatedRect(visual.normalBounds, dp(5)));
        }
        for (int i = 0; i < cluster.size(); i++) {
            PhotoPinVisual visual = cluster.get(i);
            float dx = visual.anchorX - anchorX;
            float dy = visual.anchorY - anchorY;
            double preferredAngle = Math.hypot(dx, dy) > dp(4)
                    ? Math.atan2(dy, dx)
                    : -Math.PI / 2.0 + (Math.PI * 2.0 * i / cluster.size());
            RectF chosen = null;
            PointF display = null;
            List<PointF> candidates = explodedPhotoCandidates(
                    visual.anchorX, visual.anchorY, preferredAngle, i, size);
            for (PointF candidate : candidates) {
                RectF rect = photoVisualBounds(candidate.x, candidate.y, size);
                if (rectIntersectsAny(inflatedRect(rect, dp(4)), occupied)) continue;
                PointF link = photoLeaderTarget(visual.anchorX, visual.anchorY, rect);
                if (leaderIntersectsAny(visual.anchorX, visual.anchorY,
                        link.x, link.y, leaderSegments)) continue;
                chosen = rect;
                display = candidate;
                break;
            }
            if (display == null) {
                display = candidates.isEmpty()
                        ? new PointF(visual.anchorX, visual.anchorY - dp(64))
                        : candidates.get(candidates.size() - 1);
                chosen = photoVisualBounds(display.x, display.y, size);
            }
            float progress = clampFloat(photoExplosionProgress, 0f, 1f);
            visual.displayX = visual.anchorX + (display.x - visual.anchorX) * progress;
            visual.displayY = visual.anchorY + (display.y - visual.anchorY) * progress;
            visual.explosionProgress = progress;
            visual.exploded = progress > 0.01f;
            RectF normal = visual.normalBounds;
            visual.bounds.set(
                    normal.left + (chosen.left - normal.left) * progress,
                    normal.top + (chosen.top - normal.top) * progress,
                    normal.right + (chosen.right - normal.right) * progress,
                    normal.bottom + (chosen.bottom - normal.bottom) * progress);
            PointF link = photoLeaderTarget(visual.anchorX, visual.anchorY, chosen);
            leaderSegments.add(new float[]{visual.anchorX, visual.anchorY, link.x, link.y});
            occupied.add(inflatedRect(chosen, dp(5)));
        }
    }

    private List<PointF> explodedPhotoCandidates(float anchorX, float anchorY,
                                                 double preferredAngle, int seed, float size) {
        List<PointF> candidates = new ArrayList<>();
        float[] radiusX = {dp(60), dp(88), dp(116), dp(146), dp(178)};
        float[] radiusY = {dp(50), dp(74), dp(98), dp(124), dp(150)};
        int[] slots = {8, 12, 16, 20, 24};
        for (int ring = 0; ring < radiusX.length; ring++) {
            double stagger = preferredAngle + (ring % 2 == 0 ? 0.0 : Math.PI / slots[ring]);
            for (int step = 0; step < slots[ring]; step++) {
                int alternating = step == 0 ? 0 : (step % 2 == 1 ? (step + 1) / 2 : -step / 2);
                double angle = stagger + alternating * (Math.PI * 2.0 / slots[ring])
                        + seed * 0.013;
                candidates.add(new PointF(
                        anchorX + (float) Math.cos(angle) * radiusX[ring],
                        anchorY + (float) Math.sin(angle) * radiusY[ring]));
            }
        }
        candidates.add(new PointF(anchorX - size * 0.65f, anchorY - dp(54)));
        candidates.add(new PointF(anchorX + size * 0.65f, anchorY - dp(54)));
        return candidates;
    }

    private static RectF photoVisualBounds(float displayX, float displayY, float size) {
        return new RectF(displayX - size / 2f, displayY - size,
                displayX + size / 2f, displayY);
    }

    private static RectF inflatedRect(RectF rect, float amount) {
        return new RectF(rect.left - amount, rect.top - amount,
                rect.right + amount, rect.bottom + amount);
    }

    private static boolean leaderIntersectsAny(float ax, float ay, float bx, float by,
                                               List<float[]> segments) {
        if (segments == null) return false;
        for (float[] segment : segments) {
            if (segment == null || segment.length < 4) continue;
            boolean sharedAnchor = Math.hypot(ax - segment[0], ay - segment[1]) <= 2.0;
            if (sharedAnchor) {
                if (Math.abs(cross(ax, ay, bx, by, segment[2], segment[3])) <= 1.0
                        && distanceToSegment(segment[2], segment[3], ax, ay, bx, by) <= 2.0) {
                    return true;
                }
                continue;
            }
            if (linesIntersect(ax, ay, bx, by,
                    segment[0], segment[1], segment[2], segment[3])) {
                return true;
            }
        }
        return false;
    }

    private void collapseExplodedPhotoPins() {
        if (explodedPhotoKeys.isEmpty() && explodedPhotoSignature.isEmpty()) return;
        if (photoExplosionCollapsing) return;
        startPhotoExplosionAnimation(photoExplosionProgress, 0f, true, null);
    }

    private void expandPhotoPins(List<String> keys) {
        if (keys == null || keys.size() < 2) return;
        String signature = clusterSignature(keys);
        if (signature.equals(explodedPhotoSignature) && photoExplosionProgress >= 0.98f
                && !photoExplosionCollapsing) return;
        explodedPhotoKeys.clear();
        explodedPhotoKeys.addAll(keys);
        explodedPhotoSignature = signature;
        startPhotoExplosionAnimation(0f, 1f, false, null);
    }

    private void startPhotoExplosionAnimation(float from, float to, boolean collapsing,
                                              Runnable endAction) {
        cancelPhotoExplosionAnimation();
        photoExplosionCollapsing = collapsing;
        if (!isShown()) {
            photoExplosionProgress = to;
            if (collapsing) {
                explodedPhotoKeys.clear();
                explodedPhotoSignature = "";
            }
            photoExplosionCollapsing = false;
            if (endAction != null) endAction.run();
            postInvalidateOnAnimation();
            return;
        }
        final float startProgress = clampFloat(from, 0f, 1f);
        final float endProgress = clampFloat(to, 0f, 1f);
        photoExplosionAnimator = ValueAnimator.ofFloat(0f, 1f);
        photoExplosionAnimator.setDuration(PHOTO_EXPLOSION_ANIMATION_MS);
        photoExplosionAnimator.addUpdateListener(animation -> {
            float progress = (float) animation.getAnimatedValue();
            float eased = 1f - (1f - progress) * (1f - progress);
            photoExplosionProgress = startProgress + (endProgress - startProgress) * eased;
            postInvalidateOnAnimation();
        });
        final boolean[] cancelled = {false};
        photoExplosionAnimator.addListener(new AnimatorListenerAdapter() {
            @Override public void onAnimationCancel(Animator animation) {
                cancelled[0] = true;
            }

            @Override public void onAnimationEnd(Animator animation) {
                if (cancelled[0]) return;
                photoExplosionAnimator = null;
                photoExplosionProgress = endProgress;
                if (collapsing) {
                    explodedPhotoKeys.clear();
                    explodedPhotoSignature = "";
                }
                photoExplosionCollapsing = false;
                if (endAction != null) endAction.run();
                postInvalidateOnAnimation();
            }
        });
        photoExplosionAnimator.start();
    }

    private void cancelPhotoExplosionAnimation() {
        if (photoExplosionAnimator != null) {
            photoExplosionAnimator.cancel();
            photoExplosionAnimator = null;
        }
        photoExplosionCollapsing = false;
    }

    private List<String> clusterKeysFor(PhotoPinVisual visual, List<PhotoPinVisual> visuals) {
        List<String> keys = new ArrayList<>();
        if (visual == null) return keys;
        if (visual.clusterKeys != null && !visual.clusterKeys.isEmpty()) {
            keys.addAll(visual.clusterKeys);
            return keys;
        }
        if (visual.exploded && !explodedPhotoKeys.isEmpty()) {
            keys.addAll(explodedPhotoKeys);
        } else {
            Set<String> seen = new HashSet<>();
            List<PhotoPinVisual> pending = new ArrayList<>();
            pending.add(visual);
            if (visual.pin != null && visual.pin.key != null) seen.add(visual.pin.key);
            for (int index = 0; index < pending.size(); index++) {
                PhotoPinVisual current = pending.get(index);
                for (PhotoPinVisual other : visuals) {
                    if (other == null || other.pin == null || other.pin.key == null
                            || seen.contains(other.pin.key)) continue;
                    if (RectF.intersects(current.normalBounds, other.normalBounds)) {
                        seen.add(other.pin.key);
                        pending.add(other);
                    }
                }
            }
            keys.addAll(seen);
        }
        if (keys.isEmpty()) keys.add(visual.pin.key);
        Collections.sort(keys);
        return keys;
    }

    private static String clusterSignature(List<String> keys) {
        if (keys == null || keys.isEmpty()) return "";
        List<String> sorted = new ArrayList<>(keys);
        Collections.sort(sorted);
        StringBuilder sb = new StringBuilder();
        for (String key : sorted) {
            if (sb.length() > 0) sb.append('|');
            sb.append(key);
        }
        return sb.toString();
    }

    private void updateMeasurement() {
        if (location == null || measuredFeature == null) {
            measuredBoundaryPoint = null;
            return;
        }
        double[] origin = ZoningLookup.project(location.getLatitude(), location.getLongitude());
        measuredBoundaryPoint = ZoningGeometry.nearestBoundaryPoint(
                measuredFeature.rings, origin[0], origin[1]);
    }

    private float mapRotationDegrees() {
        return headingUp && cameraBearing != null
                ? -cameraBearing.floatValue() : (float) manualRotationDegrees;
    }

    private float compassCenterX() {
        return getWidth() - overlayInsetRight - dp(28);
    }

    private float compassCenterY() {
        return Math.max(dp(58), overlayInsetTop + dp(32));
    }

    private void leaveHeadingUpPreservingRotation() {
        if (!headingUp) return;
        manualRotationDegrees = mapRotationDegrees();
        headingUp = false;
    }

    private boolean isMapRotated() {
        return headingUp || Math.abs(manualRotationDegrees) > 0.01;
    }

    static double normalizeRotationDelta(double degrees) {
        return (degrees + 540.0) % 360.0 - 180.0;
    }

    static boolean isCompassTap(float x, float y, float centerX, float centerY,
                                float hitRadius) {
        float dx = x - centerX, dy = y - centerY;
        return dx * dx + dy * dy <= hitRadius * hitRadius;
    }

    private static double normalizeRotation(double degrees) {
        return DirectionalZoningDetector.normalizeDegrees(degrees);
    }

    static double[] screenDeltaToWorld(double screenX, double screenY,
                                       double scale, double rotationDegrees) {
        double radians = Math.toRadians(rotationDegrees);
        double unrotatedX = screenX * Math.cos(radians) + screenY * Math.sin(radians);
        double unrotatedY = -screenX * Math.sin(radians) + screenY * Math.cos(radians);
        return new double[]{unrotatedX * scale, -unrotatedY * scale};
    }

    static double clamp(double value, double min, double max) {
        return Math.max(min, Math.min(max, value));
    }

    static float clampFloat(float value, float min, float max) {
        if (max < min) return (min + max) / 2f;
        return Math.max(min, Math.min(max, value));
    }

    static PointF visibleLineLabelPoint(float startX, float startY, float endX, float endY,
                                        float minX, float minY, float maxX, float maxY) {
        float[] range = {0f, 1f};
        float dx = endX - startX;
        float dy = endY - startY;
        boolean visible = clipLineParameter(-dx, startX - minX, range)
                && clipLineParameter(dx, maxX - startX, range)
                && clipLineParameter(-dy, startY - minY, range)
                && clipLineParameter(dy, maxY - startY, range);
        if (visible) {
            float t = (range[0] + range[1]) / 2f;
            return new PointF(startX + dx * t, startY + dy * t);
        }
        return new PointF(
                clampFloat((startX + endX) / 2f, minX, maxX),
                clampFloat((startY + endY) / 2f, minY, maxY));
    }

    private static boolean clipLineParameter(float edgeDirection, float edgeDistance, float[] range) {
        if (edgeDirection == 0f) return edgeDistance >= 0f;
        float t = edgeDistance / edgeDirection;
        if (edgeDirection < 0f) {
            if (t > range[1]) return false;
            if (t > range[0]) range[0] = t;
        } else {
            if (t < range[0]) return false;
            if (t < range[1]) range[1] = t;
        }
        return true;
    }

    static int rotationSafeLayerSize(int width, int height) {
        return (int) Math.ceil(Math.hypot(width, height));
    }

    static double predictivePreloadBearing(Double cameraBearing, Location location) {
        if (location != null && location.hasBearing()) {
            return DirectionalZoningDetector.normalizeDegrees(location.getBearing());
        }
        return cameraBearing == null ? Double.NaN
                : DirectionalZoningDetector.normalizeDegrees(cameraBearing);
    }

    static double[] predictivePreloadOffset(double halfWidthMetres, double halfHeightMetres,
                                            double bearingDegrees, double shiftFraction) {
        if (!Double.isFinite(bearingDegrees)) return new double[]{0.0, 0.0};
        double distance = Math.min(halfWidthMetres, halfHeightMetres)
                * Math.max(0.0, shiftFraction);
        double radians = Math.toRadians(bearingDegrees);
        return new double[]{Math.sin(radians) * distance, Math.cos(radians) * distance};
    }

    static double scaleDistanceMetres(double metresPerPixel, float targetPixels) {
        double rawDistance = Math.max(1, metresPerPixel * targetPixels);
        double magnitude = Math.pow(10, Math.floor(Math.log10(rawDistance)));
        double normalized = rawDistance / magnitude;
        return (normalized >= 5 ? 5 : normalized >= 2 ? 2 : 1) * magnitude;
    }

    static float boundaryStrokeDensity(double metresPerPixel, float density) {
        return scaleDistanceMetres(metresPerPixel, 125f) >= 1000.0
                ? density * 0.45f
                : density;
    }

    static double fitMetresPerPixel(double widthMetres, double heightMetres,
                                    int widthPixels, int heightPixels) {
        return clamp(fitMetresPerPixelRaw(widthMetres, heightMetres, widthPixels, heightPixels),
                MIN_METRES_PER_PIXEL, ABSOLUTE_MAX_METRES_PER_PIXEL);
    }

    private static double fitMetresPerPixelRaw(double widthMetres, double heightMetres,
                                               int widthPixels, int heightPixels) {
        double horizontal = widthMetres / Math.max(1.0, widthPixels * 0.8);
        double vertical = heightMetres / Math.max(1.0, heightPixels * 0.72);
        return Math.max(horizontal, vertical);
    }

    static double polylineDistance(List<double[]> points) {
        double total = 0.0;
        for (int i = 1; i < points.size(); i++) {
            double[] previous = points.get(i - 1);
            double[] current = points.get(i);
            total += Math.hypot(current[0] - previous[0], current[1] - previous[1]);
        }
        return total;
    }

    static double polygonArea(List<double[]> points) {
        if (points.size() < 3) return 0.0;
        double twiceArea = 0.0;
        for (int i = 0; i < points.size(); i++) {
            double[] current = points.get(i);
            double[] next = points.get((i + 1) % points.size());
            twiceArea += current[0] * next[1] - next[0] * current[1];
        }
        return Math.abs(twiceArea) / 2.0;
    }

    static String formatDistance(double metres) {
        return metres >= 1000.0
                ? String.format(Locale.US, "%.2f km", metres / 1000.0)
                : String.format(Locale.US, "%.1f m", metres);
    }

    static String formatArea(double squareMetres) {
        return String.format(Locale.US, "%.2f ha", squareMetres / 10000.0);
    }

    private static final class PhotoHit {
        final PhotoPinVisual visual;
        final List<String> clusterKeys;

        PhotoHit(PhotoPinVisual visual, List<String> clusterKeys) {
            this.visual = visual;
            this.clusterKeys = clusterKeys == null ? new ArrayList<>() : clusterKeys;
        }
    }

    private static final class PhotoPinVisual {
        final MapPhotoPin pin;
        final List<String> clusterKeys;
        final int clusterCount;
        final float anchorX;
        final float anchorY;
        final RectF normalBounds;
        float displayX;
        float displayY;
        final RectF bounds;
        boolean exploded;
        float explosionProgress;

        PhotoPinVisual(MapPhotoPin pin, float anchorX, float anchorY,
                       float displayX, float displayY, RectF bounds, boolean exploded,
                       List<String> clusterKeys, int clusterCount) {
            this.pin = pin;
            this.clusterKeys = clusterKeys == null ? null : new ArrayList<>(clusterKeys);
            this.clusterCount = Math.max(1, clusterCount);
            this.anchorX = anchorX;
            this.anchorY = anchorY;
            this.displayX = displayX;
            this.displayY = displayY;
            this.normalBounds = new RectF(bounds);
            this.bounds = new RectF(bounds);
            this.exploded = exploded;
            this.explosionProgress = exploded ? 1f : 0f;
        }
    }

    public static final class MapPhotoPin {
        public final String key;
        public final double latitude;
        public final double longitude;
        public final Bitmap thumbnail;
        public final long dateTaken;

        public MapPhotoPin(String key, double latitude, double longitude, Bitmap thumbnail) {
            this(key, latitude, longitude, thumbnail, 0L);
        }

        public MapPhotoPin(String key, double latitude, double longitude,
                           Bitmap thumbnail, long dateTaken) {
            this.key = key;
            this.latitude = latitude;
            this.longitude = longitude;
            this.thumbnail = thumbnail;
            this.dateTaken = dateTaken;
        }

        String thumbnailCacheKey() {
            return key + ":" + dateTaken + ":" + PHOTO_THUMBNAIL_TARGET_PX;
        }
    }

    private int dp(int value) {
        return Math.round(value * getResources().getDisplayMetrics().density);
    }

    private static int withAlpha(int color, int alpha) {
        return Color.argb(alpha, Color.red(color), Color.green(color), Color.blue(color));
    }

    @Override protected void onDetachedFromWindow() {
        cancelCenterAnimation();
        cancelLocationAnimation();
        cancelPhotoExplosionAnimation();
        removeCallbacks(bearingFrame);
        bearingFramePosted = false;
        removeCallbacks(delayedLoad);
        removeCallbacks(delayedLabelLayout);
        removeCallbacks(continuousMovementSettled);
        loader.shutdownNow();
        thumbnailLoader.shutdownNow();
        synchronized (thumbnailRequestsInFlight) {
            thumbnailRequestsInFlight.clear();
        }
        thumbnailCache.evictAll();
        topographicLayer.packageChanged();
        if (mapLayer != null) mapLayer.recycle();
        mapLayer = null;
        if (spareMapLayer != null) spareMapLayer.recycle();
        spareMapLayer = null;
        super.onDetachedFromWindow();
    }
}
