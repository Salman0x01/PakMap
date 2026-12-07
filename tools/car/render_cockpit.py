"""
Renders the PakMap cockpit overlay: the Civic's interior seen from the driver's seat
(right-hand drive, as in Pakistan), with every window fully transparent so the live 3D map
shows through. The app draws it over the map in cockpit view.

Usage (headless):
  blender -b --factory-startup -P render_cockpit.py -- --model scene.gltf --out <dir>
          [--width 1280] [--height 750] [--fov 84] [--pitch -9] [--samples 48]

  --width/--height  output size; the app scales it to the screen width, bottom-anchored
  --fov             horizontal field of view in degrees
  --pitch           look up (+) / down (-) in degrees
"""
import argparse
import math
import os
import sys

import bpy
from mathutils import Euler

# Shared helpers (scene reset, import, normalisation, lighting) from the sprite renderer.
_HERE = os.path.dirname(os.path.abspath(__file__))
_src = open(os.path.join(_HERE, "render_car_sprites.py"), encoding="utf-8").read()
exec(_src.rsplit("\nmain()", 1)[0])

REAL_LENGTH_M = 4.56          # Civic Type R FK8 length, to convert model units to metres
# Driver's eye in metres: x right of centre (RHD), y from the car's centre (+ = forward), z height.
EYE = (0.36, -0.30, 1.20)


def parse():
    argv = sys.argv[sys.argv.index("--") + 1:] if "--" in sys.argv else []
    p = argparse.ArgumentParser()
    p.add_argument("--model", required=True)
    p.add_argument("--out", required=True)
    p.add_argument("--width", type=int, default=1280)
    p.add_argument("--height", type=int, default=750)
    p.add_argument("--fov", type=float, default=80.0)
    p.add_argument("--pitch", type=float, default=-8.0)
    p.add_argument("--samples", type=int, default=48)
    return p.parse_args(argv)


def make_windows_transparent():
    """Glass becomes a pure Transparent BSDF: alpha 0 in the PNG, so the map shows through."""
    for mat in bpy.data.materials:
        name = mat.name.lower()
        # "glass" = windows; "alphaalpha" = the model's tinted window film / sun strip.
        if "glass" not in name and "alphaalpha" not in name:
            continue
        mat.use_nodes = True
        nt = mat.node_tree
        nt.nodes.clear()
        out = nt.nodes.new("ShaderNodeOutputMaterial")
        tr = nt.nodes.new("ShaderNodeBsdfTransparent")
        tr.inputs[0].default_value = (1, 1, 1, 1)
        nt.links.new(tr.outputs[0], out.inputs[0])


def darken_inside_of_shell():
    """The model's body shell is one-sided paint: seen from inside (roof lining, pillars) it
    would be glossy white. Back faces get a dark trim colour instead, like a real cabin."""
    for mat in bpy.data.materials:
        if not mat.use_nodes or "glass" in mat.name.lower() or "alphaalpha" in mat.name.lower():
            continue
        nt = mat.node_tree
        out = next((n for n in nt.nodes if n.type == "OUTPUT_MATERIAL"), None)
        if out is None or not out.inputs[0].links:
            continue
        src = out.inputs[0].links[0].from_socket
        geo = nt.nodes.new("ShaderNodeNewGeometry")
        trim = nt.nodes.new("ShaderNodeBsdfDiffuse")
        trim.inputs[0].default_value = (0.035, 0.037, 0.042, 1)
        mix = nt.nodes.new("ShaderNodeMixShader")
        nt.links.new(geo.outputs["Backfacing"], mix.inputs[0])
        nt.links.new(src, mix.inputs[1])
        nt.links.new(trim.outputs[0], mix.inputs[2])
        nt.links.new(mix.outputs[0], out.inputs[0])


