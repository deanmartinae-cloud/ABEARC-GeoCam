#!/usr/bin/env python3
import argparse
import os
import sqlite3
import struct
import zipfile


GEOMETRY_MAGIC = 0x31424441  # ADB1, little-endian.
SCHEMA_VERSION = "1"


def read_zip_member(zip_file, suffix):
    matches = [name for name in zip_file.namelist() if name.lower().endswith(suffix)]
    if not matches:
        raise FileNotFoundError(f"Missing {suffix} member in boundary zip.")
    return matches[0], zip_file.read(matches[0])


def read_cpg(zip_file):
    try:
        _, data = read_zip_member(zip_file, ".cpg")
        value = data.decode("ascii", "ignore").strip()
        return value or "utf-8"
    except FileNotFoundError:
        return "utf-8"


def read_dbf_records(data, encoding):
    if len(data) < 32:
        raise ValueError("Invalid DBF header.")
    record_count, header_len, record_len = struct.unpack("<IHH", data[4:12])
    fields = []
    offset = 32
    field_offset = 1
    while offset < len(data) and data[offset] != 0x0D:
        desc = data[offset:offset + 32]
        name = desc[:11].split(b"\x00", 1)[0].decode("ascii", "replace").strip()
        length = desc[16]
        fields.append((name, field_offset, length))
        field_offset += length
        offset += 32

    records = []
    for i in range(record_count):
        start = header_len + i * record_len
        row = data[start:start + record_len]
        if len(row) < record_len or row[:1] == b"*":
            records.append({})
            continue
        values = {}
        for name, field_start, length in fields:
            raw = row[field_start:field_start + length]
            values[name.lower()] = raw.decode(encoding, "replace").strip().strip("\x00")
        records.append(values)
    return records


def read_shp_polygons(data):
    if len(data) < 100:
        raise ValueError("Invalid SHP header.")
    shapes = []
    offset = 100
    while offset + 8 <= len(data):
        _, content_words = struct.unpack(">ii", data[offset:offset + 8])
        offset += 8
        content_len = content_words * 2
        content = data[offset:offset + content_len]
        offset += content_len
        if len(content) < 4:
            shapes.append([])
            continue

        shape_type = struct.unpack("<i", content[:4])[0]
        if shape_type == 0:
            shapes.append([])
            continue
        if shape_type not in (5, 15, 25):
            raise ValueError(f"Unsupported shapefile shape type: {shape_type}")
        if len(content) < 44:
            raise ValueError("Invalid polygon record.")

        num_parts, num_points = struct.unpack("<ii", content[36:44])
        parts_start = 44
        points_start = parts_start + num_parts * 4
        parts = list(struct.unpack("<" + "i" * num_parts, content[parts_start:points_start]))
        points_end = points_start + num_points * 16
        points = [
            struct.unpack("<dd", content[points_start + i * 16:points_start + (i + 1) * 16])
            for i in range(num_points)
        ]

        rings = []
        for index, start in enumerate(parts):
            end = parts[index + 1] if index + 1 < len(parts) else num_points
            ring = points[start:end]
            if len(ring) >= 3:
                if ring[0] != ring[-1]:
                    ring = ring + [ring[0]]
                rings.append(ring)
        shapes.append(rings)
    return shapes


def encode_geometry(rings):
    out = bytearray()
    out.extend(struct.pack("<ii", GEOMETRY_MAGIC, len(rings)))
    for ring in rings:
        out.extend(struct.pack("<i", len(ring)))
        for x, y in ring:
            out.extend(struct.pack("<dd", x, y))
    return bytes(out)


def bbox_for_rings(rings):
    xs = [x for ring in rings for x, _ in ring]
    ys = [y for ring in rings for _, y in ring]
    if not xs or not ys:
        return None
    return min(xs), max(xs), min(ys), max(ys)


def clean_text(value):
    value = (value or "").strip()
    return "" if value.lower() == "null" else value


def build_database(zip_path, output_path):
    with zipfile.ZipFile(zip_path) as z:
        encoding = read_cpg(z)
        _, dbf_data = read_zip_member(z, ".dbf")
        _, shp_data = read_zip_member(z, ".shp")
        records = read_dbf_records(dbf_data, encoding)
        shapes = read_shp_polygons(shp_data)

    if len(records) != len(shapes):
        raise ValueError(f"DBF/SHP record count mismatch: {len(records)} vs {len(shapes)}")

    os.makedirs(os.path.dirname(output_path), exist_ok=True)
    temp_path = output_path + ".tmp"
    if os.path.exists(temp_path):
        os.remove(temp_path)
    if os.path.exists(output_path):
        os.remove(output_path)

    conn = sqlite3.connect(temp_path)
    try:
        conn.execute("PRAGMA journal_mode=OFF")
        conn.execute("PRAGMA synchronous=OFF")
        conn.execute("CREATE TABLE metadata (key TEXT PRIMARY KEY, value TEXT NOT NULL)")
        conn.execute(
            "CREATE TABLE boundaries ("
            "_id INTEGER PRIMARY KEY, "
            "barangay TEXT NOT NULL, "
            "district TEXT NOT NULL, "
            "minx REAL NOT NULL, maxx REAL NOT NULL, "
            "miny REAL NOT NULL, maxy REAL NOT NULL, "
            "geometry BLOB NOT NULL)"
        )
        conn.execute("CREATE VIRTUAL TABLE boundary_rtree USING rtree(_id, minx, maxx, miny, maxy)")
        conn.execute("INSERT INTO metadata(key, value) VALUES('schema_version', ?)", (SCHEMA_VERSION,))
        conn.execute("INSERT INTO metadata(key, value) VALUES('source', ?)", (os.path.basename(zip_path),))
        conn.execute("INSERT INTO metadata(key, value) VALUES('geometry_magic', ?)", (str(GEOMETRY_MAGIC),))

        inserted = 0
        for row_id, (record, rings) in enumerate(zip(records, shapes), start=1):
            bbox = bbox_for_rings(rings)
            if bbox is None:
                continue
            barangay = clean_text(record.get("descrptn"))
            district = clean_text(record.get("admin_dist"))
            minx, maxx, miny, maxy = bbox
            geometry = encode_geometry(rings)
            conn.execute(
                "INSERT INTO boundaries(_id, barangay, district, minx, maxx, miny, maxy, geometry) "
                "VALUES (?, ?, ?, ?, ?, ?, ?, ?)",
                (row_id, barangay, district, minx, maxx, miny, maxy, geometry)
            )
            conn.execute(
                "INSERT INTO boundary_rtree(_id, minx, maxx, miny, maxy) VALUES (?, ?, ?, ?, ?)",
                (row_id, minx, maxx, miny, maxy)
            )
            inserted += 1
        conn.commit()
    finally:
        conn.close()

    os.replace(temp_path, output_path)
    return inserted


def main():
    parser = argparse.ArgumentParser()
    parser.add_argument("zip_path")
    parser.add_argument("output_path")
    args = parser.parse_args()
    count = build_database(args.zip_path, args.output_path)
    print(f"Wrote {count} boundaries to {args.output_path}")


if __name__ == "__main__":
    main()
