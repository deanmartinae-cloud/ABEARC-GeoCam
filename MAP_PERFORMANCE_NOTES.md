# Offline Map Performance Notes

## Current Data Pipeline

The authoritative zoning asset is `app/src/main/assets/zones.dbz`, a gzip-compressed SQLite
database copied atomically to the app database directory as `zones.db`. The installed schema is
version 2 and contains:

- `zones`: authoritative zoning feature rows, bounding boxes, vertex counts, and original encoded geometry.
- `zone_rtree`: SQLite R-tree index for viewport and point-candidate queries.
- `metadata`: source and schema metadata.

The geometry blob format is `ZDB1` little-endian XY parts:

1. int32 magic
2. int32 ring/part count
3. repeated int32 point count followed by float64 x/y pairs

Authoritative zoning lookup still uses the original detailed geometry through
`ZoningLookup.findFeatureProjected` and `ZoningGeometry.contains`.

## Runtime Rendering Optimizations

`ZoningMapRepository` now prepares multiple draw-only `Path` levels per feature:

- detail: original display path
- local: light simplification
- barangay: moderate simplification
- district: heavy simplification
- city: very low detail

These paths are used only for drawing. They do not change point-in-polygon zoning detection.

`ZoningMapView` renders static zoning polygons to a reusable bitmap layer on a background thread,
applies the latest completed layer with a matrix during panning/zooming/rotation, and cancels stale
render generations before applying them. Dynamic overlays such as location, bearing, compass,
measurements, photo pins, and scale remain live view drawing.

## Regenerating The Current Database

Use the existing database builder with the authoritative zoning shapefile zip:

```powershell
python tools\build_zoning_db.py path\to\Zoning(2019-2028).zip --output app\src\main\assets\zones.db
```

Then gzip the database as `app/src/main/assets/zones.dbz` and increment
`ZoningLookup.DB_VERSION` if the deployed asset changes.

Administrative boundaries are rebuilt with:

```powershell
python tools\build_admin_boundaries_db.py path\to\boundary.zip --output app\src\main\assets\admin_boundaries.db
```

## Future Offline Tile/Fragment Work

A full tile pyramid or pre-fragmented LOD database should be generated from the authoritative
source data in `tools/build_zoning_db.py` or a companion script. Keep the current `zones` table as
the exact lookup source, then add drawable-only rows keyed by LOD/tile/fragment with their own
R-tree. That will let citywide views load a small number of overview tiles/fragments instead of
large multipart features.
