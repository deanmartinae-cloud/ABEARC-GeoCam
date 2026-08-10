package ph.gov.davaocity.geocamera;

import android.app.AlertDialog;
import android.app.DatePickerDialog;
import android.content.Intent;
import android.content.SharedPreferences;
import android.content.pm.PackageInfo;
import android.graphics.Color;
import android.os.Bundle;
import android.view.Gravity;
import android.view.View;
import android.widget.EditText;
import android.widget.ImageView;
import android.widget.ImageButton;
import android.widget.LinearLayout;
import android.widget.RadioButton;
import android.widget.ScrollView;
import android.widget.Switch;
import android.widget.TextView;
import android.widget.Toast;

import androidx.appcompat.app.AppCompatActivity;
import androidx.appcompat.app.AppCompatDelegate;
import androidx.core.content.ContextCompat;

import java.util.Calendar;
import java.util.List;
import java.util.Locale;

public class SettingsActivity extends AppCompatActivity {
    public static final String EXTRA_OPEN_FOLDERS = "open_folder_categories";
    private static final String EXTRA_PAGE = "settings_page";
    private static final String PAGE_VOLUME = "volume";
    private static final String PAGE_CATEGORIES = "categories";
    private static final String PAGE_ADD_CATEGORY = "add_category";
    private static final String PAGE_ZONING = "zoning";
    private static final String PAGE_APP_DETAILS = "app_details";
    private static final String PAGE_VERSION_HISTORY = "version_history";
    private static final String PAGE_DEBUG = "debug";
    private static final String PREF_RAW_IMAGE = "RAW_IMAGE";
    private static final String PREF_VOLUME_TAKE_PICTURE = "VOLUME_TAKE_PICTURE";
    private static final String PREF_VOLUME_BUTTON_ACTION = "VOLUME_BUTTON_ACTION";
    private static final String VOLUME_ACTION_TAKE_PICTURE = "take_picture";
    private static final String VOLUME_ACTION_ZOOM = "zoom";
    private static final String VOLUME_ACTION_SOUND = "sound";

    private SharedPreferences prefs;
    private TextView volumeValue;
    private boolean signedInAtCreate;
    private boolean debugSettingsAtCreate;
    private int aboutTapCount;
    private long lastAboutTapAt;

    @Override protected void onCreate(Bundle savedInstanceState) {
        AppCompatDelegate.setDefaultNightMode(AppCompatDelegate.MODE_NIGHT_FOLLOW_SYSTEM);
        super.onCreate(savedInstanceState);
        prefs = getSharedPreferences(GeoUtils.PREFS, MODE_PRIVATE);
        signedInAtCreate = AbeArcClient.isSignedIn(this);
        debugSettingsAtCreate = prefs.getBoolean(GeoUtils.PREF_DEBUG_SETTINGS_ENABLED, false);

        ScrollView scroll = new ScrollView(this);
        scroll.setFillViewport(true);
        scroll.setBackgroundColor(themeBackgroundColor());

        LinearLayout root = new LinearLayout(this);
        root.setOrientation(LinearLayout.VERTICAL);
        root.setPadding(dp(26), dp(30), dp(26), dp(30));
        scroll.addView(root, new ScrollView.LayoutParams(
                ScrollView.LayoutParams.MATCH_PARENT,
                ScrollView.LayoutParams.WRAP_CONTENT));

        String page = getIntent().getStringExtra(EXTRA_PAGE);
        if (getIntent().getBooleanExtra(EXTRA_OPEN_FOLDERS, false)) page = PAGE_CATEGORIES;
        if (page != null) {
            buildHeader(root, pageTitle(page));
            buildSettingsSubpage(root, page);
            setContentView(scroll);
            return;
        }

        buildHeader(root, "Camera settings");

        addMainSectionTitle(root, "Photos", true);
        LinearLayout photoRows = addMainRowGroup(root);
        addSwitchRow(photoRows, "Raw image", "Save an extra copy without image stamps.", PREF_RAW_IMAGE, false);
        addDivider(photoRows);
        addSwitchRow(photoRows, "Directional Zoning", "Detect facing zoning when standing on a road.", GeoUtils.PREF_DIRECTIONAL_ZONING, true);
        addDivider(photoRows);
        addClickableRow(photoRows, "Press Volume buttons to", volumeActionLabel(getVolumeButtonAction()), v -> openSettingsPage(PAGE_VOLUME));

        addMainSectionTitle(root, "Categories", false);
        LinearLayout folderRows = addMainRowGroup(root);
        addClickableRow(folderRows, "Select Save Category", FolderPreferences.selectedFolder(prefs), v -> openSettingsPage(PAGE_CATEGORIES));
        addDivider(folderRows);
        addClickableRow(folderRows, "Add Category", "Create a selectable save category", v -> openSettingsPage(PAGE_ADD_CATEGORY));

        addMainSectionTitle(root, "General", false);
        LinearLayout generalRows = addMainRowGroup(root);
        boolean signedIn = AbeArcClient.isSignedIn(this);
        String signedInName = AbeArcClient.signedInName(this);
        String accountStatus = signedIn
                ? (signedInName.isEmpty() ? "Signed in" : "Signed in as " + signedInName)
                : "Not signed in";
        addClickableRow(generalRows, "Link to ABEARC Account", accountStatus, v -> AbeArcClient.manageAccount(this, ok -> recreate()));
        if (signedIn) {
            addDivider(generalRows);
            addClickableRow(generalRows, "Sync All Images to ABEARC", "Only missing photos will be uploaded", v -> syncAllImages());
        }
        addDivider(generalRows);
        addClickableRow(generalRows, "Reset Settings", null, v -> confirmReset());

        addMainSectionTitle(root, "About", false);
        LinearLayout aboutRows = addMainRowGroup(root);
        addClickableRow(aboutRows, "Zoning Classifications", null, v -> openSettingsPage(PAGE_ZONING));
        addDivider(aboutRows);
        addAppDetailsRow(aboutRows, v -> openSettingsPage(PAGE_APP_DETAILS));
        if (signedIn) {
            addDivider(aboutRows);
            addClickableRow(aboutRows, "Check for Update", "Install latest GeoCamera from ABEARC", v -> AbeArcClient.checkForUpdate(this));
        }
        if (debugSettingsAtCreate) {
            addDivider(aboutRows);
            addClickableRow(aboutRows, "Debug Settings", "GPS and date simulation controls",
                    v -> openSettingsPage(PAGE_DEBUG));
        }

        setContentView(scroll);
    }

    @Override protected void onResume() {
        super.onResume();
        if (signedInAtCreate != AbeArcClient.isSignedIn(this)
                || debugSettingsAtCreate
                != prefs.getBoolean(GeoUtils.PREF_DEBUG_SETTINGS_ENABLED, false)) recreate();
    }

    private void buildHeader(LinearLayout root, String titleText) {
        LinearLayout header = new LinearLayout(this);
        header.setOrientation(LinearLayout.HORIZONTAL);
        header.setGravity(Gravity.CENTER_VERTICAL);
        root.addView(header, new LinearLayout.LayoutParams(
                LinearLayout.LayoutParams.MATCH_PARENT,
                LinearLayout.LayoutParams.WRAP_CONTENT));

        ImageButton back = new ImageButton(this);
        back.setImageResource(R.drawable.ic_back);
        back.setBackgroundColor(Color.TRANSPARENT);
        back.setPadding(dp(4), dp(4), dp(4), dp(4));
        back.setColorFilter(themePrimaryTextColor());
        back.setOnClickListener(v -> finish());
        header.addView(back, new LinearLayout.LayoutParams(dp(44), dp(44)));

        TextView title = new TextView(this);
        title.setText(titleText);
        title.setTextColor(themePrimaryTextColor());
        title.setTextSize(30f);
        title.setTypeface(android.graphics.Typeface.DEFAULT_BOLD);
        LinearLayout.LayoutParams titleLp = new LinearLayout.LayoutParams(
                0, LinearLayout.LayoutParams.WRAP_CONTENT, 1f);
        titleLp.setMargins(dp(14), 0, 0, 0);
        header.addView(title, titleLp);
    }

    private void openSettingsPage(String page) {
        startActivity(new Intent(this, SettingsActivity.class).putExtra(EXTRA_PAGE, page));
    }

    private String pageTitle(String page) {
        if (PAGE_VOLUME.equals(page)) return "Volume buttons";
        if (PAGE_CATEGORIES.equals(page)) return "Select Save Category";
        if (PAGE_ADD_CATEGORY.equals(page)) return "Add Category";
        if (PAGE_ZONING.equals(page)) return "Zoning Classifications";
        if (PAGE_APP_DETAILS.equals(page)) return "ABEDGeoCam";
        if (PAGE_VERSION_HISTORY.equals(page)) return "Version history";
        if (PAGE_DEBUG.equals(page)) return "Debug Settings";
        return "Camera settings";
    }

    private void buildSettingsSubpage(LinearLayout root, String page) {
        if (PAGE_VOLUME.equals(page)) buildVolumePage(root);
        else if (PAGE_CATEGORIES.equals(page)) buildSaveCategoryPage(root);
        else if (PAGE_ADD_CATEGORY.equals(page)) buildAddCategoryPage(root);
        else if (PAGE_ZONING.equals(page)) buildZoningPage(root);
        else if (PAGE_APP_DETAILS.equals(page)) buildAppDetailsPage(root);
        else if (PAGE_VERSION_HISTORY.equals(page)) buildVersionHistoryPage(root);
        else if (PAGE_DEBUG.equals(page)) buildDebugSettingsPage(root);
    }

    private void buildVolumePage(LinearLayout root) {
        addSectionTitle(root, "Press Volume buttons to");
        LinearLayout card = addDialogCard(root);
        String[] labels = new String[]{"Take picture", "Zoom in or out", "Sound volume"};
        String[] values = new String[]{VOLUME_ACTION_TAKE_PICTURE, VOLUME_ACTION_ZOOM, VOLUME_ACTION_SOUND};
        String current = getVolumeButtonAction();
        for (int i = 0; i < labels.length; i++) {
            String label = labels[i];
            String value = values[i];
            addRadioRow(card, label, value.equals(current), () -> {
                prefs.edit()
                        .putString(PREF_VOLUME_BUTTON_ACTION, value)
                        .putBoolean(PREF_VOLUME_TAKE_PICTURE, VOLUME_ACTION_TAKE_PICTURE.equals(value))
                        .apply();
                recreate();
            });
            if (i < labels.length - 1) addIndentedDivider(card, dp(52));
        }
    }

    private void buildSaveCategoryPage(LinearLayout root) {
        List<String> folders = FolderPreferences.getFolders(prefs);
        String selected = FolderPreferences.selectedFolder(prefs);
        addSectionTitle(root, "Available categories");
        LinearLayout card = addDialogCard(root);

        for (int i = 0; i < folders.size(); i++) {
            String folder = folders.get(i);
            LinearLayout row = settingsRow();
            RadioButton radio = new RadioButton(this);
            radio.setChecked(folder.equalsIgnoreCase(selected));
            radio.setClickable(false);
            row.addView(radio, new LinearLayout.LayoutParams(dp(52), dp(48)));
            LinearLayout textBox = rowText(
                    folder,
                    folder.equalsIgnoreCase(selected) ? "Selected save category" : null);
            row.addView(textBox, new LinearLayout.LayoutParams(0, LinearLayout.LayoutParams.WRAP_CONTENT, 1f));
            row.setClickable(true);
            row.setOnClickListener(v -> {
                FolderPreferences.setDefaultFolder(prefs, folder);
                Toast.makeText(this, "Save category: " + folder, Toast.LENGTH_SHORT).show();
                recreate();
            });

            if (!FolderPreferences.SAFE_DEFAULT.equalsIgnoreCase(folder)) {
                TextView remove = new TextView(this);
                remove.setText("Remove");
                remove.setTextColor(themeAccentColor());
                remove.setTextSize(14f);
                remove.setGravity(Gravity.CENTER);
                remove.setPadding(dp(10), dp(12), dp(4), dp(12));
                remove.setClickable(true);
                remove.setOnClickListener(v -> confirmRemoveCategory(folder));
                row.addView(remove);
            }
            card.addView(row);
            if (i < folders.size() - 1) addIndentedDivider(card, dp(52));
        }
    }

