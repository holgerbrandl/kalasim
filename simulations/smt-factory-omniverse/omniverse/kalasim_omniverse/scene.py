"""Writes a trace as layered OpenUSD scene."""

import shutil
from dataclasses import dataclass
from pathlib import Path

from pxr import Gf, Sdf, Usd, UsdGeom, UsdLux

from .assets import AssetLibrary, Overrides
from .models import BANNER_IMAGE, TOOLS, ModelBuilder, Tool
from .trace import Trace, TraceError, Vec3
from .tracks import Track, build_tracks

WORLD = Sdf.Path("/World")

STATE_COLORS = {
    "idle": (0.35, 0.38, 0.42),
    "processing": (0.05, 0.75, 0.20),
    "driving": (0.05, 0.75, 0.20),
    "handling": (0.10, 0.40, 0.95),
    "setup": (0.10, 0.40, 0.95),
    "waiting": (0.95, 0.60, 0.05),
    "blocked": (0.95, 0.60, 0.05),
    "starved": (0.95, 0.60, 0.05),
    "down": (0.90, 0.05, 0.03),
}
OTHER_STATE_COLOR = (0.80, 0.30, 0.85)
INITIAL_STATE = "idle"
PROCESSING_STATE = "processing"

BANNER_SIZE = (5.0, 1.5)  # same aspect ratio as the image


@dataclass(frozen=True)
class SceneOptions:
    speedup: float = 10.0  # simulated seconds per second of playback
    fps: float = 30.0
    start: float = 0.0  # simulated seconds
    end: float | None = None


def write_scene(
    trace: Trace, directory: Path, options: SceneOptions = SceneOptions(), overrides: Overrides | None = None
) -> Path:
    """Creates the scene and returns the path of its root layer."""
    end = trace.duration if options.end is None else min(options.end, trace.duration)
    if not 0 <= options.start < end:
        raise TraceError(f"there is nothing to show between {options.start}s and {end}s")
    if options.speedup <= 0 or options.fps <= 0:
        raise TraceError("speedup and frame rate must be positive")

    directory = Path(directory)
    directory.mkdir(parents=True, exist_ok=True)
    shutil.copyfile(BANNER_IMAGE, directory / BANNER_IMAGE.name)
    return _SceneWriter(trace, directory, options, end, overrides).write()


