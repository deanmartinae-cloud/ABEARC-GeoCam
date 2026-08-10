package ph.gov.davaocity.geocamera;

import android.Manifest;
import android.app.AlertDialog;
import android.app.Dialog;
import android.content.ActivityNotFoundException;
import android.content.ClipData;
import android.content.ClipboardManager;
import android.content.Intent;
import android.content.SharedPreferences;
import android.content.pm.PackageInfo;
import android.content.pm.PackageManager;
import android.content.pm.ActivityInfo;
import android.content.res.Configuration;
import android.content.res.ColorStateList;
import android.graphics.Bitmap;
import android.graphics.Color;
import android.graphics.Rect;
import android.graphics.drawable.ColorDrawable;
import android.graphics.drawable.GradientDrawable;
import android.hardware.Sensor;
import android.hardware.SensorEvent;
import android.hardware.SensorEventListener;
import android.hardware.SensorManager;
import android.location.Location;
import android.location.LocationManager;
import android.hardware.GeomagneticField;
import android.net.Uri;
import android.os.Build;
import android.os.Bundle;
import android.os.Handler;
import android.os.Looper;
import android.os.SystemClock;
import android.provider.Settings;
import android.text.Spannable;
import android.text.SpannableStringBuilder;
import android.text.style.ForegroundColorSpan;
import android.util.TypedValue;
import android.view.ScaleGestureDetector;
import android.view.DisplayCutout;
import android.view.OrientationEventListener;
import android.view.Surface;
import android.view.KeyEvent;
import android.view.View;
import android.view.ViewGroup;
import android.view.WindowInsets;
import android.view.Window;
import android.view.WindowManager;
import android.widget.Button;
import android.widget.EditText;
import android.view.Gravity;
import android.widget.FrameLayout;
import android.widget.ImageButton;
import android.widget.ImageView;
import android.widget.LinearLayout;
import android.widget.RadioButton;
import android.widget.ProgressBar;
import android.widget.ScrollView;
import android.widget.Switch;
import android.widget.TextView;
import android.widget.Toast;

import androidx.activity.result.ActivityResultLauncher;
import androidx.activity.result.contract.ActivityResultContracts;
import androidx.activity.OnBackPressedCallback;
import androidx.annotation.NonNull;
import androidx.appcompat.app.AppCompatActivity;
import androidx.appcompat.app.AppCompatDelegate;
import androidx.camera.core.AspectRatio;
import androidx.camera.core.Camera;
import androidx.camera.core.CameraSelector;
import androidx.camera.core.ImageAnalysis;
import androidx.camera.core.ImageCapture;
import androidx.camera.core.ImageProxy;
import androidx.camera.core.Preview;
import androidx.camera.lifecycle.ProcessCameraProvider;
import androidx.camera.view.PreviewView;
import androidx.core.content.ContextCompat;
import androidx.constraintlayout.widget.ConstraintLayout;
import androidx.constraintlayout.widget.ConstraintSet;
import androidx.lifecycle.LiveData;
import androidx.lifecycle.Observer;

import com.google.android.gms.location.FusedLocationProviderClient;
import com.google.android.gms.location.LocationCallback;
import com.google.android.gms.location.LocationRequest;
import com.google.android.gms.location.LocationResult;
import com.google.android.gms.location.LocationServices;
import com.google.android.gms.location.Priority;
import com.google.common.util.concurrent.ListenableFuture;
import com.google.zxing.BarcodeFormat;
import com.google.zxing.BinaryBitmap;
import com.google.zxing.DecodeHintType;
import com.google.zxing.LuminanceSource;
import com.google.zxing.MultiFormatReader;
import com.google.zxing.PlanarYUVLuminanceSource;
import com.google.zxing.ReaderException;
import com.google.zxing.Result;
import com.google.zxing.common.HybridBinarizer;

import org.json.JSONArray;
import org.json.JSONObject;

import java.io.File;
import java.nio.ByteBuffer;
import java.util.ArrayDeque;
import java.util.ArrayList;
import java.util.Collections;
import java.util.EnumMap;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;
import java.util.concurrent.atomic.AtomicBoolean;

public class MainActivity extends AppCompatActivity implements SensorEventListener {
    public static final String EXTRA_OPEN_MAP_LOCATION = "open_map_location";
    public static final String EXTRA_MAP_LOCATION_DATA = "map_location_data";
    enum MainViewMode { CAPTURE, ZONING_MAP }
    private static final String PREF_RAW_IMAGE = "RAW_IMAGE";
    private static final String PREF_VOLUME_TAKE_PICTURE = "VOLUME_TAKE_PICTURE";
    private static final String PREF_VOLUME_BUTTON_ACTION = "VOLUME_BUTTON_ACTION";
    private static final String PREF_QR_SCANNER_ENABLED = "QR_SCANNER_ENABLED";
    private static final String PREF_FLASH_MODE = "FLASH_MODE";
    private static final String PREF_MAP_RECENT_SEARCHES = "MAP_RECENT_SEARCHES";
    private static final int MAX_MAP_SAVED_SEARCHES = 8;
    private static final int MAX_MAP_PHOTO_PINS = 5000;
    private static final int MAX_MAP_GALLERY_CHOOSER_PHOTOS = 80;
    private static final long MAP_LIVE_STATE_MIN_INTERVAL_MS = 80L;
    private static final long SENSOR_STATUS_UI_MIN_INTERVAL_MS = 160L;
    private static final double LIVE_ZONING_MAX_RESULT_MOVEMENT_METRES = 35.0;
    private static final double LIVE_DIRECTIONAL_MAX_RESULT_MOVEMENT_METRES = 18.0;
    private static final double SIMULATION_ZONING_MAX_RESULT_MOVEMENT_METRES = 35.0;
    private static final double SIMULATION_ZONING_MAX_RESULT_BEARING_DEGREES = 180.0;
    private static final String VOLUME_ACTION_TAKE_PICTURE = "take_picture";
    private static final String VOLUME_ACTION_ZOOM = "zoom";
    private static final String VOLUME_ACTION_SOUND = "sound";
    private static final int HEADER_CONTENT_HEIGHT_DP = 26;
    private static final int HEADER_ICON_SIZE_DP = 24;
    private static final int ORIENTATION_SWITCH_THRESHOLD_DEGREES = 70;
    private static final long ORIENTATION_STABLE_TIME_MS = 500L;
    private static final long CONTROL_ROTATION_ANIMATION_MS = 220L;
    private static final long COORDINATE_BANNER_MOVEMENT_ANIMATION_MS = 220L;
    private static final float ADDRESS_REFRESH_DISTANCE_METRES = 5f;
    static final double DIRECTIONAL_TEST_MOVE_METRES = 2.0;
    static final double DIRECTIONAL_TEST_TURN_DEGREES = 5.0;
    private static final double METRES_PER_LATITUDE_DEGREE = 111320.0;
    private static final int CUTOUT_EDGE_UNKNOWN = 0;
    private static final int CUTOUT_EDGE_TOP = 1;
    private static final int CUTOUT_EDGE_BOTTOM = 2;
    private static final int CUTOUT_EDGE_LEFT = 3;
    private static final int CUTOUT_EDGE_RIGHT = 4;
    private PreviewView previewView;
    private View topHeader;
    private View headerNavigationAction;
    private LinearLayout headerActions;
    private LinearLayout topPanel;
    private TextView addressText, locationText, accuracyText, zoningText;
    private LinearLayout zoomButtonContainer;
    private LinearLayout qrResultPill;
    private TextView qrResultText;
    private ImageButton qrResultExpandButton;
    private View qrScannerFrame;
    private FrameLayout rulerActiveModeButton;
    private ImageView rulerActiveModeIcon;
    private Button captureButton;
    private ImageButton galleryButton, folderButton, settingsButton, flashButton, qrScannerButton,
            viewModeButton, recenterMapButton, measureMapButton, rulerDistanceButton,
            rulerMultiButton, rulerAreaButton, searchMapButton, layersMapButton,
            photoPinsMapButton, mapZoomInButton, mapZoomOutButton;
    private ZoningMapView zoningMapView;
    private TextView captureStatusPopup;
    private Preview cameraPreview;
    private ImageCapture imageCapture;
    private ImageAnalysis qrImageAnalysis;
    private Camera camera;
    private ProcessCameraProvider cameraProvider;
    private long cameraSessionSequence;
    private boolean cameraReady;
    private boolean captureInProgress;
    private boolean returnToMapAfterCapture;
    private boolean mapZoningLayerEnabled = true;
    private String mapBaseLayer = OnlineMapTileLayer.BASE_ZONING;
    private boolean mapTopographicLayerEnabled;
    private boolean mapZoningLabelsEnabled = true;
    private boolean mapBarangayLabelsEnabled = true;
    private boolean mapDistrictLabelsEnabled = true;
    private boolean mapBarangayPolygonsLayerEnabled = false;
    private boolean mapDistrictPolygonsLayerEnabled = false;
    private boolean mapBoundaryLayerEnabled = true;
    private boolean mapLocationLayerEnabled = true;
    private boolean mapPhotoPinsEnabled = true;
    private boolean rulerMenuExpanded;
    private int cameraRecoveryAttempts;
    private LiveData<PreviewView.StreamState> previewStreamState;
    private Observer<PreviewView.StreamState> previewStreamObserver;
    private MainViewMode mainViewMode = MainViewMode.CAPTURE;
    private final ExecutorService cameraExecutor = Executors.newSingleThreadExecutor();
    private final ExecutorService zoningExecutor = Executors.newSingleThreadExecutor();
    private final ExecutorService thumbExecutor = Executors.newSingleThreadExecutor();
    private final ExecutorService topographicExecutor = Executors.newSingleThreadExecutor();
    private final AtomicBoolean topographicDownloadCancelled = new AtomicBoolean();
    private boolean topographicDownloadInProgress;
    private MapPhotoRepository mapPhotoRepository;
    private FusedLocationProviderClient locationClient;
    private LocationCallback locationCallback;
    private Location lastLocation;
    private Location lastRealLocation;
    private Location directionalTestLocation;
    private Double directionalTestBearing;
    private long directionalTestLookupSequence = 0L;
    private boolean directionalTestLookupInProgress = false;
    private boolean directionalTestLookupPending = false;
    private boolean mockLocationDetected = false;
    private Location mapPinLocation;
    private Double mapPinBearing;
    private String mapPinSource = "Searched location";
    private AdminBoundaryLookup.Result mapPinAdminBoundary = AdminBoundaryLookup.Result.checking();
    private DirectionalZoningDetector.Result mapPinZoning;
    private long mapPinLookupSequence;
    private ScaleGestureDetector scaleGestureDetector;
    private float currentZoom = 1f, minZoom = 1f, maxZoom = 1f;
    private final List<FrameLayout> zoomButtons = new ArrayList<>();
    private final List<TextView> zoomLabels = new ArrayList<>();
    private SharedPreferences prefs;
    private SensorManager sensorManager;
    private Sensor rotationSensor;
    private Float lastBearing = null;
    private Double displayedCameraBearing = null;
    private final ArrayDeque<CameraHeading.Sample> bearingSamples = new ArrayDeque<>();
    private Double stableCameraBearing = null;
    private boolean compassCalibrationWarning = false;
    private String currentZoning = "Zoning unavailable";
    private DirectionalZoningDetector.Result currentZoningDetection = null;
    private Location lastZoningLocation = null;
    private float lastZoningAccuracy = Float.MAX_VALUE;
    private boolean zoningLookupInProgress = false;
    private long lastDirectionalZoningAt = 0L;
    private Double lastDirectionalZoningBearing = null;
    private Location lastDirectionalZoningLocation = null;
    private long zoningRequestSequence = 0L;
    private AdminBoundaryLookup.Result currentAdminBoundary = AdminBoundaryLookup.Result.checking();
    private Location lastAddressLocation = null;
    private float lastAddressAccuracy = Float.MAX_VALUE;
    private boolean addressLookupInProgress = false;
    private OrientationEventListener orientationEventListener;
    private int lastTargetRotation = Surface.ROTATION_0;
    private int pendingControlRotationAnimationFrom = Surface.ROTATION_0;
    private int pendingControlRotationAnimationTo = Surface.ROTATION_0;
    private boolean hasPendingControlRotationAnimation = false;
    private boolean hasPendingCoordinateBannerMovementAnimation = false;
    private boolean physicalOrientationKnown = false;
    private int pendingPhysicalRotation = -1;
    private long pendingPhysicalRotationAt = 0L;
    private int lastRequestedUiOrientation = ActivityInfo.SCREEN_ORIENTATION_UNSPECIFIED;
    private int flashMode = ImageCapture.FLASH_MODE_OFF;
    private boolean qrScannerEnabled = false;
    private int safeInsetTop;
    private int safeInsetBottom;
    private int safeInsetLeft;
    private int safeInsetRight;
    private int cutoutInsetTop;
    private int cutoutInsetBottom;
    private int cutoutInsetLeft;
    private int cutoutInsetRight;
    private int displayCutoutEdge = CUTOUT_EDGE_UNKNOWN;
    private volatile boolean gpsDialogShowing = false;
    private Bitmap latestThumbnailBitmap = null;
    private final MultiFormatReader qrReader = new MultiFormatReader();
    private volatile boolean qrResultShowing = false;
    private String lastQrText = null;
    private Dialog qrResultDialog = null;
    private Toast rulerToast = null;
    private long lastQrResultAt = 0L;
    private long lastQrAnalyzeAt = 0L;
    private int qrMissCount = 0;
    private long lastQrAutoZoomAt = 0L;
    private final Handler captureStatusHandler = new Handler(Looper.getMainLooper());
    private long lastMapLiveStateAt;
    private long lastSensorStatusUiAt;
    private Location lastMapLiveLocation;
    private Double lastMapLiveBearing;
    private DirectionalZoningDetector.Result lastMapLiveDetection;
    private final Runnable hideCaptureStatus = () -> {
        if (captureStatusPopup != null) captureStatusPopup.setVisibility(View.GONE);
    };

    private final ActivityResultLauncher<String[]> permissionLauncher = registerForActivityResult(
            new ActivityResultContracts.RequestMultiplePermissions(), result -> {
                boolean cameraOk = ContextCompat.checkSelfPermission(this, Manifest.permission.CAMERA) == PackageManager.PERMISSION_GRANTED;
                boolean locOk = ContextCompat.checkSelfPermission(this, Manifest.permission.ACCESS_FINE_LOCATION) == PackageManager.PERMISSION_GRANTED
                        || ContextCompat.checkSelfPermission(this, Manifest.permission.ACCESS_COARSE_LOCATION) == PackageManager.PERMISSION_GRANTED;
                if (cameraOk && locOk) {
                    checkGpsEnabledAndWarn();
                    if (mainViewMode == MainViewMode.CAPTURE) startCamera();
                    startLocationUpdates();
                    loadLatestThumbnail();
                } else Toast.makeText(this, "Camera and location permissions are required.", Toast.LENGTH_LONG).show();
            });

    @Override protected void onCreate(Bundle savedInstanceState) {
        AppCompatDelegate.setDefaultNightMode(AppCompatDelegate.MODE_NIGHT_FOLLOW_SYSTEM);
        super.onCreate(savedInstanceState);
        requestUiOrientation(ActivityInfo.SCREEN_ORIENTATION_PORTRAIT);
        configureSeamlessRotation();
        getWindow().addFlags(WindowManager.LayoutParams.FLAG_KEEP_SCREEN_ON);
        setContentView(R.layout.activity_main);
        enterImmersiveFullScreen();
        prefs = getSharedPreferences(GeoUtils.PREFS, MODE_PRIVATE);
        mapBaseLayer = prefs.getString(GeoUtils.PREF_MAP_BASE_LAYER,
                OnlineMapTileLayer.BASE_ZONING);
        if (OnlineMapTileLayer.BASE_TOPOGRAPHIC.equals(mapBaseLayer)
                && !TopographicMapLayer.isInstalled(this)) {
            mapBaseLayer = OnlineMapTileLayer.BASE_ZONING;
        }
        if (OnlineMapTileLayer.isGoogleBase(mapBaseLayer)
                && !OnlineMapTileLayer.hasGoogleApiKey(this)) {
            mapBaseLayer = OnlineMapTileLayer.BASE_ZONING;
        }
        mapTopographicLayerEnabled =
                OnlineMapTileLayer.BASE_TOPOGRAPHIC.equals(mapBaseLayer)
                        || prefs.getBoolean(GeoUtils.PREF_TOPOGRAPHIC_MAP_ENABLED, false)
                        && TopographicMapLayer.isInstalled(this);
        mapPhotoRepository = new MapPhotoRepository(this);
        if (!prefs.contains(GeoUtils.PREF_FOLDER)) {
            prefs.edit().putString(GeoUtils.PREF_FOLDER, FolderPreferences.SAFE_DEFAULT).apply();
        }
        FolderPreferences.getFolders(prefs);
        configureQrReader();

        previewView = findViewById(R.id.previewView);
        zoningMapView = findViewById(R.id.zoningMapView);
        recenterMapButton = findViewById(R.id.recenterMapButton);
        measureMapButton = findViewById(R.id.measureMapButton);
        rulerActiveModeButton = findViewById(R.id.rulerActiveModeButton);
        rulerActiveModeIcon = findViewById(R.id.rulerActiveModeIcon);
        rulerDistanceButton = findViewById(R.id.rulerDistanceButton);
        rulerMultiButton = findViewById(R.id.rulerMultiButton);
        rulerAreaButton = findViewById(R.id.rulerAreaButton);
        searchMapButton = findViewById(R.id.searchMapButton);
        layersMapButton = findViewById(R.id.layersMapButton);
        photoPinsMapButton = findViewById(R.id.photoPinsMapButton);
        mapZoomInButton = findViewById(R.id.mapZoomInButton);
        mapZoomOutButton = findViewById(R.id.mapZoomOutButton);
        topHeader = findViewById(R.id.topHeader);
        headerNavigationAction = findViewById(R.id.headerNavigationAction);
        headerActions = findViewById(R.id.headerActions);
        topPanel = findViewById(R.id.topPanel);
        addressText = findViewById(R.id.addressText);
        locationText = findViewById(R.id.locationText);
        accuracyText = findViewById(R.id.accuracyText);
        zoningText = findViewById(R.id.zoningText);
        zoomButtonContainer = findViewById(R.id.zoomButtonContainer);
        captureStatusPopup = findViewById(R.id.captureStatusPopup);
        qrResultPill = findViewById(R.id.qrResultPill);
        qrResultText = findViewById(R.id.qrResultText);
        qrResultExpandButton = findViewById(R.id.qrResultExpandButton);
        qrScannerFrame = findViewById(R.id.qrScannerFrame);
        captureButton = findViewById(R.id.captureButton);
        folderButton = findViewById(R.id.folderButton);
        galleryButton = findViewById(R.id.galleryButton);
        settingsButton = findViewById(R.id.settingsButton);
        flashButton = findViewById(R.id.flashButton);
        qrScannerButton = findViewById(R.id.qrScannerButton);
        viewModeButton = findViewById(R.id.viewModeButton);
        captureButton.setText("");
        captureButton.setAllCaps(false);
        flashMode = savedFlashMode();
        qrScannerEnabled = prefs.getBoolean(PREF_QR_SCANNER_ENABLED, false);
        flashButton.setOnClickListener(v -> cycleFlashMode());
        qrScannerButton.setOnClickListener(v -> toggleQrScanner());
        qrResultPill.setOnClickListener(v -> openQrResultOrExpand());
        qrResultExpandButton.setOnClickListener(v -> showExpandedQrResult());
        updateFlashControl();
        updateQrScannerControl();
        installSafeInsetListener();
        applyCaptureUiLayoutForOrientation();
        locationClient = LocationServices.getFusedLocationProviderClient(this);
        restoreCaptureState(savedInstanceState);

        viewModeButton.setOnClickListener(v -> {
            if (mainViewMode == MainViewMode.CAPTURE) showZoningMapView();
            else showCaptureView();
        });
        zoningMapView.setOnManualViewportChangedListener(this::updateMapLocationControl);
        zoningMapView.setOnMapTapListener(this::moveDirectionalTestLocationTo);
        zoningMapView.setOnMapLongPressListener(this::pinMapLongPressLocation);
        zoningMapView.setOnPhotoPinClickListener(this::openMapPhotoPin);
        recenterMapButton.setOnClickListener(v -> {
            if (mapPinLocation != null || zoningMapView.hasAdministrativeBoundary()) {
                clearMapPin();
                zoningMapView.clearAdministrativeBoundary();
                zoningMapView.recenter();
                updateGpsStatus();
                updateMapLocationControl();
                return;
            }
            zoningMapView.toggleHeadingUp();
            updateMapLocationControl();
        });
        measureMapButton.setOnClickListener(v -> {
            rulerMenuExpanded = false;
            showMeasurementToolsDialog();
        });
        rulerActiveModeButton.setOnClickListener(v -> {
            zoningMapView.setMeasurementMode(false);
            rulerMenuExpanded = false;
            updateMapMeasurementControl();
            showRulerToast("Ruler off");
        });
        rulerDistanceButton.setOnClickListener(v -> selectRulerMode(() -> {
            if (zoningMapView.isDistanceMeasurementMode()) zoningMapView.setMeasurementMode(false);
            else zoningMapView.setDistanceMeasurementMode();
        }));
        rulerMultiButton.setOnClickListener(v -> selectRulerMode(() -> {
            if (zoningMapView.isMultiPointMeasurementMode()) zoningMapView.setMeasurementMode(false);
            else zoningMapView.setMultiPointMeasurementMode();
        }));
        rulerAreaButton.setOnClickListener(v -> selectRulerMode(() -> {
            if (zoningMapView.isAreaMeasurementMode()) zoningMapView.setMeasurementMode(false);
            else zoningMapView.setAreaMeasurementMode();
        }));
        measureMapButton.setOnLongClickListener(v -> {
            zoningMapView.clearMeasurement();
            rulerMenuExpanded = false;
            updateMapMeasurementControl();
            showRulerToast("Ruler cleared.");
            return true;
        });
        searchMapButton.setOnClickListener(v -> showMapSearchDialog());
        layersMapButton.setOnClickListener(v -> showMapLayersDialog());
        photoPinsMapButton.setOnClickListener(v -> {
            mapPhotoPinsEnabled = !mapPhotoPinsEnabled;
            applyMapLayerSettings();
            updateMapPhotoPinsControl();
            updateMapLayersControl();
        });
        mapZoomInButton.setOnClickListener(v -> zoningMapView.zoomIn());
        mapZoomOutButton.setOnClickListener(v -> zoningMapView.zoomOut());
        getOnBackPressedDispatcher().addCallback(this, new OnBackPressedCallback(true) {
            @Override public void handleOnBackPressed() {
                if (mainViewMode == MainViewMode.ZONING_MAP) {
                    showCaptureView();
                    return;
                }
                setEnabled(false);
                getOnBackPressedDispatcher().onBackPressed();
            }
        });
        applyMainViewMode(false);

        captureButton.setOnClickListener(v -> capturePhoto());
        folderButton.setOnClickListener(v -> showFolderDialog());
        settingsButton.setOnClickListener(v -> startActivity(new Intent(this, SettingsActivity.class)));
        galleryButton.setOnClickListener(v -> startActivity(new Intent(this, GalleryActivity.class)));
        setupDirectionalTestControls();

        scaleGestureDetector = new ScaleGestureDetector(this, new ScaleGestureDetector.SimpleOnScaleGestureListener() {
            @Override public boolean onScale(@NonNull ScaleGestureDetector detector) {
                if (camera == null) return false;
                setZoom(Math.max(minZoom, Math.min(maxZoom, currentZoom * detector.getScaleFactor())));
                return true;
            }
        });
        previewView.setOnTouchListener((v, event) -> { scaleGestureDetector.onTouchEvent(event); return true; });

        setupBearingSensor();
        setupOrientationListener();
        applyMapViewAvailability();
        handleMapLocationIntent(getIntent());
        requestNeededPermissions();
        previewView.postDelayed(() -> AbeArcClient.checkForUpdateInBackground(this), 2500L);
    }

    private void setupDirectionalTestControls() {
        updateDirectionalTestControlsAvailability();
        SimulationJoystickView movement = findViewById(R.id.directionalTestMoveControls);
        movement.setListener((x, y) -> {
            double[] step = joystickMovementMetres(x, y,
                    zoningMapView.getScreenUpBearingDegrees(), DIRECTIONAL_TEST_MOVE_METRES);
            applyDirectionalTestStep(step[0], step[1], 0.0);
        });
        SimulationJoystickView bearing = findViewById(R.id.directionalTestBearingControls);
        bearing.setHorizontalOnly(true);
        bearing.setListener((x, y) -> applyDirectionalTestStep(
                0.0, 0.0, x * DIRECTIONAL_TEST_TURN_DEGREES));
    }

    private void applyDirectionalTestStep(double northMetres, double eastMetres,
                                          double turnDegrees) {
        if (!prefs.getBoolean(GeoUtils.PREF_GPS_SIMULATION_ENABLED, false)) return;
        if (!ensureDirectionalTestLocation()) return;

        double latitude = directionalTestLocation.getLatitude();
        latitude += latitudeDegreesForMetres(northMetres);
        double longitude = directionalTestLocation.getLongitude()
                + longitudeDegreesForMetres(eastMetres, latitude);
        directionalTestBearing = DirectionalZoningDetector.normalizeDegrees(
                directionalTestBearing + turnDegrees);

        setDirectionalTestLocation(latitude, longitude);
    }

    private boolean ensureDirectionalTestLocation() {
        if (directionalTestLocation != null) return true;
        if (lastLocation == null) {
            Toast.makeText(this, "Waiting for a GPS starting point.", Toast.LENGTH_SHORT).show();
            return false;
        }
        directionalTestLocation = new Location(lastLocation);
        directionalTestBearing = displayedCameraBearing == null ? 0.0 : displayedCameraBearing;
        Toast.makeText(this, "Directional zoning simulator active.", Toast.LENGTH_SHORT).show();
        return true;
    }

    private boolean moveDirectionalTestLocationTo(double latitude, double longitude) {
        if (!prefs.getBoolean(GeoUtils.PREF_DEBUG_SETTINGS_ENABLED, false)
                || !prefs.getBoolean(GeoUtils.PREF_GPS_SIMULATION_ENABLED, false)) return false;
        if (directionalTestLocation == null) {
            directionalTestLocation = lastLocation == null
                    ? new Location("gps_simulation") : new Location(lastLocation);
            directionalTestBearing = displayedCameraBearing == null ? 0.0 : displayedCameraBearing;
            Toast.makeText(this, "Directional zoning simulator active.", Toast.LENGTH_SHORT).show();
        }
        setDirectionalTestLocation(latitude, longitude);
        return true;
    }

    private void setDirectionalTestLocation(double latitude, double longitude) {
        directionalTestLocation.setLatitude(latitude);
        directionalTestLocation.setLongitude(longitude);
        directionalTestLocation.setAccuracy(1f);
        directionalTestLocation.setTime(System.currentTimeMillis());
        lastLocation = new Location(directionalTestLocation);
        lastBearing = directionalTestBearing.floatValue();
        displayedCameraBearing = directionalTestBearing;
        stableCameraBearing = directionalTestBearing;
        compassCalibrationWarning = false;
        bearingSamples.clear();
        mockLocationDetected = false;
        refreshDirectionalTestLookup();
    }

    static double[] joystickMovementMetres(double x, double y,
                                           double screenUpBearingDegrees,
                                           double maxStepMetres) {
        double radians = Math.toRadians(screenUpBearingDegrees);
        return new double[]{
                maxStepMetres * (y * Math.cos(radians) - x * Math.sin(radians)),
                maxStepMetres * (y * Math.sin(radians) + x * Math.cos(radians))
        };
    }

    private void refreshDirectionalTestLookup() {
        zoningRequestSequence++;
        zoningLookupInProgress = false;
        lastZoningLocation = null;
        lastDirectionalZoningBearing = null;
        lastDirectionalZoningLocation = null;
        lastDirectionalZoningAt = 0L;
        if (currentZoningDetection == null) {
            currentZoning = "checking zoning...";
        }
        updateGpsStatus();
        updateMapLocationControl();
        directionalTestLookupSequence++;
        if (directionalTestLookupInProgress) {
            directionalTestLookupPending = true;
        } else {
            runDirectionalTestLookup();
        }
    }