    private void buildAddCategoryPage(LinearLayout root) {
        addSectionTitle(root, "New save category");
        LinearLayout card = addDialogCard(root);
        EditText input = new EditText(this);
        input.setSingleLine(true);
        input.setHint("Category name");
        input.setTextColor(themePrimaryTextColor());
        input.setHintTextColor(themeSecondaryTextColor());
        input.setTextSize(18f);
        input.setPadding(dp(4), dp(14), dp(4), dp(14));
        card.addView(input, new LinearLayout.LayoutParams(
                LinearLayout.LayoutParams.MATCH_PARENT,
                LinearLayout.LayoutParams.WRAP_CONTENT));
        addDivider(card);
        addActionRow(card, "Add Category", () -> {
            String name = FolderPreferences.sanitize(input.getText().toString());
            if (name.isEmpty()) {
                Toast.makeText(this, "Enter a valid category name.", Toast.LENGTH_SHORT).show();
            } else if (!FolderPreferences.addFolder(prefs, name)) {
                Toast.makeText(this, "Category already exists.", Toast.LENGTH_SHORT).show();
            } else {
                FolderPreferences.selectFolder(prefs, name);
                Toast.makeText(this, "Category added.", Toast.LENGTH_SHORT).show();
                finish();
            }
        });
    }

    private void buildZoningPage(LinearLayout root) {
        LinearLayout card = addDialogCard(root);
        populateZoningRows(card);
    }

    private void syncAllImages() {
        Toast.makeText(this, "Scanning photos...", Toast.LENGTH_SHORT).show();
        new Thread(() -> {
            List<PhotoItem> photos = GeoUtils.listPhotos(this);
            runOnUiThread(() -> {
                if (photos.isEmpty()) {
                    Toast.makeText(this, "No captured photos found.", Toast.LENGTH_SHORT).show();
                    return;
                }
                AbeArcClient.send(this, photos);
            });
        }).start();
    }

    private void buildAppDetailsPage(LinearLayout root) {
        addSectionTitle(root, "Version");
        LinearLayout versionCard = addDialogCard(root);
        addClickableRow(
                versionCard,
                "Version",
                appVersion(),
                v -> openSettingsPage(PAGE_VERSION_HISTORY));

        addSectionTitle(root, "Zoning Data Source");
        LinearLayout zoningSourceCard = addDialogCard(root);
        addDetailRow(zoningSourceCard, "Comprehensive Land Use Plan (CLUP) 2019\u20132028",
                "City Planning and Development Office (CPDO)\nCity Government of Davao");

        addSectionTitle(root, "Administrative Boundary Data Source");
        LinearLayout boundarySourceCard = addDialogCard(root);
        addDetailRow(boundarySourceCard, "Barangay Boundary with Administrative District",
                "City Planning and Development Office (CPDO)\nCity Government of Davao");

        addSectionTitle(root, "Developed by");
        LinearLayout developerCard = addDialogCard(root);
        addDetailRow(developerCard,
                "Agricultural and Biosystems Engineering Division (ABED)",
                "City Agriculturist's Office (CAgrO)\nCity Government of Davao");

        addSectionTitle(root, "About");
        LinearLayout aboutCard = addDialogCard(root);
        LinearLayout geoCameraRow = addDetailRow(aboutCard, "GeoCamera",
                "Developed for geotagging and documenting agricultural production areas, agricultural machineries, agricultural infrastructure, irrigation systems, and other agricultural related field activities in Davao City.");
        geoCameraRow.setClickable(true);
        geoCameraRow.setOnClickListener(v -> registerDebugSettingsTap());
    }

    private void registerDebugSettingsTap() {
        long now = System.currentTimeMillis();
        if (now - lastAboutTapAt > 3000L) aboutTapCount = 0;
        lastAboutTapAt = now;
        aboutTapCount++;
        if (aboutTapCount < 10) return;
        aboutTapCount = 0;
        if (prefs.getBoolean(GeoUtils.PREF_DEBUG_SETTINGS_ENABLED, false)) {
            Toast.makeText(this, "Debug Settings already enabled.", Toast.LENGTH_SHORT).show();
            return;
        }
        prefs.edit()
                .putBoolean(GeoUtils.PREF_DEBUG_SETTINGS_ENABLED, true)
                .putBoolean(GeoUtils.PREF_GPS_SIMULATION_ENABLED, false)
                .putBoolean(GeoUtils.PREF_DATE_SIMULATION_ENABLED, false)
                .apply();
        Toast.makeText(this, "Debug Settings enabled.", Toast.LENGTH_SHORT).show();
    }

    private void buildDebugSettingsPage(LinearLayout root) {
        if (!prefs.getBoolean(GeoUtils.PREF_DEBUG_SETTINGS_ENABLED, false)) {
            finish();
            return;
        }
        addSectionTitle(root, "Features");
        LinearLayout featureCard = addDialogCard(root);
        addSwitchRow(featureCard, "Offline zoning map",
                "Show the zoning map and open GeoCamera locations inside the app.",
                GeoUtils.PREF_MAP_VIEW_ENABLED, false);

        addSectionTitle(root, "Testing");
        LinearLayout card = addDialogCard(root);
        addSwitchRow(card, "GPS simulation buttons",
                "Show coordinate movement and bearing controls on the camera screen.",
                GeoUtils.PREF_GPS_SIMULATION_ENABLED, false);
        addDivider(card);
        addSwitchRow(card, "Date simulation",
                "Use a selected date with the phone's current time for captured photos.",
                GeoUtils.PREF_DATE_SIMULATION_ENABLED, false);
        addDivider(card);
        addClickableRow(card, "Simulation date", simulatedDateLabel(), v -> selectSimulationDate());
        addDivider(card);
        addHideDebugSettingsRow(card);
    }

    private String simulatedDateLabel() {
        Calendar value = Calendar.getInstance();
        int year = prefs.getInt(GeoUtils.PREF_SIMULATED_YEAR, value.get(Calendar.YEAR));
        int month = prefs.getInt(GeoUtils.PREF_SIMULATED_MONTH, value.get(Calendar.MONTH));
        int day = prefs.getInt(GeoUtils.PREF_SIMULATED_DAY, value.get(Calendar.DAY_OF_MONTH));
        return String.format(Locale.US, "%04d-%02d-%02d", year, month + 1, day);
    }

    private void selectSimulationDate() {
        Calendar value = Calendar.getInstance();
        int year = prefs.getInt(GeoUtils.PREF_SIMULATED_YEAR, value.get(Calendar.YEAR));
        int month = prefs.getInt(GeoUtils.PREF_SIMULATED_MONTH, value.get(Calendar.MONTH));
        int day = prefs.getInt(GeoUtils.PREF_SIMULATED_DAY, value.get(Calendar.DAY_OF_MONTH));
        new DatePickerDialog(this, (picker, selectedYear, selectedMonth, selectedDay) -> {
            prefs.edit()
                    .putInt(GeoUtils.PREF_SIMULATED_YEAR, selectedYear)
                    .putInt(GeoUtils.PREF_SIMULATED_MONTH, selectedMonth)
                    .putInt(GeoUtils.PREF_SIMULATED_DAY, selectedDay)
                    .apply();
            recreate();
        }, year, month, day).show();
    }

    private void addHideDebugSettingsRow(LinearLayout card) {
        LinearLayout row = settingsRow();
        row.setClickable(true);
        LinearLayout textBox = rowText("Hide Debug Settings",
                "Disable simulations and hide Debug Settings. Offline zoning map choice is retained.");
        row.addView(textBox, new LinearLayout.LayoutParams(
                0, LinearLayout.LayoutParams.WRAP_CONTENT, 1f));
        Switch sw = new Switch(this);
        sw.setChecked(false);
        sw.setOnCheckedChangeListener((buttonView, checked) -> {
            if (!checked) return;
            prefs.edit()
                    .putBoolean(GeoUtils.PREF_GPS_SIMULATION_ENABLED, false)
                    .putBoolean(GeoUtils.PREF_DATE_SIMULATION_ENABLED, false)
                    .putBoolean(GeoUtils.PREF_DEBUG_SETTINGS_ENABLED, false)
                    .apply();
            Toast.makeText(this, "Debug Settings hidden.", Toast.LENGTH_SHORT).show();
            finish();
        });
        row.addView(sw);
        row.setOnClickListener(v -> sw.setChecked(true));
        card.addView(row);
    }

