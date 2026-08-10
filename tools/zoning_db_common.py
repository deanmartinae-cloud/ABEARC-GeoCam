#!/usr/bin/env python3
import math
import struct

GEOMETRY_MAGIC = b"ZDB1"


def encode_parts(points, part_starts):
    starts = list(part_starts) + [len(points)]
    chunks = [GEOMETRY_MAGIC, struct.pack("<I", len(starts) - 1)]
    for index in range(len(starts) - 1):
        ring = points[starts[index]:starts[index + 1]]
        chunks.append(struct.pack("<I", len(ring)))
        chunks.append(b"".join(struct.pack("<dd", float(x), float(y)) for x, y in ring))
    return b"".join(chunks)


def decode_parts(blob):
    view = memoryview(blob)
    if bytes(view[:4]) != GEOMETRY_MAGIC:
        raise ValueError("Unsupported zoning geometry encoding")
    offset = 4
    ring_count = struct.unpack_from("<I", view, offset)[0]
    offset += 4
    rings = []
    for _ in range(ring_count):
        point_count = struct.unpack_from("<I", view, offset)[0]
        offset += 4
        ring = []
        for _ in range(point_count):
            ring.append(struct.unpack_from("<dd", view, offset))
            offset += 16
        rings.append(ring)
    if offset != len(view):
        raise ValueError("Trailing bytes in zoning geometry")
    return rings


def point_in_rings(rings, px, py):
    inside = False
    for ring in rings:
        if point_in_ring(ring, px, py):
            inside = not inside
    return inside


def point_in_ring(ring, px, py):
    if len(ring) < 4:
        return False
    inside = False
    xj, yj = ring[-1]
    for xi, yi in ring:
        if point_on_segment(px, py, xi, yi, xj, yj):
            return True
        if (yi > py) != (yj > py):
            cross_x = (xj - xi) * (py - yi) / (yj - yi) + xi
            if px < cross_x:
                inside = not inside
        xj, yj = xi, yi
    return inside


def point_on_segment(px, py, ax, ay, bx, by):
    scale = max(1.0, abs(ax), abs(ay), abs(bx), abs(by))
    epsilon = scale * 1e-12
    cross = (px - ax) * (by - ay) - (py - ay) * (bx - ax)
    if abs(cross) > epsilon:
        return False
    return (
        min(ax, bx) - epsilon <= px <= max(ax, bx) + epsilon
        and min(ay, by) - epsilon <= py <= max(ay, by) + epsilon
    )


def vertex_count(rings):
    return sum(len(ring) for ring in rings)


def bbox(rings):
    xs = [x for ring in rings for x, _ in ring]
    ys = [y for ring in rings for _, y in ring]
    return min(xs), min(ys), max(xs), max(ys)


def signed_area(ring):
    if len(ring) < 3:
        return 0.0
    total = 0.0
    xj, yj = ring[-1]
    for xi, yi in ring:
        total += xj * yi - xi * yj
        xj, yj = xi, yi
    return total / 2.0


def geometry_area(rings):
    return abs(sum(signed_area(ring) for ring in rings))


def max_bbox_difference(left, right):
    return max(abs(a - b) for a, b in zip(left, right))