    private void runDirectionalTestLookup() {
        if (directionalTestLocation == null) return;
        directionalTestLookupInProgress = true;
        directionalTestLookupPending = false;
        long requestSequence = directionalTestLookupSequence;
        Location lookupLocation = new Location(directionalTestLocation);
        Double lookupBearing = directionalTestBearing;
        zoningExecutor.execute(() -> {
            DirectionalZoningDetector.Result detection = DirectionalZoningDetector.detect(
                    MainActivity.this, lookupLocation,
                    directionalZoningEnabled() ? lookupBearing : null);
            AdminBoundaryLookup.Result boundary = AdminBoundaryLookup.lookup(
                    MainActivity.this, lookupLocation.getLatitude(), lookupLocation.getLongitude());
            runOnUiThread(() -> {
                if (isCurrentDirectionalTestRequest(lookupLocation, lookupBearing)) {
                    currentZoningDetection = detection;
                    currentZoning = detection.displayedZoningName;
                    currentAdminBoundary = reconcileAdminBoundaryWithZoning(boundary, currentZoning);
                    lastZoningLocation = lookupLocation;
                    lastZoningAccuracy = lookupLocation.getAccuracy();
                    lastAddressLocation = lookupLocation;
                    lastAddressAccuracy = lookupLocation.getAccuracy();
                    updateAddressStatus();
                    updateZoningStatus();
                }
                directionalTestLookupInProgress = false;
                if (directionalTestLookupPending) runDirectionalTestLookup();
            });
        });
    }

    private boolean isCurrentDirectionalTestRequest(Location lookupLocation, Double lookupBearing) {
        if (directionalTestLocation == null || lookupLocation == null) return false;
        if (directionalTestLocation.distanceTo(lookupLocation)
                > SIMULATION_ZONING_MAX_RESULT_MOVEMENT_METRES) return false;
        if (lookupBearing == null || directionalTestBearing == null) return true;
        return DirectionalZoningDetector.smallestAngleDifference(
                lookupBearing, directionalTestBearing)
                <= SIMULATION_ZONING_MAX_RESULT_BEARING_DEGREES;
    }

    static double latitudeDegreesForMetres(double metres) {
        return metres / METRES_PER_LATITUDE_DEGREE;
    }

    static double longitudeDegreesForMetres(double metres, double latitude) {
        double longitudeScale = Math.max(0.01, Math.abs(Math.cos(Math.toRadians(latitude))));
        return metres / (METRES_PER_LATITUDE_DEGREE * longitudeScale);
    }

    private void updateDirectionalTestControlsAvailability() {
        boolean enabled = prefs.getBoolean(GeoUtils.PREF_DEBUG_SETTINGS_ENABLED, false)
                && prefs.getBoolean(GeoUtils.PREF_GPS_SIMULATION_ENABLED, false);
        findViewById(R.id.directionalTestMoveControls).setVisibility(
                enabled ? View.VISIBLE : View.GONE);
        findViewById(R.id.directionalTestBearingControls).setVisibility(
                enabled ? View.VISIBLE : View.GONE);
        if (!enabled && directionalTestLocation != null) stopDirectionalTestSimulation();
    }

    private void stopDirectionalTestSimulation() {
        directionalTestLocation = null;
        directionalTestBearing = null;
        directionalTestLookupPending = false;
        directionalTestLookupSequence++;
        lastLocation = lastRealLocation == null ? null : new Location(lastRealLocation);
        mockLocationDetected = lastLocation != null && isMock(lastLocation);
        lastBearing = null;
        displayedCameraBearing = null;
        stableCameraBearing = null;
        bearingSamples.clear();
        zoningRequestSequence++;
        zoningLookupInProgress = false;
        lastZoningLocation = null;
        lastDirectionalZoningLocation = null;
        currentZoningDetection = null;
        currentZoning = lastLocation == null ? "waiting for GPS..." : "checking zoning...";
        lastAddressLocation = null;
        addressLookupInProgress = false;
        currentAdminBoundary = AdminBoundaryLookup.Result.checking();
        updateGpsStatus();
        if (lastLocation != null) {
            maybeRefreshAddress(lastLocation);
            maybeRefreshZoning(lastLocation);
        }
    }


    @Override protected void onSaveInstanceState(@NonNull Bundle outState) {
        super.onSaveInstanceState(outState);
        Location savedLocation = directionalTestLocation == null ? lastLocation : lastRealLocation;
        if (savedLocation != null) outState.putParcelable("lastLocation", savedLocation);
        if (lastZoningLocation != null) outState.putParcelable("lastZoningLocation", lastZoningLocation);
        if (lastAddressLocation != null) outState.putParcelable("lastAddressLocation", lastAddressLocation);
        outState.putString("currentZoning", currentZoning);
        outState.putFloat("lastZoningAccuracy", lastZoningAccuracy);
        outState.putString("currentAddress", currentAdminBoundary.addressText);
        outState.putString("currentBarangay", currentAdminBoundary.barangayName);
        outState.putString("currentDistrict", currentAdminBoundary.districtName);
        outState.putBoolean("currentOutsideDavao", currentAdminBoundary.outsideDavaoCity);
        outState.putBoolean("currentBoundaryFound", currentAdminBoundary.foundBoundary);
        outState.putFloat("lastAddressAccuracy", lastAddressAccuracy);
        outState.putBoolean("mockLocationDetected", mockLocationDetected);
        if (lastBearing != null) {
            outState.putBoolean("hasBearing", true);
            outState.putFloat("lastBearing", lastBearing);
        }
        outState.putInt("lastTargetRotation", lastTargetRotation);
        outState.putString("main_view_mode", mainViewMode.name());
        if (stableCameraBearing != null) {
            outState.putBoolean("hasStableBearing", true);
            outState.putDouble("stableBearing", stableCameraBearing);
        }
        if (displayedCameraBearing != null) {
            outState.putBoolean("hasDisplayedBearing", true);
            outState.putDouble("displayedBearing", displayedCameraBearing);
        }
        if (currentZoningDetection != null) {
            outState.putString("locationZoning", currentZoningDetection.locationZoningName);
            outState.putString("facingZoning", currentZoningDetection.facingZoningName);
            outState.putBoolean("directionalReliable", currentZoningDetection.reliable);
            outState.putDouble("directionalConfidence",
                    currentZoningDetection.directionalZoningConfidence);
        }
        if (zoningMapView != null && zoningMapView.hasMapCenter()) {
            outState.putBoolean("hasMapViewport", true);
            outState.putDouble("mapCenterX", zoningMapView.getMapCenterX());
            outState.putDouble("mapCenterY", zoningMapView.getMapCenterY());
            outState.putDouble("mapMetresPerPixel", zoningMapView.getMetresPerPixel());
            outState.putBoolean("mapManuallyPanned", zoningMapView.isManuallyPanned());
            outState.putBoolean("mapHeadingUp", zoningMapView.isHeadingUp());
            outState.putDouble("mapManualRotation", zoningMapView.getManualRotationDegrees());
        }
    }