    private void buildVersionHistoryPage(LinearLayout root) {
        addChangelogVersion(root, "1.0.190", true,
                "Redesigned map measurement access as a polished labeled tool sheet for Distance, Multi-point distance, Area, and Clear measurement.",
                "Added active-mode indicators, descriptive guidance, larger touch targets, and a visible Clear action.");
        addChangelogVersion(root, "1.0.189", false,
                "Shows a completion modal with the exact number of photos sent to ABEARC.",
                "Automatically deselects successfully sent gallery photos while leaving skipped photos selected.");
        addChangelogVersion(root, "1.0.188", false,
                "Keeps the phone screen awake only while a GeoCam upload is active so long photo batches are not suspended by screen sleep.",
                "Restores the previous screen-awake setting immediately after upload completion, failure, or cancellation.");
        addChangelogVersion(root, "1.0.187", false,
                "Made Android edge-back gestures work on the first swipe instead of first revealing hidden system navigation.",
                "Kept the camera, gallery, photo viewer, and stamp editor visually fullscreen without immersive-sticky navigation interception.");
        addChangelogVersion(root, "1.0.186", false,
                "Kept Geotag Map and My Drive upload progress visible when tapping outside the dialog.",
                "Kept update checking and update download progress visible until completion or the explicit Cancel button is pressed.");
        addChangelogVersion(root, "1.0.185", false,
                "Restored Geotag Map re-upload for genuine legacy DCIM/ABED photos whose image-description metadata is unavailable after they were previously sent.",
                "Kept raw copies and unrelated camera photos excluded by requiring the ABED filename, DCIM/ABED folder, and valid GPS coordinates.");
        addChangelogVersion(root, "1.0.184", false,
                "Stabilized Leaflet map initialization so pending native-to-WebView updates are bounded instead of re-queued indefinitely if Leaflet is slow or unavailable.",
                "Reduced zoning polygon transfer size for the Leaflet WebView and skipped expensive polygon pushes at city-wide zoom levels to prevent map crashes.",
                "Updated Leaflet ruler measurements to use GeoCam's existing projected metre and hectare calculations, with draggable measurement points, double-tap removal, closed area lines, and photo-pin measurement taps.");
        addChangelogVersion(root, "1.0.183", false,
                "Migrated the main GeoCam map screen from the native Android canvas renderer to a Leaflet-backed production map view.",
                "Kept the Leaflet map bounded to Davao City and wired it to existing map controls, photo pins, current location, pinned searches, zoning polygons, and ruler modes.",
                "Added Leaflet base-map switching for zoning, OpenStreetMap, OpenTopoMap, Esri satellite, and Google roadmap, terrain, and satellite compatibility layers.");
        addChangelogVersion(root, "1.0.182", false,
                "Added an experimental Leaflet Map Preview from Map Layers for comparing Leaflet against the native GeoCam map.",
                "Limited the Leaflet preview to the Davao City map bounds only.",
                "Added Leaflet preview base maps for OpenStreetMap, OpenTopoMap, Esri satellite, and Google roadmap/terrain/satellite compatibility layers.");

        addChangelogVersion(root, "1.0.181", false,
                "Added OpenStreetMap as an online base map in Map Layers with visible attribution.",
                "Added Google roadmap, satellite, and terrain base map choices using the official Google Map Tiles API when an API key is configured.",
                "Added online map tile memory and disk caching so recently viewed online base map tiles reload faster.");

        addChangelogVersion(root, "1.0.180", false,
                "Added a shared in-memory zoning viewport cache so reopening the map and panning back to recent areas can reuse already loaded polygons.",
                "Reused cached zoning feature paths across map view instances while keeping the existing memory limit.");

        addChangelogVersion(root, "1.0.179", false,
                "Made the zoning map load polygons first with lightweight geometry so colored zoning areas appear faster.",
                "Deferred heavier zoning label and administrative metadata work until after the first polygon layer is visible.");

        addChangelogVersion(root, "1.0.178", false,
                "Rollback build: restored the stable native Android zoning map after the Leaflet map migration caused map crashes.",
                "Changed Map Layers so Zoning Map is a true base map with zoning polygons always visible.",
                "Kept Topographic Terrain as the alternate downloadable Davao City base map, with zoning polygons available as an overlay above it.",
                "Hid the Gallery bottom ABEARC link icon while no ABEARC account is signed in.");

        addChangelogVersion(root, "1.0.177", false,
                "Redesigned Map Layers into clear Base Map, Zoning, Labels, Administrative Areas, and Map Content sections.",
                "Added separate controls for zoning, barangay, and district labels.",
                "Added a downloadable Davao City topographic layer with shaded relief, contours, offline use, progress, cancellation, removal, and attribution.");

        addChangelogVersion(root, "1.0.176", false,
                "Renamed the ABEARC photo-map destination and related upload messages to Geotag Map.",
                "Kept the existing Map upload API and internal integration identifiers unchanged for compatibility.");

        addChangelogVersion(root, "1.0.175", false,
                "Standardized the Send to ABEARC destination description on the Geotag Map product name.");

        addChangelogVersion(root, "1.0.174", false,
                "Hid Send to ABEARC actions while no ABEARC account is signed in.",
                "Redesigned destination selection with My Drive and Geotag Map icons, clear descriptions, and the selected-photo count.",
                "Documented that category moves change the authoritative photo folder used for uploads without altering capture EXIF or the visible stamp.");

        addChangelogVersion(root, "1.0.173", false,
                "Added My Drive and Geotag Map destination options to Send to ABEARC.",
                "Restored organized My Drive uploads with metadata, progress, permission feedback, and duplicate skipping.",
                "Kept Geotag Map uploads separate and limited to valid stamped photos.");

        addChangelogVersion(root, "1.0.172", false,
                "Prevented raw copies and photos without a valid ABEDGEOCAM image stamp from being sent to Geotag Map.",
                "Kept valid stamped photos uploading from mixed selections and added separate unstamped and existing-photo skip counts.");

        addChangelogVersion(root, "1.0.171", false,
                "Simplified Photo Viewer zoning metadata to Zoning and Details without the Zoning Details heading.",
                "Made road captures show the facing zone as the effective Photo Viewer zoning while retaining separate facing/location EXIF metadata.");

        addChangelogVersion(root, "1.0.170", false,
                "Added facing/location zoning descriptions to new photo EXIF metadata.",
                "Restored zoning and zoning-description rows in Photo Viewer Details, including coordinate-based recovery for older photos without saved zoning labels.",
                "Removed the Map link row from Photo Viewer Details.");

        addChangelogVersion(root, "1.0.169", false,
                "Restored explicit Photo Zoning and Zoning Description lines in Photo Viewer image details.",
                "Made image details stop accuracy, elevation, and bearing extraction before facing/location zoning labels.");

        addChangelogVersion(root, "1.0.168", false,
                "Added zoning details to Photo Viewer image details even when only location zoning or facing zoning is available.",
                "Made zoning metadata parsing recover stamp values that are placed on the line after the zoning label.",
                "Changed ABEARC uploads to send the standard ABEDGEOCAM Android camera uploaded by user remarks text.");

        addChangelogVersion(root, "1.0.159", false,
                "Fixed zoning polygons not appearing at zoomed-out map scales.",
                "Added a lightweight wide-zoom drawable feature loading path so citywide views skip expensive per-feature admin/label preparation.",
                "Separated geometry-load cancellation from static-map render cancellation so completed zoom-out renders can apply correctly.");

        addChangelogVersion(root, "1.0.158", false,
                "Added multi-level drawing geometry so wide zoom levels render simplified map paths while zoning lookup still uses exact source geometry.",
                "Replaced small entry-count zoning caches with memory-aware geometry and map-feature caches.",
                "Added render-generation cancellation, delayed gesture loading, and reusable static map layer bitmaps to reduce stale renders and bitmap churn.",
                "Cached photo thumbnail map layouts so drawing and hit testing reuse cluster/explosion positions.",
                "Added disabled-by-default map performance timing logs for viewport queries and static layer rendering.");

        addChangelogVersion(root, "1.0.157", false,
                "Removed the high-memory district boundary edge merge that could crash the map on some phones.",
                "Added defensive handling so administrative overlay load/render failures disable the overlay instead of closing the app.",
                "Kept District polygons as an outline-only layer with no district fill.");

        addChangelogVersion(root, "1.0.156", false,
                "Changed the District polygons layer to draw district boundary outlines only.",
                "Removed district overlay fill so the layer no longer appears as filled district polygons.",
                "Removed internal barangay edges from district boundary rendering.");

        addChangelogVersion(root, "1.0.155", false,
                "Reduced map crash risk from Barangay/District polygon layers by removing expensive district path-union work.",
                "Added on-screen culling for administrative polygon overlays so zoomed-out/rotated map drawing stays lighter.",
                "Added labels directly to Barangay and District polygon overlays so enabled admin layers show their own names.");

        addChangelogVersion(root, "1.0.154", false,
                "Corrected Map Layers to add Barangay polygons and District polygons as administrative boundary overlays.",
                "Restored the map layers dialog to one label toggle while keeping barangay and district overlays as polygon layers.",
                "Loaded barangay and district polygon overlays from the offline admin boundary database on a background thread.");

        addChangelogVersion(root, "1.0.153", false,
                "Limited map zoom-out to the scale where the whole Davao map just fits the current screen.",
                "Prevented restored, rotated, or resized map views from staying beyond the new safe zoom-out limit.",
                "Reduced far-zoom loading pressure that could build up at 10 km and larger scales.");

        addChangelogVersion(root, "1.0.152", false,
                "Added Barangay labels and District labels as separate options in Map Layers.",
                "Kept Zoning labels as the close-scale label option while allowing each label type to be toggled independently.");

        addChangelogVersion(root, "1.0.151", false,
                "Changed map labels below the 1 km scale to show zoning labels.",
                "Changed map labels from the 1 km scale through 2 km to show barangay names.",
                "Changed map labels above the 2 km scale to show district names.",
                "Deduplicated barangay and district labels so wide zoom levels stay clean and smooth.");

        addChangelogVersion(root, "1.0.150", false,
                "Cached zoning label placement so expensive label wrapping, measuring, and collision checks no longer run every map frame.",
                "Kept cached labels moving with pan and rotation between layout refreshes for smoother map movement.",
                "Refreshed label placement when zoning data, controls, zoom, rotation, or viewport changes enough to need new collisions.");

        addChangelogVersion(root, "1.0.149", false,
                "Restored the previous token-expiry handling so expired ABEARC tokens can prompt sign-in again.",
                "Marked manual GeoCamera ABEARC logins as mobile sessions for the server-side 1-month token expiry.",
                "Kept animated photo thumbnail explode and collapse transitions.");

        addChangelogVersion(root, "1.0.148", false,
                "Kept ABEARC account state signed in even when the saved token is missing or expires.",
                "Stopped expired-token upload and update paths from opening an automatic sign-in dialog.",
                "Animated overlapping photo thumbnails as they explode outward and collapse back to their map coordinates.");

        addChangelogVersion(root, "1.0.147", false,
                "Simplified the Distance ruler icon to a diagonal line with two endpoint dots.",
                "Made overlapping photo piles expand as one connected cluster no matter which overlapping thumbnail is tapped.",
                "Kept explosion leader lines behind all photo thumbnails and avoided leader-line crossings when placing exploded photos.",
                "Changed far-scale cluster taps to zoom to the tapped photo coordinate at the 100 m scale.");

        addChangelogVersion(root, "1.0.146", false,
                "Changed exploded photo thumbnails from one expanding ring to compact alternating rings.",
                "Added collision checks so exploded thumbnails avoid landing on other photo thumbnails.");

        addChangelogVersion(root, "1.0.145", false,
                "Changed overlapping photo clusters to explode only at the 100 m scale preview or closer.",
                "Tapping an overlapping photo cluster above 100 m now zooms into the cluster at the 100 m scale instead of exploding immediately.");

        addChangelogVersion(root, "1.0.144", false,
                "Increased map zoom-out range so the scale can reach 10 km.");

        addChangelogVersion(root, "1.0.143", false,
                "Improved the steel tape icon so it appears opened with a diagonal extended tape.",
                "Added a map layer button for choosing which map layers are enabled.",
                "Added layer toggles for zoning polygons, zoning labels, search boundary, photo thumbnails, and location marker.");

        addChangelogVersion(root, "1.0.142", false,
                "Kept the main map ruler button as the standard ruler icon.",
                "Added a selected measuring-type chip beside the ruler button.",
                "Placed an x badge on the selected type chip and made tapping it turn ruler mode off.");

        addChangelogVersion(root, "1.0.141", false,
                "Changed the Distance ruler icon to a steel tape.",
                "Updated the main ruler button icon to match the selected measuring type.",
                "Added double-tap deletion for ruler points with haptic feedback.",
                "Made exploded photo thumbnails, their coordinate dots, and their leader lines selectable while measuring.");

        addChangelogVersion(root, "1.0.140", false,
                "Added a progress bar to ABEARC update APK downloads.",
                "Shows downloaded size, total size, and percent when the server provides the APK size.",
                "Falls back to an indeterminate download bar with downloaded size when total size is unavailable.");

        addChangelogVersion(root, "1.0.139", false,
                "Connected exploded photo leader lines to the thumbnail side facing the pinned coordinate.",
                "Kept exploded photo thumbnails clickable after expansion.",
                "Moved multi-point total labels away from created lines and per-line labels.",
                "Added one haptic pulse when a ruler point becomes draggable.",
                "Added an expandable side menu for Distance, Multi-point, and Area ruler modes.");

        addChangelogVersion(root, "1.0.138", false,
                "Added side-distance labels to area measurements.",
                "Added per-segment distance labels and a total label to multi-point distance measurements.",
                "Made ruler points adjustable by long-pressing and dragging them.",
                "Collapsed exploded photo thumbnails on pan, zoom, rotate, or outside tap.",
                "Adjusted photo thumbnail explosion direction so thumbnails spread away from the cluster center.");

        addChangelogVersion(root, "1.0.137", false,
                "Changed Distance ruler rollover so a third tap keeps the previous second point as the new first point.",
                "Reworked zoning label exclusions to use actual on-screen UI bounds in portrait and landscape.",
                "Shaded area measurements and kept the computed area label masked at the polygon center.",
                "Adjusted ruler distance labels to prefer the segment center and move to the visible segment only when needed.",
                "Added exploding photo thumbnail clusters with leader lines and tap-to-open for unclustered or expanded photos.");

        addChangelogVersion(root, "1.0.136", false,
                "Highlighted photo thumbnails and their map pin dots in yellow when selected by the ruler.",
                "Changed Distance ruler to measure between two selected points instead of always starting from current GPS.",
                "Kept the live bearing visible during sudden direction changes while the stabilizer catches up.");

        addChangelogVersion(root, "1.0.135", false,
                "Removed the live stamp compass calibration warning text.",
                "Limited zoning map zoom-out to the 10 km scale range.",
                "Prevented blank/outside-Davao map areas from accepting taps, long-press pins, or ruler points.",
                "Added a highlighted photo-pin toggle below the ruler button.",
                "Made ruler taps snap to visible photo thumbnails for distance, multi-point, and area measurements.");

        addChangelogVersion(root, "1.0.134", false,
                "Changed map long-press pinning so it keeps the current map viewport instead of auto-centering.",
                "Removed the map Add image button because GeoCamera gallery photos are now pinned automatically with thumbnails.");

        addChangelogVersion(root, "1.0.133", false,
                "Kept the live address stamp stable while background address checks are running.",
                "Updated live address refreshes to repaint only when the displayed address actually changes.");

        addChangelogVersion(root, "1.0.132", false,
                "Allowed the offline map to zoom in to the 5 m scale range.",
                "Updated area ruler labels to stay at the polygon center and always display hectares with two decimal places.",
                "Updated multi-point distance labels to follow the farthest visible measured segment and hide when no measured line is visible.",
                "Combined the map zoom in and zoom out buttons into a vertical MAPS.ME-style pill.",
                "Made Add image use GeoCamera's own gallery and render captured or selected photos as map thumbnail pins at their coordinates.");

        addChangelogVersion(root, "1.0.131", false,
                "Replaced always-on zoning map labels with dynamic zoom-dependent label rendering.",
                "Added priority-based collision avoidance so current-location, Facing Zoning, selected, large, and centered zoning labels win over ordinary labels.",
                "Added interior polygon label points, label stickiness, screen-space UI exclusion zones, and smooth fade transitions for zoning labels.",
                "Added unit tests for zoning label priority, collision, hysteresis, stability, viewport filtering, exclusion rectangles, and interior label points.");

        addChangelogVersion(root, "1.0.130", false,
                "Made ruler mode feedback instant by replacing queued popup toasts instead of stacking delayed messages.",
                "Added map long-press pinning and updated the live stamp details to that pinned coordinate without accuracy, elevation, or bearing rows.",
                "Changed Add image so Capture Photo uses the current GPS location, while gallery photos are copied and stamped using their own embedded location metadata.");

        addChangelogVersion(root, "1.0.129", false,
                "Fixed the map control rail so the search, add-image pin, ruler, zoom, and recenter buttons no longer overlap.",
                "Added the missing zoom and add-image map controls to the landscape layout.",
                "Adjusted landscape map controls to use a compact centered rail so zoom buttons remain fully visible.");

        addChangelogVersion(root, "1.0.128", false,
                "Kept ABEARC login saved until the user signs out manually.",
                "Stopped automatic sign-out when an ABEARC token expires or is rejected.",
                "Added quiet token renewal for manual username/password sign-ins so expired tokens refresh in the background.");

        addChangelogVersion(root, "1.0.127", false,
                "Updated the map controls toward a MAPS.ME-style compact rail with zoom in, zoom out, ruler, search, recenter, and add-image pin actions.",
                "Added an add-image map button that can switch to capture or choose an image from the gallery.",
                "Removed the temporary project bookmark UI pending a different bookmark design.",
                "Changed recent searches to appear only after tapping the search input and added clear search history.");

        addChangelogVersion(root, "1.0.126", false,
                "Expanded map search to include barangay, district, zone name, coordinates, and GeoCamera QR text.",
                "Added recent map searches and bookmarked project sites in the map search dialog.",
                "Added a compass calibration warning when bearing data is unreliable.",
                "Improved ruler interaction with mode hints and long-press clear.");

        addChangelogVersion(root, "1.0.125", false,
                "Reverted the experimental tile map renderer back to the smoother bitmap renderer.",
                "Added predictive map loading that preloads farther ahead in the GPS/camera travel direction.",
                "Expanded the ruler into boundary distance, multi-point distance, and area measurement modes.");

        addChangelogVersion(root, "1.0.124", false,
                "Changed the offline zoning map base renderer from one large viewport bitmap to cached map tiles.",
                "Rendered missing map tiles in the background so pan, zoom, and rotation can reuse already drawn tiles.");

        addChangelogVersion(root, "1.0.123", false,
                "Thinned zoning boundary lines once the map is zoomed out past the 1 km scale.",
                "Kept highlighted zoning readable without letting far-zoom boundaries crowd the map.");

        addChangelogVersion(root, "1.0.122", false,
                "Increased the offline map zoom-out range so the full map can fit on screen.",
                "Kept the far zoom-out rendering on the existing background bitmap path.");

        addChangelogVersion(root, "1.0.121", false,
                "Restored the capture topbar action icons to the original top-right position.",
                "Kept the ruler distance label attached to the visible portion of the measurement line.",
                "Updated Version history with the recent map, update, ruler, and facing-zoning releases.");

        addChangelogVersion(root, "1.0.120", false,
                "Updated facing zoning while the user is continuously moving forward.",
                "Accepted recent live-movement zoning results instead of discarding them too aggressively.");

        addChangelogVersion(root, "1.0.119", false,
                "Made ruler mode take priority over GPS simulation map taps.",
                "Kept the ruler distance label visible on screen.",
                "Moved capture topbar actions away from the Android camera privacy indicator.");

        addChangelogVersion(root, "1.0.118", false,
                "Added a quiet background update check when GeoCamera opens.",
                "Only shows the startup update prompt when a newer ABEARC version is available.");

        addChangelogVersion(root, "1.0.117", false,
                "Improved map movement smoothness by deferring heavier map detail while moving.",
                "Restored map detail after movement settles.");

        addChangelogVersion(root, "1.0.116", false,
                "Made direction movement reuse the current map layer longer before refreshing.",
                "Reduced unnecessary map refreshes during simulated travel.");

        addChangelogVersion(root, "1.0.115", false,
                "Kept map rotation smooth by delaying map refresh until rotation settles.");

        addChangelogVersion(root, "1.0.114", false,
                "Reduced map refresh cost after the larger preload experiment.",
                "Refreshed the map layer only near the edge of the current bitmap.");

        addChangelogVersion(root, "1.0.113", false,
                "Expanded offline map preloading to reduce blank gray areas while travelling.",
                "Restored missing ABEARC QR login exchange support needed for release builds.");

        addChangelogVersion(root, "1.0.112", false,
                "Restored the demonstrated original QR box size from the reference capture.",
                "Kept elevation accuracy while compacting its QR field to preserve the original module size.");

        addChangelogVersion(root, "1.0.111", false,
                "Restored the original full-size image-stamp QR proportion and prevented metadata from shrinking it.");

        addChangelogVersion(root, "1.0.110", false,
                "Unified Map Search with the app's system-style modal appearance.",
                "Improved Open Location with icon actions and distinct primary and secondary text colors.");

        addChangelogVersion(root, "1.0.109", false,
                "Moved map bitmap rendering off the UI thread to restore smooth movement and rotation.",
                "Kept the previous map frame visible until its replacement is completely rendered.");

        addChangelogVersion(root, "1.0.108", false,
                "Updated the map continuously while GPS simulation controls are held.",
                "Added map-layer overscan to prevent dark edges during movement and refreshes.");

        addChangelogVersion(root, "1.0.107", false,
                "Adjusted landscape simulation joysticks to balanced quarter-screen positions.");

        addChangelogVersion(root, "1.0.106", false,
                "Moved landscape GPS simulation joysticks inward after live orientation changes.");

        addChangelogVersion(root, "1.0.105", false,
                "Smoothed current-location marker movement between live GPS updates.");

        addChangelogVersion(root, "1.0.104", false,
                "Removed dark refresh flicker by swapping fully rendered map layers in the background.");

        addChangelogVersion(root, "1.0.103", false,
                "Moved both landscape simulation joysticks closer together at screen center.");

        addChangelogVersion(root, "1.0.102", false,
                "Removed Debug Settings activation instructions from the version history.");

        addChangelogVersion(root, "1.0.101", false,
                "Centered the landscape simulation joysticks away from edge camera cutouts and map tools.",
                "Applied adaptive top-bar insets to Search, Ruler, Location, the map compass, and the map scale in both landscape orientations.");

        addChangelogVersion(root, "1.0.100", false,
                "Reserved separate landscape space for both simulation joysticks so rotation cannot overlap the Search, Ruler, or Location map controls.");

        addChangelogVersion(root, "1.0.99", false,
                "Replaced GPS simulation direction and rotation buttons with continuous touch joysticks.",
                "Made simulated movement adapt to north-up, heading-up, and manually rotated map views.",
                "Added map-tap relocation for the current simulated GPS position without making the normal zoning map pressable.");

        addChangelogVersion(root, "1.0.98", false,
                "Smoothed heading-up map rotation with frame-synced, wrap-safe interpolation between device bearing updates.");

        addChangelogVersion(root, "1.0.97", false,
                "Made the map compass clickable to restore north-up orientation without changing the map center or zoom.");

        addChangelogVersion(root, "1.0.96", false,
                "Made the Photo Viewer map action reuse the exact stamped QR payload for matching coordinates, bearing, accuracy, elevation, and elevation accuracy.");

        addChangelogVersion(root, "1.0.95", false,
                "Made stamped GeoCamera QR scans use the same styled GeoCamera or external map chooser as Photo Viewer.");

        addChangelogVersion(root, "1.0.94", false,
                "Updated the Photo Viewer map chooser to use the app's uniform rounded, theme-aware modal design.");

        addChangelogVersion(root, "1.0.93", false,
                "Automatically disabled the QR scanner after a successful scan to prevent repeated detections.");

        addChangelogVersion(root, "1.0.92", false,
                "Fixed Gallery three-dot menu text contrast in light mode and audited other menus and themed text surfaces.");

        addChangelogVersion(root, "1.0.91", false,
                "Added elevation accuracy to generated GeoCamera QR data and restored it in scanned map pin details.",
                "Made the offline zoning map an opt-in Debug Settings feature whose choice persists when Debug Settings is hidden.",
                "Routed scanned GeoCamera QR locations to external map apps while the zoning map is disabled.",
                "Added GeoCamera zoning map and external map choices to the Photo Viewer map action when the zoning map is enabled.");

        addChangelogVersion(root, "1.0.90", false,
                "Applied live GPS accuracy colors to scanned map pin address, coordinates, metadata, and zoning details.",
                "Collapsed the scanned QR metadata row when accuracy, elevation, and bearing are all unavailable.");

        addChangelogVersion(root, "1.0.89", false,
                "Removed the GeoCamera QR label from scanned map pin details.",
                "Prevented intermittent black camera output by waiting for streaming readiness, discarding stale bindings, rebinding after resume, and automatically retrying one idle camera session.");

        addChangelogVersion(root, "1.0.88", false,
                "Added capture accuracy and elevation to generated GeoCamera QR codes and restored accuracy, elevation, and bearing in scanned map pin details.");

        addChangelogVersion(root, "1.0.87", false,
                "Changed barangay and district map search results from point pins to fitted administrative boundary highlights.");

        addChangelogVersion(root, "1.0.86", false,
                "Added offline barangay and district map search with typo-tolerant closest-name matching and pins placed inside the matched administrative area.");

        addChangelogVersion(root, "1.0.85", false,
                "Added hidden capture-date simulation while preserving the phone's current time.",
                "Added camera bearing to generated photo QR codes and opened scanned GeoCamera QR locations as directional pins on the offline map.",
                "Added map coordinate and QR search with pinned address, bearing, and zoning details.",
                "Updated live details and map following for every coordinate change, with smooth center animation and zoom that retains location follow until the map is panned.");

        addChangelogVersion(root, "1.0.84", false,
                "Prepared the signed release build containing the hidden Debug Settings and opt-in GPS simulation controls.");

        addChangelogVersion(root, "1.0.83", false,
                "Disabled and hid GPS simulation controls by default so the camera uses live GPS and orientation sensors.",
                "Added Debug Settings switches for GPS simulation controls and for disabling and hiding Debug Settings.");

        addChangelogVersion(root, "1.0.82", false,
                "Changed the map location/compass button to recenter at a 50-metre scale in either map orientation mode.",
                "Added a ruler mode that measures from the current location to the nearest boundary point of a tapped zoning polygon and draws the labelled distance line.");

        addChangelogVersion(root, "1.0.81", false,
                "Changed the live Facing Zoning fallback to show Utilities, Transportation, and Services Zone when the camera direction remains within the road instead of showing Detecting.");

        addChangelogVersion(root, "1.0.80", false,
                "Removed the duplicate Facing Zoning text from the map highlight while retaining the highlighted polygon and its existing zoning label.");

        addChangelogVersion(root, "1.0.79", false,
                "Simplified Facing Zoning to follow the stable camera bearing directly while the user is inside the road zone, without road-axis or perpendicular-angle gating.",
                "Limited facing-zone detection to the first non-road zoning polygon within 20 metres beyond the road boundary.");

        addChangelogVersion(root, "1.0.78", false,
                "Fixed Facing Zoning remaining on Detecting by using the first road-boundary exit along the facing direction.",
                "Stabilized portrait and landscape switching with a narrower activation range and a 500-millisecond hold requirement.",
                "Added simultaneous two-finger map rotation and pinch zoom with rotation-aware panning, zoom focus, caching, and viewport restoration.");

        addChangelogVersion(root, "1.0.77", false,
                "Updated live address and zoning details at one-metre movement intervals and synchronized simulated address details with simulated coordinates.",
                "Stopped retaining Facing Zoning after the current location leaves the mapped road polygon.");

        addChangelogVersion(root, "1.0.76", false,
                "Made the exact center-facing ray select the zoning directly beside the road, with offset-ray voting used only when the center ray finds no zoning polygon.");

        addChangelogVersion(root, "1.0.75", false,
                "Fixed Directional Zoning skipping thin facing zones by tracing exact polygon boundaries instead of sampling points at two-metre intervals.");

        addChangelogVersion(root, "1.0.74", false,
                "Made simulated GPS zoning update continuously through an isolated latest-result scheduler while retaining the production Directional Zoning detector.");

        addChangelogVersion(root, "1.0.73", false,
                "Fixed simulated GPS zoning lookups by coalescing rapid control presses and accepting the latest valid test result without the live-GPS timeout.");

        addChangelogVersion(root, "1.0.72", false,
                "Added debug-only GPS movement and bearing rotation controls for Directional Zoning testing.",
                "Added a Directional Zoning test guide with detector conditions, thresholds, and expected statuses.",
                "Prevented simulated coordinates from being used for photo capture.");

        addChangelogVersion(root, "1.0.71", false,
                "Restored the compact geo-link QR payload for the larger, clearer saved-image QR appearance.",
                "Simplified the live road overlay to show only Facing Zoning while Directional Zoning is enabled.",
                "Improved side-of-road facing detection with a wider activation window, faster aiming refresh, and majority-ray gap handling.");

        addChangelogVersion(root, "1.0.70", false,
                "Added a zoom-responsive metric scale bar to the offline zoning map.");

        addChangelogVersion(root, "1.0.69", false,
                "Fixed blank map wedges in heading-up mode by expanding cached map and zoning-query coverage to the screen diagonal.");

        addChangelogVersion(root, "1.0.68", false,
                "Fixed heading-up map redraws so rotation updates immediately without requiring zoom.",
                "Refined the location button, map compass, compass mode icon, and camera icon designs.");

        addChangelogVersion(root, "1.0.67", false,
                "Restored the original per-polygon zoning map labels.",
                "Corrected heading-up facing graphics, compass alignment, and live map rotation updates.");

        addChangelogVersion(root, "1.0.66", false,
                "Kept the smoothed bearing active during fast turns and steep downward camera angles while excluding unstable headings from zoning detection.",
                "Added working north-up and heading-up map modes with a live rotating compass control.",
                "Improved offline map responsiveness with cached overview rendering and simplified zoomed-out geometry.");

        addChangelogVersion(root, "1.0.65", false,
                "Aligned the camera/map header control with Settings and enlarged the camera icon.");

        addChangelogVersion(root, "1.0.64", false,
                "Added an interactive offline zoning map to the capture screen using the bundled Davao City zoning database.",
                "Added pan, zoom, recenter, zoning labels, current-location accuracy, corrected camera direction, and facing-zone highlighting.",
                "Improved Directional Zoning stability, road-axis confidence, stale-result handling, and capture metadata consistency.");

        addChangelogVersion(root, "1.0.63", false,
                "Added auto-zoom and scan-line animation to Scan QR sign in to ABEARC.");

        addChangelogVersion(root, "1.0.62", false,
                "Added QR scanner auto-zoom after repeated missed scan frames.",
                "Added an animated scan line to the QR scanner frame.");

        addChangelogVersion(root, "1.0.61", false,
                "Made Directional Zoning status visible while standing in Utilities, Transportation, and Services Zone.",
                "Started facing-zone checks from the best available camera bearing during live field testing.");

        addChangelogVersion(root, "1.0.60", false,
                "Restored the UTSZ label in Settings zoning classifications.");

        addChangelogVersion(root, "1.0.59", false,
                "Restored the compact QR map-link design used by previous captures.",
                "Kept Directional Zoning and full zoning names in the live display, stamp, and image metadata.");

        addChangelogVersion(root, "1.0.58", false,
                "Added Directional Zoning to detect the facing property zone when standing on a road.",
                "Added full-name zoning formatting so transportation zoning is not shown as an abbreviation.",
                "Matched the saved image stamp, QR contents, and image metadata zoning text.");

        addChangelogVersion(root, "1.0.53", false,
                "Improved grid gallery gesture direction detection so vertical swipes scroll and horizontal swipes select.",
                "Made reverse slide-select undo only photos changed by the current drag.",
                "Reduced selection overlay after-image during autoscroll.");

        addChangelogVersion(root, "1.0.52", false,
                "Smoothed gallery edge autoscroll during long-press multi-select.");

        addChangelogVersion(root, "1.0.51", false,
                "Changed grid gallery slide-select to paint selected or deselected based on the first touched photo.",
                "Allowed slide-select to begin immediately while photos are already selected.");

        addChangelogVersion(root, "1.0.50", false,
                "Made grid gallery slide-select activate faster after a short hold.",
                "Added confirmation before sending selected gallery photos to ABEARC.");

        addChangelogVersion(root, "1.0.49", false,
                "Added top and bottom edge autoscroll while long-press dragging to select multiple gallery photos.");

        addChangelogVersion(root, "1.0.48", false,
                "Polished grid gallery multi-select so long-press drag selects photos while normal swipes keep scrolling.");

        addChangelogVersion(root, "1.0.47", false,
                "Styled the gallery All and Deselect selection action in blue and kept Deselect on one line.");

        addChangelogVersion(root, "1.0.46", false,
                "Fixed grid gallery tap-slide selection so move events are detected while scrolling remains enabled.");

        addChangelogVersion(root, "1.0.45", false,
                "Changed the grid gallery All action to Deselect after all photos are selected.",
                "Kept vertical gallery scrolling available while photos are selected.",
                "Adjusted tap-slide selection to avoid fighting normal up and down scrolling.");

        addChangelogVersion(root, "1.0.44", false,
                "Removed Open Grid Gallery from the image preview More menu.",
                "Added full-width group headers in the grid gallery Group by view.",
                "Changed selected grid More options to Copy to Category, Move to Category, and Send to ABEARC.",
                "Improved tap and swipe multi-select in the grid gallery.");

        addChangelogVersion(root, "1.0.43", false,
                "Cleaned up the grid gallery header with icon-only Back, Grid, More, and Sync actions.",
                "Added grid gallery More options for Select, Select by group, and Group by.",
                "Restored slide multi-select across gallery thumbnails while in selection mode.");

        addChangelogVersion(root, "1.0.42", false,
                "Made the gallery grid behave more like Samsung Gallery with a Pictures header and bottom selection actions.",
                "Added multi-photo Share and Delete actions from grid selection mode.");

        addChangelogVersion(root, "1.0.41", false,
                "Removed the redundant grid button from the photo preview top bar.");

        addChangelogVersion(root, "1.0.40", false,
                "Changed the capture-screen gallery thumbnail to open the grid gallery first.",
                "Photo preview Back now returns to the grid gallery, while grid Back returns to the camera.");

        addChangelogVersion(root, "1.0.39", false,
                "Polished the grid gallery with square Samsung-style thumbnails and a darker photo-viewer layout.",
                "Made multi-select taps more reliable by removing drag-select touch handling that could interfere with taps.");

        addChangelogVersion(root, "1.0.38", false,
                "Moved the photo viewer grid toggle to the top bar.",
                "Placed the layout toggle between Back and More, and removed the extra bottom grid button.");

        addChangelogVersion(root, "1.0.37", false,
                "Added direct access to the grid gallery from the photo viewer.",
                "Added a bottom grid icon and an Open Grid Gallery option in the three-dot menu.");

        addChangelogVersion(root, "1.0.36", false,
                "Made the Gallery Grid control visible on narrow screens.",
                "Split the gallery header into title and action rows so Refresh, Grid, Select, and Folder are all reachable.");

        addChangelogVersion(root, "1.0.35", false,
                "Added drag-select support in the gallery grid.",
                "After entering multi-select, slide across thumbnails to quickly add photos to the selection.");

        addChangelogVersion(root, "1.0.34", false,
                "Added interactive gallery grid density controls.",
                "Added pinch in/out support to change gallery thumbnails from 2 to 6 columns.",
                "Added a Grid button and renamed selected ABEARC upload action to Sync.");

        addChangelogVersion(root, "1.0.33", false,
                "Show the ABEARC signed-in account name in Settings.",
                "Hide Check for Update until the app is linked to an ABEARC account.",
                "Renamed Check for App Update to Check for Update.");

        addChangelogVersion(root, "1.0.32", false,
                "Unified GeoCamera AlertDialog popups with rounded system-surface backgrounds and app-colored actions.",
                "Applied the shared dialog styling to ABEARC, gallery, settings, photo details, update, and zoning dialogs.",
                "Kept custom camera overlays and bottom category pickers in their existing native app style.");

        addChangelogVersion(root, "1.0.31", false,
                "Moved Check for App Update to the About section under ABEDGeoCam.",
                "Updated the ABEARC sign-in modal so all actions stay inside the styled app panel.",
                "Matched the ABEARC sign-in modal colors to the app's light and dark system UI.");

        addChangelogVersion(root, "1.0.30", false,
                "Updated the ABEARC sign-in UI to match the app's dark rounded settings style.",
                "Added corner-only QR scan frames for ABEARC QR login and camera QR scanning.",
                "Fixed ABEARC QR login by exchanging mobile QR tokens from the web system.",
                "Updated the app version so ABEARC update install detects this APK as newer.");

        addChangelogVersion(root, "1.0.22", false,
                "Added system-based light/dark mode support.",
                "Fixed unreadable black text on dark backgrounds in Image Details, Zoning Details, Settings, category selectors, and text input dialogs.",
                "Replaced unsafe hard-coded text colors with theme-aware color resources.");

        addChangelogVersion(root, "1.0.21", false,
                "Optimized APK size by storing the zoning database as a compressed asset.",
                "Added first-launch decompression/copy of the zoning database to internal storage.",
                "Preserved original zoning geometry to maintain zoning lookup accuracy.",
                "Renamed gallery actions from folder wording to category wording.",
                "Added category selector for Copy to Category and Move to Category.",
                "Preserved MediaStore visibility and metadata during category copy/move actions.",
                "Improved gallery thumbnail strip scrolling so the main preview updates continuously while swiping.",
                "Fixed delayed preview update when fast-swiping the bottom thumbnails.",
                "Stabilized thumbnail strip centering so selected thumbnails do not pull the strip off-center during swipes.",
                "Reduced gallery main-image flicker and removed low-resolution interim preview loading.",
                "Tuned gallery thumbnail strip sizing, spacing, and rounded selected-thumbnail shape to more closely match the reference gallery flow.");

        addChangelogVersion(root, "1.0.20", false,
                "Added a camera-style QR scan result banner with clickable link, expanded result panel, Open link, Copy, and Share actions.",
                "Tuned the QR scan result banner and expanded panel sizing to better match the native camera reference layout.",
                "Improved the saved QR stamp center seal by drawing the official high-resolution Lungsod ng Dabaw logo unscaled for sharper output.",
                "Added offline barangay and district lookup using CPDO barangay boundary GIS data.",
                "Updated save directory to DCIM/ABED/District/Barangay/Category/Date.",
                "Added Address to the live overlay and saved stamp, and replaced separate Latitude/Longitude lines with Coordinates.",
                "Updated in-app gallery discovery to include nested ABED directory paths.",
                "Rounded gallery delete/details dialogs, the gallery overflow menu, and the live capture thumbnail presentation.");

        addChangelogVersion(root, "1.0.19", false,
                "Added offline barangay and district lookup using CPDO barangay boundary GIS data.",
                "Updated save directory to DCIM/ABED/District/Barangay/Category/Date.",
                "Added Address to the live overlay and saved stamp, and replaced separate Latitude/Longitude lines with Coordinates.",
                "Updated in-app gallery discovery to include nested ABED directory paths.");

        addChangelogVersion(root, "1.0.18", false,
                "Removed the separate dark circular backgrounds from Flash and Settings in the capture header.",
                "Kept Flash and Settings as equal-size transparent buttons in one right-aligned horizontal row.",
                "Preserved drawable-only rotation so the icon drawings remain upright without rotating the button containers.");

        addChangelogVersion(root, "1.0.17", false,
                "Fixed Flash and Settings visibility inside the landscape side header.",
                "Stacked the header icons only when the header is on the side edge so neither icon is clipped.",
                "Kept drawable-only icon rotation for upright Flash and Settings icons.");

        addChangelogVersion(root, "1.0.16", false,
                "Kept the Flash and Settings action row fixed in the header instead of reflowing it by orientation.",
                "Rotated only the Flash and Settings icon contents for landscape readability.",
                "Made capture orientation switching less sensitive with a 65-degree stable threshold.");

        addChangelogVersion(root, "1.0.15", false,
                "Restored the capture header to the physical phone-top/cutout edge in landscape.",
                "Kept Flash and Settings inside that physical-edge header while rotating their icon contents upright.",
                "Kept the portrait coordinates banner left-aligned.");

        addChangelogVersion(root, "1.0.14", false,
                "Kept Flash and Settings fixed in the portrait top-right header position across landscape rotations.",
                "Rotated only the Flash and Settings icon contents so they remain upright in landscape.",
                "Anchored the portrait coordinates banner to the left instead of centering it.");

        addChangelogVersion(root, "1.0.13", false,
                "Reduced the capture header to a compact 26 dp black strip.",
                "Kept the header on the display-cutout edge in landscape instead of the rotated preview top.",
                "Redrew the Flash Off icon with a clear lightning bolt and diagonal slash.");

        addChangelogVersion(root, "1.0.12", false,
                "Moved the compact black capture header into an independent physical-screen overlay.",
                "Kept Flash and Settings inside the fixed top header in every orientation.",
                "Applied display-cutout spacing directly to the header and kept the location banner below it.");

        addChangelogVersion(root, "1.0.11", false,
                "Kept the black capture header fixed at the physical top in every device orientation.",
                "Reduced the header to a compact height while retaining display-cutout protection.",
                "Kept Flash and Settings inside the header without reflowing the other capture controls.");

        addChangelogVersion(root, "1.0.10", false,
                "Matched zoning legend colors and patterns to the supplied official legend image.",
                "Added dotted Residential-3 and marine-buffer symbols plus the outlined mangrove symbol.",
                "Reorganized Zoning Details into the reference legend categories and sorting order.");

        addChangelogVersion(root, "1.0.9", false,
                "Kept capture controls fixed in the normal portrait layout during reverse portrait.",
                "Preserved upright saved images, stamps, QR codes, EXIF data, and thumbnails for upside-down captures.",
                "Added a cutout-safe black capture header containing Settings and Flash controls.",
                "Added Flash Off, Auto, and On modes, with Flash Off as the default.",
                "Preserved the established left/right landscape control anchoring.");

        addChangelogVersion(root, "1.0.8", false,
                "Made the Version item in App Details clickable.",
                "Added this Version history page using the existing Settings UI style.",
                "Included the application changelog inside App Details.");

        addChangelogVersion(root, "1.0.7", false,
                "Restored the original legacy GeoCamera launcher icon resources.",
                "Retained the Gallery map, Gallery delete, and zoning fixes from previous releases.");

        addChangelogVersion(root, "1.0.6", false,
                "Fixed Gallery map actions by recovering coordinates from the saved image description when GPS EXIF tags are unavailable.",
                "Fixed Gallery deletion for MediaStore photos requiring Android system authorization.",
                "Corrected Gallery discovery to use the current /DCIM/ABED/ folder instead of the legacy DAR folder name.");

        addChangelogVersion(root, "1.0.5", false,
                "Added an adaptive launcher icon for modern Android versions.",
                "Retained the existing launcher icon size and legacy density icons for older Android versions.");

        addChangelogVersion(root, "1.0.4", false,
                "Fixed zoning database installation so invalid or stale local copies are replaced and validated automatically.",
                "Packaged the offline zoning database uncompressed to prevent first-lookup extraction failures.",
                "Fixed Android cursor-window failures by reading large zoning geometries in bounded chunks.",
                "Added a normal bounding-box fallback for devices where SQLite RTree is unavailable.",
                "Restored local signed release APK generation using the existing GeoCamera release key.");

        addChangelogVersion(root, "1.0.3", false,
                "Refined Settings UI to use cleaner main list rows.",
                "Moved save category selection into a separate One UI-style radio-card selector.",
                "Removed unnecessary chevrons from Settings rows.",
                "Renamed Add Folder to Add Category.",
                "Removed unnecessary helper text under Zoning Details and Reset Settings.",
                "Updated visible app version format to show only 1.0.3.",
                "Rebuilt zoning boundaries from the official 2019-2028 zoning shapefile without simplification.",
                "Added full-precision geometry storage and RTree candidate indexing for exact zoning lookup.",
                "Added separate coordinate and elevation accuracy coloring.",
                "Zoning reliability color now follows coordinate accuracy because zoning is based on latitude and longitude.",
                "Bearing is now colored green when available.",
                "Replaced the capture-screen category modal with a compact One UI-style save category selector.",
                "Moved zoning data source information from Zoning Details to App Details.",
                "Added Zoning Data Source information for CLUP (2019-2028) and the City Planning and Development Office.",
                "Updated Developed by text to include ABED and CAgrO abbreviations.",
                "Renamed the built-in DEFAULT save category to General and added automatic migration.",
                "Updated the photo-saved confirmation to include the selected category path.");
    }

