# Leaflet Map Migration Audit

Date: 2026-07-30

This document is the Phase 1 gate for replacing the native `ZoningMapView` rendering and gesture surface with a Leaflet-backed display. Production must not switch to Leaflet until every parity row below is implemented and verified.

## Current Map Inventory

| Area | Current owner | Important files and call sites | Notes for Leaflet parity |
| --- | --- | --- | --- |
| Main map view and gestures | `ZoningMapView` | `app/src/main/res/layout/activity_main.xml`, `app/src/main/res/layout-land/activity_main.xml`, `MainActivity.zoningMapView` | Both layouts instantiate `ph.gov.davaocity.geocamera.ZoningMapView` directly as the map surface. |
| Pan, pinch zoom, double tap, long press | `ZoningMapView` gesture detectors | `onTouchEvent`, `GestureDetector`, `ScaleGestureDetector`, `handleRotationGesture`, `pinMapLongPressLocation` | Leaflet must become the gesture surface but still report native callbacks for tap, long press, measurement taps, photo taps, and viewport changes. |
| Zoom buttons and animated zoom | `MainActivity`, `ZoningMapView` | `mapZoomInButton`, `mapZoomOutButton`, `zoomIn`, `zoomOut`, `animateZoomAt` | Native UI buttons stay unchanged and route through the map-surface contract. |
| Rotation, north-up, heading-up, compass reset | `ZoningMapView`, `MainActivity` | `toggleHeadingUp`, `resetNorthUpKeepingCenter`, `getScreenUpBearingDegrees`, `updateMapLocationControl` | Leaflet must support manual map rotation or an equivalent rotated rendering layer. Heading-up remains native-authoritative. |
| Current location and camera-facing arrow | `ZoningMapView`, `MainActivity` | `setLiveState`, `setCameraBearing`, `drawLocation`, sensor updates in `onSensorChanged` | JavaScript should animate visual interpolation locally; native sends bounded state updates only. |
| Travel following and predictive loading | `ZoningMapView` | `scheduleContinuousMovementLoad`, `requestGeometryAt`, `predictivePreloadOffset` | Leaflet synchronization must keep latest-state-wins behavior and avoid unbounded update queues. |
| Exact zoning lookup | `ZoningLookup` | `lookup`, `findFeatureProjected`, `findFeaturesProjected`, `findDrawableFeaturesProjected` | Must remain in Java/SQLite. Do not move analytical lookup into JavaScript. |
| Facing zoning detection | `DirectionalZoningDetector` | `detect`, `corridorCandidates`, `consensusAdjacentZone`, `Result` | Must remain native. Leaflet only displays current and facing highlights. |
| Zoning polygon rendering | `ZoningMapView`, `ZoningMapRepository` | `requestGeometry`, `queryVisibleFeatures`, `drawFeaturePath` | Current native view queries viewport geometry and caches paths. Leaflet production must use local bounded vector tiles instead of full-city GeoJSON. |
| Zoning labels | `ZoningMapView`, label helpers | `drawLabels`, `ZoningLabelLayoutEngine`, `ZoningLabelConfig`, `ZoningLabelPriorityCalculator` | Leaflet must use a Canvas label layer with the same thresholds, collision rules, UI exclusions, colors, truncation, and delayed rebuild behavior. |
| Barangay and district polygons and labels | `AdminBoundaryLookup`, `ZoningMapView` | `mapPolygons`, `requestAdminPolygons`, `setAdminPolygonLayersVisible` | Leaflet must draw these in separate panes/layers and avoid thousands of DOM labels. |
| Search results and selected boundaries | `MainActivity`, `AdminBoundaryLookup`, `ZoningLookup`, `ZoningMapView` | `showMapSearchDialog`, `searchMapText`, `showAdministrativeBoundary`, `showMapPin` | Search remains native. Leaflet receives selected boundary/highlight geometry only. |
| Base-map switching | `MainActivity`, `OnlineMapTileLayer`, `TopographicMapLayer` | `showMapLayersDialog`, `showZoningOnlyMapLayersDialog`, `applyMapLayerSettings`, `setBaseLayer` | Preserve saved `PREF_MAP_BASE_LAYER` behavior and existing layer UI. Do not use undocumented Google endpoints. |
| Online tiles | `OnlineMapTileLayer` | OpenStreetMap, OpenTopoMap, Esri, official Google Map Tiles API constants and session handling | Leaflet should own online tile loading when active, with Davao bounds, noWrap, attribution, and bounded buffering. Native tile loading must not duplicate requests while Leaflet is active. |
| Offline topographic map | `TopographicMapLayer` | `download`, `remove`, `isInstalled`, local styled z12 tiles | Leaflet needs a trusted local tile route for the existing package without changing download/remove workflows. |
| Photo pins and thumbnails | `MapPhotoRepository`, `ZoningMapView`, `MainActivity` | `loadPins`, `setPhotoPins`, `drawPhotoPins`, `thumbnailForPin`, `openMapPhotoPin` | Leaflet must use Canvas rendering, lazy thumbnail URLs, stable world clustering, bounded cache, hit testing, measurement taps, and no full-resolution image transfer. |
| Photo clusters and explosion | `ZoningMapView` | `clusteredPhotoVisuals`, `expandPhotoPins`, `collapseExplodedPhotoPins`, `applyExplodedPhotoPositions` | Preserve latest-photo thumbnail, count label, zoom-to-cluster behavior, animated expand/collapse, leader lines, and true-coordinate anchors. |
| Map taps and QR/pinned locations | `MainActivity`, `GeoUtils`, `ZoningMapView` | `moveDirectionalTestLocationTo`, `pinMapLongPressLocation`, `showMapPin`, QR scan flow | Leaflet tap/long-press events must map back to WGS84 then native PRS92 operations. |
| Measurement modes | `ZoningMapView` | `MEASURE_BOUNDARY`, `MEASURE_DISTANCE`, `MEASURE_AREA`, `handleMeasurementTap`, `handleMeasurementPointDrag`, `deleteMeasurementPointAt` | Leaflet controls visual drag gestures, but native returns authoritative segment, total, area, and boundary labels. |
| UI exclusions and safe insets | `MainActivity`, `ZoningMapView` | `applyCaptureUiLayoutForOrientation`, `updateMapOverlayExclusions`, `setOverlayInsets`, `setUiExclusionRects` | Existing Android controls stay in place. Leaflet label/photo layers must respect the same exclusions. |
| State restoration | `MainActivity`, `ZoningMapView` | `onSaveInstanceState`, `restoreCaptureState`, `restoreViewport` | Contract must export/import center, metres-per-pixel, manual pan, heading-up, and rotation. Measurements need explicit state export before production switch. |
| Lifecycle cleanup | `MainActivity`, `ZoningMapView` | `onDestroy`, `onDetachedFromWindow`, executor shutdowns | Leaflet host must clean WebView callbacks, renderer, queues, tile handlers, and fallback state. |

