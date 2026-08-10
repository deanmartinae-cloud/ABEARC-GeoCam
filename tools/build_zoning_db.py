#!/usr/bin/env python3
import argparse
import os
import sqlite3
import tempfile
import zipfile
from pathlib import Path

import shapefile

from zoning_db_common import encode_parts

SCHEMA_VERSION = "2"


def find_shapefile(root):
    files = list(Path(root).rglob("*.shp"))
    if len(files) != 1:
        raise RuntimeError(f"Expected exactly one shapefile, found {len(files)}")
    return files[0]


def text(value):
    return "" if value is None else str(value).strip()


def build(zip_path, output_path):
    output_path = Path(output_path)
    output_path.parent.mkdir(parents=True, exist_ok=True)
    temp_output = output_path.with_suffix(".db.tmp")
    if temp_output.exists():
        temp_output.unlink()

    with tempfile.TemporaryDirectory(prefix="zoning_source_") as temp_dir:
        with zipfile.ZipFile(zip_path) as archive:
            archive.extractall(temp_dir)
        shp_path = find_shapefile(temp_dir)
        reader = shapefile.Reader(str(shp_path), encoding="utf-8")
        if reader.shapeType != shapefile.POLYGONZ:
            raise RuntimeError(f"Expected POLYGONZ, found {reader.shapeTypeName}")
        feature_count = len(reader)

        connection = sqlite3.connect(temp_output)
        connection.execute("PRAGMA journal_mode=OFF")
        connection.execute("PRAGMA synchronous=OFF")
        connection.execute("PRAGMA temp_store=MEMORY")
        connection.executescript(
            """
            CREATE TABLE metadata (
                key TEXT PRIMARY KEY,
                value TEXT NOT NULL
            );
            CREATE TABLE zones (
                _id INTEGER PRIMARY KEY,
                source_id INTEGER,
                objectid INTEGER,
                zone_code TEXT NOT NULL,
                zone_class TEXT NOT NULL,
                lu_code TEXT,
                lu_desc TEXT,
                shape_leng REAL,
                source_area REAL,
                zone_id TEXT,
                no_id INTEGER,
                minx REAL NOT NULL,
                miny REAL NOT NULL,
                maxx REAL NOT NULL,
                maxy REAL NOT NULL,
                vertex_count INTEGER NOT NULL,
                part_count INTEGER NOT NULL,
                geometry BLOB NOT NULL
            );
            CREATE VIRTUAL TABLE zone_rtree USING rtree(
                _id,
                minx, maxx,
                miny, maxy
            );
            CREATE INDEX idx_zone_class ON zones(zone_class);
            CREATE INDEX idx_zone_code ON zones(zone_code);
            """
        )
        connection.executemany(
            "INSERT INTO metadata(key,value) VALUES(?,?)",
            [
                ("schema_version", SCHEMA_VERSION),
                ("source", Path(zip_path).name),
                ("crs", Path(shp_path).with_suffix(".prj").read_text(encoding="utf-8").strip()),
                ("geometry_encoding", "ZDB1 little-endian float64 XY parts"),
                ("simplified", "false"),
            ],
        )
        connection.commit()

        insert_zone = """
            INSERT INTO zones(
                _id, source_id, objectid, zone_code, zone_class, lu_code, lu_desc,
                shape_leng, source_area, zone_id, no_id,
                minx, miny, maxx, maxy, vertex_count, part_count, geometry
            ) VALUES(?,?,?,?,?,?,?,?,?,?,?,?,?,?,?,?,?,?)
        """
        insert_rtree = "INSERT INTO zone_rtree VALUES(?,?,?,?,?)"
        total_vertices = 0

        connection.execute("BEGIN")
        for row_id, shape_record in enumerate(reader.iterShapeRecords(), start=1):
            record = shape_record.record.as_dict()
            shape = shape_record.shape
            geometry = encode_parts(shape.points, shape.parts)
            minx, miny, maxx, maxy = map(float, shape.bbox)
            vertices = len(shape.points)
            parts = len(shape.parts)
            total_vertices += vertices
            connection.execute(
                insert_zone,
                (
                    row_id,
                    record.get("id"),
                    record.get("objectid"),
                    text(record.get("zone_code")),
                    text(record.get("zone_class")),
                    text(record.get("lu_code")),
                    text(record.get("lu_desc")),
                    record.get("shape_leng"),
                    record.get("area"),
                    text(record.get("zone_id")),
                    record.get("no_id"),
                    minx,
                    miny,
                    maxx,
                    maxy,
                    vertices,
                    parts,
                    sqlite3.Binary(geometry),
                ),
            )
            connection.execute(insert_rtree, (row_id, minx, maxx, miny, maxy))
            if row_id % 5000 == 0:
                print(f"Imported {row_id:,} features")
        connection.execute(
            "INSERT INTO metadata(key,value) VALUES('feature_count',?)", (str(feature_count),)
        )
        connection.execute(
            "INSERT INTO metadata(key,value) VALUES('vertex_count',?)", (str(total_vertices),)
        )
        connection.commit()
        connection.execute("ANALYZE")
        connection.execute("VACUUM")
        connection.close()
        reader.close()

    os.replace(temp_output, output_path)
    print(f"Built {output_path}")
    print(f"Features: {feature_count:,}")
    print(f"Vertices: {total_vertices:,}")
    print(f"Size: {output_path.stat().st_size / 1024 / 1024:.2f} MiB")


def main():
    parser = argparse.ArgumentParser(description="Build exact GeoCamera zoning database.")
    parser.add_argument("zip_path")
    parser.add_argument(
        "--output", default="app/src/main/assets/zones.db", help="Output SQLite database"
    )
    args = parser.parse_args()
    build(args.zip_path, args.output)


if __name__ == "__main__":
    main()