    private void addChangelogVersion(
            LinearLayout root, String version, boolean current, String... changes) {
        addSectionTitle(root, current ? version + " (Current)" : version);
        LinearLayout card = addDialogCard(root);
        for (int i = 0; i < changes.length; i++) {
            TextView entry = new TextView(this);
            entry.setText("\u2022 " + changes[i]);
            entry.setTextColor(themePrimaryTextColor());
            entry.setTextSize(16f);
            entry.setLineSpacing(0f, 1.12f);
            entry.setPadding(dp(4), dp(14), dp(4), dp(14));
            card.addView(entry);
            if (i < changes.length - 1) addDivider(card);
        }
    }

    private void addRadioRow(LinearLayout card, String label, boolean checked, Runnable action) {
        LinearLayout row = settingsRow();
        RadioButton radio = new RadioButton(this);
        radio.setChecked(checked);
        radio.setClickable(false);
        row.addView(radio, new LinearLayout.LayoutParams(dp(52), dp(48)));
        TextView text = new TextView(this);
        text.setText(label);
        text.setTextColor(themePrimaryTextColor());
        text.setTextSize(18f);
        row.addView(text, new LinearLayout.LayoutParams(
                0, LinearLayout.LayoutParams.WRAP_CONTENT, 1f));
        row.setClickable(true);
        row.setOnClickListener(v -> action.run());
        card.addView(row);
    }

