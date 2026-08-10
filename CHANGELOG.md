# Changelog

## 1.0.178 Rollback

* Reissued the stable native Android zoning map build after the Leaflet map migration caused map crashes.
* Restored the main map screen to `ZoningMapView` and removed the Leaflet production map surface.
* Reset the Android release identity to `versionName` 1.0.178 and `versionCode` 206.
* Added offline GPS-based barangay and district resolution immediately before ABEARC upload.
* Added explicit `Barangay:` and `District:` rows to new visible photo stamps and EXIF metadata.
* Corrected legacy `date/category` and `category/date` folders so they are not uploaded as administrative locations.

## 1.0.184

* Stabilized the Leaflet map initialization so pending native-to-WebView updates are bounded instead of re-queued indefinitely if Leaflet is slow or unavailable.
* Reduced zoning polygon transfer size for the Leaflet WebView and skipped expensive polygon pushes at city-wide zoom levels to prevent map crashes.
* Updated Leaflet ruler measurements to use GeoCam's existing projected metre and hectare calculations, with draggable measurement points, double-tap removal, closed area lines, and photo-pin measurement taps.

## 1.0.183

* Migrated the main GeoCam map screen from the native Android canvas renderer to a Leaflet-backed production map view.
* Kept the Leaflet map bounded to Davao City and wired it to the existing map controls, photo pins, current location, pinned searches, zoning polygons, and ruler modes.
* Added Leaflet base-map switching for zoning, OpenStreetMap, OpenTopoMap, Esri satellite, and Google roadmap/terrain/satellite compatibility layers.

## 1.0.182

* Added an experimental Leaflet Map Preview from Map Layers for comparing Leaflet against the native GeoCam map.
* Limited the Leaflet preview to the Davao City map bounds only.
* Added Leaflet preview base maps for OpenStreetMap, OpenTopoMap, Esri satellite, and Google roadmap/terrain/satellite compatibility layers.

## 1.0.181

* Added OpenStreetMap as an online base map in Map Layers with visible attribution.
* Added Google roadmap, satellite, and terrain base map choices using the official Google Map Tiles API when an API key is configured.
* Added online map tile memory and disk caching so recently viewed online base map tiles reload faster.

## 1.0.180

* Added a shared in-memory zoning viewport cache so reopening the map and panning back to recent areas can reuse already loaded polygons.
* Reused cached zoning feature paths across map view instances while keeping the existing memory limit.

## 1.0.179

* Made the zoning map load polygons first with lightweight geometry so colored zoning areas appear faster.
* Deferred heavier zoning label and administrative metadata work until after the first polygon layer is visible.

## 1.0.178

* Changed Map Layers so Zoning Map is a true base map with zoning polygons always visible.
* Kept Topographic Terrain as the alternate downloadable Davao City base map, with zoning polygons available as an overlay above it.
* Hid the Gallery bottom ABEARC link icon while no ABEARC account is signed in.

## 1.0.177

* Redesigned Map Layers into clear Base Map, Zoning, Labels, Administrative Areas, and Map Content sections.
* Added separate switches for zoning, barangay, and district labels.
* Added a downloadable Davao City topographic terrain layer with shaded relief, elevation contours, offline storage, download progress, cancellation, removal, and map attribution.

## 1.0.176

* Renamed the ABEARC photo-map destination and all related GeoCam upload messages to Geotag Map.
* Kept the existing Map upload API and internal integration identifiers unchanged for compatibility.

## 1.0.175

* Standardized the Send to ABEARC destination description on the Geotag Map product name.

## 1.0.174

* Hid Send to ABEARC actions in Gallery and Photo Viewer while no ABEARC account is signed in.
* Redesigned the upload destination chooser with My Drive and Geotag Map icons, destination descriptions, and the selected-photo count.
* Kept category moves authoritative through the photo folder path used by GeoCam and future ABEARC uploads without altering capture EXIF or the visible image stamp.

## 1.0.173

* Added a destination chooser to Send to ABEARC with My Drive and Geotag Map options.
* Restored GeoCam-to-My Drive uploads with folder organization, metadata, upload progress, permission feedback, and duplicate skipping.
* Kept Geotag Map uploads separate and limited to photos with valid ABEDGEOCAM image stamps.

## 1.0.172

