#!/usr/bin/env python3
"""Generate the tiny, self-contained glTF binary used by the Android preview."""

from __future__ import annotations

import json
import struct
from pathlib import Path


OUT = Path(__file__).resolve().parents[1] / "android/app/src/main/assets/kraft_scene.glb"

# Flat-shaded cube: four independent vertices and a normal for each face.
faces = [
    ((1, 0, 0), ((.5, -.5, -.5), (.5, .5, -.5), (.5, .5, .5), (.5, -.5, .5))),
    ((-1, 0, 0), ((-.5, -.5, .5), (-.5, .5, .5), (-.5, .5, -.5), (-.5, -.5, -.5))),
    ((0, 1, 0), ((-.5, .5, .5), (.5, .5, .5), (.5, .5, -.5), (-.5, .5, -.5))),
    ((0, -1, 0), ((-.5, -.5, -.5), (.5, -.5, -.5), (.5, -.5, .5), (-.5, -.5, .5))),
    ((0, 0, 1), ((-.5, -.5, .5), (.5, -.5, .5), (.5, .5, .5), (-.5, .5, .5))),
    ((0, 0, -1), ((.5, -.5, -.5), (-.5, -.5, -.5), (-.5, .5, -.5), (.5, .5, -.5))),
]

positions: list[tuple[float, float, float]] = []
normals: list[tuple[float, float, float]] = []
cube_indices: list[int] = []
for normal, vertices in faces:
    base = len(positions)
    positions.extend(vertices)
    normals.extend([normal] * 4)
    cube_indices.extend((base, base + 1, base + 2, base, base + 2, base + 3))

# A small ground plane so the cube has a visible contact surface without making
# the cube disappear when ModelViewer normalizes the scene to its unit cube.
ground_base = len(positions)
positions.extend(((-1.35, -.56, 1.35), (1.35, -.56, 1.35), (1.35, -.56, -1.35), (-1.35, -.56, -1.35)))
normals.extend([(0, 1, 0)] * 4)
ground_indices = [ground_base, ground_base + 1, ground_base + 2, ground_base, ground_base + 2, ground_base + 3]

chunks: list[bytes] = []
offsets: list[tuple[int, int]] = []
def append_aligned(data: bytes) -> None:
    current = sum(len(chunk) for chunk in chunks)
    padding = (-current) % 4
    if padding:
        chunks.append(b"\0" * padding)
        current += padding
    chunks.append(data)
    offsets.append((current, len(data)))

append_aligned(b"".join(struct.pack("<3f", *p) for p in positions))
append_aligned(b"".join(struct.pack("<3f", *n) for n in normals))
append_aligned(b"".join(struct.pack("<H", i) for i in cube_indices))
append_aligned(b"".join(struct.pack("<H", i) for i in ground_indices))
binary = b"".join(chunks)

pos_min = [min(p[i] for p in positions) for i in range(3)]
pos_max = [max(p[i] for p in positions) for i in range(3)]
views = [
    {"buffer": 0, "byteOffset": offsets[0][0], "byteLength": offsets[0][1], "target": 34962},
    {"buffer": 0, "byteOffset": offsets[1][0], "byteLength": offsets[1][1], "target": 34962},
    {"buffer": 0, "byteOffset": offsets[2][0], "byteLength": offsets[2][1], "target": 34963},
    {"buffer": 0, "byteOffset": offsets[3][0], "byteLength": offsets[3][1], "target": 34963},
]
gltf = {
    "asset": {"version": "2.0", "generator": "Kraft Android preview scene"},
    "scene": 0,
    "scenes": [{"nodes": [0]}],
    "nodes": [{"name": "Kraft cube and ground", "mesh": 0}],
    "meshes": [{"name": "Kraft demo", "primitives": [
        {"attributes": {"POSITION": 0, "NORMAL": 1}, "indices": 2, "material": 0, "mode": 4},
        {"attributes": {"POSITION": 0, "NORMAL": 1}, "indices": 3, "material": 1, "mode": 4},
    ]}],
    "materials": [
        {"name": "Kraft orange", "pbrMetallicRoughness": {
            "baseColorFactor": [0.86, 0.29, 0.075, 1.0],
            "metallicFactor": 0.28,
            "roughnessFactor": 0.34,
        }},
        {"name": "Ground gray", "pbrMetallicRoughness": {
            "baseColorFactor": [0.31, 0.33, 0.37, 1.0],
            "metallicFactor": 0.0,
            "roughnessFactor": 0.88,
        }},
    ],
    "buffers": [{"byteLength": len(binary)}],
    "bufferViews": views,
    "accessors": [
        {"bufferView": 0, "componentType": 5126, "count": len(positions), "type": "VEC3", "min": pos_min, "max": pos_max},
        {"bufferView": 1, "componentType": 5126, "count": len(normals), "type": "VEC3"},
        {"bufferView": 2, "componentType": 5123, "count": len(cube_indices), "type": "SCALAR", "min": [0], "max": [23]},
        {"bufferView": 3, "componentType": 5123, "count": len(ground_indices), "type": "SCALAR", "min": [24], "max": [27]},
    ],
}

json_chunk = json.dumps(gltf, separators=(",", ":")).encode("utf-8")
json_chunk += b" " * ((-len(json_chunk)) % 4)
binary += b"\0" * ((-len(binary)) % 4)
length = 12 + 8 + len(json_chunk) + 8 + len(binary)
OUT.parent.mkdir(parents=True, exist_ok=True)
with OUT.open("wb") as f:
    f.write(struct.pack("<4sII", b"glTF", 2, length))
    f.write(struct.pack("<II", len(json_chunk), 0x4E4F534A))
    f.write(json_chunk)
    f.write(struct.pack("<II", len(binary), 0x004E4942))
    f.write(binary)
print(f"Wrote {OUT} ({length} bytes, {len(positions)} vertices)")