    private void addActionRow(LinearLayout card, String label, Runnable action) {
        TextView row = new TextView(this);
        row.setText(label);
        row.setTextColor(themeAccentColor());
        row.setTextSize(18f);
        row.setGravity(Gravity.CENTER_VERTICAL);
        row.setPadding(dp(4), dp(16), dp(4), dp(16));
        row.setClickable(true);
        row.setOnClickListener(v -> action.run());
        card.addView(row);
    }

    private LinearLayout addDetailRow(LinearLayout card, String title, String detail) {
        LinearLayout text = rowText(title, detail);
        text.setPadding(dp(4), dp(16), dp(4), dp(16));
        card.addView(text);
        return text;
    }

    private void confirmRemoveCategory(String folder) {
        DialogUi.show(new AlertDialog.Builder(this)
                .setTitle("Remove category?")
                .setMessage("Existing photos and storage folders will not be deleted.")
                .setPositiveButton("Remove", (dialog, which) -> {
                    FolderPreferences.removeFolder(prefs, folder);
                    recreate();
                })
                .setNegativeButton("Cancel", null)
                .create());
    }

    private void addSectionTitle(LinearLayout root, String text) {
        addSectionTitle(root, text, dp(20));
    }

    private void addMainSectionTitle(LinearLayout root, String text, boolean photosHeader) {
        addSectionTitle(root, text, dp(photosHeader ? 20 : 8));
    }

