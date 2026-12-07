"""
Renders the PakMap player-car sprites from a 3D car model (glTF/GLB) with Blender.

Outputs (transparent PNG, soft ground shadow):
  car_rear.png - seen from behind and above, matching the map's third-person camera tilt
  car_top.png  - seen from straight above, nose pointing up

Usage (headless):
  blender -b --factory-startup -P render_car_sprites.py -- --model scene.gltf --out <dir>
          [--yaw 0] [--tilt 60] [--size 512] [--preview]

  --yaw      extra rotation (degrees) if the model's nose doesn't end up pointing +Y
  --tilt     map camera tilt in degrees from straight-down (PakMap TPP uses 60)
  --preview  also render 4 side views to check which way the model faces
"""
import argparse
import math
import os
import sys

import bpy
from mathutils import Vector


def parse_args():
    argv = sys.argv[sys.argv.index("--") + 1:] if "--" in sys.argv else []
    p = argparse.ArgumentParser()
    p.add_argument("--model", required=True)
    p.add_argument("--out", required=True)
    p.add_argument("--yaw", type=float, default=0.0)
    p.add_argument("--tilt", type=float, default=60.0)
    p.add_argument("--size", type=int, default=512)
    p.add_argument("--samples", type=int, default=48)
    p.add_argument("--preview", action="store_true")
    return p.parse_args(argv)


def reset_scene():
    bpy.ops.wm.read_factory_settings(use_empty=True)


def import_model(path):
    ext = os.path.splitext(path)[1].lower()
    if ext in (".gltf", ".glb"):
        bpy.ops.import_scene.gltf(filepath=path)
    elif ext == ".fbx":
        bpy.ops.import_scene.fbx(filepath=path)
    elif ext == ".obj":
        bpy.ops.wm.obj_import(filepath=path)
    else:
        raise SystemExit(f"Unsupported model format: {ext}")


def mesh_objects():
    return [o for o in bpy.context.scene.objects if o.type == "MESH"]


def world_bbox(objs):
    lo = Vector((math.inf,) * 3)
    hi = Vector((-math.inf,) * 3)
    for o in objs:
        for corner in o.bound_box:
            w = o.matrix_world @ Vector(corner)
            lo = Vector(map(min, lo, w))
            hi = Vector(map(max, hi, w))
    return lo, hi


def normalize_car(yaw_deg):
    """Parents everything to one root, centres it on the ground, length along Y, nose +Y."""
    objs = mesh_objects()
    if not objs:
        raise SystemExit("Model contains no meshes")
    root = bpy.data.objects.new("CarRoot", None)
    bpy.context.scene.collection.objects.link(root)
    for o in bpy.context.scene.objects:
        if o is not root and o.parent is None:
            o.parent = root

    bpy.context.view_layer.update()
    lo, hi = world_bbox(objs)
    size = hi - lo
    # Car length is the longest horizontal dimension; rotate it onto Y.
    if size.x > size.y:
        root.rotation_euler.z += math.radians(90)
    root.rotation_euler.z += math.radians(yaw_deg)
    bpy.context.view_layer.update()

    lo, hi = world_bbox(objs)
    centre = (lo + hi) / 2
    root.location -= Vector((centre.x, centre.y, lo.z))  # wheels on z=0, centred
    bpy.context.view_layer.update()
    lo, hi = world_bbox(objs)
    return hi - lo


def setup_render(size, samples):
    scene = bpy.context.scene
    scene.render.engine = "CYCLES"
    scene.cycles.device = "CPU"
    scene.cycles.samples = samples
    scene.cycles.use_denoising = True
    scene.render.film_transparent = True
    scene.render.image_settings.file_format = "PNG"
    scene.render.image_settings.color_mode = "RGBA"
    scene.render.resolution_x = size
    scene.render.resolution_y = size
    scene.render.resolution_percentage = 100
    # AgX keeps white paint from blowing out while staying punchy.
    scene.view_settings.view_transform = "AgX"
    scene.view_settings.look = "AgX - Medium High Contrast"

    # Soft daylight: sun + sky ambient, like the day map.
    world = bpy.data.worlds.new("Sky")
    world.use_nodes = True
    bg = world.node_tree.nodes["Background"]
    bg.inputs[0].default_value = (0.8, 0.86, 1.0, 1.0)
    bg.inputs[1].default_value = 0.55
    scene.world = world

    sun = bpy.data.lights.new("Sun", "SUN")
    sun.energy = 2.6
    sun.angle = math.radians(8)
    sun_obj = bpy.data.objects.new("Sun", sun)
    sun_obj.rotation_euler = (math.radians(35), math.radians(10), math.radians(-30))
    scene.collection.objects.link(sun_obj)