## Current Preferences and Saved Keys

| Key | Owner | Purpose | Migration note |
| --- | --- | --- | --- |
| `GeoUtils.PREF_MAP_VIEW_ENABLED` / `MAP_VIEW_ENABLED` | Settings and MainActivity | Enables the map mode toggle | Must be preserved. |
| `GeoUtils.PREF_MAP_BASE_LAYER` / `MAP_BASE_LAYER` | MainActivity and map layer code | Current base map choice | Preserve existing values and migrate invalid/retired values explicitly. |
| `GeoUtils.PREF_TOPOGRAPHIC_MAP_ENABLED` / `TOPOGRAPHIC_MAP_ENABLED` | MainActivity | Historic topographic overlay/base flag | Current code forces this false for the rollback line; Leaflet migration must document any restoration. |
| `GeoUtils.PREF_GOOGLE_MAP_TILES_API_KEY` / `GOOGLE_MAP_TILES_API_KEY` | Settings/layers dialog | Official Google Map Tiles API key | Never commit the key; Leaflet Google layers must use the official API flow only. |
| `MAP_RECENT_SEARCHES` | MainActivity | Recent map searches and QR/pin records | Preserve JSON format. |
| `mapCenterX`, `mapCenterY`, `mapMetresPerPixel`, `mapManuallyPanned`, `mapHeadingUp`, `mapManualRotation` | `onSaveInstanceState` | Runtime viewport restoration | New surface must export/restore equivalent state. |

## Previous Leaflet Migration Remnants

The active source tree has no current `LeafletZoningMapView`, WebView map assets, MBTiles display package, or `WebViewAssetLoader` dependency. Changelog entries around `1.0.182` through `1.0.184` document the prior attempt:

| Version | Relevant history | Migration lesson |
| --- | --- | --- |
| `1.0.182` | Experimental Leaflet preview with OpenStreetMap/OpenTopoMap/Esri/Google compatibility layers | Preview was separated from production but not enough to prove parity. |
| `1.0.183` | Main map migrated to Leaflet-backed production view | Production switch occurred before complete failure containment and parity. |
| `1.0.184` | Stabilized initialization and reduced polygon transfer | Still crashed, likely from WebView initialization/update pressure and polygon transfer design. |
| `1.0.178 Rollback` | Restored stable native map | Native must remain available as fallback during the next rollout. |