def paint_cabin_trim():
    """The model reuses its white body paint for the dashboard top and roof lining. In the
    cockpit those read as glare, so near-white texture areas become dark trim."""
    for mat in bpy.data.materials:
        if not mat.use_nodes:
            continue
        nt = mat.node_tree
        for bsdf in [n for n in nt.nodes if n.type == "BSDF_PRINCIPLED"]:
            base = bsdf.inputs["Base Color"]
            if base.links:
                src = base.links[0].from_socket
            else:
                rgb = nt.nodes.new("ShaderNodeRGB")
                rgb.outputs[0].default_value = base.default_value[:]
                src = rgb.outputs[0]
            bw = nt.nodes.new("ShaderNodeRGBToBW")
            gt = nt.nodes.new("ShaderNodeMath")
            gt.operation = "GREATER_THAN"
            gt.inputs[1].default_value = 0.22
            mix = nt.nodes.new("ShaderNodeMix")
            mix.data_type = "RGBA"
            mix.inputs["B"].default_value = (0.03, 0.032, 0.036, 1)
            nt.links.new(src, bw.inputs[0])
            nt.links.new(bw.outputs[0], gt.inputs[0])
            nt.links.new(gt.outputs[0], mix.inputs["Factor"])
            nt.links.new(src, mix.inputs["A"])
            nt.links.new(mix.outputs["Result"], base)
            bsdf.inputs["Roughness"].default_value = max(bsdf.inputs["Roughness"].default_value, 0.7)
            # Matte cabin: with clear windows the sky would otherwise glaze every surface grey.
            bsdf.inputs["Specular IOR Level"].default_value = 0.08


def remove_mirror(k):
    """Deletes the interior rear-view mirror (it would hide part of the road ahead)."""
    import bmesh
    lo = (-0.30 * k, (EYE[1] + 0.15) * k, 1.02 * k)
    hi = (0.30 * k, (EYE[1] + 1.10) * k, 1.33 * k)
    inside = lambda v: all(lo[i] <= v[i] <= hi[i] for i in range(3))
    for o in [o for o in bpy.context.scene.objects if o.type == "MESH"]:
        bm = bmesh.new()
        bm.from_mesh(o.data)
        mw = o.matrix_world
        doomed = [f for f in bm.faces if all(inside(mw @ v.co) for v in f.verts)]
        if doomed:
            bmesh.ops.delete(bm, geom=doomed, context="FACES")
            bm.to_mesh(o.data)
            print(f"[mirror] {o.name}: removed {len(doomed)} faces")
        bm.free()


def hide_bonnet():
    """No bonnet in view: more of the road and the route stays visible below the horizon."""
    for o in bpy.context.scene.objects:
        if o.type == "MESH" and any(m and "bonnet" in m.name.lower() for m in o.data.materials):
            o.hide_render = True


def light_cabin(k):
    """Soft fill from the windscreen so the dark dashboard still reads on a 1024x600 screen."""
    area = bpy.data.lights.new("CabinFill", "AREA")
    area.energy = 120.0 * k * k
    area.size = 1.4 * k
    obj = bpy.data.objects.new("CabinFill", area)
    obj.location = (0.0, 0.6 * k, 1.5 * k)
    obj.rotation_euler = Euler((math.radians(-60), 0, 0))  # points back/down into the cabin
    bpy.context.scene.collection.objects.link(obj)


def main():
    a = parse()
    os.makedirs(a.out, exist_ok=True)
    reset_scene()
    import_model(a.model)
    size = normalize_car(0)
    k = size.y / REAL_LENGTH_M  # model units per metre
    setup_render(a.width, a.samples)
    sc = bpy.context.scene
    sc.render.resolution_x, sc.render.resolution_y = a.width, a.height
    make_windows_transparent()
    darken_inside_of_shell()
    paint_cabin_trim()
    hide_bonnet()
    remove_mirror(k)
    bpy.context.scene.world.node_tree.nodes["Background"].inputs[1].default_value = 0.22
    light_cabin(k)

    cam = bpy.data.cameras.new("Eye")
    cam.type = "PERSP"
    cam.sensor_fit = "HORIZONTAL"
    cam.lens_unit = "FOV"
    cam.angle = math.radians(a.fov)
    cam.clip_start = 0.05 * k
    eye = bpy.data.objects.new("Eye", cam)
    sc.collection.objects.link(eye)
    sc.camera = eye
    eye.location = tuple(c * k for c in EYE)
    eye.rotation_euler = Euler((math.radians(90 + a.pitch), 0, 0))  # look along +Y

    path = os.path.join(a.out, "cockpit.png")
    sc.render.filepath = path
    bpy.ops.render.render(write_still=True)
    print(f"[render] {path}")


main()
