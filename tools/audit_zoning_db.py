#!/usr/bin/env python3
import argparse
import json
import sqlite3
import tempfile
import zipfile
from collections import Counter
from pathlib import Path

import shapefile

from zoning_db_common import (
    bbox,
    decode_parts,
    geometry_area,
    max_bbox_difference,
    vertex_count,
)


def find_shapefile(root):
    files = list(Path(root).rglob("*.shp"))
    if len(files) != 1:
        raise RuntimeError(f"Expected exactly one shapefile, found {len(files)}")
    return files[0]


def text(value):
    return "" if value is None else str(value).strip()


def audit(zip_path, db_path):
    results = {
        "zip_feature_count": 0,
        "db_feature_count": 0,
        "zip_zone_class_count": 0,
        "db_zone_class_count": 0,
        "zip_zone_code_count": 0,
        "db_zone_code_count": 0,
        "missing_zone_classes": [],
        "extra_zone_classes": [],
        "missing_zone_codes": [],
        "extra_zone_codes": [],
        "zone_code_mismatches": 0,
        "zone_class_mismatches": 0,
        "lu_desc_mismatches": 0,
        "zip_total_vertex_count": 0,
        "db_total_vertex_count": 0,
        "features_with_changed_vertex_count": 0,
        "features_with_changed_bbox": 0,
        "max_bbox_difference": 0.0,
        "features_with_area_difference_gt_100": 0,
        "features_with_area_difference_gt_1000": 0,
    }

    with tempfile.TemporaryDirectory(prefix="zoning_audit_") as temp_dir:
        with zipfile.ZipFile(zip_path) as archive:
            archive.extractall(temp_dir)
        reader = shapefile.Reader(str(find_shapefile(temp_dir)), encoding="utf-8")
        connection = sqlite3.connect(db_path)
        db_rows = connection.execute(
            """
            SELECT _id, zone_code, zone_class, lu_desc, minx, miny, maxx, maxy,
                   vertex_count, geometry
            FROM zones ORDER BY _id
            """
        ).fetchall()

        results["zip_feature_count"] = len(reader)
        results["db_feature_count"] = len(db_rows)
        zip_classes = Counter()
        db_classes = Counter(row[2] for row in db_rows)
        zip_codes = Counter()
        db_codes = Counter(row[1] for row in db_rows)

        for index, shape_record in enumerate(reader.iterShapeRecords()):
            record = shape_record.record.as_dict()
            shape = shape_record.shape
            source_code = text(record.get("zone_code"))
            source_class = text(record.get("zone_class"))
            source_desc = text(record.get("lu_desc"))
            zip_codes[source_code] += 1
            zip_classes[source_class] += 1
            results["zip_total_vertex_count"] += len(shape.points)

            if index >= len(db_rows):
                continue
            row = db_rows[index]
            rings = decode_parts(row[9])
            db_vertices = vertex_count(rings)
            results["db_total_vertex_count"] += db_vertices
            if source_code != row[1]:
                results["zone_code_mismatches"] += 1
            if source_class != row[2]:
                results["zone_class_mismatches"] += 1
            if source_desc != row[3]:
                results["lu_desc_mismatches"] += 1
            if len(shape.points) != row[8] or len(shape.points) != db_vertices:
                results["features_with_changed_vertex_count"] += 1

            source_bbox = tuple(map(float, shape.bbox))
            stored_bbox = tuple(map(float, row[4:8]))
            decoded_bbox = bbox(rings)
            bbox_difference = max(
                max_bbox_difference(source_bbox, stored_bbox),
                max_bbox_difference(source_bbox, decoded_bbox),
            )
            if bbox_difference != 0:
                results["features_with_changed_bbox"] += 1
            results["max_bbox_difference"] = max(
                results["max_bbox_difference"], bbox_difference
            )

            source_parts = list(shape.parts) + [len(shape.points)]
            source_rings = [
                shape.points[source_parts[i]:source_parts[i + 1]]
                for i in range(len(source_parts) - 1)
            ]
            area_difference = abs(
                geometry_area(source_rings) - geometry_area(rings)
            )
            if area_difference > 100:
                results["features_with_area_difference_gt_100"] += 1
            if area_difference > 1000:
                results["features_with_area_difference_gt_1000"] += 1

        if len(db_rows) > len(reader):
            for row in db_rows[len(reader):]:
                results["db_total_vertex_count"] += row[8]

        results["zip_zone_class_count"] = len(zip_classes)
        results["db_zone_class_count"] = len(db_classes)
        results["zip_zone_code_count"] = len(zip_codes)
        results["db_zone_code_count"] = len(db_codes)
        results["missing_zone_classes"] = sorted(set(zip_classes) - set(db_classes))
        results["extra_zone_classes"] = sorted(set(db_classes) - set(zip_classes))
        results["missing_zone_codes"] = sorted(set(zip_codes) - set(db_codes))
        results["extra_zone_codes"] = sorted(set(db_codes) - set(zip_codes))
        connection.close()
        reader.close()
    return results


def main():
    parser = argparse.ArgumentParser(description="Audit GeoCamera zoning database.")
    parser.add_argument("zip_path")
    parser.add_argument("--db", default="app/src/main/assets/zones.db")
    parser.add_argument("--json", dest="json_path")
    args = parser.parse_args()
    results = audit(args.zip_path, args.db)
    for key, value in results.items():
        print(f"{key}: {value}")
    if args.json_path:
        output = Path(args.json_path)
        output.parent.mkdir(parents=True, exist_ok=True)
        output.write_text(json.dumps(results, indent=2) + "\n", encoding="utf-8")

    exact_fields = [
        "zone_code_mismatches",
        "zone_class_mismatches",
        "lu_desc_mismatches",
        "features_with_changed_vertex_count",
        "features_with_changed_bbox",
        "features_with_area_difference_gt_100",
        "features_with_area_difference_gt_1000",
    ]
    failed = (
        results["zip_feature_count"] != results["db_feature_count"]
        or results["zip_total_vertex_count"] != results["db_total_vertex_count"]
        or any(results[name] for name in exact_fields)
        or any(
            results[name]
            for name in (
                "missing_zone_classes",
                "extra_zone_classes",
                "missing_zone_codes",
                "extra_zone_codes",
            )
        )
    )
    raise SystemExit(1 if failed else 0)


if __name__ == "__main__":
    main()