    private void restoreCaptureState(Bundle savedInstanceState) {
        if (savedInstanceState == null) {
            updateGpsStatus();
            return;
        }
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU) {
            lastLocation = savedInstanceState.getParcelable("lastLocation", Location.class);
            lastZoningLocation = savedInstanceState.getParcelable("lastZoningLocation", Location.class);
            lastAddressLocation = savedInstanceState.getParcelable("lastAddressLocation", Location.class);
        } else {
            lastLocation = savedInstanceState.getParcelable("lastLocation");
            lastZoningLocation = savedInstanceState.getParcelable("lastZoningLocation");
            lastAddressLocation = savedInstanceState.getParcelable("lastAddressLocation");
        }
        if (lastLocation != null) lastRealLocation = new Location(lastLocation);
        currentZoning = savedInstanceState.getString("currentZoning", currentZoning);
        lastZoningAccuracy = savedInstanceState.getFloat("lastZoningAccuracy", lastZoningAccuracy);
        currentAdminBoundary = restoreAdminBoundary(savedInstanceState);
        lastAddressAccuracy = savedInstanceState.getFloat("lastAddressAccuracy", lastAddressAccuracy);
        mockLocationDetected = savedInstanceState.getBoolean("mockLocationDetected", mockLocationDetected);
        if (savedInstanceState.getBoolean("hasBearing", false)) lastBearing = savedInstanceState.getFloat("lastBearing");
        if (savedInstanceState.getBoolean("hasStableBearing", false)) {
            stableCameraBearing = savedInstanceState.getDouble("stableBearing");
        }
        if (savedInstanceState.getBoolean("hasDisplayedBearing", false)) {
            displayedCameraBearing = savedInstanceState.getDouble("displayedBearing");
        } else if (lastBearing != null) {
            displayedCameraBearing = lastBearing.doubleValue();
        }
        lastTargetRotation = savedInstanceState.getInt("lastTargetRotation", lastTargetRotation);
        try {
            mainViewMode = MainViewMode.valueOf(savedInstanceState.getString(
                    "main_view_mode", MainViewMode.CAPTURE.name()));
        } catch (IllegalArgumentException ignored) {
            mainViewMode = MainViewMode.CAPTURE;
        }
        String savedLocationZoning = savedInstanceState.getString("locationZoning");
        String savedFacingZoning = savedInstanceState.getString("facingZoning");
        if (savedLocationZoning != null) {
            currentZoningDetection = DirectionalZoningDetector.Result.restored(
                    savedLocationZoning, savedFacingZoning,
                    savedInstanceState.getBoolean("directionalReliable", false),
                    savedInstanceState.getDouble("directionalConfidence", 0.0));
        }
        if (savedInstanceState.getBoolean("hasMapViewport", false)) {
            zoningMapView.restoreViewport(
                    savedInstanceState.getDouble("mapCenterX"),
                    savedInstanceState.getDouble("mapCenterY"),
                    savedInstanceState.getDouble("mapMetresPerPixel", 0.5),
                    savedInstanceState.getBoolean("mapManuallyPanned", false),
                    savedInstanceState.getBoolean("mapHeadingUp", false),
                    savedInstanceState.getDouble("mapManualRotation", 0.0));
        }
        updateGpsStatus();
    }

    private AdminBoundaryLookup.Result restoreAdminBoundary(Bundle savedInstanceState) {
        String address = savedInstanceState.getString("currentAddress", "");
        String barangay = savedInstanceState.getString("currentBarangay", "");
        String district = savedInstanceState.getString("currentDistrict", "");
        boolean outside = savedInstanceState.getBoolean("currentOutsideDavao", false);
        boolean found = savedInstanceState.getBoolean("currentBoundaryFound", false);
        if (outside) return AdminBoundaryLookup.Result.outside();
        if (found) return AdminBoundaryLookup.Result.found(barangay, district);
        if (AdminBoundaryLookup.UNAVAILABLE_ADDRESS.equals(address)) return AdminBoundaryLookup.Result.unavailable();
        return AdminBoundaryLookup.Result.checking();
    }

    @Override public void onConfigurationChanged(@NonNull Configuration newConfig) {
        super.onConfigurationChanged(newConfig);
        if (newConfig.orientation != Configuration.ORIENTATION_PORTRAIT) {
            hideCaptureStatusPopup();
        }
        enterImmersiveFullScreen();
        updateCameraTargetRotationOnly();
        applyCaptureUiLayoutForOrientation();
        updateZoomLabelRotation();
        updateGpsStatus();
    }


    private void applyCaptureUiLayoutForOrientation() {
        if (previewView == null || topHeader == null || headerActions == null || topPanel == null
                || captureButton == null || galleryButton == null || folderButton == null
                || settingsButton == null || flashButton == null || qrScannerButton == null
                || measureMapButton == null || rulerActiveModeButton == null
                || rulerActiveModeIcon == null || rulerDistanceButton == null
                || rulerMultiButton == null || rulerAreaButton == null
                || layersMapButton == null
                || photoPinsMapButton == null || zoomButtonContainer == null
                || qrResultPill == null) return;
        View parent = (View) previewView.getParent();
        if (!(parent instanceof ConstraintLayout)) return;
        ConstraintLayout root = (ConstraintLayout) parent;
        int[] coordinateBannerStartLocation = prepareCoordinateBannerMovementAnimationStart();
        ConstraintSet set = new ConstraintSet();
        set.clone(root);

        int topPanelId = R.id.topPanel;
        int captureId = R.id.captureButton;
        int galleryId = R.id.galleryButton;
        int folderId = R.id.folderButton;
        int zoomId = R.id.zoomButtonContainer;
        int recenterId = R.id.recenterMapButton;
        int measureId = R.id.measureMapButton;
        int rulerActiveModeId = R.id.rulerActiveModeButton;
        int rulerDistanceId = R.id.rulerDistanceButton;
        int rulerMultiId = R.id.rulerMultiButton;
        int rulerAreaId = R.id.rulerAreaButton;
        int searchId = R.id.searchMapButton;
        int layersId = R.id.layersMapButton;
        int photoPinsId = R.id.photoPinsMapButton;
        int zoomInId = R.id.mapZoomInButton;
        int zoomOutId = R.id.mapZoomOutButton;
        int parentId = ConstraintSet.PARENT_ID;
        boolean landscape = getResources().getConfiguration().orientation == Configuration.ORIENTATION_LANDSCAPE;
        int displayRotation = currentDisplayRotation();
        int rotation = landscape && lastTargetRotation != Surface.ROTATION_0 ? lastTargetRotation : displayRotation;
        boolean controlsOnLeft = landscape && rotation == Surface.ROTATION_270;

        int[] controls = new int[]{
                topPanelId, captureId, galleryId, folderId, zoomId
        };
        for (int id : controls) {
            set.clear(id, ConstraintSet.TOP);
            set.clear(id, ConstraintSet.BOTTOM);
            set.clear(id, ConstraintSet.START);
            set.clear(id, ConstraintSet.END);
            set.clear(id, ConstraintSet.LEFT);
            set.clear(id, ConstraintSet.RIGHT);
        }

        set.constrainWidth(captureId, dp(86));
        set.constrainHeight(captureId, dp(86));
        set.constrainWidth(galleryId, dp(64));
        set.constrainHeight(galleryId, dp(64));
        set.constrainWidth(folderId, dp(64));
        set.constrainHeight(folderId, dp(64));
        applyFixedHeaderInsets();

        int zoomBannerLength = zoomBannerPortraitLengthPx();
        set.constrainWidth(zoomId, landscape ? dp(42) : ConstraintSet.WRAP_CONTENT);
        set.constrainHeight(zoomId, landscape ? zoomBannerLength : dp(42));
        zoomButtonContainer.setOrientation(landscape ? LinearLayout.VERTICAL : LinearLayout.HORIZONTAL);
        zoomButtonContainer.setGravity(Gravity.CENTER);
        applyPortraitAnchoredZoomChipOrder(landscape, controlsOnLeft);
        if (landscape) {
            zoomButtonContainer.setPadding(0, dp(8), 0, dp(8));
        } else {
            zoomButtonContainer.setPadding(dp(8), 0, dp(8), 0);
        }
        zoomButtonContainer.setPivotX(0f);
        zoomButtonContainer.setPivotY(0f);
        zoomButtonContainer.setTranslationX(0f);
        zoomButtonContainer.setTranslationY(0f);

        int headerInset = fixedHeaderThicknessPx();
        zoningMapView.setOverlayInsets(
                fixedHeaderOnLeftEdge() ? headerInset : 0,
                fixedHeaderOnRightEdge() ? headerInset : 0,
                isFixedHeaderOnTopEdge() ? headerInset : 0);
        set.connect(topPanelId, ConstraintSet.TOP, parentId, ConstraintSet.TOP,
                isFixedHeaderOnTopEdge() ? headerInset + dp(8) : dp(12));
        if (isLeftLandscapeNow()) {
            set.connect(topPanelId, ConstraintSet.START, parentId, ConstraintSet.START,
                    fixedHeaderOnLeftEdge() ? headerInset + dp(12) : safeInsetLeft + dp(12));
        } else if (isRightLandscapeNow()) {
            set.connect(topPanelId, ConstraintSet.END, parentId, ConstraintSet.END,
                    fixedHeaderOnRightEdge() ? headerInset + dp(12) : safeInsetRight + dp(12));
        } else {
            set.connect(topPanelId, ConstraintSet.START, parentId, ConstraintSet.START, dp(12));
        }

        if (landscape) {
            int railSide = controlsOnLeft ? ConstraintSet.START : ConstraintSet.END;
            int railMargin = dp(32);
            int cornerSideMargin = railMargin + Math.max(0, (dp(86) - dp(64)) / 2);
            int zoomSideMargin = Math.max(0, portraitZoomBannerCenterFromBottomPx() - dp(21));

            set.connect(captureId, railSide, parentId, railSide, railMargin);
            set.connect(captureId, ConstraintSet.TOP, parentId, ConstraintSet.TOP, 0);
            set.connect(captureId, ConstraintSet.BOTTOM, parentId, ConstraintSet.BOTTOM, 0);
            set.setVerticalBias(captureId, 0.5f);

            set.connect(galleryId, railSide, parentId, railSide, cornerSideMargin);
            if (controlsOnLeft) {
                set.connect(galleryId, ConstraintSet.TOP, parentId, ConstraintSet.TOP, dp(34));
            } else {
                set.connect(galleryId, ConstraintSet.BOTTOM, parentId, ConstraintSet.BOTTOM, dp(34));
            }

            set.connect(folderId, railSide, parentId, railSide, cornerSideMargin);
            if (controlsOnLeft) {
                set.connect(folderId, ConstraintSet.BOTTOM, parentId, ConstraintSet.BOTTOM, dp(34));
            } else {
                set.connect(folderId, ConstraintSet.TOP, parentId, ConstraintSet.TOP, dp(34));
            }

            if (controlsOnLeft) {
                set.connect(zoomId, ConstraintSet.START, parentId, ConstraintSet.START, zoomSideMargin);
            } else {
                set.connect(zoomId, ConstraintSet.END, parentId, ConstraintSet.END, zoomSideMargin);
            }
            set.connect(zoomId, ConstraintSet.TOP, parentId, ConstraintSet.TOP, 0);
            set.connect(zoomId, ConstraintSet.BOTTOM, parentId, ConstraintSet.BOTTOM, 0);
            set.setVerticalBias(zoomId, 0.5f);
        } else {
            // Original portrait arrangement, restored programmatically after rotating back from landscape.
            set.connect(captureId, ConstraintSet.BOTTOM, parentId, ConstraintSet.BOTTOM, dp(32));
            set.connect(captureId, ConstraintSet.START, parentId, ConstraintSet.START, 0);
            set.connect(captureId, ConstraintSet.END, parentId, ConstraintSet.END, 0);

            set.connect(galleryId, ConstraintSet.BOTTOM, parentId, ConstraintSet.BOTTOM, dp(42));
            set.connect(galleryId, ConstraintSet.START, parentId, ConstraintSet.START, dp(34));

            set.connect(folderId, ConstraintSet.BOTTOM, parentId, ConstraintSet.BOTTOM, dp(42));
            set.connect(folderId, ConstraintSet.END, parentId, ConstraintSet.END, dp(34));

            set.connect(zoomId, ConstraintSet.BOTTOM, captureId, ConstraintSet.TOP, dp(22));
            set.connect(zoomId, ConstraintSet.START, parentId, ConstraintSet.START, 0);
            set.connect(zoomId, ConstraintSet.END, parentId, ConstraintSet.END, 0);
        }
        set.clear(recenterId, ConstraintSet.END);
        set.clear(recenterId, ConstraintSet.BOTTOM);
        set.connect(recenterId, ConstraintSet.END, parentId, ConstraintSet.END,
                fixedHeaderOnRightEdge() ? headerInset + dp(20) : dp(20));
        set.connect(recenterId, ConstraintSet.BOTTOM, parentId, ConstraintSet.BOTTOM, dp(24));
        set.clear(measureId, ConstraintSet.END);
        set.clear(measureId, ConstraintSet.BOTTOM);
        set.connect(measureId, ConstraintSet.END, parentId, ConstraintSet.END,
                fixedHeaderOnRightEdge() ? headerInset + dp(20) : dp(20));
        set.connect(measureId, ConstraintSet.BOTTOM, recenterId, ConstraintSet.TOP, dp(8));
        set.clear(searchId, ConstraintSet.END);
        set.clear(searchId, ConstraintSet.BOTTOM);
        set.connect(searchId, ConstraintSet.END, parentId, ConstraintSet.END,
                fixedHeaderOnRightEdge() ? headerInset + dp(20) : dp(20));
        set.connect(searchId, ConstraintSet.BOTTOM, measureId, ConstraintSet.TOP, dp(8));
        positionMapControlRail(set, landscape, headerInset,
                layersId, searchId, measureId, photoPinsId, zoomInId, zoomOutId, recenterId);
        positionRulerModeControls(set, landscape, rulerActiveModeId,
                rulerDistanceId, rulerMultiId, rulerAreaId, measureId);
        set.applyTo(root);
        root.post(this::updateMapOverlayExclusions);
        ConstraintLayout.LayoutParams topPanelParams = (ConstraintLayout.LayoutParams) topPanel.getLayoutParams();
        topPanelParams.constrainedWidth = true;
        topPanel.setLayoutParams(topPanelParams);
        updateControlContentRotation();
        runPendingControlRotationAnimation();
        runPendingCoordinateBannerMovementAnimation(coordinateBannerStartLocation);
        View joystickHost = (View) findViewById(R.id.directionalTestMoveControls).getParent();
        joystickHost.post(this::positionSimulationJoysticks);
    }

    private void positionMapControlRail(ConstraintSet set, boolean landscape, int headerInset, int... ids) {
        int parentId = ConstraintSet.PARENT_ID;
        int size = landscape ? dp(42) : dp(48);
        int gap = landscape ? dp(6) : dp(8);
        int sideMargin = fixedHeaderOnRightEdge() ? headerInset + dp(18) : dp(20);
        int topBottomMargin = landscape ? dp(14) : dp(24);
        for (int id : ids) {
            set.clear(id, ConstraintSet.TOP);
            set.clear(id, ConstraintSet.BOTTOM);
            set.clear(id, ConstraintSet.START);
            set.clear(id, ConstraintSet.END);
            set.clear(id, ConstraintSet.LEFT);
            set.clear(id, ConstraintSet.RIGHT);
            set.constrainWidth(id, size);
            set.constrainHeight(id, size);
            set.connect(id, ConstraintSet.END, parentId, ConstraintSet.END, sideMargin);
        }
        for (int i = 0; i < ids.length; i++) {
            if (i == 0) {
                set.connect(ids[i], ConstraintSet.TOP, parentId, ConstraintSet.TOP, topBottomMargin);
            } else {
                int previousGap = (ids[i] == R.id.mapZoomOutButton
                        && ids[i - 1] == R.id.mapZoomInButton) ? 0 : gap;
                set.connect(ids[i], ConstraintSet.TOP, ids[i - 1], ConstraintSet.BOTTOM, previousGap);
            }
            if (i == ids.length - 1) {
                set.connect(ids[i], ConstraintSet.BOTTOM, parentId, ConstraintSet.BOTTOM, topBottomMargin);
            } else {
                int nextGap = (ids[i] == R.id.mapZoomInButton
                        && ids[i + 1] == R.id.mapZoomOutButton) ? 0 : gap;
                set.connect(ids[i], ConstraintSet.BOTTOM, ids[i + 1], ConstraintSet.TOP, nextGap);
            }
        }
        set.setVerticalChainStyle(ids[0], ConstraintSet.CHAIN_PACKED);
        set.setVerticalBias(ids[0], landscape ? 0.54f : 0.58f);
    }

    private void positionRulerModeControls(ConstraintSet set, boolean landscape,
                                           int activeId, int distanceId, int multiId,
                                           int areaId, int anchorId) {
        int size = landscape ? dp(38) : dp(42);
        int gap = dp(8);
        int[] ids = {activeId, distanceId, multiId, areaId};
        for (int id : ids) {
            set.clear(id, ConstraintSet.TOP);
            set.clear(id, ConstraintSet.BOTTOM);
            set.clear(id, ConstraintSet.START);
            set.clear(id, ConstraintSet.END);
            set.clear(id, ConstraintSet.LEFT);
            set.clear(id, ConstraintSet.RIGHT);
            set.constrainWidth(id, size);
            set.constrainHeight(id, size);
            set.connect(id, ConstraintSet.TOP, anchorId, ConstraintSet.TOP, 0);
            set.connect(id, ConstraintSet.BOTTOM, anchorId, ConstraintSet.BOTTOM, 0);
        }
        set.connect(activeId, ConstraintSet.END, anchorId, ConstraintSet.START, gap);
        set.connect(distanceId, ConstraintSet.END, anchorId, ConstraintSet.START, gap);
        set.connect(multiId, ConstraintSet.END, distanceId, ConstraintSet.START, gap);
        set.connect(areaId, ConstraintSet.END, multiId, ConstraintSet.START, gap);
    }

    private void positionSimulationJoysticks() {
        View movement = findViewById(R.id.directionalTestMoveControls);
        View bearing = findViewById(R.id.directionalTestBearingControls);
        if (!(movement.getParent() instanceof FrameLayout host)
                || !(movement.getLayoutParams() instanceof FrameLayout.LayoutParams moveParams)
                || !(bearing.getLayoutParams() instanceof FrameLayout.LayoutParams bearingParams)) return;
        boolean landscape = isLandscapeNow();
        int quarterWidth = host.getWidth() / 4;
        moveParams.gravity = Gravity.CENTER_VERTICAL | Gravity.START;
        bearingParams.gravity = Gravity.CENTER_VERTICAL | Gravity.END;
        moveParams.setMarginStart(landscape
                ? Math.max(dp(8), quarterWidth - moveParams.width / 2) : dp(8));
        bearingParams.setMarginEnd(landscape
                ? Math.max(dp(8), quarterWidth - bearingParams.width / 2) : dp(8));
        movement.setLayoutParams(moveParams);
        bearing.setLayoutParams(bearingParams);
    }

    private void applyFixedHeaderInsets() {
        FrameLayout.LayoutParams headerParams =
                (FrameLayout.LayoutParams) topHeader.getLayoutParams();
        int thickness = fixedHeaderThicknessPx();
        boolean leftEdge = fixedHeaderOnLeftEdge();
        boolean rightEdge = fixedHeaderOnRightEdge();
        if (leftEdge || rightEdge) {
            headerParams.width = thickness;
            headerParams.height = FrameLayout.LayoutParams.MATCH_PARENT;
            headerParams.gravity = (leftEdge ? Gravity.START : Gravity.END) | Gravity.TOP;
        } else {
            headerParams.width = FrameLayout.LayoutParams.MATCH_PARENT;
            headerParams.height = thickness;
            headerParams.gravity = Gravity.TOP;
        }
        topHeader.setLayoutParams(headerParams);

        FrameLayout.LayoutParams actionParams =
                (FrameLayout.LayoutParams) headerActions.getLayoutParams();
        boolean sideHeader = leftEdge || rightEdge;
        headerActions.setOrientation(sideHeader ? LinearLayout.VERTICAL : LinearLayout.HORIZONTAL);
        headerActions.setGravity(sideHeader ? Gravity.CENTER : Gravity.CENTER_VERTICAL);
        actionParams.width = sideHeader ? dp(HEADER_ICON_SIZE_DP) : FrameLayout.LayoutParams.WRAP_CONTENT;
        actionParams.height = sideHeader ? FrameLayout.LayoutParams.WRAP_CONTENT : dp(HEADER_ICON_SIZE_DP);
        applyPortraitFixedHeaderActionPosition(actionParams, thickness, leftEdge, rightEdge);
        headerActions.setLayoutParams(actionParams);
        applyHeaderActionVisualOrder(sideHeader, rightEdge);

        FrameLayout.LayoutParams navigationParams =
                (FrameLayout.LayoutParams) headerNavigationAction.getLayoutParams();
        navigationParams.leftMargin = 0;
        navigationParams.topMargin = 0;
        navigationParams.rightMargin = 0;
        navigationParams.bottomMargin = 0;
        if (leftEdge) {
            navigationParams.width = dp(HEADER_ICON_SIZE_DP);
            navigationParams.height = dp(48);
            navigationParams.gravity = Gravity.BOTTOM | Gravity.CENTER_HORIZONTAL;
            navigationParams.bottomMargin = dp(10);
        } else if (rightEdge) {
            navigationParams.width = dp(HEADER_ICON_SIZE_DP);
            navigationParams.height = dp(48);
            navigationParams.gravity = Gravity.TOP | Gravity.CENTER_HORIZONTAL;
            navigationParams.topMargin = dp(10);
        } else {
            navigationParams.width = dp(48);
            navigationParams.height = dp(HEADER_ICON_SIZE_DP);
            navigationParams.gravity = Gravity.TOP | Gravity.START;
            navigationParams.leftMargin = safeInsetLeft + dp(10);
            navigationParams.topMargin = Math.max(0, thickness - dp(HEADER_ICON_SIZE_DP)) / 2;
        }
        headerNavigationAction.setLayoutParams(navigationParams);

        LinearLayout.LayoutParams flashParams =
                (LinearLayout.LayoutParams) flashButton.getLayoutParams();
        flashParams.width = dp(HEADER_ICON_SIZE_DP);
        flashParams.height = dp(HEADER_ICON_SIZE_DP);
        flashParams.setMargins(0, sideHeader && !rightEdge ? dp(8) : 0, 0, 0);
        flashParams.setMarginStart(0);
        flashParams.setMarginEnd(0);
        flashButton.setLayoutParams(flashParams);

        LinearLayout.LayoutParams qrParams =
                (LinearLayout.LayoutParams) qrScannerButton.getLayoutParams();
        qrParams.width = dp(HEADER_ICON_SIZE_DP);
        qrParams.height = dp(HEADER_ICON_SIZE_DP);
        qrParams.setMargins(sideHeader ? 0 : dp(8), sideHeader ? dp(8) : 0, 0, 0);
        qrParams.setMarginStart(sideHeader ? 0 : dp(8));
        qrParams.setMarginEnd(0);
        qrScannerButton.setLayoutParams(qrParams);

        LinearLayout.LayoutParams settingsParams =
                (LinearLayout.LayoutParams) settingsButton.getLayoutParams();
        settingsParams.width = dp(HEADER_ICON_SIZE_DP);
        settingsParams.height = dp(HEADER_ICON_SIZE_DP);
        settingsParams.setMargins(sideHeader ? 0 : dp(8), sideHeader && rightEdge ? dp(8) : 0, 0, 0);
        settingsParams.setMarginStart(sideHeader ? 0 : dp(8));
        settingsParams.setMarginEnd(0);
        settingsButton.setLayoutParams(settingsParams);
    }

    private void applyHeaderActionVisualOrder(boolean sideHeader, boolean rightEdge) {
        if (sideHeader && !rightEdge) {
            if (headerActions.indexOfChild(settingsButton) == 0
                    && headerActions.indexOfChild(qrScannerButton) == 1
                    && headerActions.indexOfChild(flashButton) == 2) return;
            headerActions.removeView(settingsButton);
            headerActions.removeView(qrScannerButton);
            headerActions.removeView(flashButton);
            headerActions.addView(settingsButton);
            headerActions.addView(qrScannerButton);
            headerActions.addView(flashButton);
        } else {
            if (headerActions.indexOfChild(flashButton) == 0
                    && headerActions.indexOfChild(qrScannerButton) == 1
                    && headerActions.indexOfChild(settingsButton) == 2) return;
            headerActions.removeView(flashButton);
            headerActions.removeView(qrScannerButton);
            headerActions.removeView(settingsButton);
            headerActions.addView(flashButton);
            headerActions.addView(qrScannerButton);
            headerActions.addView(settingsButton);
        }
    }

    private void applyPortraitFixedHeaderActionPosition(
            @NonNull FrameLayout.LayoutParams actionParams,
            int headerThickness,
            boolean leftEdge,
            boolean rightEdge) {
        int edgeMargin = dp(10);
        int centeredInHeaderMargin =
                Math.max(0, headerThickness - dp(HEADER_ICON_SIZE_DP)) / 2;

        actionParams.leftMargin = 0;
        actionParams.topMargin = 0;
        actionParams.rightMargin = 0;
        actionParams.bottomMargin = 0;

        if (leftEdge) {
            actionParams.gravity = Gravity.TOP | Gravity.CENTER_HORIZONTAL;
            actionParams.topMargin = edgeMargin;
        } else if (rightEdge) {
            actionParams.gravity = Gravity.BOTTOM | Gravity.CENTER_HORIZONTAL;
            actionParams.bottomMargin = edgeMargin;
        } else {
            actionParams.gravity = Gravity.TOP | Gravity.END;
            actionParams.rightMargin = safeInsetRight + edgeMargin;
            actionParams.topMargin = centeredInHeaderMargin;
        }
    }

    private int fixedHeaderThicknessPx() {
        int compact = dp(HEADER_CONTENT_HEIGHT_DP);
        int edge = fixedHeaderEdge();
        if (edge == CUTOUT_EDGE_LEFT) return Math.max(compact, safeInsetLeft);
        if (edge == CUTOUT_EDGE_RIGHT) return Math.max(compact, safeInsetRight);
        if (edge == CUTOUT_EDGE_BOTTOM) return Math.max(compact, safeInsetBottom);
        return Math.max(compact, safeInsetTop);
    }

    private boolean isFixedHeaderOnTopEdge() {
        return !fixedHeaderOnLeftEdge() && !fixedHeaderOnRightEdge();
    }

    private boolean fixedHeaderOnLeftEdge() {
        return fixedHeaderEdge() == CUTOUT_EDGE_LEFT;
    }

    private boolean fixedHeaderOnRightEdge() {
        return fixedHeaderEdge() == CUTOUT_EDGE_RIGHT;
    }

    private int fixedHeaderEdge() {
        if (!isLandscapeNow()) return CUTOUT_EDGE_TOP;
        if (displayCutoutEdge == CUTOUT_EDGE_LEFT || displayCutoutEdge == CUTOUT_EDGE_RIGHT) {
            return displayCutoutEdge;
        }
        if (cutoutInsetLeft > 0 || cutoutInsetRight > 0) {
            return cutoutInsetLeft >= cutoutInsetRight ? CUTOUT_EDGE_LEFT : CUTOUT_EDGE_RIGHT;
        }
        return effectiveDisplayRotation() == Surface.ROTATION_90
                ? CUTOUT_EDGE_LEFT
                : CUTOUT_EDGE_RIGHT;
    }

    private void updateCameraTargetRotationOnly() {
        int rotation = physicalOrientationKnown ? lastTargetRotation : currentDisplayRotation();
        lastTargetRotation = rotation;
        if (cameraPreview != null) cameraPreview.setTargetRotation(lastTargetRotation);
        if (imageCapture != null) imageCapture.setTargetRotation(lastTargetRotation);
        if (qrImageAnalysis != null) qrImageAnalysis.setTargetRotation(lastTargetRotation);
    }

    private void requestNeededPermissions() {
        List<String> permissions = new ArrayList<>();
        if (ContextCompat.checkSelfPermission(this, Manifest.permission.CAMERA) != PackageManager.PERMISSION_GRANTED) permissions.add(Manifest.permission.CAMERA);
        if (ContextCompat.checkSelfPermission(this, Manifest.permission.ACCESS_FINE_LOCATION) != PackageManager.PERMISSION_GRANTED) permissions.add(Manifest.permission.ACCESS_FINE_LOCATION);
        if (Build.VERSION.SDK_INT >= 33 && ContextCompat.checkSelfPermission(this, Manifest.permission.READ_MEDIA_IMAGES) != PackageManager.PERMISSION_GRANTED) permissions.add(Manifest.permission.READ_MEDIA_IMAGES);
        if (Build.VERSION.SDK_INT < 29 && ContextCompat.checkSelfPermission(this, Manifest.permission.WRITE_EXTERNAL_STORAGE) != PackageManager.PERMISSION_GRANTED) permissions.add(Manifest.permission.WRITE_EXTERNAL_STORAGE);
        if (permissions.isEmpty()) {
            checkGpsEnabledAndWarn();
            if (mainViewMode == MainViewMode.CAPTURE) startCamera();
            startLocationUpdates();
            loadLatestThumbnail();
        } else permissionLauncher.launch(permissions.toArray(new String[0]));
    }

    private boolean isGpsEnabled() {
        try {
            LocationManager lm = (LocationManager) getSystemService(LOCATION_SERVICE);
            return lm != null && (lm.isProviderEnabled(LocationManager.GPS_PROVIDER) || lm.isProviderEnabled(LocationManager.NETWORK_PROVIDER));
        } catch (Exception e) { return false; }
    }

    private void checkGpsEnabledAndWarn() {
        if (isGpsEnabled() || gpsDialogShowing) return;
        gpsDialogShowing = true;
        DialogUi.show(new AlertDialog.Builder(this)
                .setTitle("Turn on GPS")
                .setMessage("GPS is required to capture geotagged photos. Please turn on Location/GPS.")
                .setPositiveButton("Open Location Settings", (d, w) -> {
                    gpsDialogShowing = false;
                    startActivity(new Intent(Settings.ACTION_LOCATION_SOURCE_SETTINGS));
                })
                .setNegativeButton("Cancel", (d, w) -> gpsDialogShowing = false)
                .setOnDismissListener(d -> gpsDialogShowing = false)
                .create());
    }

    private void startCamera() {
        if (mainViewMode != MainViewMode.CAPTURE) return;
        if (ContextCompat.checkSelfPermission(this, Manifest.permission.CAMERA)
                != PackageManager.PERMISSION_GRANTED) return;
        long session = ++cameraSessionSequence;
        cameraReady = false;
        captureButton.setEnabled(false);
        ListenableFuture<ProcessCameraProvider> providerFuture = ProcessCameraProvider.getInstance(this);
        providerFuture.addListener(() -> {
            try {
                ProcessCameraProvider provider = providerFuture.get();
                if (session != cameraSessionSequence || mainViewMode != MainViewMode.CAPTURE) return;
                cameraProvider = provider;
                if (!physicalOrientationKnown) lastTargetRotation = currentDisplayRotation();
                cameraPreview = new Preview.Builder()
                        .setTargetAspectRatio(AspectRatio.RATIO_4_3)
                        .setTargetRotation(lastTargetRotation)
                        .build();
                imageCapture = new ImageCapture.Builder()
                        .setCaptureMode(ImageCapture.CAPTURE_MODE_MINIMIZE_LATENCY)
                        .setTargetAspectRatio(AspectRatio.RATIO_4_3)
                        .setTargetRotation(lastTargetRotation)
                        .build();
                flashMode = savedFlashMode();
                imageCapture.setFlashMode(flashMode);
                qrImageAnalysis = new ImageAnalysis.Builder()
                        .setTargetAspectRatio(AspectRatio.RATIO_4_3)
                        .setTargetRotation(lastTargetRotation)
                        .setBackpressureStrategy(ImageAnalysis.STRATEGY_KEEP_ONLY_LATEST)
                        .build();
                qrImageAnalysis.setAnalyzer(cameraExecutor, this::analyzeQrFrame);
                provider.unbindAll();
                try {
                    camera = provider.bindToLifecycle(
                            this, CameraSelector.DEFAULT_BACK_CAMERA, cameraPreview, imageCapture, qrImageAnalysis);
                } catch (Exception analysisBindError) {
                    qrImageAnalysis.clearAnalyzer();
                    qrImageAnalysis = null;
                    camera = provider.bindToLifecycle(
                            this, CameraSelector.DEFAULT_BACK_CAMERA, cameraPreview, imageCapture);
                }
                cameraPreview.setSurfaceProvider(previewView.getSurfaceProvider());
                observePreviewReadiness(session);
                updateFlashControl();
                setupZoomControls();
                setupOrientationListener();
            } catch (Exception e) { Toast.makeText(this, "Camera start failed: " + e.getMessage(), Toast.LENGTH_LONG).show(); }
        }, ContextCompat.getMainExecutor(this));
    }

    private void observePreviewReadiness(long session) {
        removePreviewReadinessObserver();
        previewStreamState = previewView.getPreviewStreamState();
        previewStreamObserver = state -> {
            if (session != cameraSessionSequence) return;
            cameraReady = state == PreviewView.StreamState.STREAMING;
            captureButton.setEnabled(cameraReady && !captureInProgress
                    && mainViewMode == MainViewMode.CAPTURE);
            if (cameraReady) cameraRecoveryAttempts = 0;
        };
        previewStreamState.observe(this, previewStreamObserver);
        previewView.postDelayed(() -> {
            if (!shouldRecoverCamera(session == cameraSessionSequence,
                    mainViewMode == MainViewMode.CAPTURE, cameraReady, cameraRecoveryAttempts)) return;
            cameraRecoveryAttempts++;
            startCamera();
        }, 2500L);
    }

    static boolean shouldRecoverCamera(boolean currentSession, boolean captureMode,
                                       boolean ready, int recoveryAttempts) {
        return currentSession && captureMode && !ready && recoveryAttempts < 1;
    }

    private void removePreviewReadinessObserver() {
        if (previewStreamState != null && previewStreamObserver != null) {
            previewStreamState.removeObserver(previewStreamObserver);
        }
        previewStreamState = null;
        previewStreamObserver = null;
    }

    private void stopCamera() {
        cameraSessionSequence++;
        cameraReady = false;
        captureButton.setEnabled(false);
        removePreviewReadinessObserver();
        if (qrImageAnalysis != null) qrImageAnalysis.clearAnalyzer();
        qrImageAnalysis = null;
        if (cameraProvider != null) cameraProvider.unbindAll();
        camera = null;
        cameraPreview = null;
        imageCapture = null;
    }

    private void showZoningMapView() {
        if (!GeoUtils.mapViewEnabled(this)) return;
        refreshMapPhotoPins();
        if (mainViewMode == MainViewMode.ZONING_MAP) return;
        mainViewMode = MainViewMode.ZONING_MAP;
        applyMainViewMode(true);
    }

    private void showCaptureView() {
        if (mainViewMode == MainViewMode.CAPTURE) return;
        mainViewMode = MainViewMode.CAPTURE;
        applyMainViewMode(true);
    }

    private void applyMapViewAvailability() {
        boolean enabled = GeoUtils.mapViewEnabled(this);
        viewModeButton.setVisibility(enabled ? View.VISIBLE : View.GONE);
        if (!enabled && mainViewMode == MainViewMode.ZONING_MAP) showCaptureView();
    }

    private void handleMapLocationIntent(Intent intent) {
        if (intent == null || !intent.getBooleanExtra(EXTRA_OPEN_MAP_LOCATION, false)) return;
        intent.removeExtra(EXTRA_OPEN_MAP_LOCATION);
        String value = intent.getStringExtra(EXTRA_MAP_LOCATION_DATA);
        GeoUtils.MapPinData data = GeoUtils.parseMapPinData(value);
        if (data == null) return;
        if (GeoUtils.mapViewEnabled(this)) {
            showMapPin(data, "");
        } else {
            openExternalMapUri(Uri.parse(GeoUtils.buildGeoMapUri(
                    data.latitude, data.longitude)));
        }
    }

    @Override protected void onNewIntent(Intent intent) {
        super.onNewIntent(intent);
        setIntent(intent);
        handleMapLocationIntent(intent);
    }

    private void applyMainViewMode(boolean switching) {
        if (zoningMapView == null) return;
        boolean map = mainViewMode == MainViewMode.ZONING_MAP;
        if (!map) rulerMenuExpanded = false;
        previewView.setVisibility(map ? View.GONE : View.VISIBLE);
        zoningMapView.setVisibility(map ? View.VISIBLE : View.GONE);
        recenterMapButton.setVisibility(map ? View.VISIBLE : View.GONE);
        measureMapButton.setVisibility(map ? View.VISIBLE : View.GONE);
        rulerActiveModeButton.setVisibility(map && zoningMapView.isMeasurementMode()
                && !rulerMenuExpanded ? View.VISIBLE : View.GONE);
        rulerDistanceButton.setVisibility(map && rulerMenuExpanded ? View.VISIBLE : View.GONE);
        rulerMultiButton.setVisibility(map && rulerMenuExpanded ? View.VISIBLE : View.GONE);
        rulerAreaButton.setVisibility(map && rulerMenuExpanded ? View.VISIBLE : View.GONE);
        layersMapButton.setVisibility(map ? View.VISIBLE : View.GONE);
        searchMapButton.setVisibility(map ? View.VISIBLE : View.GONE);
        photoPinsMapButton.setVisibility(map ? View.VISIBLE : View.GONE);
        mapZoomInButton.setVisibility(map ? View.VISIBLE : View.GONE);
        mapZoomOutButton.setVisibility(map ? View.VISIBLE : View.GONE);
        captureButton.setVisibility(map ? View.GONE : View.VISIBLE);
        captureButton.setEnabled(!map && cameraReady && !captureInProgress);
        zoomButtonContainer.setVisibility(map ? View.GONE : View.VISIBLE);
        galleryButton.setVisibility(map ? View.GONE : View.VISIBLE);
        folderButton.setVisibility(map ? View.GONE : View.VISIBLE);
        flashButton.setVisibility(map ? View.INVISIBLE : View.VISIBLE);
        qrScannerButton.setVisibility(map ? View.INVISIBLE : View.VISIBLE);
        viewModeButton.setImageResource(map ? R.drawable.ic_camera : R.drawable.ic_zoning_map);
        viewModeButton.setPadding(map ? 0 : dp(2), map ? 0 : dp(2),
                map ? 0 : dp(2), map ? 0 : dp(2));
        viewModeButton.setContentDescription(map ? "Return to camera" : "Open zoning map");
        hideCaptureStatusPopup();
        hideQrScanResult();
        zoningMapView.post(this::updateMapOverlayExclusions);
        if (qrScannerFrame != null) qrScannerFrame.setVisibility(View.GONE);
        if (qrScannerFrame instanceof QrScannerOverlayView) {
            ((QrScannerOverlayView) qrScannerFrame).setScanning(!map && qrScannerEnabled);
        }
        if (map) {
            zoningMapView.setLiveState(lastLocation, displayedCameraBearing,
                    currentZoningDetection, directionalTestLocation != null);
            applyMapLayerSettings();
            if (!zoningMapView.hasMapCenter()) {
                zoningMapView.recenter();
            }
            updateMapLocationControl();
            stopCamera();
        } else {
            updateQrScannerControl();
            if (switching) {
                cameraRecoveryAttempts = 0;
                startCamera();
            }
            maybeRefreshDirectionalZoning(lastLocation);
        }
        updateGpsStatus();
        updateControlContentRotation();
    }

    private void selectRulerMode(Runnable selector) {
        if (selector != null) selector.run();
        rulerMenuExpanded = false;
        updateMapMeasurementControl();
        showRulerToast(zoningMapView.measurementModeLabel());
    }

    private void showMeasurementToolsDialog() {
        ScrollView scroll = new ScrollView(this);
        LinearLayout content = new LinearLayout(this);
        content.setOrientation(LinearLayout.VERTICAL);
        content.setPadding(dp(18), dp(4), dp(18), dp(18));
        scroll.addView(content);

        TextView introduction = new TextView(this);
        introduction.setText("Choose how you want to measure. Tap points or geotagged photos directly on the map.");
        introduction.setTextColor(themeSecondaryTextColor());
        introduction.setTextSize(14f);
        LinearLayout.LayoutParams introParams = new LinearLayout.LayoutParams(
                LinearLayout.LayoutParams.MATCH_PARENT,
                LinearLayout.LayoutParams.WRAP_CONTENT);
        introParams.setMargins(0, 0, 0, dp(12));
        content.addView(introduction, introParams);

        LinearLayout toolsCard = addFolderCard(content);
        View distance = addMeasurementToolRow(
                toolsCard,
                R.drawable.ic_steel_tape,
                "Distance",
                "Measure between two points or geotagged photos",
                zoningMapView.isDistanceMeasurementMode(),
                false);
        addFolderDivider(toolsCard, dp(62));
        View path = addMeasurementToolRow(
                toolsCard,
                R.drawable.ic_ruler_multi,
                "Multi-point distance",
                "Measure a route across several points or photos",
                zoningMapView.isMultiPointMeasurementMode(),
                false);
        addFolderDivider(toolsCard, dp(62));
        View area = addMeasurementToolRow(
                toolsCard,
                R.drawable.ic_ruler_area,
                "Area",
                "Outline a boundary to calculate its total area",
                zoningMapView.isAreaMeasurementMode(),
                false);
        addFolderDivider(toolsCard, dp(62));
        View clear = addMeasurementToolRow(
                toolsCard,
                R.drawable.ic_delete,
                "Clear measurement",
                "Remove all measurement points from the map",
                false,
                true);

        AlertDialog[] dialogHolder = new AlertDialog[1];
        AlertDialog dialog = new AlertDialog.Builder(this)
                .setTitle("Measure on map")
                .setView(scroll)
                .setNegativeButton("Close", null)
                .create();
        dialogHolder[0] = dialog;
        distance.setOnClickListener(v -> {
            dialogHolder[0].dismiss();
            selectRulerMode(zoningMapView::setDistanceMeasurementMode);
        });
        path.setOnClickListener(v -> {
            dialogHolder[0].dismiss();
            selectRulerMode(zoningMapView::setMultiPointMeasurementMode);
        });
        area.setOnClickListener(v -> {
            dialogHolder[0].dismiss();
            selectRulerMode(zoningMapView::setAreaMeasurementMode);
        });
        clear.setOnClickListener(v -> {
            dialogHolder[0].dismiss();
            zoningMapView.clearMeasurement();
            updateMapMeasurementControl();
            showRulerToast("Measurement cleared");
        });
        DialogUi.show(dialog);
        configureMeasurementDialog(dialog);
    }

    private View addMeasurementToolRow(
            LinearLayout card,
            int iconResource,
            String titleText,
            String subtitleText,
            boolean active,
            boolean destructive) {
        LinearLayout row = new LinearLayout(this);
        row.setOrientation(LinearLayout.HORIZONTAL);
        row.setGravity(Gravity.CENTER_VERTICAL);
        row.setMinimumHeight(dp(72));
        row.setPadding(0, dp(8), dp(2), dp(8));
        row.setClickable(true);
        row.setFocusable(true);
        row.setBackgroundResource(R.drawable.measurement_row_ripple);

        ImageView icon = new ImageView(this);
        icon.setImageResource(iconResource);
        icon.setPadding(dp(11), dp(11), dp(11), dp(11));
        icon.setColorFilter(active ? 0xFFFFFFFF : destructive ? 0xFFE53935 : themeAccentColor());
        icon.setBackgroundResource(active
                ? R.drawable.measurement_icon_active_bg
                : R.drawable.measurement_icon_bg);
        row.addView(icon, new LinearLayout.LayoutParams(dp(44), dp(44)));

        LinearLayout labels = new LinearLayout(this);
        labels.setOrientation(LinearLayout.VERTICAL);
        labels.setGravity(Gravity.CENTER_VERTICAL);
        labels.setPadding(dp(14), 0, dp(8), 0);
        TextView title = new TextView(this);
        title.setText(titleText);
        title.setTextColor(destructive ? 0xFFE53935 : themeTextColor());
        title.setTextSize(16f);
        title.setTypeface(android.graphics.Typeface.DEFAULT_BOLD);
        TextView subtitle = new TextView(this);
        subtitle.setText(subtitleText);
        subtitle.setTextColor(themeSecondaryTextColor());
        subtitle.setTextSize(13f);
        subtitle.setPadding(0, dp(2), 0, 0);
        labels.addView(title);
        labels.addView(subtitle);
        row.addView(labels, new LinearLayout.LayoutParams(
                0, LinearLayout.LayoutParams.WRAP_CONTENT, 1f));

        if (active) {
            TextView state = new TextView(this);
            state.setText("ACTIVE");
            state.setTextColor(0xFFFFFFFF);
            state.setTextSize(11f);
            state.setTypeface(android.graphics.Typeface.DEFAULT_BOLD);
            state.setGravity(Gravity.CENTER);
            state.setBackgroundResource(R.drawable.measurement_active_pill_bg);
            state.setPadding(dp(9), dp(4), dp(9), dp(4));
            row.addView(state);
        }
        card.addView(row, new LinearLayout.LayoutParams(
                LinearLayout.LayoutParams.MATCH_PARENT,
                LinearLayout.LayoutParams.WRAP_CONTENT));
        return row;
    }

    private void configureMeasurementDialog(AlertDialog dialog) {
        Window window = dialog.getWindow();
        if (window == null) return;
        WindowManager.LayoutParams params = window.getAttributes();
        boolean landscape = getResources().getConfiguration().orientation
                == Configuration.ORIENTATION_LANDSCAPE;
        params.width = landscape
                ? Math.min(dp(480), getResources().getDisplayMetrics().widthPixels - dp(48))
                : WindowManager.LayoutParams.MATCH_PARENT;
        params.height = WindowManager.LayoutParams.WRAP_CONTENT;
        params.gravity = landscape ? Gravity.CENTER : Gravity.BOTTOM;
        window.setAttributes(params);
        GradientDrawable background = new GradientDrawable();
        background.setColor(themeSurfaceColor());
        float radius = dp(28);
        background.setCornerRadii(landscape
                ? new float[]{radius, radius, radius, radius, radius, radius, radius, radius}
                : new float[]{radius, radius, radius, radius, 0f, 0f, 0f, 0f});
        window.getDecorView().setBackground(background);
    }

    private void updateMapLocationControl() {
        if (recenterMapButton == null) return;
        boolean headingUp = zoningMapView != null && zoningMapView.isHeadingUp();
        recenterMapButton.setImageResource(headingUp ? R.drawable.ic_compass : R.drawable.ic_recenter);
        recenterMapButton.setRotation(headingUp && displayedCameraBearing != null
                ? -displayedCameraBearing.floatValue() : 0f);
        recenterMapButton.setContentDescription(headingUp
                ? "Return map to north up" : "Center map and follow camera direction");
    }

    private void updateMapMeasurementControl() {
        if (measureMapButton == null || zoningMapView == null) return;
        boolean active = zoningMapView.isMeasurementMode();
        measureMapButton.setImageResource(R.drawable.ic_ruler);
        int activeIcon = R.drawable.ic_ruler;
        String activeDescription = "Turn off selected ruler mode";
        if (zoningMapView.isDistanceMeasurementMode()) {
            activeIcon = R.drawable.ic_steel_tape;
            activeDescription = "Turn off Distance ruler";
        } else if (zoningMapView.isMultiPointMeasurementMode()) {
            activeIcon = R.drawable.ic_ruler_multi;
            activeDescription = "Turn off Multi-point distance";
        } else if (zoningMapView.isAreaMeasurementMode()) {
            activeIcon = R.drawable.ic_ruler_area;
            activeDescription = "Turn off Area measurement";
        }
        measureMapButton.setColorFilter(active ? 0xFFFFEB3B : 0xFFFFFFFF);
        measureMapButton.setContentDescription("Open measurement tools");
        int menuVisibility = mainViewMode == MainViewMode.ZONING_MAP && rulerMenuExpanded
                ? View.VISIBLE : View.GONE;
        int activeVisibility = mainViewMode == MainViewMode.ZONING_MAP
                && active && !rulerMenuExpanded ? View.VISIBLE : View.GONE;
        if (rulerActiveModeButton != null) {
            rulerActiveModeButton.setVisibility(activeVisibility);
            rulerActiveModeButton.setContentDescription(activeDescription);
        }
        if (rulerActiveModeIcon != null) {
            rulerActiveModeIcon.setImageResource(activeIcon);
            rulerActiveModeIcon.setColorFilter(0xFFFFEB3B);
        }
        if (rulerDistanceButton != null) {
            rulerDistanceButton.setImageResource(R.drawable.ic_steel_tape);
            rulerDistanceButton.setVisibility(menuVisibility);
            rulerDistanceButton.setColorFilter(zoningMapView.isDistanceMeasurementMode()
                    ? 0xFFFFEB3B : 0xFFFFFFFF);
        }
        if (rulerMultiButton != null) {
            rulerMultiButton.setVisibility(menuVisibility);
            rulerMultiButton.setColorFilter(zoningMapView.isMultiPointMeasurementMode()
                    ? 0xFFFFEB3B : 0xFFFFFFFF);
        }
        if (rulerAreaButton != null) {
            rulerAreaButton.setVisibility(menuVisibility);
            rulerAreaButton.setColorFilter(zoningMapView.isAreaMeasurementMode()
                    ? 0xFFFFEB3B : 0xFFFFFFFF);
        }
        if (zoningMapView != null) zoningMapView.post(this::updateMapOverlayExclusions);
    }

    private void updateMapPhotoPinsControl() {
        if (photoPinsMapButton == null) return;
        photoPinsMapButton.setColorFilter(mapPhotoPinsEnabled ? 0xFFFFEB3B : 0xFFFFFFFF);
        photoPinsMapButton.setContentDescription(mapPhotoPinsEnabled
                ? "Hide gallery photo pins" : "Show gallery photo pins");
    }

    private void updateMapLayersControl() {
        if (layersMapButton == null) return;
        boolean changedFromDefault = !mapZoningLayerEnabled || !mapZoningLabelsEnabled
                || !mapBarangayLabelsEnabled || !mapDistrictLabelsEnabled
                || !mapBoundaryLayerEnabled || !mapPhotoPinsEnabled || !mapLocationLayerEnabled
                || mapBarangayPolygonsLayerEnabled || mapDistrictPolygonsLayerEnabled
                || !OnlineMapTileLayer.BASE_ZONING.equals(mapBaseLayer);
        layersMapButton.setColorFilter(changedFromDefault ? 0xFFFFEB3B : 0xFFFFFFFF);
        layersMapButton.setContentDescription("Choose map layers");
    }

    private void applyMapLayerSettings() {
        if (zoningMapView == null) return;
        zoningMapView.setBaseLayer(mapBaseLayer);
        boolean zoningBase = OnlineMapTileLayer.BASE_ZONING.equals(mapBaseLayer);
        zoningMapView.setZoningLayerVisible(mapZoningLayerEnabled || zoningBase);
        zoningMapView.setMapLabelTypeVisibility(mapZoningLabelsEnabled,
                mapBarangayLabelsEnabled, mapDistrictLabelsEnabled);
        zoningMapView.setAdminPolygonLayersVisible(mapBarangayPolygonsLayerEnabled,
                mapDistrictPolygonsLayerEnabled);
        zoningMapView.setAdministrativeBoundaryVisible(mapBoundaryLayerEnabled);
        zoningMapView.setPhotoPinsVisible(mapPhotoPinsEnabled);
        zoningMapView.setLocationLayerVisible(mapLocationLayerEnabled);
    }

    private void showMapLayersDialog() {
        boolean topographicInstalled = TopographicMapLayer.isInstalled(this);
        final String[] selectedBase = { mapBaseLayer };
        if (OnlineMapTileLayer.BASE_TOPOGRAPHIC.equals(selectedBase[0]) && !topographicInstalled) {
            selectedBase[0] = OnlineMapTileLayer.BASE_ZONING;
        }

        ScrollView scroll = new ScrollView(this);
        LinearLayout content = new LinearLayout(this);
        content.setOrientation(LinearLayout.VERTICAL);
        content.setPadding(dp(18), dp(4), dp(18), dp(12));
        scroll.addView(content);

        TextView introduction = new TextView(this);
        introduction.setText("Choose a base map, then control the information drawn above it.");
        introduction.setTextColor(themeSecondaryTextColor());
        introduction.setTextSize(14f);
        LinearLayout.LayoutParams introParams = new LinearLayout.LayoutParams(
                LinearLayout.LayoutParams.MATCH_PARENT,
                LinearLayout.LayoutParams.WRAP_CONTENT);
        introParams.setMargins(0, 0, 0, dp(8));
        content.addView(introduction, introParams);

        addMapLayerSectionTitle(content, "BASE MAP");
        LinearLayout basemapCard = addFolderCard(content);
        List<RadioButton> baseRadios = new ArrayList<>();
        RadioButton zoningRadio = new RadioButton(this);
        RadioButton topographicRadio = new RadioButton(this);
        LinearLayout standardRow = addMapBasemapOption(
                basemapCard, zoningRadio,
                "Zoning map",
                "Colored land-use polygons as the base map",
                OnlineMapTileLayer.BASE_ZONING.equals(selectedBase[0]), true);
        baseRadios.add(zoningRadio);
        addFolderDivider(basemapCard, dp(56));
        String terrainStatus = topographicInstalled
                ? "Downloaded • " + TopographicMapLayer.formatSize(
                        TopographicMapLayer.installationSizeBytes(this)) + " • Offline"
                : TopographicMapLayer.DOWNLOAD_SIZE_LABEL + " download • "
                        + TopographicMapLayer.RESOLUTION_LABEL;
        LinearLayout topographicRow = addMapBasemapOption(
                basemapCard, topographicRadio,
                "Topographic terrain",
                terrainStatus,
                OnlineMapTileLayer.BASE_TOPOGRAPHIC.equals(selectedBase[0]), topographicInstalled);
        baseRadios.add(topographicRadio);
        addFolderDivider(basemapCard, 0);
        RadioButton osmRadio = new RadioButton(this);
        LinearLayout osmRow = addMapBasemapOption(
                basemapCard, osmRadio,
                "OpenStreetMap",
                "Online road map tiles with OSM attribution",
                OnlineMapTileLayer.BASE_OSM.equals(selectedBase[0]), true);
        baseRadios.add(osmRadio);
        addFolderDivider(basemapCard, 0);
        RadioButton googleRoadRadio = new RadioButton(this);
        LinearLayout googleRoadRow = addMapBasemapOption(
                basemapCard, googleRoadRadio,
                "Google roadmap",
                "Online Google Maps road tiles",
                OnlineMapTileLayer.BASE_GOOGLE_ROADMAP.equals(selectedBase[0]),
                true);
        baseRadios.add(googleRoadRadio);
        addFolderDivider(basemapCard, 0);
        RadioButton googleSatelliteRadio = new RadioButton(this);
        LinearLayout googleSatelliteRow = addMapBasemapOption(
                basemapCard, googleSatelliteRadio,
                "Google satellite",
                "Online Google satellite imagery",
                OnlineMapTileLayer.BASE_GOOGLE_SATELLITE.equals(selectedBase[0]),
                true);
        baseRadios.add(googleSatelliteRadio);
        addFolderDivider(basemapCard, 0);
        RadioButton googleTerrainRadio = new RadioButton(this);
        LinearLayout googleTerrainRow = addMapBasemapOption(
                basemapCard, googleTerrainRadio,
                "Google terrain",
                "Online terrain with roadmap layer",
                OnlineMapTileLayer.BASE_GOOGLE_TERRAIN.equals(selectedBase[0]),
                true);
        baseRadios.add(googleTerrainRadio);
        addFolderDivider(basemapCard, 0);
        TextView packageAction = new TextView(this);
        packageAction.setText(topographicInstalled
                ? "REMOVE TOPOGRAPHIC DOWNLOAD" : "DOWNLOAD TOPOGRAPHIC MAP");
        packageAction.setTextColor(themeAccentColor());
        packageAction.setTextSize(13f);
        packageAction.setTypeface(android.graphics.Typeface.DEFAULT_BOLD);
        packageAction.setGravity(Gravity.CENTER_VERTICAL);
        packageAction.setPadding(dp(14), dp(13), dp(14), dp(13));
        packageAction.setClickable(true);
        basemapCard.addView(packageAction, new LinearLayout.LayoutParams(
                LinearLayout.LayoutParams.MATCH_PARENT,
                LinearLayout.LayoutParams.WRAP_CONTENT));

        addMapLayerSectionTitle(content, "ZONING");
        LinearLayout zoningCard = addFolderCard(content);
        Switch zoningPolygons = addMapLayerSwitch(
                zoningCard, "Zoning overlay", "Draw land-use polygons above the selected base map",
                mapZoningLayerEnabled);
        View zoningOverlayRow = (View) zoningPolygons.getParent();
        if (OnlineMapTileLayer.BASE_ZONING.equals(selectedBase[0])) {
            zoningPolygons.setChecked(true);
            zoningPolygons.setEnabled(false);
            zoningOverlayRow.setClickable(false);
            zoningOverlayRow.setAlpha(0.65f);
        }
        standardRow.setOnClickListener(v -> {
            selectedBase[0] = OnlineMapTileLayer.BASE_ZONING;
            selectMapBaseLayer(selectedBase[0], zoningRadio, baseRadios,
                    zoningPolygons, zoningOverlayRow);
        });
        topographicRow.setOnClickListener(v -> {
            if (!topographicInstalled) return;
            selectedBase[0] = OnlineMapTileLayer.BASE_TOPOGRAPHIC;
            selectMapBaseLayer(selectedBase[0], topographicRadio, baseRadios,
                    zoningPolygons, zoningOverlayRow);
        });
        osmRow.setOnClickListener(v -> {
            selectedBase[0] = OnlineMapTileLayer.BASE_OSM;
            selectMapBaseLayer(selectedBase[0], osmRadio, baseRadios,
                    zoningPolygons, zoningOverlayRow);
        });
        googleRoadRow.setOnClickListener(v -> {
            selectedBase[0] = OnlineMapTileLayer.BASE_GOOGLE_ROADMAP;
            selectMapBaseLayer(selectedBase[0], googleRoadRadio, baseRadios,
                    zoningPolygons, zoningOverlayRow);
        });
        googleSatelliteRow.setOnClickListener(v -> {
            selectedBase[0] = OnlineMapTileLayer.BASE_GOOGLE_SATELLITE;
            selectMapBaseLayer(selectedBase[0], googleSatelliteRadio, baseRadios,
                    zoningPolygons, zoningOverlayRow);
        });
        googleTerrainRow.setOnClickListener(v -> {
            selectedBase[0] = OnlineMapTileLayer.BASE_GOOGLE_TERRAIN;
            selectMapBaseLayer(selectedBase[0], googleTerrainRadio, baseRadios,
                    zoningPolygons, zoningOverlayRow);
        });

        addMapLayerSectionTitle(content, "LABELS");
        LinearLayout labelsCard = addFolderCard(content);
        Switch zoningLabels = addMapLayerSwitch(
                labelsCard, "Zoning labels", "Zone codes and land-use names",
                mapZoningLabelsEnabled);
        addFolderDivider(labelsCard, 0);
        Switch barangayLabels = addMapLayerSwitch(
                labelsCard, "Barangay labels", "Barangay place names",
                mapBarangayLabelsEnabled);
        addFolderDivider(labelsCard, 0);
        Switch districtLabels = addMapLayerSwitch(
                labelsCard, "District labels", "Administrative district names",
                mapDistrictLabelsEnabled);

        addMapLayerSectionTitle(content, "ADMINISTRATIVE AREAS");
        LinearLayout administrativeCard = addFolderCard(content);
        Switch barangayPolygons = addMapLayerSwitch(
                administrativeCard, "Barangay boundaries", "Barangay polygon outlines",
                mapBarangayPolygonsLayerEnabled);
        addFolderDivider(administrativeCard, 0);
        Switch districtPolygons = addMapLayerSwitch(
                administrativeCard, "District boundaries", "District polygon outlines",
                mapDistrictPolygonsLayerEnabled);
        addFolderDivider(administrativeCard, 0);
        Switch searchBoundary = addMapLayerSwitch(
                administrativeCard, "Selected boundary", "Boundary from map search",
                mapBoundaryLayerEnabled);

        addMapLayerSectionTitle(content, "MAP CONTENT");
        LinearLayout contentCard = addFolderCard(content);
        Switch photoThumbnails = addMapLayerSwitch(
                contentCard, "Photo thumbnails", "Geotagged gallery photos",
                mapPhotoPinsEnabled);
        addFolderDivider(contentCard, 0);
        Switch currentLocation = addMapLayerSwitch(
                contentCard, "Current location", "GPS position and camera direction",
                mapLocationLayerEnabled);

        AlertDialog[] dialogHolder = new AlertDialog[1];
        AlertDialog dialog = new AlertDialog.Builder(this)
                .setTitle("Map Layers")
                .setView(scroll)
                .setPositiveButton("Apply", (ignored, which) -> {
                    mapBaseLayer = selectedBase[0];
                    mapTopographicLayerEnabled =
                            OnlineMapTileLayer.BASE_TOPOGRAPHIC.equals(mapBaseLayer);
                    mapZoningLayerEnabled = OnlineMapTileLayer.BASE_ZONING.equals(mapBaseLayer)
                            || zoningPolygons.isChecked();
                    mapZoningLabelsEnabled = zoningLabels.isChecked();
                    mapBarangayLabelsEnabled = barangayLabels.isChecked();
                    mapDistrictLabelsEnabled = districtLabels.isChecked();
                    mapBarangayPolygonsLayerEnabled = barangayPolygons.isChecked();
                    mapDistrictPolygonsLayerEnabled = districtPolygons.isChecked();
                    mapBoundaryLayerEnabled = searchBoundary.isChecked();
                    mapPhotoPinsEnabled = photoThumbnails.isChecked();
                    mapLocationLayerEnabled = currentLocation.isChecked();
                    prefs.edit()
                            .putString(GeoUtils.PREF_MAP_BASE_LAYER, mapBaseLayer)
                            .putBoolean(GeoUtils.PREF_TOPOGRAPHIC_MAP_ENABLED,
                                    mapTopographicLayerEnabled)
                            .apply();
                    applyMapLayerSettings();
                    updateMapPhotoPinsControl();
                    updateMapLayersControl();
                    zoningMapView.post(this::updateMapOverlayExclusions);
                })
                .setNegativeButton("Cancel", null)
                .create();
        dialogHolder[0] = dialog;
        packageAction.setOnClickListener(v -> {
            if (dialogHolder[0] != null) dialogHolder[0].dismiss();
            if (topographicInstalled) showRemoveTopographicMapDialog();
            else showTopographicDownloadDialog();
        });
        DialogUi.show(dialog);
    }

    private void selectMapBaseLayer(String baseLayer, RadioButton selected,
                                    List<RadioButton> radios, Switch zoningPolygons,
                                    View zoningOverlayRow) {
        for (RadioButton radio : radios) radio.setChecked(radio == selected);
        boolean zoningBase = OnlineMapTileLayer.BASE_ZONING.equals(baseLayer);
        if (zoningBase) zoningPolygons.setChecked(true);
        zoningPolygons.setEnabled(!zoningBase);
        zoningOverlayRow.setClickable(!zoningBase);
        zoningOverlayRow.setAlpha(zoningBase ? 0.65f : 1f);
    }

    private void showGoogleMapTilesKeyDialog() {
        EditText input = new EditText(this);
        input.setSingleLine(true);
        input.setText(OnlineMapTileLayer.googleApiKey(this));
        input.setHint("Google Map Tiles API key");
        input.setTextColor(themeTextColor());
        input.setHintTextColor(themeSecondaryTextColor());
        input.setSelectAllOnFocus(true);
        LinearLayout content = new LinearLayout(this);
        content.setOrientation(LinearLayout.VERTICAL);
        content.setPadding(dp(20), dp(8), dp(20), dp(6));
        TextView help = new TextView(this);
        help.setText("Google base maps use the official Map Tiles API and require your own API key.");
        help.setTextColor(themeSecondaryTextColor());
        help.setTextSize(13f);
        help.setPadding(0, 0, 0, dp(8));
        content.addView(help);
        content.addView(input);
        DialogUi.show(new AlertDialog.Builder(this)
                .setTitle("Google Map Tiles")
                .setView(content)
                .setPositiveButton("Save", (dialog, which) -> {
                    prefs.edit().putString(GeoUtils.PREF_GOOGLE_MAP_TILES_API_KEY,
                            input.getText().toString().trim()).apply();
                    if (zoningMapView != null) zoningMapView.onTopographicPackageChanged();
                    Toast.makeText(this, "Google Map Tiles API key saved.",
                            Toast.LENGTH_SHORT).show();
                    showMapLayersDialog();
                })
                .setNeutralButton("Clear", (dialog, which) -> {
                    prefs.edit()
                            .remove(GeoUtils.PREF_GOOGLE_MAP_TILES_API_KEY)
                            .putString(GeoUtils.PREF_MAP_BASE_LAYER,
                                    OnlineMapTileLayer.BASE_ZONING)
                            .apply();
                    mapBaseLayer = OnlineMapTileLayer.BASE_ZONING;
                    applyMapLayerSettings();
                    updateMapLayersControl();
                    Toast.makeText(this, "Google Map Tiles API key cleared.",
                            Toast.LENGTH_SHORT).show();
                    showMapLayersDialog();
                })
                .setNegativeButton("Cancel", null)
                .create());
    }

    private void addMapLayerSectionTitle(LinearLayout content, String title) {
        TextView label = new TextView(this);
        label.setText(title);
        label.setTextColor(themeSecondaryTextColor());
        label.setTextSize(12f);
        label.setTypeface(android.graphics.Typeface.DEFAULT_BOLD);
        label.setPadding(dp(4), dp(16), dp(4), dp(7));
        content.addView(label);
    }

    private LinearLayout addMapBasemapOption(LinearLayout card, RadioButton radio,
                                             String title, String subtitle,
                                             boolean checked, boolean enabled) {
        LinearLayout row = new LinearLayout(this);
        row.setOrientation(LinearLayout.HORIZONTAL);
        row.setGravity(Gravity.CENTER_VERTICAL);
        row.setPadding(dp(4), dp(8), dp(6), dp(8));
        row.setClickable(enabled);
        row.setEnabled(enabled);

        radio.setChecked(checked);
        radio.setClickable(false);
        radio.setEnabled(enabled);
        int[][] states = {
                new int[]{android.R.attr.state_checked},
                new int[]{}
        };
        radio.setButtonTintList(new ColorStateList(states,
                new int[]{themeAccentColor(), themeSecondaryTextColor()}));
        row.addView(radio, new LinearLayout.LayoutParams(dp(48), dp(48)));

        LinearLayout labels = new LinearLayout(this);
        labels.setOrientation(LinearLayout.VERTICAL);
        TextView titleView = new TextView(this);
        titleView.setText(title);
        titleView.setTextColor(enabled ? themeTextColor() : themeSecondaryTextColor());
        titleView.setTextSize(16f);
        labels.addView(titleView);
        TextView subtitleView = new TextView(this);
        subtitleView.setText(subtitle);
        subtitleView.setTextColor(themeSecondaryTextColor());
        subtitleView.setTextSize(12f);
        subtitleView.setPadding(0, dp(2), 0, 0);
        labels.addView(subtitleView);
        row.addView(labels, new LinearLayout.LayoutParams(
                0, LinearLayout.LayoutParams.WRAP_CONTENT, 1f));
        card.addView(row, new LinearLayout.LayoutParams(
                LinearLayout.LayoutParams.MATCH_PARENT,
                LinearLayout.LayoutParams.WRAP_CONTENT));
        return row;
    }

    private Switch addMapLayerSwitch(LinearLayout card, String title, String subtitle,
                                     boolean checked) {
        LinearLayout row = new LinearLayout(this);
        row.setOrientation(LinearLayout.HORIZONTAL);
        row.setGravity(Gravity.CENTER_VERTICAL);
        row.setPadding(dp(4), dp(10), dp(4), dp(10));
        row.setClickable(true);

        LinearLayout labels = new LinearLayout(this);
        labels.setOrientation(LinearLayout.VERTICAL);
        labels.setPadding(dp(8), 0, dp(8), 0);
        TextView titleView = new TextView(this);
        titleView.setText(title);
        titleView.setTextColor(themeTextColor());
        titleView.setTextSize(15f);
        labels.addView(titleView);
        TextView subtitleView = new TextView(this);
        subtitleView.setText(subtitle);
        subtitleView.setTextColor(themeSecondaryTextColor());
        subtitleView.setTextSize(12f);
        subtitleView.setPadding(0, dp(2), 0, 0);
        labels.addView(subtitleView);
        row.addView(labels, new LinearLayout.LayoutParams(
                0, LinearLayout.LayoutParams.WRAP_CONTENT, 1f));

        Switch control = new Switch(this);
        control.setChecked(checked);
        control.setContentDescription(title);
        row.addView(control, new LinearLayout.LayoutParams(
                LinearLayout.LayoutParams.WRAP_CONTENT,
                LinearLayout.LayoutParams.WRAP_CONTENT));
        row.setOnClickListener(v -> control.setChecked(!control.isChecked()));
        card.addView(row, new LinearLayout.LayoutParams(
                LinearLayout.LayoutParams.MATCH_PARENT,
                LinearLayout.LayoutParams.WRAP_CONTENT));
        return control;
    }

    private void showTopographicDownloadDialog() {
        if (topographicDownloadInProgress) {
            Toast.makeText(this, "Topographic map download is already running.",
                    Toast.LENGTH_SHORT).show();
            return;
        }
        LinearLayout content = new LinearLayout(this);
        content.setOrientation(LinearLayout.VERTICAL);
        content.setPadding(dp(22), dp(8), dp(22), dp(6));
        TextView status = new TextView(this);
        status.setText("Preparing " + TopographicMapLayer.COVERAGE_LABEL + "...");
        status.setTextColor(themeTextColor());
        status.setTextSize(15f);
        content.addView(status);
        TextView detail = new TextView(this);
        detail.setText(TopographicMapLayer.DOWNLOAD_SIZE_LABEL + " • Wi-Fi recommended");
        detail.setTextColor(themeSecondaryTextColor());
        detail.setTextSize(12f);
        detail.setPadding(0, dp(4), 0, dp(12));
        content.addView(detail);
        ProgressBar progress = new ProgressBar(this, null,
                android.R.attr.progressBarStyleHorizontal);
        progress.setMax(56);
        content.addView(progress, new LinearLayout.LayoutParams(
                LinearLayout.LayoutParams.MATCH_PARENT, dp(6)));

        topographicDownloadCancelled.set(false);
        topographicDownloadInProgress = true;
        AlertDialog dialog = new AlertDialog.Builder(this)
                .setTitle("Download Topographic Map")
                .setView(content)
                .setNegativeButton("Cancel", (ignored, which) ->
                        topographicDownloadCancelled.set(true))
                .create();
        dialog.setOnCancelListener(ignored -> topographicDownloadCancelled.set(true));
        DialogUi.show(dialog);

        topographicExecutor.execute(() -> {
            try {
                TopographicMapLayer.download(this, (completed, total, bytes) ->
                        runOnUiThread(() -> {
                            progress.setMax(total);
                            progress.setProgress(completed);
                            status.setText("Downloading terrain " + completed + " of " + total);
                            detail.setText(TopographicMapLayer.formatSize(bytes)
                                    + " downloaded • Saved for offline use");
                        }), topographicDownloadCancelled::get);
                runOnUiThread(() -> {
                    topographicDownloadInProgress = false;
                    if (dialog.isShowing()) dialog.dismiss();
                    mapBaseLayer = OnlineMapTileLayer.BASE_TOPOGRAPHIC;
                    mapTopographicLayerEnabled = true;
                    prefs.edit()
                            .putString(GeoUtils.PREF_MAP_BASE_LAYER, mapBaseLayer)
                            .putBoolean(GeoUtils.PREF_TOPOGRAPHIC_MAP_ENABLED, true)
                            .apply();
                    if (zoningMapView != null) zoningMapView.onTopographicPackageChanged();
                    applyMapLayerSettings();
                    updateMapLayersControl();
                    Toast.makeText(this,
                            "Topographic map downloaded and selected.",
                            Toast.LENGTH_LONG).show();
                });
            } catch (Exception error) {
                runOnUiThread(() -> {
                    topographicDownloadInProgress = false;
                    if (dialog.isShowing()) dialog.dismiss();
                    if (topographicDownloadCancelled.get()) {
                        Toast.makeText(this, "Topographic map download cancelled.",
                                Toast.LENGTH_SHORT).show();
                    } else {
                        DialogUi.show(new AlertDialog.Builder(this)
                                .setTitle("Download Failed")
                                .setMessage(error.getMessage() == null
                                        ? "The topographic map could not be downloaded."
                                        : error.getMessage())
                                .setPositiveButton("OK", null)
                                .create());
                    }
                });
            }
        });
    }

    private void showRemoveTopographicMapDialog() {
        DialogUi.show(new AlertDialog.Builder(this)
                .setTitle("Remove Topographic Map?")
                .setMessage("This removes the offline terrain package from this device. "
                        + "The standard map remains available.")
                .setPositiveButton("Remove", (dialog, which) ->
                        topographicExecutor.execute(() -> {
                            TopographicMapLayer.remove(this);
                            runOnUiThread(() -> {
                                mapBaseLayer = OnlineMapTileLayer.BASE_ZONING;
                                mapTopographicLayerEnabled = false;
                                prefs.edit()
                                        .putString(GeoUtils.PREF_MAP_BASE_LAYER, mapBaseLayer)
                                        .putBoolean(GeoUtils.PREF_TOPOGRAPHIC_MAP_ENABLED, false)
                                        .apply();
                                if (zoningMapView != null) {
                                    zoningMapView.onTopographicPackageChanged();
                                }
                                applyMapLayerSettings();
                                updateMapLayersControl();
                                Toast.makeText(this, "Topographic map removed.",
                                        Toast.LENGTH_SHORT).show();
                            });
                        }))
                .setNegativeButton("Cancel", null)
                .create());
    }

    private void updateMapOverlayExclusions() {
        if (zoningMapView == null) return;
        List<ScreenCollisionRect> rects = new ArrayList<>();
        addMapUiExclusion(rects, topHeader, dp(4));
        addMapUiExclusion(rects, topPanel, dp(6));
        addMapUiExclusion(rects, layersMapButton, dp(6));
        addMapUiExclusion(rects, searchMapButton, dp(6));
        addMapUiExclusion(rects, measureMapButton, dp(6));
        addMapUiExclusion(rects, rulerActiveModeButton, dp(6));
        addMapUiExclusion(rects, rulerDistanceButton, dp(6));
        addMapUiExclusion(rects, rulerMultiButton, dp(6));
        addMapUiExclusion(rects, rulerAreaButton, dp(6));
        addMapUiExclusion(rects, photoPinsMapButton, dp(6));
        addMapUiExclusion(rects, mapZoomInButton, dp(6));
        addMapUiExclusion(rects, mapZoomOutButton, dp(6));
        addMapUiExclusion(rects, recenterMapButton, dp(6));
        zoningMapView.setUiExclusionRects(rects);
    }

    private void addMapUiExclusion(List<ScreenCollisionRect> rects, View view, int pad) {
        if (view == null || view.getVisibility() != View.VISIBLE
                || zoningMapView == null || view.getWidth() <= 0 || view.getHeight() <= 0) return;
        int[] map = new int[2];
        int[] child = new int[2];
        zoningMapView.getLocationOnScreen(map);
        view.getLocationOnScreen(child);
        rects.add(new ScreenCollisionRect(
                child[0] - map[0] - pad,
                child[1] - map[1] - pad,
                child[0] - map[0] + view.getWidth() + pad,
                child[1] - map[1] + view.getHeight() + pad));
    }

    private void configureQrReader() {
        Map<DecodeHintType, Object> hints = new EnumMap<>(DecodeHintType.class);
        hints.put(DecodeHintType.POSSIBLE_FORMATS, Collections.singletonList(BarcodeFormat.QR_CODE));
        hints.put(DecodeHintType.TRY_HARDER, Boolean.TRUE);
        qrReader.setHints(hints);
    }

    private void analyzeQrFrame(@NonNull ImageProxy image) {
        try {
            if (mainViewMode != MainViewMode.CAPTURE) return;
            if (!qrScannerEnabled) return;
            if (qrResultShowing) return;
            long now = System.currentTimeMillis();
            if (now - lastQrAnalyzeAt < 300L) return;
            lastQrAnalyzeAt = now;
            Result result = decodeQrFromImage(image);
            if (result == null) {
                maybeAutoZoomForQr(now);
                return;
            }
            qrMissCount = 0;
            handleQrScanResult(result.getText());
        } finally {
            image.close();
        }
    }

    private void maybeAutoZoomForQr(long now) {
        if (camera == null || maxZoom <= minZoom || qrResultShowing) return;
        if (++qrMissCount < 6 || now - lastQrAutoZoomAt < 1800L) return;
        qrMissCount = 0;
        lastQrAutoZoomAt = now;
        float cap = Math.min(maxZoom, 3f);
        if (currentZoom >= cap - 0.05f) return;
        setZoom(Math.min(cap, Math.max(currentZoom * 1.35f, currentZoom + 0.35f)));
    }

    private Result decodeQrFromImage(@NonNull ImageProxy image) {
        try {
            int width = image.getWidth();
            int height = image.getHeight();
            byte[] luminance = copyLuminancePlane(image);
            if (luminance == null) return null;

            LuminanceSource source = new PlanarYUVLuminanceSource(
                    luminance, width, height, 0, 0, width, height, false);
            Result result = decodeQrSource(source);
            if (result != null) return result;
            if (source.isRotateSupported()) {
                LuminanceSource rotated = source.rotateCounterClockwise();
                result = decodeQrSource(rotated);
                if (result != null) return result;
                if (rotated.isRotateSupported()) return decodeQrSource(rotated.rotateCounterClockwise());
            }
        } catch (Exception ignored) {
        }
        return null;
    }

    private byte[] copyLuminancePlane(@NonNull ImageProxy image) {
        ImageProxy.PlaneProxy[] planes = image.getPlanes();
        if (planes.length == 0) return null;
        ImageProxy.PlaneProxy yPlane = planes[0];
        ByteBuffer buffer = yPlane.getBuffer().duplicate();
        int width = image.getWidth();
        int height = image.getHeight();
        int rowStride = yPlane.getRowStride();
        int pixelStride = yPlane.getPixelStride();
        byte[] luminance = new byte[width * height];
        for (int y = 0; y < height; y++) {
            int rowStart = y * rowStride;
            for (int x = 0; x < width; x++) {
                int bufferIndex = rowStart + x * pixelStride;
                if (bufferIndex >= buffer.limit()) return luminance;
                luminance[y * width + x] = buffer.get(bufferIndex);
            }
        }
        return luminance;
    }

    private Result decodeQrSource(@NonNull LuminanceSource source) {
        try {
            return qrReader.decodeWithState(new BinaryBitmap(new HybridBinarizer(source)));
        } catch (ReaderException ignored) {
            return null;
        } finally {
            qrReader.reset();
        }
    }

    private void handleQrScanResult(String text) {
        if (text == null || text.trim().isEmpty()) return;
        String value = text.trim();
        long now = System.currentTimeMillis();
        if (value.equals(lastQrText) && now - lastQrResultAt < 5000L) return;
        lastQrText = value;
        lastQrResultAt = now;
        qrScannerEnabled = false;
        qrMissCount = 0;
        prefs.edit().putBoolean(PREF_QR_SCANNER_ENABLED, false).apply();
        runOnUiThread(this::updateQrScannerControl);
        GeoUtils.MapPinData mapPin = GeoUtils.parseMapPinData(value);
        if (mapPin != null && mapPin.geoCamera) {
            runOnUiThread(() -> {
                hideQrScanResult();
                if (GeoUtils.mapViewEnabled(this)) {
                    showGeoCameraMapChoice(mapPin, value);
                } else {
                    openExternalMapUri(Uri.parse(value));
                }
            });
            return;
        }
        qrResultShowing = true;
        runOnUiThread(() -> showQrScanResult(value));
    }

    private void showGeoCameraMapChoice(GeoUtils.MapPinData mapPin, String value) {
        DialogUi.showLocationChooser(this,
                () -> showMapPin(mapPin, ""),
                () -> openExternalMapUri(Uri.parse(value)));
    }

    private void showQrScanResult(@NonNull String value) {
        if (isFinishing() || (Build.VERSION.SDK_INT >= Build.VERSION_CODES.JELLY_BEAN_MR1 && isDestroyed())) {
            qrResultShowing = false;
            return;
        }
        showQrResultPill(value);
    }

    private void showQrResultPill(@NonNull String value) {
        if (qrResultPill == null || qrResultText == null) {
            qrResultShowing = false;
            return;
        }
        hideCaptureStatusPopup();
        qrResultText.setText(compactQrLabel(value));
        qrResultPill.animate().cancel();
        qrResultPill.setAlpha(0f);
        qrResultPill.setScaleX(0.96f);
        qrResultPill.setScaleY(0.96f);
        qrResultPill.setVisibility(View.VISIBLE);
        qrResultPill.bringToFront();
        qrResultPill.animate()
                .alpha(1f)
                .scaleX(1f)
                .scaleY(1f)
                .setDuration(180L)
                .setInterpolator(new android.view.animation.DecelerateInterpolator())
                .start();
    }

    private void openQrResultOrExpand() {
        String value = lastQrText;
        if (value == null || value.trim().isEmpty()) return;
        if (openableQrUri(value) != null) {
            openQrUri(value);
        } else {
            showExpandedQrResult();
        }
    }

    private void showExpandedQrResult() {
        String value = lastQrText;
        if (value == null || value.trim().isEmpty()) return;
        if (isFinishing() || (Build.VERSION.SDK_INT >= Build.VERSION_CODES.JELLY_BEAN_MR1 && isDestroyed())) return;
        if (qrResultDialog != null && qrResultDialog.isShowing()) return;

        Dialog dialog = new Dialog(this);
        dialog.requestWindowFeature(Window.FEATURE_NO_TITLE);
        dialog.setContentView(R.layout.dialog_qr_scan_result);
        qrResultDialog = dialog;
        if (qrResultPill != null) qrResultPill.setVisibility(View.GONE);

        boolean openable = openableQrUri(value) != null;
        TextView title = dialog.findViewById(R.id.qrExpandedTitle);
        TextView text = dialog.findViewById(R.id.qrExpandedText);
        View close = dialog.findViewById(R.id.qrExpandedClose);
        View linkRow = dialog.findViewById(R.id.qrExpandedLinkRow);
        View openAction = dialog.findViewById(R.id.qrOpenAction);
        View copyAction = dialog.findViewById(R.id.qrCopyAction);
        View shareAction = dialog.findViewById(R.id.qrShareAction);

        if (title != null) title.setText(openable ? "Link" : "QR code");
        if (text != null) text.setText(value);
        if (close != null) close.setOnClickListener(v -> hideQrScanResult());
        if (linkRow != null) linkRow.setOnClickListener(v -> {
            if (openable) openQrUri(value);
            else copyQrText(value);
        });
        if (openAction != null) {
            openAction.setAlpha(openable ? 1f : 0.35f);
            openAction.setEnabled(openable);
            openAction.setOnClickListener(v -> {
                if (openable) openQrUri(value);
            });
        }
        if (copyAction != null) copyAction.setOnClickListener(v -> copyQrText(value));
        if (shareAction != null) shareAction.setOnClickListener(v -> shareQrText(value));

        dialog.setOnDismissListener(d -> {
            qrResultDialog = null;
            if (qrResultShowing && lastQrText != null && qrScannerEnabled) {
                showQrResultPill(lastQrText);
            }
        });
        dialog.show();
        Window window = dialog.getWindow();
        if (window != null) {
            window.setBackgroundDrawable(new ColorDrawable(Color.TRANSPARENT));
            WindowManager.LayoutParams attrs = window.getAttributes();
            attrs.dimAmount = 0.18f;
            window.setAttributes(attrs);
            window.addFlags(WindowManager.LayoutParams.FLAG_DIM_BEHIND);
            int width = Math.min(getResources().getDisplayMetrics().widthPixels - dp(24), dp(560));
            window.setLayout(Math.max(dp(300), width), ViewGroup.LayoutParams.WRAP_CONTENT);
        }
    }

    private void hideQrScanResult() {
        qrResultShowing = false;
        lastQrText = null;
        if (qrResultDialog != null && qrResultDialog.isShowing()) {
            qrResultDialog.dismiss();
        }
        if (qrResultPill != null) {
            qrResultPill.animate().cancel();
            qrResultPill.setVisibility(View.GONE);
            qrResultPill.setAlpha(1f);
            qrResultPill.setScaleX(1f);
            qrResultPill.setScaleY(1f);
        }
    }

    private String compactQrLabel(String value) {
        Uri uri = openableQrUri(value);
        if (uri != null && uri.getHost() != null && !uri.getHost().trim().isEmpty()) {
            return uri.getHost();
        }
        String trimmed = value == null ? "" : value.trim();
        return trimmed.length() > 34 ? trimmed.substring(0, 34) + "..." : trimmed;
    }

    private Uri openableQrUri(String value) {
        try {
            Uri uri = Uri.parse(value);
            String scheme = uri.getScheme();
            if (scheme == null) return null;
            String normalized = scheme.toLowerCase(Locale.US);
            if (normalized.equals("http") || normalized.equals("https")
                    || normalized.equals("geo") || normalized.equals("google.navigation")) {
                return uri;
            }
        } catch (Exception ignored) {
        }
        return null;
    }

    private void openQrUri(String value) {
        Uri uri = openableQrUri(value);
        if (uri == null) return;
        try {
            String scheme = uri.getScheme() == null ? "" : uri.getScheme().toLowerCase(Locale.US);
            if (scheme.equals("geo") || scheme.equals("google.navigation")) {
                openExternalMapUri(uri);
            } else {
                startActivity(new Intent(Intent.ACTION_VIEW, uri));
            }
        } catch (ActivityNotFoundException e) {
            Toast.makeText(this, "No app can open this QR code.", Toast.LENGTH_SHORT).show();
        }
    }

    private void openExternalMapUri(Uri uri) {
        try {
            startActivity(Intent.createChooser(
                    new Intent(Intent.ACTION_VIEW, uri), "Open location with"));
        } catch (Exception e) {
            try {
                GeoUtils.MapPinData data = GeoUtils.parseMapPinData(uri.toString());
                if (data == null) throw e;
                startActivity(Intent.createChooser(new Intent(Intent.ACTION_VIEW,
                        Uri.parse(GeoUtils.buildMapsUrl(data.latitude, data.longitude))),
                        "Open location with"));
            } catch (Exception ignored) {
                Toast.makeText(this, "No map app/browser found.", Toast.LENGTH_SHORT).show();
            }
        }
    }

    private void copyQrText(String value) {
        ClipboardManager clipboard = (ClipboardManager) getSystemService(CLIPBOARD_SERVICE);
        if (clipboard != null) {
            clipboard.setPrimaryClip(ClipData.newPlainText("QR code", value));
            Toast.makeText(this, "QR text copied.", Toast.LENGTH_SHORT).show();
        }
    }

    private void shareQrText(String value) {
        Intent share = new Intent(Intent.ACTION_SEND);
        share.setType("text/plain");
        share.putExtra(Intent.EXTRA_TEXT, value);
        startActivity(Intent.createChooser(share, "Share QR code"));
    }

    private void showMapSearchDialog() {
        AlertDialog[] dialogHolder = new AlertDialog[1];
        LinearLayout content = new LinearLayout(this);
        content.setOrientation(LinearLayout.VERTICAL);
        int padding = dp(20);
        content.setPadding(padding, dp(8), padding, dp(6));

        LinearLayout recentContent = new LinearLayout(this);
        recentContent.setOrientation(LinearLayout.VERTICAL);
        recentContent.setVisibility(View.GONE);
        addMapSearchSection(recentContent, "Recent searches",
                loadMapSearchRecords(PREF_MAP_RECENT_SEARCHES), dialogHolder);
        Button clearHistory = new Button(this);
        clearHistory.setAllCaps(false);
        clearHistory.setText("Clear search history");
        clearHistory.setOnClickListener(v -> {
            prefs.edit().remove(PREF_MAP_RECENT_SEARCHES).apply();
            recentContent.removeAllViews();
            addMapSearchSection(recentContent, "Recent searches",
                    loadMapSearchRecords(PREF_MAP_RECENT_SEARCHES), dialogHolder);
            Toast.makeText(this, "Search history cleared.", Toast.LENGTH_SHORT).show();
        });
        recentContent.addView(clearHistory, new LinearLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT));

        EditText input = new EditText(this);
        input.setSingleLine(false);
        input.setMaxLines(3);
        input.setHint("Barangay, district, zone name, coordinates or GeoCamera QR");
        input.setTextColor(ContextCompat.getColor(this, R.color.colorTextPrimary));
        input.setHintTextColor(ContextCompat.getColor(this, R.color.colorTextSecondary));
        input.setBackgroundTintList(ColorStateList.valueOf(
                ContextCompat.getColor(this, R.color.colorAccentBlue)));
        input.setOnClickListener(v -> recentContent.setVisibility(View.VISIBLE));
        input.setOnFocusChangeListener((v, hasFocus) -> {
            if (hasFocus) recentContent.setVisibility(View.VISIBLE);
        });
        content.addView(input, new LinearLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT));
        content.addView(recentContent);
        ScrollView scroll = new ScrollView(this);
        scroll.addView(content);
        AlertDialog dialog = new AlertDialog.Builder(this)
                .setTitle("Find map location")
                .setView(scroll)
                .setNegativeButton("Cancel", null)
                .setNeutralButton("Scan QR", (d, which) -> beginMapQrScan())
                .setPositiveButton("Search", null)
                .create();
        dialogHolder[0] = dialog;
        dialog.setOnShowListener(ignored -> {
            DialogUi.apply(dialog);
            dialog.getButton(AlertDialog.BUTTON_POSITIVE).setOnClickListener(v -> {
                    String query = input.getText().toString().trim();
                    if (query.isEmpty()) {
                        input.setError("Enter a barangay, district, zone or coordinates.");
                        return;
                    }
                    GeoUtils.MapPinData data = GeoUtils.parseMapPinData(query);
                    dialog.dismiss();
                    if (data != null) {
                        String source = data.geoCamera ? "GeoCamera QR" : "Searched coordinates";
                        showMapPin(data, source);
                        addMapSearchRecord(PREF_MAP_RECENT_SEARCHES,
                                MapSearchRecord.pin(source,
                                        coordinatesSubtitle(data.latitude, data.longitude),
                                        data.latitude, data.longitude, data.bearing),
                                MAX_MAP_SAVED_SEARCHES);
                    } else {
                        searchMapText(query);
                    }
                });
        });
        dialog.show();
    }

    private void addMapSearchSection(LinearLayout content, String title,
                                     List<MapSearchRecord> records,
                                     AlertDialog[] dialogHolder) {
        TextView heading = new TextView(this);
        heading.setText(title);
        heading.setTextColor(ContextCompat.getColor(this, R.color.colorTextPrimary));
        heading.setTextSize(TypedValue.COMPLEX_UNIT_SP, 13);
        heading.setTypeface(heading.getTypeface(), android.graphics.Typeface.BOLD);
        heading.setPadding(0, dp(8), 0, dp(2));
        content.addView(heading);
        if (records.isEmpty()) {
            TextView empty = new TextView(this);
            empty.setText("None yet");
            empty.setTextColor(ContextCompat.getColor(this, R.color.colorTextSecondary));
            empty.setTextSize(TypedValue.COMPLEX_UNIT_SP, 12);
            empty.setPadding(0, 0, 0, dp(4));
            content.addView(empty);
            return;
        }
        for (MapSearchRecord record : records) {
            TextView row = new TextView(this);
            row.setText(record.subtitle == null || record.subtitle.isEmpty()
                    ? record.label : record.label + "\n" + record.subtitle);
            row.setTextColor(ContextCompat.getColor(this, R.color.colorTextPrimary));
            row.setTextSize(TypedValue.COMPLEX_UNIT_SP, 14);
            row.setPadding(dp(10), dp(7), dp(10), dp(7));
            row.setBackgroundResource(R.drawable.overlay_pill);
            LinearLayout.LayoutParams params = new LinearLayout.LayoutParams(
                    ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT);
            params.setMargins(0, dp(3), 0, dp(3));
            content.addView(row, params);
            row.setOnClickListener(v -> {
                if (dialogHolder[0] != null) dialogHolder[0].dismiss();
                openMapSearchRecord(record);
            });
        }
    }

    private void openMapSearchRecord(MapSearchRecord record) {
        if (record == null) return;
        if ("boundary".equals(record.kind)) {
            searchMapText(record.query == null || record.query.isEmpty()
                    ? record.label : record.query);
            return;
        }
        GeoUtils.MapPinData data = new GeoUtils.MapPinData(record.latitude, record.longitude,
                record.bearing, null, null, null, false);
        showMapPin(data, record.label);
    }

    private List<MapSearchRecord> loadMapSearchRecords(String key) {
        List<MapSearchRecord> records = new ArrayList<>();
        try {
            JSONArray array = new JSONArray(prefs.getString(key, "[]"));
            for (int i = 0; i < array.length(); i++) {
                MapSearchRecord record = MapSearchRecord.fromJson(array.optJSONObject(i));
                if (record != null) records.add(record);
            }
        } catch (Exception ignored) {
            prefs.edit().remove(key).apply();
        }
        return records;
    }

    private void addMapSearchRecord(String key, MapSearchRecord record, int maxRecords) {
        if (record == null) return;
        List<MapSearchRecord> records = loadMapSearchRecords(key);
        String recordKey = record.dedupeKey();
        for (int i = records.size() - 1; i >= 0; i--) {
            if (records.get(i).dedupeKey().equals(recordKey)) records.remove(i);
        }
        records.add(0, record);
        while (records.size() > maxRecords) records.remove(records.size() - 1);
        JSONArray array = new JSONArray();
        for (MapSearchRecord saved : records) array.put(saved.toJson());
        prefs.edit().putString(key, array.toString()).apply();
    }

    private static String coordinatesSubtitle(double latitude, double longitude) {
        return String.format(Locale.US, "%.7f, %.7f", latitude, longitude);
    }

    private void searchMapText(String query) {
        Toast.makeText(this, "Searching map...", Toast.LENGTH_SHORT).show();
        zoningExecutor.execute(() -> {
            AdminBoundaryLookup.SearchResult result = AdminBoundaryLookup.search(
                    MainActivity.this, query);
            ZoningLookup.SearchResult zone = result == null
                    ? ZoningLookup.search(MainActivity.this, query) : null;
            runOnUiThread(() -> {
                if (result != null) {
                    showZoningMapView();
                    zoningMapView.showAdministrativeBoundary(result);
                    String label = (result.district ? "District " : "Barangay ")
                            + result.matchedName;
                    addMapSearchRecord(PREF_MAP_RECENT_SEARCHES,
                            MapSearchRecord.boundary(label,
                                    result.address.addressText, result.matchedName),
                            MAX_MAP_SAVED_SEARCHES);
                    Toast.makeText(this,
                            "Highlighted " + (result.district ? "district " : "barangay ")
                                    + result.matchedName,
                            Toast.LENGTH_SHORT).show();
                    return;
                }
                if (zone != null) {
                    GeoUtils.MapPinData data = new GeoUtils.MapPinData(
                            zone.latitude, zone.longitude, null, null, null, null, false);
                    String label = "Zone: " + zone.zoneName;
                    showMapPin(data, label);
                    addMapSearchRecord(PREF_MAP_RECENT_SEARCHES,
                            MapSearchRecord.pin(label,
                                    coordinatesSubtitle(zone.latitude, zone.longitude),
                                    zone.latitude, zone.longitude, null),
                            MAX_MAP_SAVED_SEARCHES);
                    Toast.makeText(this, "Pinned " + zone.zoneName, Toast.LENGTH_SHORT).show();
                    return;
                }
                Toast.makeText(this, "No close barangay, district, or zone match found.",
                            Toast.LENGTH_LONG).show();
            });
        });
    }

    private void beginMapQrScan() {
        showCaptureView();
        qrScannerEnabled = true;
        prefs.edit().putBoolean(PREF_QR_SCANNER_ENABLED, true).apply();
        updateQrScannerControl();
        Toast.makeText(this, "Scan the QR on a GeoCamera photo.", Toast.LENGTH_SHORT).show();
    }

    private void showMapAddImageDialog() {
        DialogUi.show(new AlertDialog.Builder(this)
                .setTitle("Add image")
                .setItems(new CharSequence[]{"Capture Photo (current location)", "Choose from Gallery"}, (dialog, which) -> {
                    if (which == 0) {
                        returnToMapAfterCapture = true;
                        showCaptureView();
                        Toast.makeText(this, "Capture a photo. It will return to the map as a thumbnail pin.", Toast.LENGTH_LONG).show();
                    } else {
                        showGeoCameraGalleryChooser();
                    }
                })
                .setNegativeButton("Cancel", null)
                .create());
    }

    private void showGeoCameraGalleryChooser() {
        Toast.makeText(this, "Loading GeoCamera gallery...", Toast.LENGTH_SHORT).show();
        thumbExecutor.execute(() -> {
            List<MapSelectablePhoto> selectable = new ArrayList<>();
            try {
                List<PhotoItem> photos = GeoUtils.listPhotos(this);
                for (PhotoItem item : photos) {
                    if (selectable.size() >= MAX_MAP_GALLERY_CHOOSER_PHOTOS) break;
                    double[] latLon = GeoUtils.readLatLon(this, item.uri);
                    if (latLon == null) continue;
                    Bitmap thumb = GeoUtils.loadThumbnail(this, item.uri, 120);
                    if (thumb == null) continue;
                    selectable.add(new MapSelectablePhoto(item, latLon[0], latLon[1],
                            GeoUtils.roundedBitmap(thumb, dp(8))));
                }
            } catch (Exception ignored) {
            }
            runOnUiThread(() -> showGeoCameraGalleryChooser(selectable));
        });
    }

    private void showGeoCameraGalleryChooser(List<MapSelectablePhoto> photos) {
        if (photos == null || photos.isEmpty()) {
            Toast.makeText(this, "No GeoCamera photos with location metadata found.",
                    Toast.LENGTH_LONG).show();
            return;
        }
        ScrollView scroll = new ScrollView(this);
        LinearLayout content = new LinearLayout(this);
        content.setOrientation(LinearLayout.VERTICAL);
        content.setPadding(dp(18), dp(14), dp(18), dp(14));
        scroll.addView(content);
        final AlertDialog[] dialogRef = new AlertDialog[1];
        for (MapSelectablePhoto photo : photos) {
            LinearLayout row = new LinearLayout(this);
            row.setOrientation(LinearLayout.HORIZONTAL);
            row.setGravity(Gravity.CENTER_VERTICAL);
            row.setPadding(0, dp(8), 0, dp(8));
            ImageView image = new ImageView(this);
            image.setImageBitmap(photo.thumbnail);
            image.setScaleType(ImageView.ScaleType.CENTER_CROP);
            row.addView(image, new LinearLayout.LayoutParams(dp(54), dp(54)));
            TextView text = new TextView(this);
            text.setText(photo.item.name + "\n" + coordinatesSubtitle(photo.latitude, photo.longitude));
            text.setTextColor(themeTextColor());
            text.setTextSize(14f);
            text.setPadding(dp(12), 0, 0, 0);
            row.addView(text, new LinearLayout.LayoutParams(0,
                    LinearLayout.LayoutParams.WRAP_CONTENT, 1f));
            row.setOnClickListener(v -> {
                if (dialogRef[0] != null) dialogRef[0].dismiss();
                addMapPhotoPin(photo.item.uri, photo.latitude, photo.longitude, photo.thumbnail);
                GeoUtils.MapPinData data = new GeoUtils.MapPinData(
                        photo.latitude, photo.longitude, null, null, null, null, false);
                showMapPin(data, "GeoCamera gallery photo");
                Toast.makeText(this, "Photo pinned on the map.", Toast.LENGTH_SHORT).show();
            });
            content.addView(row);
        }
        AlertDialog dialog = new AlertDialog.Builder(this)
                .setTitle("Choose from Gallery")
                .setView(scroll)
                .setNegativeButton("Cancel", null)
                .create();
        dialogRef[0] = dialog;
        DialogUi.show(dialog);
    }

    private void pinMapLongPressLocation(double latitude, double longitude) {
        GeoUtils.MapPinData data = new GeoUtils.MapPinData(
                latitude, longitude, null, null, null, null, false);
        showMapPin(data, "", false);
        Toast.makeText(this, "Pinned map location.", Toast.LENGTH_SHORT).show();
    }

    private void showRulerToast(String message) {
        if (rulerToast != null) rulerToast.cancel();
        rulerToast = Toast.makeText(this, message, Toast.LENGTH_SHORT);
        rulerToast.show();
    }

    private void processSelectedMapImage(Uri sourceUri) {
        Toast.makeText(this, "Reading photo location metadata...", Toast.LENGTH_SHORT).show();
        thumbExecutor.execute(() -> {
            try {
                Uri saved = saveGalleryImageUsingItsMetadata(sourceUri);
                double[] latLon = GeoUtils.readLatLon(MainActivity.this, saved);
                runOnUiThread(() -> {
                    if (latLon != null) {
                        GeoUtils.MapPinData data = new GeoUtils.MapPinData(
                                latLon[0], latLon[1], null, null, null, null, false);
                        showMapPin(data, "Gallery photo metadata");
                    }
                    loadLatestThumbnail();
                    Toast.makeText(this, "Gallery photo added using its own location metadata.",
                            Toast.LENGTH_LONG).show();
                });
            } catch (Exception e) {
                String msg = e.getMessage() == null
                        ? "Selected photo has no readable GPS metadata." : e.getMessage();
                runOnUiThread(() -> Toast.makeText(this, msg, Toast.LENGTH_LONG).show());
            }
        });
    }

    private Uri saveGalleryImageUsingItsMetadata(Uri sourceUri) throws Exception {
        double[] latLon = GeoUtils.readLatLon(this, sourceUri);
        if (latLon == null) {
            throw new IllegalStateException("Selected photo has no GPS metadata.");
        }
        Location photoLocation = new Location("gallery_metadata");
        photoLocation.setLatitude(latLon[0]);
        photoLocation.setLongitude(latLon[1]);
        long now = GeoUtils.captureTimeMillis(this);
        String folder = FolderPreferences.selectedFolder(prefs);
        Bitmap source = GeoUtils.loadScaledBitmap(this, sourceUri, 3600, 3600);
        if (source == null) throw new IllegalStateException("Unable to load selected photo.");
        DirectionalZoningDetector.Result detection =
                DirectionalZoningDetector.detect(this, photoLocation, null);
        AdminBoundaryLookup.Result adminBoundary = AdminBoundaryLookup.lookup(
                this, photoLocation.getLatitude(), photoLocation.getLongitude());
        adminBoundary = reconcileAdminBoundaryWithZoning(
                adminBoundary, detection.locationZoningName);
        String stampText = GeoUtils.buildStampText(photoLocation, now,
                adminBoundary, null, detection.metadataZoningText(), false);
        Bitmap stamped = GeoUtils.stampBitmap(this, source, stampText);
        Uri savedUri;
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.Q) {
            savedUri = GeoUtils.createMediaStoreImage(this, adminBoundary, folder, now);
            GeoUtils.writeJpegWithExif(this, stamped, savedUri, photoLocation, stampText);
            GeoUtils.finishMediaStoreImage(this, savedUri);
        } else {
            File out = GeoUtils.getLegacyOutputFile(this, adminBoundary, folder, now);
            GeoUtils.writeJpegWithExif(stamped, out, photoLocation, stampText);
            savedUri = Uri.fromFile(out);
            sendBroadcast(new Intent(Intent.ACTION_MEDIA_SCANNER_SCAN_FILE, savedUri));
        }
        return savedUri;
    }

    private void addMapPhotoPin(Uri uri, double latitude, double longitude, Bitmap thumbnail) {
        Bitmap pinThumb = thumbnail;
        if (pinThumb == null) {
            if (mapPhotoRepository != null) {
                mapPhotoRepository.rememberCapturedPhoto(uri, latitude, longitude,
                        GeoUtils.captureTimeMillis(this));
            }
        }
        List<ZoningMapView.MapPhotoPin> pins = new ArrayList<>();
        pins.add(new ZoningMapView.MapPhotoPin(uri.toString(), latitude, longitude, pinThumb));
        zoningMapView.setPhotoPins(pins);
    }

    private void refreshMapPhotoPins() {
        thumbExecutor.execute(() -> {
            List<ZoningMapView.MapPhotoPin> pins = mapPhotoRepository == null
                    ? new ArrayList<>()
                    : mapPhotoRepository.loadPins(MAX_MAP_PHOTO_PINS);
            runOnUiThread(() -> zoningMapView.setPhotoPins(pins));
        });
    }

    private void openMapPhotoPin(String uri) {
        if (uri == null || uri.trim().isEmpty()) return;
        Intent intent = new Intent(this, PhotoViewerActivity.class);
        intent.putExtra("uri", uri);
        startActivity(intent);
    }

    private void showMapPin(GeoUtils.MapPinData data, String source) {
        showMapPin(data, source, true);
    }

    private void showMapPin(GeoUtils.MapPinData data, String source, boolean centerOnPin) {
        Location pin = new Location("map_pin");
        pin.setLatitude(data.latitude);
        pin.setLongitude(data.longitude);
        if (data.accuracy != null) pin.setAccuracy(data.accuracy.floatValue());
        if (data.elevation != null) pin.setAltitude(data.elevation);
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.O
                && data.verticalAccuracy != null) {
            pin.setVerticalAccuracyMeters(data.verticalAccuracy.floatValue());
        }
        mapPinLocation = pin;
        mapPinBearing = data.bearing;
        mapPinSource = source;
        mapPinAdminBoundary = AdminBoundaryLookup.Result.checking();
        mapPinZoning = null;
        long sequence = ++mapPinLookupSequence;
        zoningMapView.setPinnedLocation(pin, data.bearing, centerOnPin);
        showZoningMapView();
        updateMapPinStatus();
        zoningExecutor.execute(() -> {
            AdminBoundaryLookup.Result boundary = AdminBoundaryLookup.lookup(
                    MainActivity.this, data.latitude, data.longitude);
            DirectionalZoningDetector.Result zoning = DirectionalZoningDetector.detect(
                    MainActivity.this, pin, data.bearing);
            runOnUiThread(() -> {
                if (sequence != mapPinLookupSequence || mapPinLocation == null) return;
                mapPinAdminBoundary = reconcileAdminBoundaryWithZoning(
                        boundary, zoning.displayedZoningName);
                mapPinZoning = zoning;
                updateMapPinStatus();
            });
        });
    }

    private void clearMapPin() {
        mapPinLookupSequence++;
        mapPinLocation = null;
        mapPinBearing = null;
        mapPinZoning = null;
        mapPinAdminBoundary = AdminBoundaryLookup.Result.checking();
        zoningMapView.clearPinnedLocation();
    }

    private boolean isMapPinDisplayed() {
        return mainViewMode == MainViewMode.ZONING_MAP && mapPinLocation != null;
    }

    private void updateMapPinStatus() {
        if (!isMapPinDisplayed()) return;
        String address = mapPinAdminBoundary == null
                ? AdminBoundaryLookup.CHECKING_ADDRESS : mapPinAdminBoundary.addressText;
        int coordinateColor = GeoUtils.coordinateAccuracyColor(mapPinLocation);
        addressText.setText("Address: " + address);
        addressText.setTextColor(coordinateColor);
        locationText.setText(String.format(Locale.US, "Location: %.7f, %.7f",
                mapPinLocation.getLatitude(), mapPinLocation.getLongitude()));
        locationText.setTextColor(coordinateColor);
        SpannableStringBuilder details = new SpannableStringBuilder();
        if (mapPinSource != null && !mapPinSource.trim().isEmpty()) {
            appendMapPinDetail(details, mapPinSource, coordinateColor);
        }
        if (mapPinLocation.hasAccuracy()) {
            appendMapPinDetail(details, String.format(Locale.US, "Accuracy: %.1f m",
                    mapPinLocation.getAccuracy()), coordinateColor);
        }
        if (mapPinLocation.hasAltitude()) {
            appendMapPinDetail(details, "Elevation: " + GeoUtils.elevationText(mapPinLocation),
                    GeoUtils.verticalAccuracyColor(mapPinLocation));
        }
        if (mapPinBearing != null) {
            appendMapPinDetail(details,
                    "Bearing: " + GeoUtils.bearingText(mapPinBearing.floatValue()),
                    GeoUtils.ACCURACY_GREEN);
        }
        accuracyText.setText(details);
        accuracyText.setTextColor(GeoUtils.ACCURACY_UNAVAILABLE);
        accuracyText.setVisibility(shouldShowMapPinDetails(
                mapPinSource, mapPinLocation.hasAccuracy(), mapPinLocation.hasAltitude(),
                mapPinBearing) ? View.VISIBLE : View.GONE);
        if (mapPinZoning == null) {
            zoningText.setText("Zoning: checking zoning...");
        } else if (mapPinBearing != null
                && DirectionalZoningDetector.isTransportation(mapPinZoning.locationZoningName)) {
            zoningText.setText("Facing Zoning: "
                    + (mapPinZoning.reliable && mapPinZoning.facingZoningName != null
                    ? mapPinZoning.facingZoningName : mapPinZoning.locationZoningName));
        } else {
            zoningText.setText("Zoning: "
                    + ZoningNameFormatter.format(mapPinZoning.locationZoningName));
        }
        zoningText.setTextColor(coordinateColor);
    }

    private void appendMapPinDetail(SpannableStringBuilder details, String value, int color) {
        if (details.length() > 0) details.append(" | ");
        appendColored(details, value, color);
    }

    static boolean shouldShowMapPinDetails(String source, boolean hasAccuracy,
                                           boolean hasElevation, Double bearing) {
        return (source != null && !source.trim().isEmpty())
                || hasAccuracy || hasElevation || bearing != null;
    }

    private void setupZoomControls() {
        if (camera == null) return;
        LiveData<androidx.camera.core.ZoomState> zoomState = camera.getCameraInfo().getZoomState();
        androidx.camera.core.ZoomState zs = zoomState.getValue();
        if (zs != null) { minZoom = zs.getMinZoomRatio(); maxZoom = zs.getMaxZoomRatio(); currentZoom = zs.getZoomRatio(); buildZoomButtons(); }
        zoomState.observe(this, state -> { minZoom = state.getMinZoomRatio(); maxZoom = state.getMaxZoomRatio(); currentZoom = state.getZoomRatio(); updateZoomButtonHighlight(); });
    }

    private void buildZoomButtons() {
        zoomButtonContainer.removeAllViews();
        zoomButtons.clear();
        zoomLabels.clear();
        List<Float> options = new ArrayList<>();
        if (minZoom < 0.95f) options.add(Math.round(minZoom * 10f) / 10f);
        options.add(1f);
        if (maxZoom >= 2f) options.add(2f);
        if (maxZoom >= 3f) options.add(3f);
        if (maxZoom >= 5f) options.add(5f);
        if (maxZoom >= 10f) options.add(10f);
        for (Float z : options) {
            FrameLayout chip = new FrameLayout(this);
            chip.setTag(z);
            chip.setClickable(true);
            chip.setFocusable(true);
            chip.setPadding(0, 0, 0, 0);
            LinearLayout.LayoutParams lp = new LinearLayout.LayoutParams(dp(40), dp(36));
            lp.setMargins(dp(1), dp(1), dp(1), dp(1));
            chip.setLayoutParams(lp);

            TextView label = new TextView(this);
            label.setText(formatZoomLabel(z));
            label.setTextSize(13f);
            label.setGravity(Gravity.CENTER);
            label.setIncludeFontPadding(false);
            label.setTextColor(0xFFFFFFFF);
            label.setClickable(false);
            label.setFocusable(false);
            chip.addView(label, new FrameLayout.LayoutParams(
                    FrameLayout.LayoutParams.MATCH_PARENT,
                    FrameLayout.LayoutParams.MATCH_PARENT,
                    Gravity.CENTER));

            chip.setOnClickListener(v -> setZoom((Float) v.getTag()));
            zoomButtons.add(chip);
            zoomLabels.add(label);
            zoomButtonContainer.addView(chip);
        }
        updateZoomButtonHighlight();
        updateZoomLabelRotation();
        applyCaptureUiLayoutForOrientation();
    }

    private void applyPortraitAnchoredZoomChipOrder(boolean landscape, boolean controlsOnLeft) {
        if (zoomButtonContainer == null || zoomButtons.isEmpty()) return;
        zoomButtonContainer.removeAllViews();
        if (landscape && !controlsOnLeft) {
            for (int i = zoomButtons.size() - 1; i >= 0; i--) {
                FrameLayout chip = zoomButtons.get(i);
                chip.setLayoutParams(zoomChipLayoutParams(true));
                zoomButtonContainer.addView(chip);
            }
            return;
        }
        for (FrameLayout chip : zoomButtons) {
            chip.setLayoutParams(zoomChipLayoutParams(landscape));
            zoomButtonContainer.addView(chip);
        }
    }

    private LinearLayout.LayoutParams zoomChipLayoutParams(boolean landscape) {
        LinearLayout.LayoutParams lp = new LinearLayout.LayoutParams(dp(40), dp(36));
        if (landscape) {
            lp.setMargins(dp(1), dp(3), dp(1), dp(3));
        } else {
            lp.setMargins(dp(1), dp(1), dp(1), dp(1));
        }
        return lp;
    }

    private int zoomBannerPortraitLengthPx() {
        int optionCount = Math.max(zoomButtons.size(), 6);
        return dp(16 + optionCount * 42);
    }

    private int portraitZoomBannerCenterFromBottomPx() {
        return dp(32 + 86 + 22 + 21);
    }

    private void updateZoomLabelRotation() {
        updateControlContentRotation();
    }

    private void updateControlContentRotation() {
        // Keep the zoom banner's drawable anchored by layout position. The
        // chips are rebuilt vertically in landscape, so the labels stay upright
        // without rotating the container's layout box.
        zoomButtonContainer.setRotation(0f);
        for (FrameLayout chip : zoomButtons) chip.setRotation(0f);
        for (TextView label : zoomLabels) label.setRotation(0f);
        rotateIconContent(settingsButton, 0f);
        rotateIconContent(flashButton, 0f);
        rotateIconContent(qrScannerButton, 0f);
        rotateIconContent(viewModeButton, 0f);
        updateMapLocationControl();
        rotateIconContent(measureMapButton, 0f);
        if (rulerActiveModeButton != null) rulerActiveModeButton.setRotation(0f);
        if (rulerActiveModeIcon != null) rulerActiveModeIcon.setRotation(0f);
        rotateIconContent(rulerDistanceButton, 0f);
        rotateIconContent(rulerMultiButton, 0f);
        rotateIconContent(rulerAreaButton, 0f);
        updateMapMeasurementControl();
        rotateIconContent(layersMapButton, 0f);
        updateMapLayersControl();
        rotateIconContent(photoPinsMapButton, 0f);
        updateMapPhotoPinsControl();
        folderButton.setRotation(0f);
        galleryButton.setRotation(0f);
        if (latestThumbnailBitmap != null && !latestThumbnailBitmap.isRecycled()) {
            galleryButton.setBackgroundResource(R.drawable.thumbnail_bg);
            galleryButton.setImageBitmap(latestThumbnailBitmap);
            galleryButton.setRotation(0f);
        }
    }

    private void queueControlRotationAnimation(int fromRotation, int toRotation) {
        if (fromRotation == toRotation) return;
        pendingControlRotationAnimationFrom = fromRotation;
        pendingControlRotationAnimationTo = toRotation;
        hasPendingControlRotationAnimation = true;
    }

    private void queueCoordinateBannerMovementAnimation() {
        hasPendingCoordinateBannerMovementAnimation = true;
    }

    private void runPendingControlRotationAnimation() {
        if (!hasPendingControlRotationAnimation) return;
        hasPendingControlRotationAnimation = false;

        float startDegrees = shortestRotationDeltaDegrees(
                pendingControlRotationAnimationFrom,
                pendingControlRotationAnimationTo);
        if (Math.abs(startDegrees) < 1f) return;

        animateVisualRotationToUpright(settingsButton, startDegrees);
        animateVisualRotationToUpright(flashButton, startDegrees);
        animateVisualRotationToUpright(qrScannerButton, startDegrees);
        animateVisualRotationToUpright(viewModeButton, startDegrees);
        animateVisualRotationToUpright(recenterMapButton, startDegrees);
        animateVisualRotationToUpright(measureMapButton, startDegrees);
        animateVisualRotationToUpright(rulerActiveModeButton, startDegrees);
        animateVisualRotationToUpright(rulerDistanceButton, startDegrees);
        animateVisualRotationToUpright(rulerMultiButton, startDegrees);
        animateVisualRotationToUpright(rulerAreaButton, startDegrees);
        animateVisualRotationToUpright(layersMapButton, startDegrees);
        animateVisualRotationToUpright(photoPinsMapButton, startDegrees);
        animateVisualRotationToUpright(folderButton, startDegrees);
        animateVisualRotationToUpright(galleryButton, startDegrees);
        for (TextView label : zoomLabels) {
            animateVisualRotationToUpright(label, startDegrees);
        }
    }

    private int[] prepareCoordinateBannerMovementAnimationStart() {
        if (!hasPendingCoordinateBannerMovementAnimation || topPanel == null
                || topPanel.getWidth() <= 0 || topPanel.getHeight() <= 0) {
            return null;
        }
        int[] location = new int[2];
        topPanel.getLocationOnScreen(location);
        topPanel.animate().cancel();
        topPanel.setTranslationX(0f);
        topPanel.setTranslationY(0f);
        return location;
    }

    private void runPendingCoordinateBannerMovementAnimation(int[] startLocation) {
        if (!hasPendingCoordinateBannerMovementAnimation) return;
        hasPendingCoordinateBannerMovementAnimation = false;
        if (startLocation == null || topPanel == null) return;

        topPanel.post(() -> {
            int[] endLocation = new int[2];
            topPanel.getLocationOnScreen(endLocation);
            float startDx = startLocation[0] - endLocation[0];
            float startDy = startLocation[1] - endLocation[1];
            if (Math.abs(startDx) < 1f && Math.abs(startDy) < 1f) return;

            topPanel.animate().cancel();
            topPanel.setTranslationX(startDx);
            topPanel.setTranslationY(startDy);
            topPanel.animate()
                    .translationX(0f)
                    .translationY(0f)
                    .setDuration(COORDINATE_BANNER_MOVEMENT_ANIMATION_MS)
                    .setInterpolator(new android.view.animation.DecelerateInterpolator())
                    .start();
        });
    }

    private void animateVisualRotationToUpright(View view, float startDegrees) {
        if (view == null) return;
        view.animate().cancel();
        view.setRotation(startDegrees);
        view.animate()
                .rotation(0f)
                .setDuration(CONTROL_ROTATION_ANIMATION_MS)
                .setInterpolator(new android.view.animation.DecelerateInterpolator())
                .start();
    }

    private float shortestRotationDeltaDegrees(int fromRotation, int toRotation) {
        float delta = surfaceRotationToDegrees(fromRotation) - surfaceRotationToDegrees(toRotation);
        while (delta > 180f) delta -= 360f;
        while (delta < -180f) delta += 360f;
        return delta;
    }

    private float surfaceRotationToDegrees(int rotation) {
        if (rotation == Surface.ROTATION_90) return 90f;
        if (rotation == Surface.ROTATION_180) return 180f;
        if (rotation == Surface.ROTATION_270) return 270f;
        return 0f;
    }

    private void rotateIconContent(@NonNull ImageButton button, float degrees) {
        button.setScaleType(ImageView.ScaleType.CENTER_INSIDE);
        button.setImageMatrix(null);
        button.setRotation(degrees);
    }

    private float visualContentRotation() {
        if (!isLandscapeNow()) return 0f;

        int rotation = effectiveDisplayRotation();
        if (rotation == Surface.ROTATION_90) return -90f;
        if (rotation == Surface.ROTATION_270) return 90f;
        if (rotation == Surface.ROTATION_180) return 180f;
        return 0f;
    }

    private int effectiveDisplayRotation() {
        return lastTargetRotation != Surface.ROTATION_0 ? lastTargetRotation : currentDisplayRotation();
    }

    private boolean isLandscapeNow() {
        return getResources().getConfiguration().orientation == Configuration.ORIENTATION_LANDSCAPE;
    }

    private boolean isLeftLandscapeNow() {
        return isLandscapeNow() && effectiveDisplayRotation() == Surface.ROTATION_90;
    }

    private boolean isRightLandscapeNow() {
        return isLandscapeNow() && effectiveDisplayRotation() == Surface.ROTATION_270;
    }

    private String formatZoomLabel(float z) {
        if (z < 1f) return String.format(Locale.US, ".%.0f", z * 10f);
        if (Math.abs(z - 1f) < 0.05f) return "1x";
        if (Math.abs(z - Math.round(z)) < 0.05f) return String.format(Locale.US, "%.0f", z);
        return String.format(Locale.US, "%.1f", z);
    }

    private void setZoom(float zoom) {
        if (camera == null) return;
        float clamped = Math.max(minZoom, Math.min(maxZoom, zoom));
        camera.getCameraControl().setZoomRatio(clamped);
        currentZoom = clamped;
        updateZoomButtonHighlight();
    }

    private void cycleFlashMode() {
        if (camera == null || imageCapture == null
                || !camera.getCameraInfo().hasFlashUnit()) return;
        if (flashMode == ImageCapture.FLASH_MODE_OFF) {
            flashMode = ImageCapture.FLASH_MODE_AUTO;
        } else if (flashMode == ImageCapture.FLASH_MODE_AUTO) {
            flashMode = ImageCapture.FLASH_MODE_ON;
        } else {
            flashMode = ImageCapture.FLASH_MODE_OFF;
        }
        imageCapture.setFlashMode(flashMode);
        prefs.edit().putInt(PREF_FLASH_MODE, flashMode).apply();
        updateFlashControl();
    }

    private int savedFlashMode() {
        int mode = prefs == null
                ? ImageCapture.FLASH_MODE_OFF
                : prefs.getInt(PREF_FLASH_MODE, ImageCapture.FLASH_MODE_OFF);
        if (mode == ImageCapture.FLASH_MODE_AUTO
                || mode == ImageCapture.FLASH_MODE_ON
                || mode == ImageCapture.FLASH_MODE_OFF) {
            return mode;
        }
        return ImageCapture.FLASH_MODE_OFF;
    }

    private void toggleQrScanner() {
        qrScannerEnabled = !qrScannerEnabled;
        prefs.edit().putBoolean(PREF_QR_SCANNER_ENABLED, qrScannerEnabled).apply();
        if (!qrScannerEnabled) {
            hideQrScanResult();
            qrMissCount = 0;
        }
        updateQrScannerControl();
    }

    private void updateQrScannerControl() {
        if (qrScannerButton == null) return;
        qrScannerButton.setImageResource(qrScannerEnabled
                ? R.drawable.ic_qr_scanner_on
                : R.drawable.ic_qr_scanner_off);
        qrScannerButton.setContentDescription(qrScannerEnabled
                ? "QR scanner on"
                : "QR scanner off");
        qrScannerButton.setAlpha(qrScannerEnabled ? 1f : 0.75f);
        if (qrScannerFrame != null) {
            boolean scanning = qrScannerEnabled && mainViewMode == MainViewMode.CAPTURE;
            qrScannerFrame.setVisibility(scanning ? View.VISIBLE : View.GONE);
            if (qrScannerFrame instanceof QrScannerOverlayView) {
                ((QrScannerOverlayView) qrScannerFrame).setScanning(scanning);
            }
        }
        updateControlContentRotation();
    }

    private void updateFlashControl() {
        if (flashButton == null) return;
        boolean available = camera != null && camera.getCameraInfo().hasFlashUnit();
        flashButton.setEnabled(available);
        flashButton.setAlpha(available ? 1f : 0.35f);
        if (!available) {
            flashButton.setImageResource(R.drawable.ic_flash_off);
            flashButton.setContentDescription("Flash unavailable");
            updateControlContentRotation();
            return;
        }
        if (flashMode == ImageCapture.FLASH_MODE_AUTO) {
            flashButton.setImageResource(R.drawable.ic_flash_auto);
            flashButton.setContentDescription("Flash auto");
        } else if (flashMode == ImageCapture.FLASH_MODE_ON) {
            flashButton.setImageResource(R.drawable.ic_flash_on);
            flashButton.setContentDescription("Flash on");
        } else {
            flashButton.setImageResource(R.drawable.ic_flash_off);
            flashButton.setContentDescription("Flash off");
        }
        updateControlContentRotation();
    }

    private void installSafeInsetListener() {
        if (topHeader == null) return;
        View root = (View) topHeader.getParent();
        root.setOnApplyWindowInsetsListener((view, insets) -> {
            int top = insets.getSystemWindowInsetTop();
            int bottom = insets.getSystemWindowInsetBottom();
            int left = insets.getSystemWindowInsetLeft();
            int right = insets.getSystemWindowInsetRight();
            int cutoutEdge = CUTOUT_EDGE_UNKNOWN;
            int cutoutTop = 0;
            int cutoutBottom = 0;
            int cutoutLeft = 0;
            int cutoutRight = 0;
            if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.P
                    && insets.getDisplayCutout() != null) {
                DisplayCutout cutout = insets.getDisplayCutout();
                cutoutTop = cutout.getSafeInsetTop();
                cutoutBottom = cutout.getSafeInsetBottom();
                cutoutLeft = cutout.getSafeInsetLeft();
                cutoutRight = cutout.getSafeInsetRight();
                top = Math.max(top, cutoutTop);
                bottom = Math.max(bottom, cutoutBottom);
                left = Math.max(left, cutoutLeft);
                right = Math.max(right, cutoutRight);
                cutoutEdge = detectDisplayCutoutEdge(
                        cutout, view, cutoutTop, cutoutBottom, cutoutLeft, cutoutRight);
            }
            if (safeInsetTop != top || safeInsetBottom != bottom
                    || safeInsetLeft != left || safeInsetRight != right
                    || cutoutInsetTop != cutoutTop || cutoutInsetBottom != cutoutBottom
                    || cutoutInsetLeft != cutoutLeft || cutoutInsetRight != cutoutRight
                    || displayCutoutEdge != cutoutEdge) {
                safeInsetTop = top;
                safeInsetBottom = bottom;
                safeInsetLeft = left;
                safeInsetRight = right;
                cutoutInsetTop = cutoutTop;
                cutoutInsetBottom = cutoutBottom;
                cutoutInsetLeft = cutoutLeft;
                cutoutInsetRight = cutoutRight;
                displayCutoutEdge = cutoutEdge;
                view.post(this::applyCaptureUiLayoutForOrientation);
            }
            return insets;
        });
        root.requestApplyInsets();
    }

    private int detectDisplayCutoutEdge(
            @NonNull DisplayCutout cutout,
            @NonNull View root,
            int topInset,
            int bottomInset,
            int leftInset,
            int rightInset) {
        int width = root.getWidth();
        int height = root.getHeight();
        if (width <= 0 || height <= 0) {
            View rootView = root.getRootView();
            if (rootView != null) {
                width = rootView.getWidth();
                height = rootView.getHeight();
            }
        }

        int edgeFromBounds = detectDisplayCutoutEdgeFromBounds(cutout, width, height);
        if (edgeFromBounds != CUTOUT_EDGE_UNKNOWN) return edgeFromBounds;

        return strongestInsetEdge(topInset, bottomInset, leftInset, rightInset);
    }

    private int detectDisplayCutoutEdgeFromBounds(
            @NonNull DisplayCutout cutout,
            int width,
            int height) {
        if (Build.VERSION.SDK_INT < Build.VERSION_CODES.P || width <= 0 || height <= 0) {
            return CUTOUT_EDGE_UNKNOWN;
        }

        int bestEdge = CUTOUT_EDGE_UNKNOWN;
        int bestDistance = Integer.MAX_VALUE;
        int bestArea = 0;
        for (Rect rect : cutout.getBoundingRects()) {
            if (rect == null || rect.isEmpty()) continue;

            int leftDistance = Math.max(0, rect.left);
            int rightDistance = Math.max(0, width - rect.right);
            int topDistance = Math.max(0, rect.top);
            int bottomDistance = Math.max(0, height - rect.bottom);

            int distance = leftDistance;
            int edge = CUTOUT_EDGE_LEFT;
            if (rightDistance < distance) {
                distance = rightDistance;
                edge = CUTOUT_EDGE_RIGHT;
            }
            if (topDistance < distance) {
                distance = topDistance;
                edge = CUTOUT_EDGE_TOP;
            }
            if (bottomDistance < distance) {
                distance = bottomDistance;
                edge = CUTOUT_EDGE_BOTTOM;
            }

            int area = Math.max(1, rect.width()) * Math.max(1, rect.height());
            if (distance < bestDistance || (distance == bestDistance && area > bestArea)) {
                bestDistance = distance;
                bestArea = area;
                bestEdge = edge;
            }
        }
        return bestEdge;
    }

    private int strongestInsetEdge(int topInset, int bottomInset, int leftInset, int rightInset) {
        int edge = CUTOUT_EDGE_UNKNOWN;
        int strongest = 0;
        if (topInset > strongest) {
            strongest = topInset;
            edge = CUTOUT_EDGE_TOP;
        }
        if (bottomInset > strongest) {
            strongest = bottomInset;
            edge = CUTOUT_EDGE_BOTTOM;
        }
        if (leftInset > strongest) {
            strongest = leftInset;
            edge = CUTOUT_EDGE_LEFT;
        }
        if (rightInset > strongest) {
            edge = CUTOUT_EDGE_RIGHT;
        }
        return edge;
    }

    private void updateZoomButtonHighlight() {
        for (int i = 0; i < zoomButtons.size(); i++) {
            FrameLayout chip = zoomButtons.get(i);
            float z = (Float) chip.getTag();
            boolean selected = Math.abs(currentZoom - z) < 0.18f;
            if (i < zoomLabels.size()) zoomLabels.get(i).setTextColor(0xFFFFFFFF);
            android.graphics.drawable.GradientDrawable bg = new android.graphics.drawable.GradientDrawable();
            bg.setCornerRadius(dp(18));
            bg.setColor(selected ? 0xEE111111 : 0x66222222);
            bg.setStroke(selected ? dp(0) : dp(0), 0x00FFFFFF);
            chip.setBackground(bg);
        }
    }

    private void startLocationUpdates() {
        if (!isGpsEnabled()) { checkGpsEnabledAndWarn(); return; }
        if (ContextCompat.checkSelfPermission(this, Manifest.permission.ACCESS_FINE_LOCATION) != PackageManager.PERMISSION_GRANTED &&
                ContextCompat.checkSelfPermission(this, Manifest.permission.ACCESS_COARSE_LOCATION) != PackageManager.PERMISSION_GRANTED) return;
        LocationRequest request = new LocationRequest.Builder(Priority.PRIORITY_HIGH_ACCURACY, 1000).setMinUpdateIntervalMillis(500).build();
        if (locationCallback != null) locationClient.removeLocationUpdates(locationCallback);
        locationCallback = new LocationCallback() {
            @Override public void onLocationResult(@NonNull LocationResult result) {
                Location loc = result.getLastLocation();
                if (loc != null) {
                    lastRealLocation = new Location(loc);
                    if (directionalTestLocation != null) return;
                    lastLocation = loc;
                    mockLocationDetected = isMock(loc);
                    maybeRefreshAddress(loc);
                    updateGpsStatus();
                    maybeRefreshZoning(loc);
                    maybeRefreshDirectionalZoning(loc);
                }
            }
        };
        locationClient.requestLocationUpdates(request, locationCallback, getMainLooper());
    }

    private boolean isMock(Location loc) { return Build.VERSION.SDK_INT >= 31 ? loc.isMock() : loc.isFromMockProvider(); }

    private void maybeRefreshAddress(Location loc) {
        if (loc == null || mockLocationDetected || addressLookupInProgress) return;
        if (!shouldRefreshAddress(loc)) return;
        addressLookupInProgress = true;
        if (!hasDisplayableAddress(currentAdminBoundary)) {
            currentAdminBoundary = AdminBoundaryLookup.Result.checking();
            updateAddressStatus();
        }
        Location lookupLocation = new Location(loc);
        zoningExecutor.execute(() -> {
            AdminBoundaryLookup.Result result = AdminBoundaryLookup.lookup(
                    MainActivity.this,
                    lookupLocation.getLatitude(),
                    lookupLocation.getLongitude());
            runOnUiThread(() -> {
                if (directionalTestLocation != null || lastLocation == null
                        || !sameCoordinates(lastLocation, lookupLocation)) {
                    addressLookupInProgress = false;
                    if (directionalTestLocation == null) maybeRefreshAddress(lastLocation);
                    return;
                }
                AdminBoundaryLookup.Result previous = currentAdminBoundary;
                currentAdminBoundary = reconcileAdminBoundaryWithZoning(result, currentZoning);
                lastAddressLocation = lookupLocation;
                lastAddressAccuracy = lookupLocation.hasAccuracy()
                        ? lookupLocation.getAccuracy()
                        : Float.MAX_VALUE;
                addressLookupInProgress = false;
                if (!sameAddress(previous, currentAdminBoundary)) {
                    updateAddressStatus();
                }
            });
        });
    }

    private boolean shouldRefreshAddress(Location loc) {
        if (loc == null) return false;
        if (lastAddressLocation == null) return true;
        String address = currentAdminBoundary == null ? "" : currentAdminBoundary.addressText.toLowerCase(Locale.US);
        if (address.contains("checking") || address.contains("unavailable")) return true;
        if (lastAddressLocation.distanceTo(loc) >= ADDRESS_REFRESH_DISTANCE_METRES) return true;
        if (loc.hasAccuracy()
                && lastAddressAccuracy < Float.MAX_VALUE
                && (lastAddressAccuracy - loc.getAccuracy()) >= 3f) {
            return true;
        }
        return false;
    }

    static boolean hasDisplayableAddress(AdminBoundaryLookup.Result result) {
        if (result == null || result.addressText == null) return false;
        String address = result.addressText.trim();
        return !address.isEmpty()
                && !AdminBoundaryLookup.CHECKING_ADDRESS.equals(address);
    }

    static boolean sameAddress(AdminBoundaryLookup.Result first, AdminBoundaryLookup.Result second) {
        String firstAddress = first == null || first.addressText == null
                ? "" : first.addressText.trim();
        String secondAddress = second == null || second.addressText == null
                ? "" : second.addressText.trim();
        return firstAddress.equals(secondAddress);
    }

    private AdminBoundaryLookup.Result refreshAddressForCapture(Location loc) {
        if (loc == null || mockLocationDetected) return stableAdminBoundaryForCapture();
        try {
            Location lookupLocation = new Location(loc);
            AdminBoundaryLookup.Result result = AdminBoundaryLookup.lookup(
                    this,
                    lookupLocation.getLatitude(),
                    lookupLocation.getLongitude());
            result = reconcileAdminBoundaryWithZoning(result, currentZoning);
            currentAdminBoundary = result;
            lastAddressLocation = lookupLocation;
            lastAddressAccuracy = lookupLocation.hasAccuracy()
                    ? lookupLocation.getAccuracy()
                    : Float.MAX_VALUE;
            runOnUiThread(this::updateAddressStatus);
            return result;
        } catch (Exception e) {
            return stableAdminBoundaryForCapture();
        }
    }

    private AdminBoundaryLookup.Result stableAdminBoundaryForCapture() {
        if (currentAdminBoundary == null
                || AdminBoundaryLookup.CHECKING_ADDRESS.equals(currentAdminBoundary.addressText)) {
            return AdminBoundaryLookup.Result.unavailable();
        }
        return currentAdminBoundary;
    }

    private void updateAddressStatus() {
        if (addressText == null) return;
        if (isMapPinDisplayed()) {
            updateMapPinStatus();
            return;
        }
        currentAdminBoundary = reconcileAdminBoundaryWithZoning(currentAdminBoundary, currentZoning);
        if (lastLocation == null) {
            setAddressStatusLine("Address: waiting for GPS...", GeoUtils.ACCURACY_UNAVAILABLE);
            return;
        }
        String value = currentAdminBoundary == null
                ? AdminBoundaryLookup.CHECKING_ADDRESS
                : currentAdminBoundary.addressText;
        if (value == null || value.trim().isEmpty()) value = AdminBoundaryLookup.UNAVAILABLE_ADDRESS;
        String line = "Address: " + value;
        int color = mockLocationDetected
                ? GeoUtils.ACCURACY_RED
                : GeoUtils.coordinateAccuracyColor(lastLocation);
        setAddressStatusLine(line, color);
    }

    private void setAddressStatusLine(String line, int color) {
        if (addressText == null) return;
        CharSequence current = addressText.getText();
        if (current == null || !line.contentEquals(current)) {
            addressText.setText(line);
        }
        if (addressText.getCurrentTextColor() != color) {
            addressText.setTextColor(color);
        }
    }

    private void maybeRefreshZoning(Location loc) {
        if (loc == null || mockLocationDetected || zoningLookupInProgress) return;
        if (!shouldRefreshZoning(loc)) return;
        zoningLookupInProgress = true;
        Location lookupLocation = new Location(loc);
        long requestSequence = ++zoningRequestSequence;
        long requestTime = System.currentTimeMillis();
            zoningExecutor.execute(() -> {
            DirectionalZoningDetector.Result detection = DirectionalZoningDetector.detect(
                    MainActivity.this, lookupLocation, directionalZoningEnabled() ? liveCameraBearing() : null);
            runOnUiThread(() -> {
                if (!isCurrentLiveZoningRequest(requestSequence, requestTime, lookupLocation,
                        null, LIVE_ZONING_MAX_RESULT_MOVEMENT_METRES)) {
                    zoningLookupInProgress = false;
                    maybeRefreshZoning(lastLocation);
                    return;
                }
                currentZoningDetection = detection;
                currentZoning = detection.displayedZoningName;
                currentAdminBoundary = reconcileAdminBoundaryWithZoning(currentAdminBoundary, currentZoning);
                lastZoningLocation = lookupLocation;
                lastZoningAccuracy = lookupLocation.hasAccuracy() ? lookupLocation.getAccuracy() : Float.MAX_VALUE;
                zoningLookupInProgress = false;
                updateAddressStatus();
                updateZoningStatus();
            });
        });
    }

    private boolean shouldRefreshZoning(Location loc) {
        if (loc == null) return false;
        if (lastZoningLocation == null) return true;
        String zone = currentZoning == null ? "" : currentZoning.toLowerCase(Locale.US);
        if (zone.contains("unavailable") || zone.contains("checking") || zone.contains("waiting") || zone.contains("unknown") || zone.contains("not in davao")) return true;
        if (!sameCoordinates(lastZoningLocation, loc)) return true;
        if (loc.hasAccuracy() && lastZoningAccuracy < Float.MAX_VALUE && (lastZoningAccuracy - loc.getAccuracy()) >= 3f) return true;
        return false;
    }

    private void maybeRefreshDirectionalZoning(Location loc) {
        Double bearing = liveCameraBearing();
        if (!directionalZoningEnabled() || loc == null || mockLocationDetected || zoningLookupInProgress || bearing == null) return;
        DirectionalZoningDetector.Result current = currentZoningDetection;
        boolean onRoad = current != null
                && DirectionalZoningDetector.isTransportation(current.locationZoningName);
        boolean retaining = current != null && current.mode == DirectionalZoningDetector.Mode.FACING_ZONE
                && current.reliable;
        boolean eligible = current != null && current.directionalLocationEligible;
        if (!onRoad && !eligible && !DirectionalZoningDetector.isTransportation(currentZoning)) return;
        long now = System.currentTimeMillis();
        if (now - lastDirectionalZoningAt < DirectionalZoningDetector.RECALCULATION_INTERVAL_MS) return;
        boolean movedSinceDirectionalLookup = lastDirectionalZoningLocation == null
                || lastDirectionalZoningLocation.distanceTo(loc) >= 1.5f;
        if (lastDirectionalZoningBearing != null
                && DirectionalZoningDetector.smallestAngleDifference(
                bearing, lastDirectionalZoningBearing) < 4.0
                && !movedSinceDirectionalLookup) return;
        lastDirectionalZoningAt = now;
        lastDirectionalZoningBearing = bearing;
        lastDirectionalZoningLocation = new Location(loc);
        zoningLookupInProgress = true;
        Location lookupLocation = new Location(loc);
        long requestSequence = ++zoningRequestSequence;
        long requestTime = now;
        zoningExecutor.execute(() -> {
            DirectionalZoningDetector.Result detection = DirectionalZoningDetector.detect(
                    MainActivity.this, lookupLocation, bearing, retaining);
            runOnUiThread(() -> {
                if (!isCurrentLiveZoningRequest(requestSequence, requestTime, lookupLocation,
                        bearing, LIVE_DIRECTIONAL_MAX_RESULT_MOVEMENT_METRES)) {
                    zoningLookupInProgress = false;
                    maybeRefreshDirectionalZoning(lastLocation);
                    return;
                }
                currentZoningDetection = detection;
                currentZoning = detection.displayedZoningName;
                currentAdminBoundary = reconcileAdminBoundaryWithZoning(currentAdminBoundary, currentZoning);
                lastZoningLocation = lookupLocation;
                lastZoningAccuracy = lookupLocation.hasAccuracy() ? lookupLocation.getAccuracy() : Float.MAX_VALUE;
                zoningLookupInProgress = false;
                updateAddressStatus();
                updateZoningStatus();
            });
        });
    }

    private boolean isCurrentZoningRequest(long sequence, long requestedAt,
                                           Location location, Double bearing) {
        return lastLocation != null && DirectionalZoningDetector.isRequestCurrent(
                sequence, zoningRequestSequence, System.currentTimeMillis() - requestedAt,
                lastLocation.distanceTo(location),
                bearing, bestCameraBearing());
    }

    private boolean isCurrentLiveZoningRequest(long sequence, long requestedAt,
                                               Location location, Double bearing,
                                               double maxMovementMetres) {
        if (lastLocation == null || sequence != zoningRequestSequence) return false;
        if (System.currentTimeMillis() - requestedAt > 2000L) return false;
        if (lastLocation.distanceTo(location) > maxMovementMetres) return false;
        if (bearing == null) return true;
        Double currentBearing = liveCameraBearing();
        return currentBearing != null
                && DirectionalZoningDetector.smallestAngleDifference(bearing, currentBearing)
                <= DirectionalZoningDetector.MAX_DIRECTION_VARIATION_DEGREES;
    }

    static boolean sameCoordinates(Location first, Location second) {
        return first != null && second != null
                && Double.compare(first.getLatitude(), second.getLatitude()) == 0
                && Double.compare(first.getLongitude(), second.getLongitude()) == 0;
    }

    private void updateZoningStatus() {
        if (zoningText == null) return;
        if (isMapPinDisplayed()) {
            updateMapPinStatus();
            return;
        }
        if (currentZoning != null && currentZoning.toLowerCase(Locale.US).contains("checking")) {
            updateMapLiveState();
            return;
        }
        DirectionalZoningDetector.Result detection = currentZoningDetection;
        if (directionalZoningEnabled() && detection != null
                && DirectionalZoningDetector.isTransportation(detection.locationZoningName)) {
            zoningText.setText("Facing Zoning: "
                    + (detection.reliable && detection.facingZoningName != null
                    ? detection.facingZoningName : directionalZoningStatus(detection)));
        } else if (detection != null && detection.mode == DirectionalZoningDetector.Mode.FACING_ZONE
                && detection.reliable) {
            zoningText.setText("Facing Zoning: " + detection.facingZoningName
                    + "\nLocation Zoning: " + detection.locationZoningName);
        } else if (directionalZoningEnabled() && detection != null
                && (detection.directionalLocationEligible
                || DirectionalZoningDetector.isTransportation(detection.locationZoningName))) {
            zoningText.setText("Facing Zoning: " + directionalZoningStatus(detection)
                    + "\nLocation Zoning: " + detection.locationZoningName);
        } else {
            zoningText.setText("Zoning: " + ZoningNameFormatter.format(currentZoning));
        }
        zoningText.setTextColor(mockLocationDetected
                ? GeoUtils.ACCURACY_RED
                : GeoUtils.coordinateAccuracyColor(lastLocation));
        updateMapLiveState();
    }

    private void updateMapLiveState() {
        if (zoningMapView == null || mainViewMode != MainViewMode.ZONING_MAP) return;
        long now = SystemClock.elapsedRealtime();
        boolean detectionChanged = lastMapLiveDetection != currentZoningDetection;
        boolean bearingChanged = !sameBearing(lastMapLiveBearing, displayedCameraBearing, 0.75);
        boolean locationChanged = !sameMapLocation(lastMapLiveLocation, lastLocation, 0.35f);
        if (!detectionChanged && !bearingChanged && !locationChanged
                && now - lastMapLiveStateAt < MAP_LIVE_STATE_MIN_INTERVAL_MS) {
            return;
        }
        lastMapLiveStateAt = now;
        lastMapLiveLocation = lastLocation == null ? null : new Location(lastLocation);
        lastMapLiveBearing = displayedCameraBearing;
        lastMapLiveDetection = currentZoningDetection;
        zoningMapView.setLiveState(lastLocation, displayedCameraBearing,
                currentZoningDetection, directionalTestLocation != null);
    }

    private static boolean sameBearing(Double previous, Double next, double toleranceDegrees) {
        if (previous == null || next == null) return previous == next;
        return Math.abs(DirectionalZoningDetector.smallestAngleDifference(previous, next))
                <= toleranceDegrees;
    }

    private static boolean sameMapLocation(Location previous, Location next, float toleranceMetres) {
        if (previous == null || next == null) return previous == next;
        return previous.distanceTo(next) <= toleranceMetres;
    }

    private AdminBoundaryLookup.Result reconcileAdminBoundaryWithZoning(
            AdminBoundaryLookup.Result result,
            String zoning) {
        if (result == null) return AdminBoundaryLookup.Result.checking();
        if (result.foundBoundary || result.outsideDavaoCity) return result;
        if (zoning != null && zoning.equalsIgnoreCase(ZoningLookup.NOT_IN_DAVAO)) {
            return AdminBoundaryLookup.Result.outside();
        }
        return result;
    }

    private void updateGpsStatus() {
        if (isMapPinDisplayed()) {
            updateMapPinStatus();
            return;
        }
        accuracyText.setVisibility(View.VISIBLE);
        if (lastLocation == null) {
            updateAddressStatus();
            locationText.setText("Location: waiting...");
            locationText.setTextColor(GeoUtils.ACCURACY_UNAVAILABLE);
            accuracyText.setText("Accuracy: waiting...");
            accuracyText.setTextColor(GeoUtils.ACCURACY_UNAVAILABLE);
            currentZoning = "waiting for GPS...";
            currentZoningDetection = null;
            updateZoningStatus();
            return;
        }
        updateAddressStatus();
        locationText.setText(String.format(Locale.US, "Location: %.7f, %.7f", lastLocation.getLatitude(), lastLocation.getLongitude()));
        if (mockLocationDetected) {
            locationText.setTextColor(GeoUtils.ACCURACY_RED);
            accuracyText.setText("Mock location detected. Photo capture disabled.");
            accuracyText.setTextColor(GeoUtils.ACCURACY_RED);
            currentZoning = "disabled due to mock location";
            currentZoningDetection = null;
            updateAddressStatus();
            updateZoningStatus();
            return;
        }
        int coordinateColor = GeoUtils.coordinateAccuracyColor(lastLocation);
        locationText.setTextColor(coordinateColor);
        if (!lastLocation.hasAccuracy()) {
            accuracyText.setText("Accuracy: waiting...");
            accuracyText.setTextColor(GeoUtils.ACCURACY_UNAVAILABLE);
            updateZoningStatus();
            return;
        }
        float acc = lastLocation.getAccuracy();
        String elevation = GeoUtils.elevationText(lastLocation);
        SpannableStringBuilder gpsLine = new SpannableStringBuilder();
        appendColored(gpsLine, String.format(Locale.US, "Accuracy: %.1f m", acc), coordinateColor);
        if (elevation != null && !elevation.isEmpty()) {
            gpsLine.append(" | ");
            appendColored(gpsLine, "Elevation: " + elevation,
                    GeoUtils.verticalAccuracyColor(lastLocation));
        }
        if (displayedCameraBearing != null) {
            gpsLine.append(" | ");
            appendColored(gpsLine, "Bearing: "
                            + GeoUtils.bearingText(displayedCameraBearing.floatValue()),
                    compassCalibrationWarning ? GeoUtils.ACCURACY_YELLOW : GeoUtils.ACCURACY_GREEN);
        }
        accuracyText.setText(gpsLine);
        updateZoningStatus();
    }

    private void appendColored(SpannableStringBuilder text, String value, int color) {
        int start = text.length();
        text.append(value);
        text.setSpan(new ForegroundColorSpan(color), start, text.length(),
                Spannable.SPAN_EXCLUSIVE_EXCLUSIVE);
    }

    private void capturePhoto() {
        if (mainViewMode != MainViewMode.CAPTURE) return;
        if (imageCapture == null) return;
        if (!cameraReady) {
            Toast.makeText(this, "Camera is still starting.", Toast.LENGTH_SHORT).show();
            return;
        }
        if (!captureButton.isEnabled()) return;
        if (directionalTestLocation != null) {
            Toast.makeText(this, "Photo capture is disabled while the GPS simulator is active.",
                    Toast.LENGTH_LONG).show();
            return;
        }
        if (!isGpsEnabled()) { checkGpsEnabledAndWarn(); return; }
        if (lastLocation == null) { Toast.makeText(this, "Waiting for GPS location.", Toast.LENGTH_SHORT).show(); return; }
        if (mockLocationDetected) { Toast.makeText(this, "Mock location detected. Photo capture disabled.", Toast.LENGTH_LONG).show(); return; }
        if (lastLocation.getAccuracy() > 15f) { Toast.makeText(this, "Please wait until GPS accuracy is at least 15 meters.", Toast.LENGTH_LONG).show(); return; }
        CaptureSnapshot snapshot = new CaptureSnapshot(
                new Location(lastLocation), GeoUtils.captureTimeMillis(this), stableCameraBearing,
                lastBearing, lastTargetRotation, directionalZoningEnabled(),
                currentZoningDetection != null && currentZoningDetection.reliable
                        && currentZoningDetection.mode == DirectionalZoningDetector.Mode.FACING_ZONE);
        if (imageCapture != null) imageCapture.setTargetRotation(lastTargetRotation);
        File temp = new File(getCacheDir(), "capture_temp_" + System.currentTimeMillis() + ".jpg");
        ImageCapture.OutputFileOptions options = new ImageCapture.OutputFileOptions.Builder(temp).build();
        captureInProgress = true;
        captureButton.setEnabled(false);
        showCaptureStatus("Processing photo...", 0);
        imageCapture.takePicture(options, cameraExecutor, new ImageCapture.OnImageSavedCallback() {
            @Override public void onImageSaved(@NonNull ImageCapture.OutputFileResults outputFileResults) { processAndSave(temp, snapshot); }
            @Override public void onError(@NonNull androidx.camera.core.ImageCaptureException exception) { runOnUiThread(() -> {
                hideCaptureStatusPopup();
                captureInProgress = false;
                captureButton.setEnabled(cameraReady);
                Toast.makeText(MainActivity.this, "Capture failed: " + exception.getMessage(), Toast.LENGTH_LONG).show();
            }); }
        });
    }

    private void processAndSave(File temp, CaptureSnapshot snapshot) {
        long now = snapshot.timestampMillis;
        String folder = FolderPreferences.selectedFolder(prefs);
        Location loc = snapshot.location;
        try {
            Bitmap src = GeoUtils.loadCorrectedBitmap(temp);
            DirectionalZoningDetector.Result detection = DirectionalZoningDetector.detect(
                    this, loc, snapshot.directionalZoningEnabled ? snapshot.stableBearing : null,
                    snapshot.retainingFacingResult);
            Float captureBearing = snapshot.stableBearing == null
                    ? snapshot.rawBearing : snapshot.stableBearing.floatValue();
            AdminBoundaryLookup.Result adminBoundary = refreshAddressForCapture(loc);
            adminBoundary = reconcileAdminBoundaryWithZoning(adminBoundary, detection.locationZoningName);
            String visibleStampText = GeoUtils.buildStampText(loc, now, adminBoundary,
                    captureBearing, detection.stampZoningText());
            String metadataText = GeoUtils.buildStampText(loc, now, adminBoundary,
                    captureBearing, detection.metadataZoningText());
            metadataText = appendZoningDescriptions(metadataText, detection);
            if (prefs.getBoolean(PREF_RAW_IMAGE, false)) saveRawCopy(src, adminBoundary, folder, now, loc, metadataText);
            Bitmap stamped = GeoUtils.stampBitmap(this, src, visibleStampText);
            Uri savedUri;
            if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.Q) {
                savedUri = GeoUtils.createMediaStoreImage(this, adminBoundary, folder, now);
                GeoUtils.writeJpegWithExif(this, stamped, savedUri, loc, metadataText);
                GeoUtils.finishMediaStoreImage(this, savedUri);
            } else {
                File out = GeoUtils.getLegacyOutputFile(this, adminBoundary, folder, now);
                GeoUtils.writeJpegWithExif(stamped, out, loc, metadataText);
                savedUri = Uri.fromFile(out);
                sendBroadcast(new Intent(Intent.ACTION_MEDIA_SCANNER_SCAN_FILE, savedUri));
            }
            temp.delete();
            String savedPath = "/DCIM/ABED/" + GeoUtils.adminPath(adminBoundary, folder, now) + "/";
            boolean shouldReturnToMap = returnToMapAfterCapture;
            returnToMapAfterCapture = false;
            Uri mapSavedUri = savedUri;
            double mapLat = loc.getLatitude();
            double mapLon = loc.getLongitude();
            runOnUiThread(() -> {
                showCaptureStatus("Photo saved to " + savedPath, 2600);
                loadLatestThumbnail();
                if (shouldReturnToMap) {
                    addMapPhotoPin(mapSavedUri, mapLat, mapLon, null);
                    GeoUtils.MapPinData data = new GeoUtils.MapPinData(
                            mapLat, mapLon, null, null, null, null, false);
                    showMapPin(data, "Captured photo");
                    refreshMapPhotoPins();
                }
            });
        } catch (Exception e) { runOnUiThread(() -> {
            returnToMapAfterCapture = false;
            hideCaptureStatusPopup();
            Toast.makeText(this, "Save failed: " + e.getMessage(), Toast.LENGTH_LONG).show();
        }); }
        finally { runOnUiThread(() -> {
            captureInProgress = false;
            captureButton.setEnabled(cameraReady);
        }); }
    }

    private String appendZoningDescriptions(String metadataText,
                                            DirectionalZoningDetector.Result detection) {
        StringBuilder out = new StringBuilder(metadataText == null ? "" : metadataText.trim());
        if (detection != null
                && detection.mode == DirectionalZoningDetector.Mode.FACING_ZONE
                && detection.reliable
                && detection.facingZoningName != null
                && !detection.facingZoningName.trim().isEmpty()) {
            out.append("\nFacing Zoning Description: ")
                    .append(ZoningDescriptions.describe(detection.facingZoningName));
            if (detection.locationZoningName != null
                    && !detection.locationZoningName.trim().isEmpty()) {
                out.append("\nLocation Zoning Description: ")
                        .append(ZoningDescriptions.describe(detection.locationZoningName));
            }
        } else if (detection != null
                && detection.displayedZoningName != null
                && !detection.displayedZoningName.trim().isEmpty()) {
            out.append("\nZoning Description: ")
                    .append(ZoningDescriptions.describe(detection.displayedZoningName));
        }
        return out.toString().trim();
    }

    private void showCaptureStatus(String message, long hideAfterMillis) {
        if (getResources().getConfiguration().orientation != Configuration.ORIENTATION_PORTRAIT) {
            Toast.makeText(this, message, Toast.LENGTH_SHORT).show();
            return;
        }
        if (captureStatusPopup == null) return;
        captureStatusHandler.removeCallbacks(hideCaptureStatus);
        captureStatusPopup.setText(message);
        captureStatusPopup.setVisibility(View.VISIBLE);
        captureStatusPopup.bringToFront();
        if (hideAfterMillis > 0) {
            captureStatusHandler.postDelayed(hideCaptureStatus, hideAfterMillis);
        }
    }

    private void hideCaptureStatusPopup() {
        captureStatusHandler.removeCallbacks(hideCaptureStatus);
        if (captureStatusPopup != null) captureStatusPopup.setVisibility(View.GONE);
    }

    private void saveRawCopy(
            Bitmap raw,
            AdminBoundaryLookup.Result adminBoundary,
            String folder,
            long now,
            Location loc,
            String stampText) throws Exception {
        String rawName = "ABED_RAW_" + GeoUtils.fileStamp(now) + ".jpg";
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.Q) {
            Uri rawUri = GeoUtils.createMediaStoreImageNamed(this, adminBoundary, folder, now, rawName);
            GeoUtils.writeJpegWithExif(this, raw, rawUri, loc, stampText);
            GeoUtils.finishMediaStoreImage(this, rawUri);
        } else {
            File rawOut = GeoUtils.getLegacyOutputFileNamed(this, adminBoundary, folder, now, rawName);
            GeoUtils.writeJpegWithExif(raw, rawOut, loc, stampText);
            sendBroadcast(new Intent(Intent.ACTION_MEDIA_SCANNER_SCAN_FILE, Uri.fromFile(rawOut)));
        }
    }

    @Override public boolean onKeyDown(int keyCode, KeyEvent event) {
        if (keyCode == KeyEvent.KEYCODE_VOLUME_UP || keyCode == KeyEvent.KEYCODE_VOLUME_DOWN) {
            String action = getVolumeButtonAction();
            if (VOLUME_ACTION_SOUND.equals(action)) return super.onKeyDown(keyCode, event);
            if (event.getRepeatCount() == 0) {
                if (VOLUME_ACTION_ZOOM.equals(action)) zoomByVolumeKey(keyCode == KeyEvent.KEYCODE_VOLUME_UP ? 1 : -1);
                else capturePhoto();
            }
            return true;
        }
        return super.onKeyDown(keyCode, event);
    }

    @Override public boolean onKeyUp(int keyCode, KeyEvent event) {
        if (keyCode == KeyEvent.KEYCODE_VOLUME_UP || keyCode == KeyEvent.KEYCODE_VOLUME_DOWN) {
            if (VOLUME_ACTION_SOUND.equals(getVolumeButtonAction())) return super.onKeyUp(keyCode, event);
            return true;
        }
        return super.onKeyUp(keyCode, event);
    }

    private String getVolumeButtonAction() {
        if (prefs == null) return VOLUME_ACTION_TAKE_PICTURE;
        String action = prefs.getString(PREF_VOLUME_BUTTON_ACTION, null);
        if (VOLUME_ACTION_ZOOM.equals(action) || VOLUME_ACTION_SOUND.equals(action) || VOLUME_ACTION_TAKE_PICTURE.equals(action)) return action;
        return VOLUME_ACTION_TAKE_PICTURE;
    }

    private String volumeActionLabel(String action) {
        if (VOLUME_ACTION_ZOOM.equals(action)) return "Zoom in or out";
        if (VOLUME_ACTION_SOUND.equals(action)) return "Sound volume";
        return "Take picture";
    }

    private void zoomByVolumeKey(int direction) {
        if (zoomButtons.isEmpty()) return;
        int selected = 0;
        float best = Float.MAX_VALUE;
        for (int i = 0; i < zoomButtons.size(); i++) {
            Object tag = zoomButtons.get(i).getTag();
            if (!(tag instanceof Float)) continue;
            float diff = Math.abs(currentZoom - (Float) tag);
            if (diff < best) {
                best = diff;
                selected = i;
            }
        }
        int next = Math.max(0, Math.min(zoomButtons.size() - 1, selected + direction));
        Object tag = zoomButtons.get(next).getTag();
        if (tag instanceof Float) setZoom((Float) tag);
    }

    private boolean directionalZoningEnabled() {
        return prefs == null || prefs.getBoolean(GeoUtils.PREF_DIRECTIONAL_ZONING, true);
    }

    private Double bestCameraBearing() {
        return directionalTestBearing != null ? directionalTestBearing : stableCameraBearing;
    }

    private Double liveCameraBearing() {
        if (directionalTestBearing != null) return directionalTestBearing;
        return stableCameraBearing != null ? stableCameraBearing : displayedCameraBearing;
    }

    private String directionalZoningStatus(DirectionalZoningDetector.Result detection) {
        if (detection == null) return "Detecting...";
        switch (detection.reason) {
            case LOW_LOCATION_ACCURACY:
                return "Waiting for better GPS accuracy";
            case UNSTABLE_DIRECTION:
                return "Hold camera steady";
            case FACING_ALONG_ROAD:
                return "Face toward either side of the road";
            case ADJACENT_ZONE_NOT_FOUND:
                return DirectionalZoningDetector.isTransportation(detection.locationZoningName)
                        ? ZoningNameFormatter.format(detection.locationZoningName)
                        : "Detecting...";
            case DATABASE_ERROR:
                return "Zoning database unavailable";
            case NO_POLYGON_FOUND:
                return "No zoning polygon found at this location";
            case OUTSIDE_COVERAGE:
                return "Not in Davao City";
            case ROAD_DIRECTION_UNAVAILABLE:
                return "Unable to determine road direction";
            default:
                return "Detecting...";
        }
    }

    private void loadLatestThumbnail() {
        thumbExecutor.execute(() -> {
            try {
                List<PhotoItem> photos = GeoUtils.listPhotos(this);
                Bitmap bmp = photos.isEmpty() ? null : GeoUtils.loadThumbnail(this, photos.get(0).uri, 180);
                Bitmap rounded = bmp == null ? null : GeoUtils.roundedBitmap(bmp, dp(10));
                runOnUiThread(() -> {
                    latestThumbnailBitmap = rounded;
                    if (rounded != null) {
                        galleryButton.setBackgroundResource(R.drawable.thumbnail_bg);
                        updateControlContentRotation();
                    } else {
                        galleryButton.setBackgroundResource(R.drawable.control_circle);
                        galleryButton.setImageDrawable(null);
                    }
                });
            } catch (Exception ignored) {
                runOnUiThread(() -> {
                    latestThumbnailBitmap = null;
                    galleryButton.setBackgroundResource(R.drawable.control_circle);
                    galleryButton.setImageDrawable(null);
                });
            }
        });
    }

    private void showFolderDialog() {
        List<String> categories = FolderPreferences.getFolders(prefs);
        String selected = FolderPreferences.selectedFolder(prefs);
        ScrollView scroll = new ScrollView(this);
        LinearLayout content = new LinearLayout(this);
        content.setOrientation(LinearLayout.VERTICAL);
        content.setPadding(dp(24), dp(22), dp(24), dp(24));
        scroll.addView(content);

        TextView title = new TextView(this);
        title.setText("Select Save Category");
        title.setTextColor(themeTextColor());
        title.setTextSize(24f);
        title.setTypeface(android.graphics.Typeface.DEFAULT_BOLD);
        content.addView(title);

        TextView subtitle = new TextView(this);
        subtitle.setText("Choose where new captured photos will be saved.");
        subtitle.setTextColor(themeSecondaryTextColor());
        subtitle.setTextSize(14f);
        LinearLayout.LayoutParams subtitleLp = new LinearLayout.LayoutParams(
                LinearLayout.LayoutParams.MATCH_PARENT,
                LinearLayout.LayoutParams.WRAP_CONTENT);
        subtitleLp.setMargins(0, dp(6), 0, dp(18));
        content.addView(subtitle, subtitleLp);

        LinearLayout categoriesCard = addFolderCard(content);
        Dialog[] dialogHolder = new Dialog[1];
        int[][] radioStates = new int[][]{
                new int[]{android.R.attr.state_checked},
                new int[]{}
        };
        int[] radioColors = new int[]{themeAccentColor(), themeSecondaryTextColor()};
        ColorStateList radioTint = new ColorStateList(radioStates, radioColors);
        for (int i = 0; i < categories.size(); i++) {
            String category = categories.get(i);
            LinearLayout row = new LinearLayout(this);
            row.setOrientation(LinearLayout.HORIZONTAL);
            row.setGravity(Gravity.CENTER_VERTICAL);
            row.setPadding(dp(8), dp(10), dp(8), dp(10));
            row.setClickable(true);

            RadioButton radio = new RadioButton(this);
            radio.setChecked(category.equalsIgnoreCase(selected));
            radio.setClickable(false);
            radio.setButtonTintList(radioTint);
            row.addView(radio, new LinearLayout.LayoutParams(dp(48), dp(48)));

            TextView label = new TextView(this);
            label.setText(category);
            label.setTextColor(themeTextColor());
            label.setTextSize(18f);
            row.addView(label, new LinearLayout.LayoutParams(
                    0, LinearLayout.LayoutParams.WRAP_CONTENT, 1f));

            row.setOnClickListener(v -> {
                FolderPreferences.selectFolder(prefs, category);
                Toast.makeText(this, "Category: " + category, Toast.LENGTH_SHORT).show();
                if (dialogHolder[0] != null) dialogHolder[0].dismiss();
            });
            categoriesCard.addView(row);
            if (i < categories.size() - 1) addFolderDivider(categoriesCard, dp(56));
        }

        TextView addCategory = new TextView(this);
        addCategory.setText("+ Add Category");
        addCategory.setTextColor(themeAccentColor());
        addCategory.setTextSize(18f);
        addCategory.setTypeface(android.graphics.Typeface.DEFAULT_BOLD);
        addCategory.setGravity(Gravity.CENTER_VERTICAL);
        addCategory.setPadding(dp(20), dp(16), dp(20), dp(16));
        addCategory.setBackgroundResource(R.drawable.settings_card_bg);
        addCategory.setClickable(true);
        LinearLayout.LayoutParams addLp = new LinearLayout.LayoutParams(
                LinearLayout.LayoutParams.MATCH_PARENT,
                LinearLayout.LayoutParams.WRAP_CONTENT);
        addLp.setMargins(0, dp(14), 0, 0);
        content.addView(addCategory, addLp);
        addCategory.setOnClickListener(v -> {
            if (dialogHolder[0] != null) dialogHolder[0].dismiss();
            showAddCategoryDialog();
        });

        AlertDialog dialog = new AlertDialog.Builder(this)
                .setView(scroll)
                .create();
        dialogHolder[0] = dialog;
        dialog.setOnShowListener(ignored -> configureCategoryDialog(dialog));
        dialog.show();
    }

    private void configureCategoryDialog(AlertDialog dialog) {
        Window window = dialog.getWindow();
        if (window == null) return;
        window.setBackgroundDrawable(new ColorDrawable(Color.TRANSPARENT));
        WindowManager.LayoutParams params = window.getAttributes();
        boolean landscape = getResources().getConfiguration().orientation
                == Configuration.ORIENTATION_LANDSCAPE;
        if (landscape) {
            params.width = Math.min(dp(460), getResources().getDisplayMetrics().widthPixels - dp(48));
            params.height = WindowManager.LayoutParams.WRAP_CONTENT;
            params.gravity = Gravity.CENTER;
        } else {
            params.width = WindowManager.LayoutParams.MATCH_PARENT;
            params.height = Math.round(getResources().getDisplayMetrics().heightPixels * 0.70f);
            params.gravity = Gravity.BOTTOM;
        }
        window.setAttributes(params);
        GradientDrawable background = new GradientDrawable();
        background.setColor(themeSurfaceColor());
        float radius = dp(28);
        background.setCornerRadii(landscape
                ? new float[]{radius, radius, radius, radius, radius, radius, radius, radius}
                : new float[]{radius, radius, radius, radius, 0f, 0f, 0f, 0f});
        window.getDecorView().setBackground(background);
    }

    private LinearLayout addFolderCard(LinearLayout root) {
        LinearLayout card = new LinearLayout(this);
        card.setOrientation(LinearLayout.VERTICAL);
        card.setBackgroundResource(R.drawable.settings_card_bg);
        card.setPadding(dp(18), dp(4), dp(18), dp(4));
        root.addView(card, new LinearLayout.LayoutParams(
                LinearLayout.LayoutParams.MATCH_PARENT,
                LinearLayout.LayoutParams.WRAP_CONTENT));
        return card;
    }

    private void addFolderDivider(LinearLayout card, int startMargin) {
        View line = new View(this);
        line.setBackgroundColor(themeDividerColor());
        LinearLayout.LayoutParams lp = new LinearLayout.LayoutParams(
                LinearLayout.LayoutParams.MATCH_PARENT, Math.max(1, dp(1)));
        lp.setMargins(startMargin, 0, 0, 0);
        card.addView(line, lp);
    }

    private void showAddCategoryDialog() {
        EditText input = new EditText(this);
        input.setSingleLine(true);
        input.setTextColor(themeTextColor());
        input.setHintTextColor(themeSecondaryTextColor());
        AlertDialog dialog = new AlertDialog.Builder(this).setTitle("Add New Category").setView(input)
                .setPositiveButton("Add", (d, which) -> {
                    String name = FolderPreferences.sanitize(input.getText().toString());
                    if (name.isEmpty()) {
                        Toast.makeText(this, "Enter a valid category name.", Toast.LENGTH_SHORT).show();
                    } else if (!FolderPreferences.addFolder(prefs, name)) {
                        Toast.makeText(this, "Category already exists.", Toast.LENGTH_SHORT).show();
                    } else {
                        FolderPreferences.selectFolder(prefs, name);
                        Toast.makeText(this, "Category: " + name, Toast.LENGTH_SHORT).show();
                    }
                })
                .setNegativeButton("Cancel", null)
                .create();
        DialogUi.show(dialog);
    }

    private void applyRoundedDialogBackground(AlertDialog dialog) {
        DialogUi.apply(dialog);
    }

    private void showSettingsDialog() {
        ScrollView scroll = new ScrollView(this);
        LinearLayout content = new LinearLayout(this);
        content.setOrientation(LinearLayout.VERTICAL);
        int pad = dp(18);
        content.setPadding(pad, dp(10), pad, dp(6));
        scroll.addView(content);

        Switch rawImage = new Switch(this);
        rawImage.setText("Raw image");
        rawImage.setTextSize(16f);
        rawImage.setChecked(prefs.getBoolean(PREF_RAW_IMAGE, false));
        content.addView(rawImage);

        final String[] volumeAction = new String[]{getVolumeButtonAction()};
        TextView volumeRow = new TextView(this);
        volumeRow.setText("Press Volume buttons to\n" + volumeActionLabel(volumeAction[0]));
        volumeRow.setTextSize(16f);
        volumeRow.setTextColor(themeTextColor());
        volumeRow.setPadding(0, dp(14), 0, dp(14));
        volumeRow.setClickable(true);
        volumeRow.setOnClickListener(v -> showVolumeActionPicker(volumeAction, volumeRow));
        content.addView(volumeRow);

        Button appDetails = new Button(this);
        appDetails.setText("App Details");
        appDetails.setAllCaps(false);
        appDetails.setOnClickListener(v -> showAppDetails());
        content.addView(appDetails);

        Button zoningDetails = new Button(this);
        zoningDetails.setText("Zoning Details");
        zoningDetails.setAllCaps(false);
        zoningDetails.setOnClickListener(v -> showZoningDetails());
        content.addView(zoningDetails);

        Button reset = new Button(this);
        reset.setText("Reset Settings");
        reset.setAllCaps(false);
        reset.setOnClickListener(v -> {
            DialogUi.show(new AlertDialog.Builder(this)
                    .setTitle("Reset settings?")
                    .setMessage("This will restore camera settings to their defaults.")
                    .setPositiveButton("Reset", (dialog, which) -> {
                        rawImage.setChecked(false);
                        volumeAction[0] = VOLUME_ACTION_TAKE_PICTURE;
                        volumeRow.setText("Press Volume buttons to\n" + volumeActionLabel(volumeAction[0]));
                        prefs.edit()
                                .putBoolean(PREF_RAW_IMAGE, false)
                                .putBoolean(GeoUtils.PREF_DIRECTIONAL_ZONING, true)
                                .putBoolean(PREF_VOLUME_TAKE_PICTURE, true)
                                .putString(PREF_VOLUME_BUTTON_ACTION, VOLUME_ACTION_TAKE_PICTURE)
                                .apply();
                        Toast.makeText(this, "Settings reset.", Toast.LENGTH_SHORT).show();
                    })
                    .setNegativeButton("Cancel", null)
                    .create());
        });
        content.addView(reset);

        DialogUi.show(new AlertDialog.Builder(this)
                .setTitle("Settings")
                .setView(scroll)
                .setPositiveButton("Save", (d, w) -> prefs.edit()
                        .putBoolean(PREF_RAW_IMAGE, rawImage.isChecked())
                        .putBoolean(PREF_VOLUME_TAKE_PICTURE, VOLUME_ACTION_TAKE_PICTURE.equals(volumeAction[0]))
                        .putString(PREF_VOLUME_BUTTON_ACTION, volumeAction[0])
                        .apply())
                .setNegativeButton("Cancel", null)
                .create());
    }

    private void showVolumeActionPicker(String[] volumeAction, TextView volumeRow) {
        String[] labels = new String[]{"Take picture", "Zoom in or out", "Sound volume"};
        String[] values = new String[]{VOLUME_ACTION_TAKE_PICTURE, VOLUME_ACTION_ZOOM, VOLUME_ACTION_SOUND};
        int checked = 0;
        for (int i = 0; i < values.length; i++) {
            if (values[i].equals(volumeAction[0])) {
                checked = i;
                break;
            }
        }
        DialogUi.show(new AlertDialog.Builder(this)
                .setTitle("Press Volume buttons to")
                .setSingleChoiceItems(labels, checked, (dialog, which) -> {
                    volumeAction[0] = values[which];
                    volumeRow.setText("Press Volume buttons to\n" + volumeActionLabel(volumeAction[0]));
                    dialog.dismiss();
                })
                .create());
    }

    private void showAppDetails() {
        String version = "Unknown";
        try {
            PackageInfo info = getPackageManager().getPackageInfo(getPackageName(), 0);
            long code = Build.VERSION.SDK_INT >= 28 ? info.getLongVersionCode() : info.versionCode;
            version = info.versionName + " (" + code + ")";
        } catch (Exception ignored) { }
        String message = "Version:\n" + version + "\n\n" +
                "Developed by:\n" +
                "Agricultural and Biosystems Engineering Division\n" +
                "City Agriculturist's Office\n" +
                "City Government of Davao\n\n" +
                "Administrative Boundary Data Source:\n" +
                "City Planning and Development Office (CPDO), Davao City\n\n" +
                "Boundary Layer:\n" +
                "Barangay Boundary with Administrative District\n\n" +
                "About:\n" +
                "This application is developed for geotagging and documenting agricultural production areas, agricultural machineries, agricultural infrastructure, irrigation systems, and other agricultural related field activities in Davao City. It captures location-based photos with date/time, address, coordinates, accuracy, bearing, zoning information, QR map link, and official office branding.";
        DialogUi.show(new AlertDialog.Builder(this)
                .setTitle("City Agriculturist's Office GeoCamera")
                .setMessage(message)
                .setPositiveButton("OK", null)
                .create());
    }

    private void showZoningDetails() {
        ScrollView scroll = new ScrollView(this);
        LinearLayout list = new LinearLayout(this);
        list.setOrientation(LinearLayout.VERTICAL);
        int pad = dp(16);
        list.setPadding(pad, dp(10), pad, dp(10));
        scroll.addView(list);

        addLegendSectionTitle(list, "Specific Zone Classes / Zone Codes");
        addZoneLegendRow(list, "AgIZ", "Agri-Industrial Zone", "Agriculture-related processing, packing, storage, consolidation, and value-adding areas.");
        addZoneLegendRow(list, "Aq-SZ", "Aquaculture Sub-Zone", "Fishponds, fish cages, aquaculture, mariculture, and fisheries production areas.");
        addZoneLegendRow(list, "B/GZ", "Buffer/Greenbelt Zone", "Vegetated or open separation and protection areas between incompatible uses.");
        addZoneLegendRow(list, "C-1", "Commercial-1 Zone", "Low-intensity neighborhood commercial and daily community services.");
        addZoneLegendRow(list, "C-2", "Commercial-2 Zone", "Medium-intensity district trade, offices, services, markets, and restaurants.");
        addZoneLegendRow(list, "C-3", "Commercial-3 Zone", "High-intensity commercial centers, major offices, malls, hotels, and urban commerce.");
        addZoneLegendRow(list, "CWZ", "Critical Watershed Zone", "Strict watershed protection and water resource conservation areas.");
        addZoneLegendRow(list, "I-1", "Industrial-1 Zone", "Light industrial, assembly, repair, warehousing, and low-impact production.");
        addZoneLegendRow(list, "I-2", "Industrial-2 Zone", "Medium industrial manufacturing, processing, storage, logistics, and fabrication.");
        addZoneLegendRow(list, "I-3", "Industrial-3 Zone", "Heavy industrial and high-impact manufacturing or processing areas.");
        addZoneLegendRow(list, "InsZ", "Institutional Zone", "Government, education, health, religious, civic, cultural, and institutional facilities.");
        addZoneLegendRow(list, "PRZ", "Parks and Recreation Zone", "Parks, playgrounds, sports, recreation, leisure, and public green spaces.");
        addZoneLegendRow(list, "PdA-SZ", "Production Agricultural Sub-Zone", "Crop, livestock, poultry, orchard, plantation, nursery, and agricultural production areas.");
        addZoneLegendRow(list, "PtA-SZ", "Protected Agricultural Sub-Zone", "Agricultural areas where conversion or incompatible development is restricted.");
        addZoneLegendRow(list, "R-1", "Residential-1 Zone", "Low-density residential areas.");
        addZoneLegendRow(list, "R-3", "Residential-3 Zone", "High-density residential areas.");
        addZoneLegendRow(list, "SHZ", "Socialized Housing Zone", "Socialized housing, resettlement, and housing program areas.");
        addZoneLegendRow(list, "TDZ", "Tourism Development Zone", "Tourism activities, attractions, accommodations, and support development areas.");
        addZoneLegendRow(list, "", "Utilities, Transportation, and Services Zone", "Roads, terminals, utilities, transport, power, water, and service facilities.");
        addZoneLegendRow(list, "WMZ", "Waste Management, Treatment, Utilization, Disposal Zone", "Solid waste management, recovery, recycling, treatment, and disposal facilities.");

        DialogUi.show(new AlertDialog.Builder(this)
                .setTitle("Zoning Details")
                .setView(scroll)
                .setPositiveButton("OK", null)
                .create());
    }

    private void addLegendSectionTitle(LinearLayout list, String title) {
        TextView tv = new TextView(this);
        tv.setText(title);
        tv.setTextColor(themeTextColor());
        tv.setTextSize(16f);
        tv.setTypeface(android.graphics.Typeface.DEFAULT_BOLD);
        tv.setPadding(0, dp(14), 0, dp(6));
        list.addView(tv);
    }

    private void addZoneLegendRow(LinearLayout list, String code, String name, String definition) {
        LinearLayout row = new LinearLayout(this);
        row.setOrientation(LinearLayout.HORIZONTAL);
        row.setPadding(0, dp(6), 0, dp(6));
        TextView box = new TextView(this);
        LinearLayout.LayoutParams boxLp = new LinearLayout.LayoutParams(dp(22), dp(22));
        boxLp.setMargins(0, dp(2), dp(12), 0);
        box.setLayoutParams(boxLp);
        box.setBackground(GeoUtils.zoningLegendDrawable(name));
        TextView text = new TextView(this);
        String label = (code == null || code.trim().isEmpty()) ? name : (code + " - " + name);
        text.setText(label + "\n" + definition);
        text.setTextColor(themeTextColor());
        text.setTextSize(14f);
        text.setLayoutParams(new LinearLayout.LayoutParams(0, LinearLayout.LayoutParams.WRAP_CONTENT, 1f));
        row.addView(box);
        row.addView(text);
        list.addView(row);
    }

    private int currentDisplayRotation() {
        try {
            if (previewView != null && previewView.getDisplay() != null) return previewView.getDisplay().getRotation();
            return getWindowManager().getDefaultDisplay().getRotation();
        } catch (Exception e) {
            return Surface.ROTATION_0;
        }
    }

    private int themeTextColor() {
        TypedValue value = new TypedValue();
        if (getTheme().resolveAttribute(android.R.attr.textColorPrimary, value, true)) {
            if (value.resourceId != 0) return ContextCompat.getColor(this, value.resourceId);
            return value.data;
        }
        return Color.WHITE;
    }

    private int themeSecondaryTextColor() {
        return ContextCompat.getColor(this, R.color.colorTextSecondary);
    }

    private int themeDividerColor() {
        return ContextCompat.getColor(this, R.color.colorDivider);
    }

    private int themeAccentColor() {
        return ContextCompat.getColor(this, R.color.colorAccentBlue);
    }

    private int themeSurfaceColor() {
        return ContextCompat.getColor(this, R.color.colorSurface);
    }

    private void setupOrientationListener() {
        if (orientationEventListener != null) return;
        orientationEventListener = new OrientationEventListener(this) {
            @Override public void onOrientationChanged(int orientation) {
                if (orientation == ORIENTATION_UNKNOWN) return;
                int rotation = stableRotationForOrientation(orientation);
                if (rotation != lastTargetRotation) {
                    long now = System.currentTimeMillis();
                    if (pendingPhysicalRotation != rotation) {
                        pendingPhysicalRotation = rotation;
                        pendingPhysicalRotationAt = now;
                        return;
                    }
                    if (now - pendingPhysicalRotationAt < ORIENTATION_STABLE_TIME_MS) return;
                } else {
                    pendingPhysicalRotation = -1;
                }

                physicalOrientationKnown = true;
                int uiOrientation;
                if (rotation == Surface.ROTATION_90) {
                    uiOrientation = ActivityInfo.SCREEN_ORIENTATION_LANDSCAPE;
                } else if (rotation == Surface.ROTATION_270) {
                    uiOrientation = ActivityInfo.SCREEN_ORIENTATION_REVERSE_LANDSCAPE;
                } else {
                    // Both normal and reverse portrait use the normal portrait
                    // coordinate system. CameraX still receives ROTATION_180 below.
                    uiOrientation = ActivityInfo.SCREEN_ORIENTATION_PORTRAIT;
                }
                requestUiOrientation(uiOrientation);

                if (rotation != lastTargetRotation) {
                    pendingPhysicalRotation = -1;
                    int previousRotation = lastTargetRotation;
                    lastTargetRotation = rotation;
                    if (cameraPreview != null) cameraPreview.setTargetRotation(rotation);
                    if (imageCapture != null) imageCapture.setTargetRotation(rotation);
                    if (qrImageAnalysis != null) qrImageAnalysis.setTargetRotation(rotation);
                    queueControlRotationAnimation(previousRotation, rotation);
                    queueCoordinateBannerMovementAnimation();
                    applyCaptureUiLayoutForOrientation();
                }
            }
        };
        if (orientationEventListener.canDetectOrientation()) orientationEventListener.enable();
    }

    private int stableRotationForOrientation(int orientation) {
        int threshold = ORIENTATION_SWITCH_THRESHOLD_DEGREES;
        int reversePortraitStart = 180 - (90 - threshold);
        int reversePortraitEnd = 180 + (90 - threshold);
        int leftLandscapeStart = 270 - (90 - threshold);
        int leftLandscapeEnd = 270 + (90 - threshold);

        if (orientation >= threshold && orientation <= 180 - threshold) {
            return Surface.ROTATION_270;
        }
        if (orientation >= reversePortraitStart && orientation <= reversePortraitEnd) {
            return Surface.ROTATION_180;
        }
        if (orientation >= leftLandscapeStart && orientation <= leftLandscapeEnd) {
            return Surface.ROTATION_90;
        }
        if (orientation <= 90 - threshold || orientation >= 360 - (90 - threshold)) {
            return Surface.ROTATION_0;
        }
        return lastTargetRotation;
    }

    private void requestUiOrientation(int orientation) {
        if (lastRequestedUiOrientation == orientation) return;
        lastRequestedUiOrientation = orientation;
        setRequestedOrientation(orientation);
    }

    private int dp(int v) { return Math.round(v * getResources().getDisplayMetrics().density); }

    private void enterImmersiveFullScreen() {
        configureSeamlessRotation();
        getWindow().setFlags(android.view.WindowManager.LayoutParams.FLAG_FULLSCREEN, android.view.WindowManager.LayoutParams.FLAG_FULLSCREEN);
        getWindow().getDecorView().setSystemUiVisibility(android.view.View.SYSTEM_UI_FLAG_FULLSCREEN | android.view.View.SYSTEM_UI_FLAG_LAYOUT_FULLSCREEN | android.view.View.SYSTEM_UI_FLAG_LAYOUT_STABLE);
    }

    private void configureSeamlessRotation() {
        android.view.WindowManager.LayoutParams attrs = getWindow().getAttributes();
        attrs.rotationAnimation = android.view.WindowManager.LayoutParams.ROTATION_ANIMATION_JUMPCUT;
        attrs.windowAnimations = 0;
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.P) {
            attrs.layoutInDisplayCutoutMode =
                    WindowManager.LayoutParams.LAYOUT_IN_DISPLAY_CUTOUT_MODE_SHORT_EDGES;
        }
        getWindow().setAttributes(attrs);
        overridePendingTransition(0, 0);
    }
    @Override public void onWindowFocusChanged(boolean hasFocus) { super.onWindowFocusChanged(hasFocus); if (hasFocus) enterImmersiveFullScreen(); }

    private void setupBearingSensor() { sensorManager = (SensorManager) getSystemService(SENSOR_SERVICE); if (sensorManager != null) rotationSensor = sensorManager.getDefaultSensor(Sensor.TYPE_ROTATION_VECTOR); }
    @Override protected void onResume() {
        super.onResume();
        updateDirectionalTestControlsAvailability();
        applyMapViewAvailability();
        enterImmersiveFullScreen();
        checkGpsEnabledAndWarn();
        loadLatestThumbnail();
        if (rotationSensor != null) {
            sensorManager.registerListener(this, rotationSensor, SensorManager.SENSOR_DELAY_UI);
        }
        if (ContextCompat.checkSelfPermission(this, Manifest.permission.ACCESS_FINE_LOCATION)
                == PackageManager.PERMISSION_GRANTED
                || ContextCompat.checkSelfPermission(this, Manifest.permission.ACCESS_COARSE_LOCATION)
                == PackageManager.PERMISSION_GRANTED) {
            startLocationUpdates();
        }
        if (mainViewMode == MainViewMode.CAPTURE && camera == null
                && ContextCompat.checkSelfPermission(this, Manifest.permission.CAMERA)
                == PackageManager.PERMISSION_GRANTED) {
            cameraRecoveryAttempts = 0;
            startCamera();
        }
        if (directionalTestLocation != null && currentZoningDetection == null) {
            refreshDirectionalTestLookup();
        }
    }
    @Override protected void onPause() {
        super.onPause();
        stopCamera();
        if (locationClient != null && locationCallback != null) locationClient.removeLocationUpdates(locationCallback);
        if (sensorManager != null) sensorManager.unregisterListener(this);
        bearingSamples.clear();
        stableCameraBearing = null;
        compassCalibrationWarning = false;
        currentZoningDetection = null;
        zoningRequestSequence++;
        zoningLookupInProgress = false;
        lastZoningLocation = null;
        lastDirectionalZoningLocation = null;
    }
    @Override protected void onDestroy() {
        captureStatusHandler.removeCallbacks(hideCaptureStatus);
        directionalTestLookupPending = false;
        directionalTestLocation = null;
        directionalTestLookupSequence++;
        if (qrResultDialog != null && qrResultDialog.isShowing()) qrResultDialog.dismiss();
        super.onDestroy();
        if (orientationEventListener != null) orientationEventListener.disable();
        cameraExecutor.shutdown();
        zoningExecutor.shutdown();
        thumbExecutor.shutdown();
        topographicDownloadCancelled.set(true);
        topographicExecutor.shutdownNow();
    }
    @Override public void onSensorChanged(SensorEvent event) {
        if (event.sensor.getType() != Sensor.TYPE_ROTATION_VECTOR) return;
        if (directionalTestLocation != null) return;
        if (event.accuracy == SensorManager.SENSOR_STATUS_UNRELIABLE) {
            bearingSamples.clear();
            stableCameraBearing = null;
            compassCalibrationWarning = true;
            updateGpsStatus();
            return;
        }
        float[] matrix = new float[9];
        SensorManager.getRotationMatrixFromVector(matrix, event.values);
        float declination = 0f;
        if (lastLocation != null) {
            declination = new GeomagneticField((float) lastLocation.getLatitude(),
                    (float) lastLocation.getLongitude(), (float) lastLocation.getAltitude(),
                    System.currentTimeMillis()).getDeclination();
        }
        Double opticalBearing = CameraHeading.rearCameraBearing(matrix, declination);
        if (opticalBearing == null) {
            bearingSamples.clear();
            stableCameraBearing = null;
            compassCalibrationWarning = true;
            updateGpsStatus();
            return;
        }
        lastBearing = opticalBearing.floatValue();
        displayedCameraBearing = CameraHeading.smoothBearing(
                displayedCameraBearing, opticalBearing, 0.32);
        if (zoningMapView != null) zoningMapView.setCameraBearing(displayedCameraBearing);
        stableCameraBearing = stableBearing(lastBearing);
        compassCalibrationWarning = stableCameraBearing == null;
        if (stableCameraBearing == null && currentZoningDetection != null
                && currentZoningDetection.reliable) {
            currentZoningDetection = currentZoningDetection.withoutFacing(
                    DirectionalZoningDetector.Reason.UNSTABLE_DIRECTION);
            currentZoning = currentZoningDetection.locationZoningName;
        }
        maybeUpdateSensorDrivenStatus();
        maybeRefreshDirectionalZoning(lastLocation);
    }

    private void maybeUpdateSensorDrivenStatus() {
        long now = SystemClock.elapsedRealtime();
        if (now - lastSensorStatusUiAt < SENSOR_STATUS_UI_MIN_INTERVAL_MS) return;
        lastSensorStatusUiAt = now;
        updateGpsStatus();
        updateMapLocationControl();
    }

    private Double stableBearing(float bearing) {
        return CameraHeading.addSample(bearingSamples, System.currentTimeMillis(), bearing);
    }

    private static final class MapSearchRecord {
        final String kind;
        final String label;
        final String subtitle;
        final String query;
        final double latitude;
        final double longitude;
        final Double bearing;

        private MapSearchRecord(String kind, String label, String subtitle, String query,
                                double latitude, double longitude, Double bearing) {
            this.kind = kind;
            this.label = label == null || label.trim().isEmpty() ? "Map location" : label.trim();
            this.subtitle = subtitle == null ? "" : subtitle.trim();
            this.query = query == null ? "" : query.trim();
            this.latitude = latitude;
            this.longitude = longitude;
            this.bearing = bearing;
        }

        static MapSearchRecord pin(String label, String subtitle,
                                   double latitude, double longitude, Double bearing) {
            return new MapSearchRecord("pin", label, subtitle, "",
                    latitude, longitude, bearing);
        }

        static MapSearchRecord boundary(String label, String subtitle, String query) {
            return new MapSearchRecord("boundary", label, subtitle, query,
                    Double.NaN, Double.NaN, null);
        }

        String dedupeKey() {
            if ("boundary".equals(kind)) return kind + ":" + query.toLowerCase(Locale.US);
            return kind + ":" + Math.round(latitude * 1_000_000.0)
                    + ":" + Math.round(longitude * 1_000_000.0);
        }

        JSONObject toJson() {
            JSONObject json = new JSONObject();
            try {
                json.put("kind", kind);
                json.put("label", label);
                json.put("subtitle", subtitle);
                json.put("query", query);
                json.put("latitude", latitude);
                json.put("longitude", longitude);
                if (bearing != null) json.put("bearing", bearing);
            } catch (Exception ignored) {
            }
            return json;
        }

        static MapSearchRecord fromJson(JSONObject json) {
            if (json == null) return null;
            String kind = json.optString("kind", "pin");
            if ("boundary".equals(kind)) {
                return boundary(json.optString("label", "Boundary"),
                        json.optString("subtitle", ""), json.optString("query", ""));
            }
            double latitude = json.optDouble("latitude", Double.NaN);
            double longitude = json.optDouble("longitude", Double.NaN);
            if (!Double.isFinite(latitude) || !Double.isFinite(longitude)) return null;
            Double bearing = json.has("bearing") ? json.optDouble("bearing") : null;
            return pin(json.optString("label", "Map location"),
                    json.optString("subtitle", ""), latitude, longitude, bearing);
        }
    }

    private static final class MapSelectablePhoto {
        final PhotoItem item;
        final double latitude;
        final double longitude;
        final Bitmap thumbnail;

        MapSelectablePhoto(PhotoItem item, double latitude, double longitude, Bitmap thumbnail) {
            this.item = item;
            this.latitude = latitude;
            this.longitude = longitude;
            this.thumbnail = thumbnail;
        }
    }

    private static final class CaptureSnapshot {
        final Location location;
        final long timestampMillis;
        final Double stableBearing;
        final Float rawBearing;
        final int displayRotation;
        final boolean directionalZoningEnabled;
        final boolean retainingFacingResult;

        CaptureSnapshot(Location location, long timestampMillis, Double stableBearing,
                        Float rawBearing, int displayRotation, boolean directionalZoningEnabled,
                        boolean retainingFacingResult) {
            this.location = location;
            this.timestampMillis = timestampMillis;
            this.stableBearing = stableBearing;
            this.rawBearing = rawBearing;
            this.displayRotation = displayRotation;
            this.directionalZoningEnabled = directionalZoningEnabled;
            this.retainingFacingResult = retainingFacingResult;
        }
    }
    @Override public void onAccuracyChanged(Sensor sensor, int accuracy) {}
}