* Prevented raw copies and photos without a valid ABEDGEOCAM image stamp from being sent to Geotag Map.
* Kept valid stamped photos uploading when a selection also contains unstamped photos, with separate unstamped and existing-photo skip counts.

## 1.0.171

* Simplified Photo Viewer zoning metadata to `Zoning:` and `Details:` without the `Zoning Details:` heading.
* Made road captures show the facing zone as the effective Photo Viewer zoning while retaining separate facing/location EXIF metadata.

## 1.0.170

* Added facing/location zoning descriptions to new photo EXIF metadata.
* Restored zoning and zoning-description rows in Photo Viewer Details, including coordinate-based recovery for older photos without saved zoning labels.
* Removed the Map link row from Photo Viewer Details.

## 1.0.169

* Restored explicit Photo Zoning and Zoning Description lines in Photo Viewer image details.
* Made image details stop accuracy, elevation, and bearing extraction before facing/location zoning labels.

## 1.0.168

* Added zoning details to Photo Viewer image details even when only location zoning or facing zoning is available.
* Made zoning metadata parsing recover stamp values that are placed on the line after the zoning label.
* Changed ABEARC uploads to send the standard `ABEDGEOCAM Android camera uploaded by <user>.` remarks text.

## 1.0.165

* Matched followed-location zoning preload responsiveness more closely to manual panning by querying from the target travel position before center animation finishes.
* Shortened moving-map geometry debounce so superseded travel preload requests retry faster while the user is moving.

## 1.0.164

* Increased travel-direction zoning preloading again so followed map movement loads farther ahead of the user's path.
* Drew the facing-zoning highlight as a dynamic overlay so highlight changes are not delayed by full zoning bitmap rendering.
* Kept zoomed-out photo cluster markers in the normal thumbnail shape while showing the latest photo and centered count.

## 1.0.163

* Increased forward zoning polygon preloading while following travel direction so area colors and road polygons update sooner during movement.
* Requested bounded geometry refreshes when the rendered map layer approaches its buffered edge.
* Changed zoomed-out photo clusters to use the latest photo thumbnail with the cluster count centered over it.

## 1.0.162

* Restored District polygons to the previous combined boundary behavior while giving each district a distinct boundary color.
* Allowed GPS simulation zoning results to update continuously while moving or turning instead of waiting for movement to stop.
* Added throttled map geometry refresh during continuous travel so zoning map imagery keeps up with the followed location.

## 1.0.161

* Changed the District polygons map layer to draw only each district's outer boundary instead of internal barangay edges.
* Animated the Map View plus and minus zoom buttons while keeping pinch zoom responsive.
* Improved live travel updates for zoning polygons and facing zoning so map display refreshes continue while moving.

## 1.0.160

* Added a lightweight map photo metadata repository so Map View no longer decodes every marker thumbnail before display.
* Added lazy, bounded thumbnail loading with placeholders, duplicate request suppression, and viewport filtering for captured-photo pins.
* Added wide-zoom photo clustering and reduced bearing/location update churn so dynamic map indicators update independently from heavier map layers.

## 1.0.159

* Fixed zoning polygons not appearing at zoomed-out map scales.
* Added a lightweight wide-zoom drawable feature loading path so citywide views skip expensive per-feature admin/label preparation.
* Separated geometry-load cancellation from static-map render cancellation so completed zoom-out renders can apply correctly.

## 1.0.158

* Added multi-level drawing geometry so wide zoom levels render simplified map paths while zoning lookup still uses exact source geometry.
* Replaced small entry-count zoning caches with memory-aware geometry and map-feature caches.
* Added render-generation cancellation, delayed gesture loading, and reusable static map layer bitmaps to reduce stale renders and bitmap churn.
* Cached photo thumbnail map layouts so drawing and hit testing reuse cluster/explosion positions.
* Added disabled-by-default map performance timing logs for viewport queries and static layer rendering.

## 1.0.157

* Removed the high-memory district boundary edge merge that could crash the map on some phones.
* Added defensive handling so administrative overlay load/render failures disable the overlay instead of closing the app.
* Kept District polygons as an outline-only layer with no district fill.

## 1.0.156

* Changed the District polygons layer to draw district boundary outlines only.
* Removed district overlay fill so the layer no longer appears as filled district polygons.
* Removed internal barangay edges from district boundary rendering.