def add_shadow_catcher(car_size):
    bpy.ops.mesh.primitive_plane_add(size=max(car_size.x, car_size.y) * 3, location=(0, 0, 0))
    plane = bpy.context.active_object
    plane.is_shadow_catcher = True
    plane.name = "ShadowCatcher"


def add_camera():
    cam = bpy.data.cameras.new("Cam")
    cam.type = "ORTHO"
    obj = bpy.data.objects.new("Cam", cam)
    bpy.context.scene.collection.objects.link(obj)
    bpy.context.scene.camera = obj
    return obj


def aim(cam_obj, yaw_deg, tilt_deg, car_size, margin=1.18):
    """Places an orthographic camera looking at the car.
    yaw 0 = from behind (camera at -Y looking +Y); tilt = degrees from straight down."""
    tilt = math.radians(tilt_deg)
    yaw = math.radians(yaw_deg)
    dist = 50.0
    target = Vector((0, 0, car_size.z * 0.4))
    direction = Vector((
        -math.sin(yaw) * math.sin(tilt) * -1,
        -math.cos(yaw) * math.sin(tilt),
        math.cos(tilt),
    ))
    cam_obj.location = target + direction * dist
    cam_obj.rotation_euler = (target - cam_obj.location).to_track_quat("-Z", "Y").to_euler()

    # Fit: project the car's bounding box onto the camera plane.
    bpy.context.view_layer.update()
    inv = cam_obj.matrix_world.inverted()
    half = car_size / 2
    pts = []
    for sx in (-1, 1):
        for sy in (-1, 1):
            for z in (0, car_size.z):
                p = inv @ Vector((sx * half.x, sy * half.y, z))
                pts.append(p)
    w = max(p.x for p in pts) - min(p.x for p in pts)
    h = max(p.y for p in pts) - min(p.y for p in pts)
    cam_obj.data.ortho_scale = max(w, h) * margin
    cx = (max(p.x for p in pts) + min(p.x for p in pts)) / 2
    cy = (max(p.y for p in pts) + min(p.y for p in pts)) / 2
    cam_obj.data.shift_x = cx / cam_obj.data.ortho_scale
    cam_obj.data.shift_y = cy / cam_obj.data.ortho_scale


def render(path):
    bpy.context.scene.render.filepath = path
    bpy.ops.render.render(write_still=True)
    print(f"[render] {path}")


def main():
    args = parse_args()
    os.makedirs(args.out, exist_ok=True)
    reset_scene()
    import_model(args.model)
    car_size = normalize_car(args.yaw)
    print(f"[car] size (m): {car_size.x:.2f} x {car_size.y:.2f} x {car_size.z:.2f}")
    setup_render(args.size, args.samples)
    # No shadow catcher: its light "ground" pixels leave a halo on dark map themes.
    # The app draws its own soft dark shadow under the car instead.
    cam = add_camera()

    if args.preview:
        for name, yaw in (("from_minus_y", 0), ("from_plus_y", 180), ("from_minus_x", 90), ("from_plus_x", 270)):
            aim(cam, yaw, 70, car_size)
            render(os.path.join(args.out, f"preview_{name}.png"))
        return

    aim(cam, 0, args.tilt, car_size)
    render(os.path.join(args.out, "car_rear.png"))
    aim(cam, 0, 0.01, car_size)
    render(os.path.join(args.out, "car_top.png"))


main()
