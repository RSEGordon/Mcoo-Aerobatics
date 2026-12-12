"""Build original, silent Fly 26.2 fixtures. No downloads, saves or player data."""
import json
from pathlib import Path
import struct
import uuid
import zipfile
import zlib


OUTPUT = Path(__file__).resolve().parents[2] / ".sandbox" / "packs"
FIXTURES = {
    "airplane": "AIRPLANE",
    "helicopter": "HELICOPTER",
    "helicopter_wind": "HELICOPTER",
    "helicopter_nostrafe": "HELICOPTER",
    "rotorcraft": "ROTORCRAFT",
    "rotorcraft_wind": "ROTORCRAFT",
    "quadcopter": "QUADCOPTER",
    "airship": "AIRSHIP",
}


def palette():
    """Four RGBA texels for the fuselage, nose, port and starboard markers."""
    def chunk(name, payload):
        return (struct.pack(">I", len(payload)) + name + payload
                + struct.pack(">I", zlib.crc32(name + payload)))

    row = bytes.fromhex("00 e1e8eaff eca52bff d03c43ff 0eb679ff")
    return (b"\x89PNG\r\n\x1a\n" + chunk(b"IHDR", struct.pack(">IIBBBBB", 4, 1, 8, 6, 0, 0, 0))
            + chunk(b"IDAT", zlib.compress(row)) + chunk(b"IEND", b""))


def marker(texture):
    """An asymmetric test jig with navigation colours and an upright tail fin."""
    elements = []

    def box(name, lower, upper, colour):
        faces = {face: {"uv": [colour + .1, .1, colour + .9, .9], "texture": 0}
                 for face in ("north", "south", "east", "west", "up", "down")}
        elements.append({"type": "cube", "name": name, "from": lower, "to": upper,
                         "faces": faces, "uuid": str(uuid.uuid5(uuid.NAMESPACE_OID, name))})

    box("body", [-4, 1, -18], [4, 6, 16], 0)
    box("nose", [-3, 2, 16], [3, 5, 21], 1)
    box("port", [4, 2, -1], [26, 4, 6], 2)
    box("starboard", [-26, 2, -1], [-4, 4, 6], 3)
    box("fin", [-1, 6, -18], [1, 13, -11], 1)
    box("tail", [-11, 5, -17], [11, 6, -13], 0)
    return {
        "meta": {"format_version": "4.10", "model_format": "free", "box_uv": False},
        "resolution": {"width": 4, "height": 1},
        "elements": elements, "outliner": [part["uuid"] for part in elements],
        "textures": [{"uuid": str(uuid.uuid5(uuid.NAMESPACE_OID, texture)), "id": "0",
                      "name": texture, "width": 4, "height": 1, "uv_width": 4, "uv_height": 1}],
    }


def build(name, profile):
    title = "Test / " + name.replace("_", " ").title()
    manifest = {
        "pack_format": 1, "pack_id": "aerobatics", "version": "1.0.0",
        "name": title, "author": "Mcoo Aerobatics", "license": "GPL-3.0-only",
        "vehicle_type": "AIR", "entry": "vehicle.json", "minecraft_version": "26.2",
    }
    model = "test_" + name + ".bbmodel"
    texture = "test_" + name + ".png"
    properties = {"engineSpeed": .04, "verticalSpeed": .035, "yawSpeed": 2,
                  "pitchSpeed": 2, "rollFactor": 30, "wind": .025 if name.endswith("_wind") else 0}
    if profile == "HELICOPTER" and not name.endswith("_nostrafe"):
        properties.update(helicopterStrafeSpeed=.04)
    if profile == "AIRPLANE":
        # Ground pitch gives positive vertical thrust after the take-off roll.
        properties.update(groundPitch=5, lift=.2, friction=.003, horizontalDecay=.99,
                          verticalDecay=.99, pushSpeed=.02)
    vehicle = {
        "schema_version": 3, "id": "aerobatics:" + name, "type": "AIR",
        "flight_profile": profile, "display": {"name": title},
        "model": {"file": model, "textures": [{"name": texture, "file": texture}]},
        "properties": properties, "altitude": {"max_y": 300},
        "hitbox": {"width": 1.8, "height": .85},
        "passengerPositions": [[{"x": 0, "y": .45, "z": -.25}]],
        "camera": {"first_person": {"eye_height": .75},
                   "third_person": {"distance": 4, "y_offset": .2}},
        "sound": {"engine": "", "engine_start": "", "volume": 0},
        "research": {"levels": 1},
        "craft": {"materials": [{"item": "minecraft:bamboo", "count": 1}]},
        "repair": {"materials": [{"item": "minecraft:bamboo", "count": 1}],
                   "health_per_batch": 50},
        "fuel_system": {"enabled": True, "capacity": 1000, "blocks_per_fuel": 100,
                        "accepted": "minecraft:coal"},
        "limits": {"max_owned": 4, "max_health": 100, "min_durability": 1},
    }
    entries = {"manifest.json": manifest, "vehicle.json": vehicle,
               "models/" + model: marker(texture), "textures/" + texture: palette()}
    with zipfile.ZipFile(OUTPUT / (name + ".zip"), "w") as archive:
        for path, item in entries.items():
            payload = item if isinstance(item, bytes) else json.dumps(item, indent=2).encode()
            archive.writestr(zipfile.ZipInfo(path), payload, compress_type=zipfile.ZIP_DEFLATED)


if __name__ == "__main__":
    OUTPUT.mkdir(parents=True, exist_ok=True)
    for fixture, flight_profile in FIXTURES.items():
        build(fixture, flight_profile)
        print("aerobatics:" + fixture, flight_profile)
