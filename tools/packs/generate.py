"""Build original, silent Fly 26.2 fixtures. No downloads, saves or player data."""
import json
from math import cos, sin, tau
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
    "droplet": "SPACESHIP",
}


def palette(transparent=False):
    """Marker texels plus an optional clear texel for light-only geometry."""
    def chunk(name, payload):
        return (struct.pack(">I", len(payload)) + name + payload
                + struct.pack(">I", zlib.crc32(name + payload)))

    row = bytes.fromhex("00 e1e8eaff eca52bff d03c43ff 0eb679ff")
    if transparent:
        row += bytes(4)
    width = (len(row) - 1) // 4
    return (b"\x89PNG\r\n\x1a\n" + chunk(b"IHDR", struct.pack(">IIBBBBB", width, 1, 8, 6, 0, 0, 0))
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
    return free_model(texture, elements)


def free_model(texture, elements, width=4):
    return {
        "meta": {"format_version": "4.10", "model_format": "free", "box_uv": False},
        "resolution": {"width": width, "height": 1},
        "elements": elements, "outliner": [part["uuid"] for part in elements],
        "textures": [{"uuid": str(uuid.uuid5(uuid.NAMESPACE_OID, texture)), "id": "0",
                      "name": texture, "width": width, "height": 1, "uv_width": width, "uv_height": 1}],
    }


def droplet(texture):
    """Single closed hull, with the blunt end at +Z and its bottom at Y=0."""
    sections = [(-25, .5), (-23, 1.3), (-20, 2.5), (-15, 4.5), (-9, 7.1),
                (-3, 9.4), (3, 10.8), (8, 11), (12, 10), (16, 8), (18, 5.2), (19, 2.7)]
    segments = 24
    radius_scale = 18 / 11
    vertices = {"tail": [0, 18, -31.2], "nose": [0, 18, 23.4]}
    rings = []
    for index, (z, radius) in enumerate(sections):
        ring = []
        for segment in range(segments):
            angle = tau * segment / segments
            key = f"r{index}_{segment}"
            vertices[key] = [round(radius_scale * radius * cos(angle), 5),
                             round(18 + radius_scale * radius * sin(angle), 5), round(z * 1.2, 5)]
            ring.append(key)
        rings.append(ring)

    faces = {}

    def face(*keys):
        faces[f"f{len(faces)}"] = {"texture": 0, "vertices": keys, "uv": {key: [.5, .5] for key in keys}}

    for segment in range(segments):
        following = (segment + 1) % segments
        face("tail", rings[0][following], rings[0][segment])
        for lower, upper in zip(rings, rings[1:]):
            face(lower[segment], lower[following], upper[following], upper[segment])
        face(rings[-1][segment], rings[-1][following], "nose")
    hull = mesh("hull", vertices, faces)
    model = free_model(texture, [hull, tail_ring()], width=5)
    model["meta"]["fly_hide_in_first_person"] = True
    return model


def mesh(name, vertices, faces):
    return {"type": "mesh", "name": name, "origin": [0, 0, 0],
            "vertices": vertices, "faces": faces,
            "uuid": str(uuid.uuid5(uuid.NAMESPACE_OID, "droplet_" + name))}


def tail_ring():
    """A single thin torus, drawn by Fly's emissive lamp pass through the tail axis."""
    around, sides = 48, 8
    major_radius, tube_radius = 8.8, .55
    vertices, faces = {}, {}

    def corner(segment, side):
        return f"r{segment % around}_{side % sides}"

    for segment in range(around):
        bearing = tau * segment / around
        for side in range(sides):
            cross_section = tau * side / sides
            radius = major_radius + tube_radius * cos(cross_section)
            vertices[corner(segment, side)] = [round(radius * cos(bearing), 5),
                                              round(18 + radius * sin(bearing), 5),
                                              round(-35.2 + tube_radius * sin(cross_section), 5)]
            quad = [corner(segment, side), corner(segment + 1, side),
                    corner(segment + 1, side + 1), corner(segment, side + 1)]
            # The base pass samples the fully transparent fifth texel.
            faces[f"f{len(faces)}"] = {"texture": 0, "vertices": quad,
                                       "uv": {key: [4.5, .5] for key in quad}}
    return mesh("tail_ring", vertices, faces)


def build(name, profile):
    is_droplet = name == "droplet"
    title = "Droplet / 水滴" if is_droplet else "Test / " + name.replace("_", " ").title()
    manifest = {
        "pack_format": 1, "pack_id": "aerobatics", "version": "1.0.3" if is_droplet else "1.0.0",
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
    if is_droplet:
        properties.update(yawSpeed=2.6, spaceshipForwardSpeed=45, spaceshipReverseSpeed=10,
                          spaceshipStrafeSpeed=10, spaceshipVerticalSpeed=8,
                          spaceshipAcceleration=54, spaceshipBraking=48)
        vehicle["limits"]["allowed_dimensions"] = ["minecraft:the_end"]
        vehicle["schema_version"] = 4
        vehicle["hitbox"] = {"width": 2, "height": 2}
        vehicle["passengerPositions"] = [[{"x": 0, "y": .43, "z": .44}]]
        vehicle["afterburner"] = {"enabled": True, "speed_multiplier": 55 / 45, "fuel_multiplier": 2.0}
        vehicle["research"] = {"levels": 0}
        vehicle["craft"] = {"materials": [
            {"item": "minecraft:heavy_core", "count": 64},
            {"item": "minecraft:redstone", "count": 32},
        ]}
        vehicle["limits"]["max_health"] = 150
        vehicle["repair"] = {
            "materials": [
                {"item": "minecraft:iron_ingot", "count": 4},
                {"item": "minecraft:diamond", "count": 1},
            ],
            "health_per_batch": 75,
        }
        vehicle["fuel_system"].update(blocks_per_fuel=130, accepted=[
            {"item": "minecraft:coal", "count": 1, "fuel_value": 1},
            {"item": "minecraft:charcoal", "count": 1, "fuel_value": 1},
            {"item": "minecraft:blaze_rod", "count": 1, "fuel_value": 1.5},
            {"item": "minecraft:blaze_powder", "count": 1, "fuel_value": .65},
        ])
        vehicle["camera"]["first_person"].update(z=1.7, eye_height=1.1)
        vehicle["camera"]["third_person"].update(distance=4.5, y_offset=.6)
        # Tail tip [0, 18, -31.2] in model pixels, expressed here in blocks.
        vehicle["trails"] = [{"x": 0, "y": 1.125, "z": -1.95, "min_speed": 6,
                              "interval": 1, "lifetime": 24, "spread": .025}]
        vehicle["actuators"] = {"lights": {"enabled": True, "definition_file": "lights/droplet.json"}}
    entries = {"manifest.json": manifest, "vehicle.json": vehicle,
               "models/" + model: droplet(texture) if is_droplet else marker(texture),
               "textures/" + texture: palette(transparent=is_droplet)}
    if is_droplet:
        entries["lights/droplet.json"] = [{
            "objectName": "tail_ring", "emissive": True, "independent": True, "color": "9DD8FF",
            "brightnessAnimations": [{"variable": "flight_speed", "animationType": "visibility", "clampMax": .46}],
        }]
    with zipfile.ZipFile(OUTPUT / (name + ".zip"), "w") as archive:
        for path, item in entries.items():
            payload = item if isinstance(item, bytes) else json.dumps(item, indent=2).encode()
            archive.writestr(zipfile.ZipInfo(path), payload, compress_type=zipfile.ZIP_DEFLATED)


if __name__ == "__main__":
    OUTPUT.mkdir(parents=True, exist_ok=True)
    for fixture, flight_profile in FIXTURES.items():
        build(fixture, flight_profile)
        print("aerobatics:" + fixture, flight_profile)
