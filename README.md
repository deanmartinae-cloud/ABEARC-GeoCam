# ABEARC GeoCam

Native Android geotagged camera for field documentation in Davao City. The app combines photo capture, location and heading metadata, offline zoning lookup, map review, galleries, image stamping, measurements, QR sign-in, and ABEARC upload integration.

## Main capabilities

- CameraX-based capture with coordinates, compass heading, and field metadata.
- Offline zoning and administrative-boundary lookup using bundled SQLite assets.
- Native zoning and topographic map views with directional zoning detection.
- Gallery, photo viewer, image stamp editor, and printable/shareable field records.
- QR login and authenticated upload to a compatible ABEARC server.
- Spatial database build, audit, and test tools under `tools/`.

## Repository layout

- `app/src/main/java` - Android application and mapping source.
- `app/src/main/res` - layouts, drawables, icons, themes, and XML configuration.
- `app/src/main/assets` - required offline zoning and boundary databases.
- `tools` - Python utilities and spatial validation tests for database assets.
- `docs` - map migration documentation.
- `CHANGELOG.md` - detailed release history.

The bundled `zones.dbz` asset is approximately 50 MB and is intentionally versioned because the application requires it for offline zoning. Generated build copies are excluded.

## Build requirements

- JDK 17
- Android SDK Platform 35
- Android Studio or the included Gradle wrapper
- Python 3 for the optional zoning database tools

Run unit tests and build a debug APK:

```bash
./gradlew test assembleDebug
```

## Release signing

Copy `keystore.properties.example` to `keystore.properties` and enter the official release-key location and passwords, or use the `GEOCAMERA_*` environment variables supported by `app/build.gradle`. Then run:

```bash
./gradlew test assembleRelease
```

Signing keys, passwords, local SDK paths, APKs, Gradle caches, IDE files, and verification logs are excluded from Git.

## Validation and maintenance

- See [`DIRECTIONAL_ZONING_TEST_GUIDE.md`](DIRECTIONAL_ZONING_TEST_GUIDE.md) for directional zoning checks.
- See [`MAP_PERFORMANCE_NOTES.md`](MAP_PERFORMANCE_NOTES.md) for map performance guidance.
- See [`docs/LEAFLET_MAP_MIGRATION.md`](docs/LEAFLET_MAP_MIGRATION.md) for migration background.
- Use the scripts in `tools/` to build, audit, and test zoning databases before replacing the bundled assets.