    private void addSectionTitle(LinearLayout root, String text, int topMargin) {
        TextView title = new TextView(this);
        title.setText(text);
        title.setTextColor(themeSecondaryTextColor());
        title.setTextSize(15f);
        title.setTypeface(android.graphics.Typeface.DEFAULT_BOLD);
        LinearLayout.LayoutParams lp = new LinearLayout.LayoutParams(
                LinearLayout.LayoutParams.MATCH_PARENT,
                LinearLayout.LayoutParams.WRAP_CONTENT);
        lp.setMargins(dp(20), topMargin, 0, dp(8));
        root.addView(title, lp);
    }

    private LinearLayout addMainRowGroup(LinearLayout root) {
        LinearLayout rows = new LinearLayout(this);
        rows.setOrientation(LinearLayout.VERTICAL);
        rows.setBackgroundResource(R.drawable.settings_card_bg);
        rows.setPadding(dp(20), dp(6), dp(20), dp(6));
        LinearLayout.LayoutParams lp = new LinearLayout.LayoutParams(
                LinearLayout.LayoutParams.MATCH_PARENT,
                LinearLayout.LayoutParams.WRAP_CONTENT);
        lp.setMargins(0, 0, 0, dp(10));
        root.addView(rows, lp);
        return rows;
    }