## 1.0.155

* Reduced map crash risk from Barangay/District polygon layers by removing expensive district path-union work.
* Added on-screen culling for administrative polygon overlays so zoomed-out/rotated map drawing stays lighter.
* Added labels directly to Barangay and District polygon overlays so enabled admin layers show their own names.

## 1.0.154

* Corrected Map Layers to add Barangay polygons and District polygons as administrative boundary overlays.
* Restored the map layers dialog to one label toggle while keeping barangay and district overlays as polygon layers.
* Loaded barangay and district polygon overlays from the offline admin boundary database on a background thread.

## 1.0.153

* Limited map zoom-out to the scale where the whole Davao map just fits the current screen.
* Prevented restored, rotated, or resized map views from staying beyond the new safe zoom-out limit.
* Reduced far-zoom loading pressure that could build up at 10 km and larger scales.

## 1.0.152

* Added Barangay labels and District labels as separate options in Map Layers.
* Kept Zoning labels as the close-scale label option while allowing each label type to be toggled independently.

## 1.0.151

* Changed map labels below the 1 km scale to show zoning labels.
* Changed map labels from the 1 km scale through 2 km to show barangay names.
* Changed map labels above the 2 km scale to show district names.
* Deduplicated barangay and district labels so wide zoom levels stay clean and smooth.

## 1.0.150

* Cached zoning label placement so expensive label wrapping, measuring, and collision checks no longer run every map frame.
* Kept cached labels moving with pan and rotation between layout refreshes for smoother map movement.
* Refreshed label placement when zoning data, controls, zoom, rotation, or viewport changes enough to need new collisions.

## 1.0.149

* Restored the previous token-expiry handling so expired ABEARC tokens can prompt sign-in again.
* Marked manual GeoCamera ABEARC logins as mobile sessions for the server-side 1-month token expiry.
* Kept animated photo thumbnail explode and collapse transitions.

## 1.0.148

* Kept ABEARC account state signed in even when the saved token is missing or expires.
* Stopped expired-token upload and update paths from opening an automatic sign-in dialog.
* Animated overlapping photo thumbnails as they explode outward and collapse back to their map coordinates.

## 1.0.112

* Restored the demonstrated original QR box size from the reference capture.
* Kept elevation accuracy while compacting its QR field to preserve the original module size.

## 1.0.111

* Restored the original full-size image-stamp QR proportion and prevented metadata from shrinking it.

## 1.0.110

* Unified Map Search with the app's system-style modal appearance.
* Improved Open Location with icon actions and distinct primary and secondary text colors.

## 1.0.109

* Moved map bitmap rendering off the UI thread to restore smooth movement and rotation.
* Kept the previous map frame visible until its replacement is completely rendered.

## 1.0.108

* Updated the map continuously while GPS simulation controls are held.
* Added map-layer overscan to prevent dark edges during movement and refreshes.

## 1.0.107

* Adjusted landscape simulation joysticks to balanced quarter-screen positions.

## 1.0.106

* Moved landscape GPS simulation joysticks inward after live orientation changes.

## 1.0.105

* Smoothed current-location marker movement between live GPS updates.

## 1.0.104

* Removed dark refresh flicker by swapping fully rendered map layers in the background.

## 1.0.103

* Moved both landscape simulation joysticks closer together at screen center.

## 1.0.102

* Removed Debug Settings activation instructions from the version history.

## 1.0.101

* Centered the landscape simulation joysticks away from edge camera cutouts and map tools.
* Applied adaptive top-bar insets to Search, Ruler, Location, the map compass, and the map scale in both landscape orientations.

## 1.0.100

* Reserved separate landscape space for both simulation joysticks so rotation cannot overlap the Search, Ruler, or Location map controls.

## 1.0.99

* Replaced GPS simulation direction and rotation buttons with continuous touch joysticks.
* Made simulated movement adapt to north-up, heading-up, and manually rotated map views.
* Added map-tap relocation for the current simulated GPS position without making the normal zoning map pressable.

## 1.0.98

* Smoothed heading-up map rotation with frame-synced, wrap-safe interpolation between device bearing updates.

## 1.0.97