## Feature-Parity Matrix

| Feature | Native status | Leaflet required behavior | Parity status |
| --- | --- | --- | --- |
| Pan | Implemented by `GestureDetector.onScroll` | Smooth Leaflet pan; report viewport changes; preserve manual-pan flag | Not implemented |
| Fling | Not obvious as a custom fling; native scroll does not expose dedicated fling behavior | Match any existing inertial behavior observed on devices | Needs device baseline |
| Pinch zoom | Implemented by `ScaleGestureDetector` | Leaflet pinch zoom with same bounds and Davao coverage | Not implemented |
| Zoom buttons | Implemented by `zoomIn`/`zoomOut` animated zoom | Buttons call surface contract and animate in Leaflet | Not implemented |
| Double tap | Used for deleting measurement points when in measure mode | Preserve double-tap point deletion without opening photo details | Not implemented |
| Rotation | Implemented by custom two-finger rotation and manual rotation | Leaflet renderer must support equivalent rotation or a rotated canvas layer strategy | Not implemented |
| North-up reset | Implemented by compass tap/reset logic | Route through surface contract | Not implemented |
| Heading-up | Implemented and tied to camera bearing/location | Native heading state authoritative; Leaflet visual follows bounded updates | Not implemented |
| Recenter/follow | Implemented by `recenter`, `centerOnLocation`, `animateCenterTo` | Preserve center/follow semantics and clearing pin/boundary behavior | Not implemented |
| Current location marker | Native Canvas | Custom Leaflet Canvas layer | Not implemented |
| Camera-facing arrow | Native Canvas | Custom Canvas layer with local interpolation | Not implemented |
| Pinned location and bearing | Native Canvas | Dynamic Leaflet Canvas layer | Not implemented |
| Exact zoning | Native SQLite lookup | Remain native only | Preserved by design |
| Facing zoning | Native detector | Remain native; display dynamic highlight only | Preserved by design |
| Zoning display polygons | Native viewport SQL plus Canvas paths | Local `zoning_display.mbtiles` vector tiles, z10-z19, bounded reads | Not implemented |
| Zoning labels | Native Canvas collision layout | Leaflet Canvas labels with same rules | Not implemented |
| Barangay polygons | Native Canvas from `AdminBoundaryLookup.mapPolygons(false)` | Separate Leaflet pane/layer, bounded rendering | Not implemented |
| District polygons | Native Canvas from `AdminBoundaryLookup.mapPolygons(true)` | Separate Leaflet pane/layer, bounded rendering | Not implemented |
| Administrative search boundary | Native Path highlight and viewport fit | Dynamic selected-boundary layer; no full-city transfer | Not implemented |
| Search pins | Native pinned location | Dynamic pin layer | Not implemented |
| Zoning base map | Native Canvas fill/polygons | Leaflet display backed by vector zoning tiles | Not implemented |
| OpenStreetMap | Native online tile layer | Leaflet tile layer with attribution, noWrap and bounds | Not implemented |
| OpenTopoMap | Native online tile layer | Leaflet tile layer with attribution, noWrap and max native zoom | Not implemented |
| Esri Satellite | Native online tile layer | Leaflet tile layer with attribution, noWrap and max native zoom | Not implemented |
| Google roadmap/terrain/satellite | Hidden in active rollback selector; constants/session code remain | Official Google Map Tiles API only when key configured | Not implemented |
| Offline topographic map | Native local styled terrain package | Serve trusted local route to Leaflet without workflow changes | Not implemented |
| Photo pins | Native Canvas thumbnails | Leaflet Canvas photo layer, lazy thumbnails, bounded cache | Not implemented |
| Photo clustering | Native stable projected-coordinate clustering | Same threshold and latest-thumbnail/count behavior | Not implemented |
| Cluster explosion | Native animated ring candidate placement | Same anchors, short leader lines, animation, collapse rules | Not implemented |
| Photo opening | MainActivity starts `PhotoViewerActivity` | Leaflet hit -> native callback -> existing activity | Not implemented |
| Boundary measurement | Native authoritative calculation | Leaflet gestures with native calculation response | Not implemented |
| Multi-point distance | Native authoritative calculation | Batched native calculation, throttled drag preview | Not implemented |
| Area measurement | Native authoritative calculation with closed polygon | Batched native calculation and center area label | Not implemented |
| Drag measurement points | Native touch handler | Leaflet point drag with throttled native recalculation | Not implemented |
| Delete measurement points | Native double-tap | Leaflet double-tap delete routed to native | Not implemented |
| QR map pins | MainActivity QR flow | Existing QR flow unchanged; surface receives pin | Not implemented |
| Long-press pins | Native long press callback | Leaflet long-press callback with same behavior | Not implemented |
| Safe insets | Native overlay inset values | Pass to Leaflet label/photo collision layer | Not implemented |
| Orientation | Android layout + native map resize | Preserve layout positions and one controlled `invalidateSize` equivalent | Not implemented |
| Lifecycle cleanup | Native `onDetachedFromWindow` | WebView destroy, queues cancel, fallback state preserved | Not implemented |
| Renderer failure fallback | Not needed in native | Leaflet timeout/retry/native fallback | Not implemented |