    private void addDialogSectionTitle(LinearLayout root, String text) {
        TextView title = new TextView(this);
        title.setText(text);
        title.setTextColor(themeSecondaryTextColor());
        title.setTextSize(15f);
        title.setTypeface(android.graphics.Typeface.DEFAULT_BOLD);
        LinearLayout.LayoutParams lp = new LinearLayout.LayoutParams(
                LinearLayout.LayoutParams.MATCH_PARENT,
                LinearLayout.LayoutParams.WRAP_CONTENT);
        lp.setMargins(dp(18), dp(14), 0, dp(8));
        root.addView(title, lp);
    }

    private LinearLayout addDialogCard(LinearLayout root) {
        LinearLayout card = new LinearLayout(this);
        card.setOrientation(LinearLayout.VERTICAL);
        card.setBackgroundResource(R.drawable.settings_card_bg);
        card.setPadding(dp(18), dp(4), dp(18), dp(4));
        root.addView(card, new LinearLayout.LayoutParams(
                LinearLayout.LayoutParams.MATCH_PARENT,
                LinearLayout.LayoutParams.WRAP_CONTENT));
        return card;
    }

    private void addSwitchRow(LinearLayout card, String title, String subtitle, String key, boolean defaultValue) {
        LinearLayout row = settingsRow();
        row.setClickable(true);
        LinearLayout textBox = rowText(title, subtitle);
        row.addView(textBox, new LinearLayout.LayoutParams(0, LinearLayout.LayoutParams.WRAP_CONTENT, 1f));
        Switch sw = new Switch(this);
        sw.setChecked(prefs.getBoolean(key, defaultValue));
        sw.setOnCheckedChangeListener((buttonView, isChecked) -> prefs.edit().putBoolean(key, isChecked).apply());
        row.addView(sw);
        row.setOnClickListener(v -> sw.setChecked(!sw.isChecked()));
        card.addView(row);
    }

    private void addClickableRow(LinearLayout card, String title, String subtitle, View.OnClickListener listener) {
        LinearLayout row = settingsRow();
        row.setClickable(true);
        row.setOnClickListener(listener);
        LinearLayout textBox = rowText(title, subtitle);
        row.addView(textBox, new LinearLayout.LayoutParams(0, LinearLayout.LayoutParams.WRAP_CONTENT, 1f));
        card.addView(row);
        if ("Press Volume buttons to".equals(title)) volumeValue = (TextView) textBox.getChildAt(1);
    }

    private void addAppDetailsRow(LinearLayout card, View.OnClickListener listener) {
        LinearLayout row = settingsRow();
        row.setClickable(true);
        row.setOnClickListener(listener);

        ImageView icon = new ImageView(this);
        icon.setImageResource(R.mipmap.ic_launcher);
        icon.setScaleType(ImageView.ScaleType.FIT_CENTER);
        LinearLayout.LayoutParams iconLp = new LinearLayout.LayoutParams(dp(46), dp(46));
        iconLp.setMargins(0, 0, dp(14), 0);
        row.addView(icon, iconLp);

        LinearLayout textBox = rowText("ABEDGeoCam", appVersion());
        row.addView(textBox, new LinearLayout.LayoutParams(
                0, LinearLayout.LayoutParams.WRAP_CONTENT, 1f));
        card.addView(row);
    }

    private LinearLayout settingsRow() {
        LinearLayout row = new LinearLayout(this);
        row.setOrientation(LinearLayout.HORIZONTAL);
        row.setGravity(Gravity.CENTER_VERTICAL);
        row.setPadding(0, dp(14), 0, dp(14));
        return row;
    }

    private LinearLayout rowText(String title, String subtitle) {
        LinearLayout textBox = new LinearLayout(this);
        textBox.setOrientation(LinearLayout.VERTICAL);
        TextView main = new TextView(this);
        main.setText(title);
        main.setTextColor(themePrimaryTextColor());
        main.setTextSize(18f);
        textBox.addView(main);
        if (subtitle != null && !subtitle.trim().isEmpty()) {
            TextView sub = new TextView(this);
            sub.setText(subtitle);
            sub.setTextColor(themeAccentColor());
            sub.setTextSize(14f);
            sub.setPadding(0, dp(3), 0, 0);
            textBox.addView(sub);
        }
        return textBox;
    }

    private void addDivider(LinearLayout card) {
        View line = new View(this);
        line.setBackgroundColor(themeDividerColor());
        card.addView(line, new LinearLayout.LayoutParams(
                LinearLayout.LayoutParams.MATCH_PARENT, Math.max(1, dp(1))));
    }

    private void addIndentedDivider(LinearLayout card, int startMargin) {
        View line = new View(this);
        line.setBackgroundColor(themeDividerColor());
        LinearLayout.LayoutParams lp = new LinearLayout.LayoutParams(
                LinearLayout.LayoutParams.MATCH_PARENT, Math.max(1, dp(1)));
        lp.setMargins(startMargin, 0, 0, 0);
        card.addView(line, lp);
    }

    private String getVolumeButtonAction() {
        String action = prefs.getString(PREF_VOLUME_BUTTON_ACTION, VOLUME_ACTION_TAKE_PICTURE);
        if (VOLUME_ACTION_ZOOM.equals(action) || VOLUME_ACTION_SOUND.equals(action) || VOLUME_ACTION_TAKE_PICTURE.equals(action)) return action;
        return VOLUME_ACTION_TAKE_PICTURE;
    }

    private String volumeActionLabel(String action) {
        if (VOLUME_ACTION_ZOOM.equals(action)) return "Zoom in or out";
        if (VOLUME_ACTION_SOUND.equals(action)) return "Sound volume";
        return "Take picture";
    }

    private void showVolumeActionPicker() {
        String[] labels = new String[]{"Take picture", "Zoom in or out", "Sound volume"};
        String[] values = new String[]{VOLUME_ACTION_TAKE_PICTURE, VOLUME_ACTION_ZOOM, VOLUME_ACTION_SOUND};
        int checked = 0;
        String current = getVolumeButtonAction();
        for (int i = 0; i < values.length; i++) if (values[i].equals(current)) checked = i;
        DialogUi.show(new AlertDialog.Builder(this)
                .setTitle("Press Volume buttons to")
                .setSingleChoiceItems(labels, checked, (dialog, which) -> {
                    prefs.edit()
                            .putString(PREF_VOLUME_BUTTON_ACTION, values[which])
                            .putBoolean(PREF_VOLUME_TAKE_PICTURE, VOLUME_ACTION_TAKE_PICTURE.equals(values[which]))
                            .apply();
                    if (volumeValue != null) volumeValue.setText(volumeActionLabel(values[which]));
                    dialog.dismiss();
                })
                .create());
    }

    private void confirmReset() {
        DialogUi.show(new AlertDialog.Builder(this)
                .setTitle("Reset settings?")
                .setMessage("This will restore camera settings to their defaults.")
                .setPositiveButton("Reset", (dialog, which) -> {
                    prefs.edit()
                            .putBoolean(PREF_RAW_IMAGE, false)
                            .putBoolean(GeoUtils.PREF_DIRECTIONAL_ZONING, true)
                            .putBoolean(PREF_VOLUME_TAKE_PICTURE, true)
                            .putString(PREF_VOLUME_BUTTON_ACTION, VOLUME_ACTION_TAKE_PICTURE)
                            .apply();
                    FolderPreferences.reset(prefs);
                    recreate();
                    Toast.makeText(this, "Settings reset.", Toast.LENGTH_SHORT).show();
                })
                .setNegativeButton("Cancel", null)
                .create());
    }

    private void showAppDetails() {
        String message = "Version:\n" + appVersion() + "\n\n" +
                "Developed by:\n" +
                "Agricultural and Biosystems Engineering Division\n" +
                "City Agriculturist's Office\n" +
                "City Government of Davao\n\n" +
                "Administrative Boundary Data Source:\n" +
                "City Planning and Development Office (CPDO), City Government of Davao\n\n" +
                "Boundary Layer:\n" +
                "Barangay Boundary with Administrative District\n\n" +
                "About:\n" +
                "ABEDGeoCam is developed for geotagging and documenting agricultural production areas, agricultural machineries, agricultural infrastructure, irrigation systems, and other agricultural related field activities in Davao City.";
        DialogUi.show(new AlertDialog.Builder(this)
                .setTitle("ABEDGeoCam")
                .setMessage(message)
                .setPositiveButton("OK", null)
                .create());
    }

    private String appVersion() {
        try {
            PackageInfo info = getPackageManager().getPackageInfo(getPackageName(), 0);
            return info.versionName;
        } catch (Exception ignored) {
            return "Unknown";
        }
    }

    private void showZoningDetails() {
        ScrollView scroll = new ScrollView(this);
        LinearLayout list = new LinearLayout(this);
        list.setOrientation(LinearLayout.VERTICAL);
        list.setPadding(dp(18), dp(10), dp(18), dp(10));
        scroll.addView(list);
        populateZoningRows(list);
        DialogUi.show(new AlertDialog.Builder(this)
                .setTitle("Zoning Classifications")
                .setView(scroll)
                .setPositiveButton("OK", null)
                .create());
    }