* Made the map compass clickable to restore north-up orientation without changing the map center or zoom.

## 1.0.96

* Made the Photo Viewer map action reuse the exact stamped QR payload for matching coordinates, bearing, accuracy, elevation, and elevation accuracy.

## 1.0.95

* Made stamped GeoCamera QR scans use the same styled GeoCamera or external map chooser as Photo Viewer.

## 1.0.94

* Updated the Photo Viewer map chooser to use the app's uniform rounded, theme-aware modal design.

## 1.0.93

* Automatically disabled the QR scanner after a successful scan to prevent repeated detections.

## 1.0.92

* Fixed Gallery three-dot menu text contrast in light mode and audited other menus and themed text surfaces.

## 1.0.91

* Added elevation accuracy to generated GeoCamera QR data and restored it in scanned map pin details.
* Made the offline zoning map an opt-in Debug Settings feature whose choice persists when Debug Settings is hidden.
* Routed scanned GeoCamera QR locations to external map apps while the zoning map is disabled.
* Added GeoCamera zoning map and external map choices to the Photo Viewer map action when the zoning map is enabled.

## 1.0.90

* Applied live GPS accuracy colors to scanned map pin address, coordinates, metadata, and zoning details.
* Collapsed the scanned QR metadata row when accuracy, elevation, and bearing are all unavailable.

## 1.0.89

* Removed the GeoCamera QR label from scanned map pin details.
* Prevented intermittent black camera output by waiting for streaming readiness, discarding stale bindings, rebinding after resume, and automatically retrying one idle camera session.

## 1.0.88

* Added capture accuracy and elevation to generated GeoCamera QR codes and restored accuracy, elevation, and bearing in scanned map pin details.

## 1.0.87

* Changed barangay and district map search results from point pins to fitted administrative boundary highlights.

## 1.0.86

* Added offline barangay and district map search with typo-tolerant closest-name matching and pins placed inside the matched administrative area.

## 1.0.85

* Added hidden capture-date simulation while preserving the phone's current time.
* Added camera bearing to generated photo QR codes and opened scanned GeoCamera QR locations as directional pins on the offline map.
* Added map coordinate and QR search with pinned address, bearing, and zoning details.
* Updated live details and map following for every coordinate change, with smooth center animation and zoom that retains location follow until the map is panned.

## 1.0.84

* Prepared the signed release build containing the hidden Debug Settings and opt-in GPS simulation controls.

## 1.0.83

* Disabled and hid GPS simulation controls by default so the camera uses live GPS and orientation sensors.
* Added Debug Settings switches for GPS simulation controls and for disabling and hiding Debug Settings.

## 1.0.82

* Changed the map location/compass button to recenter at a 50-metre scale in either map orientation mode.
* Added a ruler mode that measures from the current location to the nearest boundary point of a tapped zoning polygon and draws the labelled distance line.

## 1.0.81

* Changed the live Facing Zoning fallback to show Utilities, Transportation, and Services Zone when the camera direction remains within the road instead of showing Detecting.

## 1.0.80

* Removed the duplicate Facing Zoning text from the map highlight while retaining the highlighted polygon and its existing zoning label.

## 1.0.79

* Simplified Facing Zoning to follow the stable camera bearing directly while the user is inside the road zone, without road-axis or perpendicular-angle gating.
* Limited facing-zone detection to the first non-road zoning polygon within 20 metres beyond the road boundary.

## 1.0.78

* Fixed Facing Zoning remaining on Detecting by using the first road-boundary exit along the facing direction.
* Stabilized portrait and landscape switching with a narrower activation range and a 500-millisecond hold requirement.
* Added simultaneous two-finger map rotation and pinch zoom with rotation-aware panning, zoom focus, caching, and viewport restoration.

## 1.0.77

* Updated live address and zoning details at one-metre movement intervals and synchronized simulated address details with simulated coordinates.
* Stopped retaining Facing Zoning after the current location leaves the mapped road polygon.

## 1.0.76

* Made the exact center-facing ray select the zoning directly beside the road, with offset-ray voting used only when the center ray finds no zoning polygon.

## 1.0.75

* Fixed Directional Zoning skipping thin facing zones by tracing exact polygon boundaries instead of sampling points at two-metre intervals.

## 1.0.74