## Required Renderer-Neutral Contract

`GeoCamMapSurface` must include these groups before `MainActivity` stops talking to `ZoningMapView` directly:

* Lifecycle: `onResume`, `onPause`, `destroy`, `asView`, `isReady`.
* Viewport: restore/export viewport, center state, metres-per-pixel, manual pan, heading-up, manual rotation, screen-up bearing.
* Commands: recenter, toggle heading-up, zoom in/out, clear/set pinned location, clear/show administrative boundary.
* Layers: base layer, zoning visibility, label type visibility, barangay/district polygons, administrative boundary, photo pins, location layer, topographic package changed.
* Live state: current location, displayed camera bearing, current/facing zoning result, continuous simulation flag.
* Photos: photo pin list, visibility, photo click callback.
* Measurements: mode setters/getters, clear measurement, label.
* Insets/collisions: overlay insets and `ScreenCollisionRect` list.
* Callbacks: manual viewport changed, map tap, map long press, photo pin click, ready, fatal error, renderer fallback requested.

## Vector Tile Package Requirements

The display package must be separate from the authoritative `zones.dbz`.

| Requirement | Current source | Tooling note |
| --- | --- | --- |
| Source geometry | `zones.dbz` expands to `zones.db` with `zones.geometry`, bounds, `zone_class`, `lu_desc`, `zone_code`, `vertex_count` | Tool should read generated SQLite after `ZoningLookup` asset expansion or directly from the build source used by `tools/build_zoning_db.py`. |
| Tile format | None today | Generate Mapbox Vector Tile PBF into `app/src/main/assets/zoning_display.mbtiles`. |
| Coverage | Davao City bounds only | Clamp to existing coverage: lat `6.95..7.59`, lon `125.20..125.69`. |
| Zoom levels | Native uses metres-per-pixel buckets | Recommended z10-z19 with stronger simplification below street zoom. |
| Fields | Native has analytical geometry and lookup metadata | Display tiles should keep only id, zone code/class, display label, and optional label id. |
| Validation | Existing tests cover lookup/math, not vector tiles | Add validation script for tile counts, PBF decode, byte sizes, feature counts, vertex counts, and empty-tile behavior. |

## Failure Containment Rules

Leaflet may not replace native production behavior until these are true:

* The local page is bundled in APK assets and loaded only through `WebViewAssetLoader`.
* WebView navigation is restricted to the local app-assets origin and approved tile hosts.
* There is one readiness handshake: native load, JS initialize, one `mapReady`, native sends one full snapshot.
* Native-to-JavaScript synchronization is latest-state-wins, bounded, generationed, and rejects stale responses.
* WebView initialization timeout and one controlled retry fall back to native for that session.
* Renderer-process termination preserves state and falls back to native.
* No complete-city detailed GeoJSON enters WebView.
* All photo thumbnails are served through bounded, on-demand internal URLs.

## Baseline Tests Needed Before Switching

The existing native map must be measured on physical devices before Leaflet comparison:

* High-end and mid-range Android phone.
* Clean install and update install.
* First/warm map open time.
* No/slow/intermittent/normal internet.
* Every base map and attribution.
* Offline topographic installed/not installed.
* City, district, barangay, street, and maximum zoom.
* Rapid pan, pinch zoom, rotation, compass reset, heading-up.
* GPS movement and directional-zoning changes.
* Zoning/admin/label visibility switches.
* Search, QR, pinned and long-press locations.
* No photos, dozens of photos, hundreds of photos, cluster explosion, photo opening.
* Boundary, multi-point and area measurements, point drag, double-tap delete.
* Pause, resume, recreation, simulated WebView renderer termination.
* Non-map capture, stamp, EXIF, QR, gallery, settings, folders, and ABEARC workflows.