    private void populateZoningRows(LinearLayout list) {
        addLegendSectionTitle(list, "Agricultural Zone");
        addZoneLegendRow(list, "PtA-SZ", "Protected Agricultural Sub-Zone");
        addZoneLegendRow(list, "PdA-SZ", "Production Agricultural Sub-Zone");

        addLegendSectionTitle(list, "Forest and Forestland Zone");
        addZoneLegendRow(list, "PtF-SZ", "Protection Forest Sub-Zone");
        addZoneLegendRow(list, "PdF-SZ", "Production Forest Sub-Zone");
        addZoneLegendRow(list, "CWZ", "Critical Watershed Zone");

        addLegendSectionTitle(list, "Urban Use Zone");
        addZoneLegendRow(list, "R-1", "Residential-1 Zone");
        addZoneLegendRow(list, "R-3", "Residential-3 Zone");
        addZoneLegendRow(list, "SHZ", "Socialized Housing Zone");
        addZoneLegendRow(list, "C-1", "Commercial-1 Zone");
        addZoneLegendRow(list, "C-2", "Commercial-2 Zone");
        addZoneLegendRow(list, "C-3", "Commercial-3 Zone");
        addZoneLegendRow(list, "I-1", "Industrial-1 Zone");
        addZoneLegendRow(list, "I-2", "Industrial-2 Zone");
        addZoneLegendRow(list, "I-3", "Industrial-3 Zone");
        addZoneLegendRow(list, "AgIZ", "Agri-Industrial Zone");
        addZoneLegendRow(list, "InsZ", "Institutional Zone");
        addZoneLegendRow(list, "SInsZ", "Special Institutional Zone");
        addZoneLegendRow(list, "PRZ", "Parks and Recreation Zone");
        addZoneLegendRow(list, "WMZ",
                "Waste Management, Treatment, Utilization, Disposal Zone");
        addZoneLegendRow(list, "C/MPZ", "Cemetery/Memorial Park Zone");
        addZoneLegendRow(list, "OS/EZ", "Open Space/Easement Zone");
        addZoneLegendRow(list, "B/GZ", "Buffer/Greenbelt Zone");
        addZoneLegendRow(list, "UEESZ", "Urban Ecological Enhancement Zone");
        addZoneLegendRow(list, "UTSZ", "Utilities, Transportation, and Services Zone");
        addZoneLegendRow(list, "TDZ", "Tourism Development Zone");

        addLegendSectionTitle(list, "MUNICIPAL WATERS ZONE");
        addLegendSubsectionTitle(list, "Protection Water Sub-Zone");
        addZoneLegendRow(list, "", "Marine Protected Area Sub-Zone");
        addZoneLegendRow(list, "", "Marine Protected Area Buffer Sub-Zone");
        addZoneLegendRow(list, "Mn-SZ", "Mangrove Sub-Zone");
        addZoneLegendRow(list, "RCL-SZ", "Rivers, Creeks, and Lakes Sub-Zone");
        addZoneLegendRow(list, "WL-SZ", "Wetlands Sub-Zone");

        addLegendSubsectionTitle(list, "Production Water Sub-Zone");
        addZoneLegendRow(list, "Aq-SZ", "Aquaculture Sub-Zone");
        addZoneLegendRow(list, "", "Municipal Fishing Sub-Zone");
    }

    private void addLegendSectionTitle(LinearLayout list, String title) {
        TextView tv = new TextView(this);
        tv.setText(title);
        tv.setTextColor(themePrimaryTextColor());
        tv.setTextSize(15f);
        tv.setTypeface(android.graphics.Typeface.DEFAULT_BOLD);
        tv.setPadding(0, dp(14), 0, dp(6));
        list.addView(tv);
    }

    private void addLegendSubsectionTitle(LinearLayout list, String title) {
        TextView tv = new TextView(this);
        tv.setText(title);
        tv.setTextColor(themePrimaryTextColor());
        tv.setTextSize(14f);
        tv.setTypeface(android.graphics.Typeface.DEFAULT_BOLD);
        tv.setPadding(0, dp(12), 0, dp(4));
        list.addView(tv);
    }

    private void addZoneLegendRow(LinearLayout list, String code, String name) {
        LinearLayout row = new LinearLayout(this);
        row.setOrientation(LinearLayout.HORIZONTAL);
        row.setGravity(Gravity.CENTER_VERTICAL);
        row.setPadding(0, dp(8), 0, dp(8));
        row.setClickable(true);
        row.setOnClickListener(v -> showZoneDetail(code, name));
        TextView box = new TextView(this);
        LinearLayout.LayoutParams boxLp = new LinearLayout.LayoutParams(dp(22), dp(22));
        boxLp.setMargins(0, dp(2), dp(12), 0);
        box.setLayoutParams(boxLp);
        box.setBackground(GeoUtils.zoningLegendDrawable(name));
        TextView text = new TextView(this);
        String label = (code == null || code.trim().isEmpty()) ? name : (code + " - " + name);
        text.setText(label);
        text.setTextColor(themePrimaryTextColor());
        text.setTextSize(14f);
        text.setLayoutParams(new LinearLayout.LayoutParams(0, LinearLayout.LayoutParams.WRAP_CONTENT, 1f));
        row.addView(box);
        row.addView(text);
        list.addView(row);
    }

    private void showZoneDetail(String code, String name) {
        String title = (code == null || code.trim().isEmpty()) ? name : (code + " - " + name);
        AlertDialog dialog = new AlertDialog.Builder(this)
                .setTitle(title)
                .setMessage(zoneDefinition(name))
                .setPositiveButton("OK", null)
                .create();
        DialogUi.show(dialog);
    }

    private void applyRoundedDialogBackground(AlertDialog dialog) {
        DialogUi.apply(dialog);
    }

    private int themeBackgroundColor() {
        return ContextCompat.getColor(this, R.color.colorAppBackground);
    }

    private int themePrimaryTextColor() {
        return ContextCompat.getColor(this, R.color.colorTextPrimary);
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

    private String zoneDefinition(String zone) {
        if (zone == null) return "Location is outside the loaded zoning data or classification is unavailable.";
        String z = zone.trim().toLowerCase(Locale.US).replace("\u2013", "-").replace("\u2014", "-");
        if (z.contains("agri-industrial")) return "Areas intended for agriculture-related industries such as processing, packing, storage, cold chain, consolidation, and value-adding of agricultural products.";
        if (z.contains("aquaculture")) return "Water or coastal/inland areas intended for fishponds, fish cages, aquaculture, mariculture, and related fisheries production.";
        if (z.contains("buffer") || z.contains("greenbelt")) return "Open or vegetated areas used as separation, protection, transition, or environmental buffer between incompatible land uses or sensitive areas.";
        if (z.contains("commercial-1")) return "Low-intensity or neighborhood commercial areas intended for small-scale retail, services, convenience stores, and daily community needs.";
        if (z.contains("commercial-2")) return "Medium-intensity commercial areas intended for district-level trade, offices, services, markets, restaurants, and mixed commercial activity.";
        if (z.contains("commercial-3")) return "High-intensity commercial areas intended for major business centers, large commercial establishments, offices, malls, hotels, and intensive urban commerce.";
        if (z.contains("general commercial") || (z.contains("commercial") && !z.contains("-") && !z.contains("agri"))) return "Areas intended for business, trade, retail, offices, services, markets, and commercial activities.";
        if (z.contains("cemetery") || z.contains("memorial")) return "Areas intended for cemeteries, memorial parks, columbaria, burial grounds, and related facilities.";
        if (z.contains("critical watershed")) return "Environmentally critical watershed areas intended for strict protection, water resource conservation, and restriction of incompatible development.";
        if (z.contains("industrial-1")) return "Light industrial areas intended for low-impact manufacturing, assembly, repair, warehousing, and production activities with minimal nuisance.";
        if (z.contains("industrial-2")) return "Medium industrial areas intended for moderate-impact manufacturing, processing, fabrication, storage, logistics, and related industrial uses.";
        if (z.contains("industrial-3")) return "Heavy industrial areas intended for large-scale, high-impact, or intensive manufacturing and processing activities requiring greater separation from sensitive uses.";
        if (z.contains("general industrial")) return "Areas intended for manufacturing, processing, warehousing, fabrication, and other industrial activities.";
        if (z.contains("special institutional")) return "Areas intended for special institutional uses with citywide or special functions, such as large campuses, major government facilities, or specialized public institutions.";
        if (z.contains("institutional")) return "Areas intended for government, education, health, religious, civic, cultural, and institutional facilities.";
        if (z.contains("mangrove")) return "Coastal or estuarine mangrove areas intended for mangrove protection, rehabilitation, conservation, and compatible ecological activities.";
        if (z.contains("marine protected area buffer")) return "Buffer waters surrounding or adjoining a marine protected area, intended to reduce outside impacts and support compatible regulated activities.";
        if (z.contains("marine protected")) return "Municipal waters designated for marine habitat, biodiversity, fisheries, and ecological protection.";
        if (z.contains("municipal fishing")) return "Municipal waters intended for regulated small-scale fishing and related municipal fisheries livelihood.";
        if (z.contains("open space") || z.contains("easement")) return "Areas reserved for legal easements, waterways, drainage, public open spaces, setbacks, and areas where development is limited.";
        if (z.contains("parks") || z.contains("recreation")) return "Areas intended for parks, playgrounds, sports, recreation, leisure, public green spaces, and related facilities.";
        if (z.contains("production agricultural")) return "Agricultural production areas intended for crops, livestock, poultry, orchards, plantations, nurseries, and other productive agricultural uses.";
        if (z.contains("production forest")) return "Forestland areas intended for regulated production forestry, agroforestry, timber/non-timber forest products, and compatible forest-based livelihood.";
        if (z.contains("protected agricultural")) return "Agricultural areas with protection value, where agricultural use may continue but conversion or incompatible development is restricted.";
        if (z.contains("protection forest")) return "Forest areas intended mainly for conservation, biodiversity protection, watershed protection, slope stabilization, and restricted development.";
        if (z.contains("forest and forestland")) return "Forestlands and forest-related areas intended for forest protection, conservation, production forestry, and ecological management.";
        if (z.contains("residential-1")) return "Low-density residential areas intended mainly for single-detached dwellings and low-intensity neighborhood residential use.";
        if (z.contains("residential-3")) return "High-density residential areas intended for apartments, multi-family dwellings, townhouses, dormitories, and more intensive residential development.";
        if (z.contains("socialized housing")) return "Areas intended for socialized housing, resettlement, and housing programs for low-income, underprivileged, or homeless beneficiaries.";
        if (z.contains("general residential") || z.contains("residential")) return "Areas intended mainly for dwelling, housing, subdivision, apartments, and neighborhood-level support uses.";
        if (z.contains("river") || z.contains("creek") || z.contains("lake")) return "Rivers, creeks, lakes, and associated water bodies intended for water flow, drainage, ecological protection, easement control, and compatible uses.";
        if (z.contains("production water")) return "Water-related areas intended for productive uses such as aquaculture, fisheries, and other water-based livelihood activities.";
        if (z.contains("protected water")) return "Water bodies and water-related areas intended for conservation, protection, ecological preservation, and restricted use.";
        if (z.contains("wetlands") || z.contains("wetland")) return "Wetland areas intended for conservation, flood storage, habitat protection, water retention, ecological services, and restricted compatible use.";
        if (z.contains("tourism")) return "Areas identified for tourism activities, tourism facilities, attractions, accommodations, and related support development.";
        if (z.contains("urban ecological")) return "Areas intended for urban greening, ecological improvement, climate adaptation, flood mitigation, and environmental enhancement.";
        if (z.contains("utilities") || z.contains("transportation") || z.contains("services")) return "Areas intended for roads, terminals, utilities, power, water, communication, transport, service facilities, and related infrastructure.";
        if (z.contains("waste")) return "Areas intended for solid waste management, treatment, recovery, recycling, utilization, disposal, and related environmental facilities.";
        if (z.contains("agricultural")) return "Areas intended primarily for crop production, livestock, poultry, fisheries-related agriculture, agroforestry, and other farming activities.";
        if (z.contains("unknown") || z.contains("unclassified") || z.contains("not in davao")) return "Location is outside the loaded zoning data or classification is unavailable.";
        return "General zoning classification used for land use guidance under the Davao City zoning system.";
    }

    private int dp(int v) { return Math.round(v * getResources().getDisplayMetrics().density); }
}
