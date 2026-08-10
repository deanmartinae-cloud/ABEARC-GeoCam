#!/usr/bin/env python3
import argparse
import random
import sqlite3
import tempfile
import zipfile
from pathlib import Path

import shapefile
from shapely.geometry import shape as shapely_shape

from zoning_db_common import decode_parts, point_in_rings


def find_shapefile(root):
    files = list(Path(root).rglob("*.shp"))
    if len(files) != 1:
        raise RuntimeError(f"Expected exactly one shapefile, found {len(files)}")
    return files[0]


def rings_for(source_shape):
    starts = list(source_shape.parts) + [len(source_shape.points)]
    return [
        source_shape.points[starts[i]:starts[i + 1]]
        for i in range(len(starts) - 1)
    ]


def source_lookup(records, x, y):
    for zone_class, bounds, rings in records:
        minx, miny, maxx, maxy = bounds
        if minx <= x <= maxx and miny <= y <= maxy and point_in_rings(rings, x, y):
            return zone_class
    return None


def db_lookup(connection, x, y):
    rows = connection.execute(
        """
        SELECT z.zone_class, z.geometry
        FROM zone_rtree r JOIN zones z ON z._id=r._id
        WHERE r.minx<=? AND r.maxx>=? AND r.miny<=? AND r.maxy>=?
          AND z.minx<=? AND z.maxx>=? AND z.miny<=? AND z.maxy>=?
        ORDER BY z._id
        """,
        (x, x, y, y, x, x, y, y),
    )
    for zone_class, geometry in rows:
        if point_in_rings(decode_parts(geometry), x, y):
            return zone_class
    return None


def main():
    parser = argparse.ArgumentParser(description="Test GeoCamera zoning spatial lookup.")
    parser.add_argument("zip_path")
    parser.add_argument("--db", default="app/src/main/assets/zones.db")
    parser.add_argument("--samples", type=int, default=100)
    args = parser.parse_args()

    with tempfile.TemporaryDirectory(prefix="zoning_test_") as temp_dir:
        with zipfile.ZipFile(args.zip_path) as archive:
            archive.extractall(temp_dir)
        reader = shapefile.Reader(str(find_shapefile(temp_dir)), encoding="utf-8")
        records = []
        shapes = []
        for shape_record in reader.iterShapeRecords():
            source_shape = shape_record.shape
            zone_class = str(shape_record.record.as_dict()["zone_class"]).strip()
            rings = rings_for(source_shape)
            records.append((zone_class, tuple(map(float, source_shape.bbox)), rings))
            shapes.append(source_shape)

        rng = random.Random(20260614)
        sample_indexes = rng.sample(range(len(shapes)), min(args.samples, len(shapes)))
        test_points = []
        for index in sample_indexes:
            geometry = shapely_shape(shapes[index].__geo_interface__)
            if not geometry.is_valid:
                geometry = geometry.buffer(0)
            point = geometry.representative_point()
            test_points.append(("inside", point.x, point.y))
            boundary_x, boundary_y = shapes[index].points[0]
            test_points.append(("boundary", boundary_x, boundary_y))

        connection = sqlite3.connect(args.db)
        mismatches = []
        for kind, x, y in test_points:
            expected = source_lookup(records, x, y)
            actual = db_lookup(connection, x, y)
            if expected != actual:
                mismatches.append((kind, x, y, expected, actual))

        minx = min(record[1][0] for record in records)
        miny = min(record[1][1] for record in records)
        outside = (minx - 10000.0, miny - 10000.0)
        outside_result = db_lookup(connection, *outside)
        connection.close()
        reader.close()

    print(f"inside samples: {len(sample_indexes)}")
    print(f"boundary samples: {len(sample_indexes)}")
    print(f"lookup mismatches: {len(mismatches)}")
    print(f"outside lookup: {outside_result or 'Not in Davao City'}")
    for mismatch in mismatches[:10]:
        print(f"mismatch: {mismatch}")
    if mismatches or outside_result is not None:
        raise SystemExit(1)


if __name__ == "__main__":
    main()