* Made simulated GPS zoning update continuously through an isolated latest-result scheduler while retaining the production Directional Zoning detector.

## 1.0.73

* Fixed simulated GPS zoning lookups by coalescing rapid control presses and accepting the latest valid test result without the live-GPS timeout.

## 1.0.72

* Added debug-only GPS movement and bearing rotation controls for Directional Zoning testing.
* Added a Directional Zoning test guide with detector conditions, thresholds, and expected statuses.
* Prevented simulated coordinates from being used for photo capture.

## 1.0.71

* Restored the compact geo-link QR payload for the larger, clearer saved-image QR appearance.
* Simplified the live road overlay to show only Facing Zoning while Directional Zoning is enabled.
* Improved side-of-road facing detection with a wider activation window, faster aiming refresh, and majority-ray gap handling.

## 1.0.70

* Added a zoom-responsive metric scale bar to the offline zoning map.

## 1.0.69

* Fixed blank map wedges in heading-up mode by expanding cached map and zoning-query coverage to the screen diagonal.

## 1.0.68

* Fixed heading-up map redraws so rotation updates immediately without requiring zoom.
* Refined the location button, map compass, compass mode icon, and camera icon designs.

## 1.0.67

* Restored the original per-polygon zoning map labels.
* Corrected heading-up facing graphics, compass alignment, and live map rotation updates.

## 1.0.66

* Kept the smoothed bearing active during fast turns and steep downward camera angles while excluding unstable headings from zoning detection.
* Added working north-up and heading-up map modes with a live rotating compass control.
* Improved offline map responsiveness with cached overview rendering, simplified zoomed-out geometry, and non-overlapping deduplicated labels.

## 1.0.65

* Aligned the camera/map header control with Settings and enlarged the camera icon.

## 1.0.64

* Added an interactive offline zoning map to the capture screen using the bundled Davao City zoning database.
* Added pan, zoom, recenter, zoning labels, current-location accuracy, corrected camera direction, and facing-zone highlighting.
* Improved Directional Zoning stability, road-axis confidence, stale-result handling, and capture metadata consistency.

## 1.0.22

* Added system-based light/dark mode support.
* Fixed unreadable black text on dark backgrounds in Image Details, Zoning Details, Settings, category selectors, and text input dialogs.
* Replaced unsafe hard-coded text colors with theme-aware color resources.

## 1.0.21

* Optimized APK size by storing the zoning database as a compressed asset.
* Added first-launch decompression/copy of the zoning database to internal storage.
* Preserved original zoning geometry to maintain zoning lookup accuracy.
* Renamed gallery actions from folder wording to category wording.
* Added category selector for Copy to Category and Move to Category.
* Preserved MediaStore visibility and metadata during category copy/move actions.
* Improved gallery thumbnail strip scrolling so the main preview updates continuously while swiping.
* Fixed delayed preview update when fast-swiping the bottom thumbnails.
* Stabilized thumbnail strip centering so selected thumbnails do not pull the strip off-center during swipes.
* Reduced gallery main-image flicker and removed low-resolution interim preview loading.
* Tuned gallery thumbnail strip sizing, reduced gaps, and adjusted thumbnail corner roundness to more closely match the reference gallery flow.
* Fine-tuned gallery thumbnail slot spacing and strip thumbnail corner radius.
* Adjusted gallery thumbnail strip slot width and kept the centered thumbnail corner rounding consistent.
* Removed the trailing meter unit after the elevation accuracy ± value.

## 1.0.20

* Added offline barangay and district lookup using CPDO barangay boundary GIS data.
* Updated save directory to `DCIM/ABED/District/Barangay/Category/Date`.
* Added Address line to saved image stamp and live capture overlay.
* Replaced separate Latitude and Longitude lines in the saved stamp with a single Coordinates line.
* Updated in-app gallery discovery to include nested ABED directory paths.
* Added a camera-style QR scan result banner with clickable link, expanded result panel, Open link, Copy, and Share actions.
* Tuned the QR scan result banner and expanded panel sizing to better match the native camera reference layout.
* Improved the saved QR stamp center seal by drawing the official high-resolution Lungsod ng Dabaw logo unscaled for sharper output.
* Rounded gallery delete/details dialogs, the gallery overflow menu, and the live capture thumbnail presentation.