class _SceneWriter:
    def __init__(self, trace: Trace, directory: Path, options: SceneOptions, end: float, overrides: Overrides | None):
        self.trace = trace
        self.options = options
        self.end = end
        self.tracks = build_tracks(trace)

        self.root = self._create_layer(directory / f"{trace.name}.usda")
        # sorted from strongest to weakest
        self.look, self.animation, self.layout, self.assets = (
            self._create_layer(directory / name)
            for name in ("look.usda", "animation.usdc", "layout.usda", "assets.usda")
        )
        self.root.subLayerPaths = [
            f"./{Path(layer.realPath).name}" for layer in (self.look, self.animation, self.layout, self.assets)
        ]
        self.stage = Usd.Stage.Open(self.root)

        with self._edit(self.assets):
            self.library = AssetLibrary(self.stage, overrides)

    def write(self) -> Path:
        self._write_settings()

        with self._edit(self.assets):
            prototypes = {item.id: self.library.prototype(item) for item in self.trace.objects.values()}
            for state in {state for object_id in self.trace.states for state in self._states(object_id)}:
                path = self._beacon_prototype(state)
                UsdGeom.Xform.Define(self.stage, path)
                ModelBuilder(self.stage, path).beacon(STATE_COLORS.get(state, OTHER_STATE_COLOR), 0.0)
            for object_type in {item.type for item in self.trace.objects.values() if self._tool(item.id)}:
                path = self._tool_prototype(object_type)
                UsdGeom.Xform.Define(self.stage, path)
                TOOLS[object_type].build(ModelBuilder(self.stage, path))
        with self._edit(self.layout):
            self._write_layout(prototypes)
        with self._edit(self.animation), Sdf.ChangeBlock():
            self._write_animation()
        with self._edit(self.look):
            self._write_lights()
            self._write_cameras()
            self._write_banner()

        for layer in (self.assets, self.layout, self.animation, self.look, self.root):
            if not layer.Save():
                raise OSError(f"could not save {layer.realPath}")
        return Path(self.root.realPath)

    def _create_layer(self, path: Path) -> Sdf.Layer:
        # layers stay registered while they are in use, so an existing one needs to be reused
        layer = Sdf.Layer.FindOrOpen(str(path)) if path.exists() else None
        if layer:
            layer.Clear()
        else:
            layer = Sdf.Layer.CreateNew(str(path))

        # USD scales the time samples of a layer if its rate differs from the one of the root layer
        layer.timeCodesPerSecond = self.options.fps
        layer.framesPerSecond = self.options.fps
        return layer

    def _edit(self, layer: Sdf.Layer) -> Usd.EditContext:
        return Usd.EditContext(self.stage, Usd.EditTarget(layer))

    def _time_code(self, seconds: float) -> float:
        return (seconds - self.options.start) * self.options.fps / self.options.speedup

    def _path(self, object_id: str) -> Sdf.Path:
        return WORLD.AppendChild(self.trace.objects[object_id].type).AppendChild(object_id)

    @staticmethod
    def _beacon_prototype(state: str) -> Sdf.Path:
        return AssetLibrary.ROOT.AppendChild(f"beacon_{state}")

    @staticmethod
    def _tool_prototype(object_type: str) -> Sdf.Path:
        return AssetLibrary.ROOT.AppendChild(f"tool_{object_type}")

    def _states(self, object_id: str) -> list[str]:
        changes = self.trace.states.get(object_id)
        return sorted({INITIAL_STATE, *(state for _, state in changes)}) if changes else []

    def _tool(self, object_id: str) -> Tool | None:
        """Tools belong to the procedural models. So they are omitted if the model was replaced with an asset."""
        item = self.trace.objects[object_id]
        if object_id not in self.trace.states or self.library.override(item):
            return None
        return TOOLS.get(item.type)

    def _write_settings(self):
        UsdGeom.SetStageUpAxis(self.stage, UsdGeom.Tokens.z)
        UsdGeom.SetStageMetersPerUnit(self.stage, 1.0)
        self.stage.SetStartTimeCode(0)
        self.stage.SetEndTimeCode(self._time_code(self.end))
        self.stage.SetDefaultPrim(UsdGeom.Xform.Define(self.stage, WORLD).GetPrim())

    def _write_layout(self, prototypes: dict[str, Sdf.Path]):
        for object_type in {item.type for item in self.trace.objects.values()}:
            UsdGeom.Xform.Define(self.stage, WORLD.AppendChild(object_type))

        for item in self.trace.objects.values():
            xform = UsdGeom.Xform.Define(self.stage, self._path(item.id))
            xform.AddTranslateOp().Set(Gf.Vec3d(*item.position))
            xform.AddRotateZOp().Set(item.yaw)

            prim = xform.GetPrim()
            prim.SetCustomDataByKey("kalasim:type", item.type)
            prim.SetCustomDataByKey("kalasim:style", item.style)

            self._instance(xform.GetPath().AppendChild("Model"), prototypes[item.id])

            for state in self._states(item.id):
                beacon = self._instance(xform.GetPath().AppendPath(f"Status/{state}"), self._beacon_prototype(state))
                beacon.AddTranslateOp().Set(self._beacon_position(item.id))

            tool = self._tool(item.id)
            if tool:
                tool_xform = self._instance(xform.GetPath().AppendChild("Tool"), self._tool_prototype(item.type))
                tool_xform.AddTranslateOp().Set(Gf.Vec3d(*tool.motion[-1][1]))

    def _beacon_position(self, object_id: str) -> Gf.Vec3d:
        """Machines have a status light at their rear corner. Vehicles have it at the back, next to their load."""
        size = self.trace.objects[object_id].size
        return Gf.Vec3d(size[0] / 2 - 0.1, size[1] / 2 - 0.1, size[2] + 0.07) if size else Gf.Vec3d(-0.45, 0, 0.5)

    def _instance(self, path: Sdf.Path, prototype: Sdf.Path) -> UsdGeom.Xform:
        xform = UsdGeom.Xform.Define(self.stage, path)
        xform.GetPrim().GetReferences().AddInternalReference(prototype)
        xform.GetPrim().SetInstanceable(True)
        return xform

    # The following methods run in a change block. Hence, they need to use the low-level API of the layer.

    def _write_animation(self):
        for object_id, track in self.tracks.items():
            self._write_track(self._path(object_id), track)

        for item in self.trace.objects.values():
            if item.appears is not None or item.disappears is not None:
                self._write_visibility(self._path(item.id), [(item.appears or 0.0, item.disappears)],
                                       initially=item.appears is None)

        for object_id in self.trace.states:
            intervals = self._state_intervals(object_id)
            for state in self._states(object_id):
                times = [(start, end) for name, start, end in intervals if name == state]
                self._write_visibility(self._path(object_id).AppendPath(f"Status/{state}"), times)

            tool = self._tool(object_id)
            if tool:
                times = [(start, end or self.end) for name, start, end in intervals if name == PROCESSING_STATE]
                self._write_tool(self._path(object_id).AppendChild("Tool"), tool, times)

    def _state_intervals(self, object_id: str) -> list[tuple[str, float, float | None]]:
        changes = [(0.0, INITIAL_STATE), *self.trace.states[object_id]]
        ends = [time for time, _ in changes[1:]] + [None]
        return [(state, start, end) for (start, state), end in zip(changes, ends) if start != end]

    def _write_track(self, path: Sdf.Path, track: Track):
        translate = self._attribute(path, "xformOp:translate", Sdf.ValueTypeNames.Double3)
        rotate = self._attribute(path, "xformOp:rotateZ", Sdf.ValueTypeNames.Float)

        for key in track.simplified():
            self.animation.SetTimeSample(translate, self._time_code(key.time), Gf.Vec3d(*key.position))
            self.animation.SetTimeSample(rotate, self._time_code(key.time), key.yaw)

    def _write_tool(self, path: Sdf.Path, tool: Tool, intervals: list[tuple[float, float]]):
        translate = self._attribute(path, "xformOp:translate", Sdf.ValueTypeNames.Double3)
        position = tool.motion[-1][1]

        for start, end in intervals:
            # skip what is not part of the scene, as tools have many more time samples than anything else
            if end < self.options.start or start > self.end:
                continue
            for time, position in _repeat_motion(tool, position, start, end):
                self.animation.SetTimeSample(translate, self._time_code(time), Gf.Vec3d(*position))

    def _write_visibility(self, path: Sdf.Path, intervals: list[tuple[float, float | None]], initially=False):
        attribute = self._attribute(path, "visibility", Sdf.ValueTypeNames.Token)
        self.animation.SetTimeSample(attribute, self._time_code(0),
                                     UsdGeom.Tokens.inherited if initially else UsdGeom.Tokens.invisible)
        for start, end in intervals:
            self.animation.SetTimeSample(attribute, self._time_code(start), UsdGeom.Tokens.inherited)
            if end is not None:
                self.animation.SetTimeSample(attribute, self._time_code(end), UsdGeom.Tokens.invisible)

    def _attribute(self, prim_path: Sdf.Path, name: str, value_type: Sdf.ValueTypeName) -> Sdf.Path:
        prim = Sdf.CreatePrimInLayer(self.animation, prim_path)
        return Sdf.AttributeSpec(prim, name, value_type).path

    def _write_lights(self):
        lights = WORLD.AppendChild("Lights")
        UsdGeom.Scope.Define(self.stage, lights)

        dome = UsdLux.DomeLight.Define(self.stage, lights.AppendChild("Sky"))
        dome.CreateIntensityAttr(700)
        dome.CreateColorAttr(Gf.Vec3f(0.85, 0.92, 1.0))

        sun = UsdLux.DistantLight.Define(self.stage, lights.AppendChild("Sun"))
        sun.CreateIntensityAttr(2500)
        sun.CreateAngleAttr(1.0)
        sun.CreateColorAttr(Gf.Vec3f(1.0, 0.95, 0.88))
        UsdGeom.XformCommonAPI(sun).SetRotate(Gf.Vec3f(35, -25, 0))

    def _write_cameras(self):
        width, depth = self.trace.size
        extent = max(width, 1.5 * depth)
        center = Gf.Vec3d(width / 2, depth / 2, 0)
        cameras = WORLD.AppendChild("Cameras")
        UsdGeom.Scope.Define(self.stage, cameras)

        overview = center + Gf.Vec3d(-0.3 * extent, -0.85 * extent, 0.7 * extent)
        self._camera(cameras.AppendChild("Overview"), overview, center)
        self._camera(cameras.AppendChild("Top"), center + Gf.Vec3d(0, 0, 1.1 * extent), center, up=Gf.Vec3d(0, 1, 0))

        # follow the first vehicle of each type that is part of the scene from the beginning
        followed = set()
        for object_id in self.trace.movements:
            item = self.trace.objects[object_id]
            if object_id in self.trace.attachments or item.appears is not None or item.type in followed:
                continue
            followed.add(item.type)
            self._camera(self._path(object_id).AppendChild("FollowCamera"), Gf.Vec3d(-3.5, 0, 2.6), Gf.Vec3d(1, 0, 0.5))

        # Kit applies these settings when it opens the stage
        self.root.customLayerData = {
            "cameraSettings": {
                "boundCamera": str(cameras.AppendChild("Overview")),
                "Perspective": {"position": overview, "target": center},
            }
        }

    def _write_banner(self):
        """Puts the banner on the floor, in the front left corner."""
        floors = [item for item in self.trace.objects.values() if item.type == "area" and item.style == "floor"]
        left = min((item.position[0] - item.size[0] / 2 for item in floors), default=0.0)
        front = min((item.position[1] - item.size[1] / 2 for item in floors), default=0.0)

        width, height = BANNER_SIZE
        banner = UsdGeom.Xform.Define(self.stage, WORLD.AppendChild("Banner"))
        banner.AddTranslateOp().Set(Gf.Vec3d(left + 0.1 + width / 2, front + 0.1 + height / 2, 0.01))
        ModelBuilder(self.stage, banner.GetPath()).picture(width, height, (0, 0, 0), f"./{BANNER_IMAGE.name}")

    def _camera(self, path: Sdf.Path, eye: Gf.Vec3d, target: Gf.Vec3d, up: Gf.Vec3d = Gf.Vec3d(0, 0, 1)):
        camera = UsdGeom.Camera.Define(self.stage, path)
        camera.CreateFocalLengthAttr(20)
        camera.CreateClippingRangeAttr(Gf.Vec2f(0.1, 10000))
        camera.AddTransformOp().Set(Gf.Matrix4d().SetLookAt(eye, target, up).GetInverse())


def _repeat_motion(tool: Tool, position: Vec3, start: float, end: float):
    """Yields times and positions of a tool, beginning at its current position."""
    yield start, position

    previous_time, cycle = start, 0
    while True:
        for share, target in tool.motion:
            time = start + (cycle + share) * tool.period
            if time >= end:
                # stop on the way to the target
                progress = (end - previous_time) / (time - previous_time)
                x, y, z = (a + progress * (b - a) for a, b in zip(position, target))
                yield end, (x, y, z)
                return
            yield time, target
            previous_time, position = time, target
        cycle += 1
