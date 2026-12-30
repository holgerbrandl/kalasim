"""Procedural 3D models of all object types.

Models are built in meters with z pointing up. They face towards +x, and their origin is in the center of their footprint
at floor level. To support another type of object, add a function with the `@model` decorator. Types without a model are
shown as plain boxes.
"""

from collections.abc import Callable
from dataclasses import dataclass
from pathlib import Path
from zlib import crc32

from pxr import Gf, Sdf, Usd, UsdGeom, UsdShade

from .trace import SceneObject, Vec3

Color = tuple[float, float, float]

YELLOW = (0.95, 0.62, 0.05)
ORANGE = (0.92, 0.32, 0.06)
RED = (0.60, 0.07, 0.05)
GREEN = (0.05, 0.35, 0.16)
BLUE = (0.05, 0.22, 0.55)
PURPLE = (0.40, 0.12, 0.55)
STEEL = (0.45, 0.48, 0.52)
DARK = (0.06, 0.07, 0.08)
WHITE = (0.85, 0.87, 0.88)
LIGHT_GREY = (0.70, 0.73, 0.75)
GLASS = (0.55, 0.75, 0.85)

AREA_COLORS = {"floor": (0.42, 0.44, 0.46), "lane": (0.10, 0.45, 0.75)}
PRODUCT_COLORS = [(0.04, 0.38, 0.17), (0.05, 0.20, 0.55), (0.55, 0.08, 0.10), (0.35, 0.10, 0.50), (0.60, 0.42, 0.05)]

# Boards pass through machines at this height, so there needs to be an opening
TRANSPORT_HEIGHT = 0.95

# Texture of the banner, which needs to be copied next to the layer that uses it
BANNER_IMAGE = Path(__file__).with_name("kalasim-banner.png")


class ModelBuilder:
    """Adds primitives and materials below a prim."""

    def __init__(self, stage: Usd.Stage, path: Sdf.Path):
        self.stage = stage
        self.path = path
        self._count = 0
        self._materials: dict[tuple, UsdShade.Material] = {}

    def box(self, size: Vec3, center: Vec3, color: Color, **material):
        """Adds a box. `center` refers to the middle of its lower side."""
        cube = UsdGeom.Cube.Define(self.stage, self._next_path("Box"))
        cube.CreateSizeAttr(1.0)
        cube.CreateExtentAttr([(-0.5, -0.5, -0.5), (0.5, 0.5, 0.5)])
        api = UsdGeom.XformCommonAPI(cube)
        api.SetTranslate((center[0], center[1], center[2] + size[2] / 2))
        api.SetScale(Gf.Vec3f(*size))
        self._paint(cube, color, **material)

    def wheel(self, radius: float, width: float, center: Vec3):
        """Adds a wheel with its axis along y. `center` refers to the middle of the wheel."""
        self._cylinder(radius, width, "Y", center, DARK, roughness=0.9)

    def beacon(self, color: Color, height: float):
        self._cylinder(0.06, 0.14, "Z", (0.0, 0.0, height), color, emissive=2.0)

    def picture(self, width: float, height: float, center: Vec3, file: str):
        """Adds an upright image that faces towards -y. `center` refers to the middle of the image."""
        x, y, z = center
        corners = [(0, 0), (1, 0), (1, 1), (0, 1)]
        points = [Gf.Vec3f(x + (u - 0.5) * width, y, z + (v - 0.5) * height) for u, v in corners]
        mesh = UsdGeom.Mesh.Define(self.stage, self._next_path("Picture"))
        mesh.CreatePointsAttr(points)
        mesh.CreateFaceVertexCountsAttr([4])
        mesh.CreateFaceVertexIndicesAttr([0, 1, 2, 3])
        mesh.CreateNormalsAttr([Gf.Vec3f(0, -1, 0)] * 4)
        mesh.CreateSubdivisionSchemeAttr(UsdGeom.Tokens.none)
        mesh.CreateExtentAttr(UsdGeom.PointBased.ComputeExtent(points))
        mesh.CreateDisplayColorAttr([Gf.Vec3f(*WHITE)])  # used by viewers without material support
        UsdGeom.PrimvarsAPI(mesh).CreatePrimvar("st", Sdf.ValueTypeNames.TexCoord2fArray, UsdGeom.Tokens.vertex).Set(
            [Gf.Vec2f(*corner) for corner in corners]
        )
        UsdShade.MaterialBindingAPI.Apply(mesh.GetPrim()).Bind(self._textured_material(file))

    def _textured_material(self, file: str) -> UsdShade.Material:
        types = Sdf.ValueTypeNames
        UsdGeom.Scope.Define(self.stage, self.path.AppendChild("Looks"))
        path = self.path.AppendPath("Looks/Picture")
        material = UsdShade.Material.Define(self.stage, path)

        coordinates = UsdShade.Shader.Define(self.stage, path.AppendChild("Coordinates"))
        coordinates.CreateIdAttr("UsdPrimvarReader_float2")
        coordinates.CreateInput("varname", types.String).Set("st")

        texture = UsdShade.Shader.Define(self.stage, path.AppendChild("Texture"))
        texture.CreateIdAttr("UsdUVTexture")
        texture.CreateInput("file", types.Asset).Set(file)
        texture.CreateInput("sourceColorSpace", types.Token).Set("sRGB")
        texture.CreateInput("st", types.Float2).ConnectToSource(coordinates.CreateOutput("result", types.Float2))

        shader = UsdShade.Shader.Define(self.stage, path.AppendChild("Shader"))
        shader.CreateIdAttr("UsdPreviewSurface")
        shader.CreateInput("diffuseColor", types.Color3f).ConnectToSource(texture.CreateOutput("rgb", types.Float3))
        shader.CreateInput("roughness", types.Float).Set(0.6)
        material.CreateSurfaceOutput().ConnectToSource(shader.CreateOutput("surface", types.Token))
        return material

    def _cylinder(self, radius: float, height: float, axis: str, center: Vec3, color: Color, **material):
        cylinder = UsdGeom.Cylinder.Define(self.stage, self._next_path("Cylinder"))
        cylinder.CreateRadiusAttr(radius)
        cylinder.CreateHeightAttr(height)
        cylinder.CreateAxisAttr(axis)
        cylinder.CreateExtentAttr(UsdGeom.Boundable.ComputeExtentFromPlugins(cylinder, Usd.TimeCode.Default()))
        UsdGeom.XformCommonAPI(cylinder).SetTranslate(center)
        self._paint(cylinder, color, **material)

    def _next_path(self, prefix: str) -> Sdf.Path:
        self._count += 1
        return self.path.AppendChild(f"{prefix}_{self._count}")

    def _paint(self, gprim: UsdGeom.Gprim, color: Color, **material):
        gprim.CreateDisplayColorAttr([Gf.Vec3f(*color)])  # used by viewers without material support
        UsdShade.MaterialBindingAPI.Apply(gprim.GetPrim()).Bind(self._material(color, **material))

    def _material(self, color: Color, roughness=0.55, metallic=0.0, emissive=0.0, opacity=1.0) -> UsdShade.Material:
        key = (color, roughness, metallic, emissive, opacity)
        if key not in self._materials:
            # Materials are defined next to the geometry, because a reference can't point to prims outside of its target
            UsdGeom.Scope.Define(self.stage, self.path.AppendChild("Looks"))
            path = self.path.AppendPath(f"Looks/Material_{len(self._materials) + 1}")
            material = UsdShade.Material.Define(self.stage, path)
            shader = UsdShade.Shader.Define(self.stage, path.AppendChild("Shader"))
            shader.CreateIdAttr("UsdPreviewSurface")
            shader.CreateInput("diffuseColor", Sdf.ValueTypeNames.Color3f).Set(Gf.Vec3f(*color))
            shader.CreateInput("roughness", Sdf.ValueTypeNames.Float).Set(roughness)
            shader.CreateInput("metallic", Sdf.ValueTypeNames.Float).Set(metallic)
            if opacity < 1:
                shader.CreateInput("opacity", Sdf.ValueTypeNames.Float).Set(opacity)
            if emissive:
                shader.CreateInput("emissiveColor", Sdf.ValueTypeNames.Color3f).Set(Gf.Vec3f(*color) * emissive)
            surface = shader.CreateOutput("surface", Sdf.ValueTypeNames.Token)
            material.CreateSurfaceOutput().ConnectToSource(surface)
            self._materials[key] = material
        return self._materials[key]


ModelFactory = Callable[[ModelBuilder, SceneObject], None]
_FACTORIES: dict[str, ModelFactory] = {}


def model(object_type: str):
    """Registers a function as model for an object type."""

    def register(factory: ModelFactory) -> ModelFactory:
        _FACTORIES[object_type] = factory
        return factory

    return register


def build_model(builder: ModelBuilder, item: SceneObject):
    _FACTORIES.get(item.type, _placeholder)(builder, item)


def _placeholder(builder: ModelBuilder, item: SceneObject):
    builder.box(item.size or (1.0, 1.0, 1.0), (0, 0, 0), STEEL)


def product_color(style: str) -> Color:
    """The color is derived from the name, so that it does not depend on the other products of a scene."""
    return PRODUCT_COLORS[crc32(style.encode()) % len(PRODUCT_COLORS)]


# Material and transport


@model("board")
def _board(builder: ModelBuilder, item: SceneObject):
    builder.box((0.34, 0.26, 0.012), (0, 0, 0), product_color(item.style), roughness=0.3)
    for x, y, size in ((-0.08, 0.04, 0.08), (0.07, -0.05, 0.06), (0.09, 0.07, 0.04), (-0.1, -0.08, 0.03)):
        builder.box((size, size, 0.015), (x, y, 0.012), DARK, roughness=0.4)


@model("magazine")
def _magazine(builder: ModelBuilder, item: SceneObject):
    for z in (0, 0.42):
        builder.box((0.42, 0.34, 0.03), (0, 0, z), DARK)
    for y in (-0.16, 0.16):
        builder.box((0.42, 0.02, 0.39), (0, y, 0.03), STEEL, metallic=0.7)
    for level in range(7):
        builder.box((0.36, 0.28, 0.012), (0, 0, 0.06 + level * 0.05), product_color(item.style), roughness=0.3)


@model("reel_box")
def _reel_box(builder: ModelBuilder, item: SceneObject):
    builder.box((0.42, 0.34, 0.2), (0, 0, 0), BLUE)
    for y in (-0.1, 0.0, 0.1):
        builder.wheel(0.15, 0.03, (0, y, 0.2))


@model("agv")
def _agv(builder: ModelBuilder, item: SceneObject):
    builder.box((1.1, 0.64, 0.3), (0, 0, 0.08), YELLOW)
    builder.box((0.7, 0.56, 0.1), (0, 0, 0.38), DARK)
    builder.box((0.52, 0.44, 0.02), (0, 0, 0.48), STEEL, metallic=0.8, roughness=0.35)
    for x in (-0.35, 0.35):
        for y in (-0.3, 0.3):
            builder.wheel(0.1, 0.06, (x, y, 0.1))
    builder.box((0.03, 0.5, 0.05), (0.55, 0, 0.25), WHITE, emissive=1.0)


@model("conveyor")
def _conveyor(builder: ModelBuilder, item: SceneObject):
    length, width, height = item.size
    for y in (-0.16, 0.16):
        builder.box((length, 0.04, 0.08), (0, y, height - 0.09), STEEL, metallic=0.8, roughness=0.35)
        builder.box((length, 0.03, 0.01), (0, y, height - 0.01), DARK)
    for x in (-length / 2 + 0.2, length / 2 - 0.2):
        builder.box((0.06, width * 0.7, height - 0.1), (x, 0, 0), LIGHT_GREY)


@model("table")
def _table(builder: ModelBuilder, item: SceneObject):
    length, width, height = item.size
    builder.box((length, width, 0.04), (0, 0, height - 0.04), STEEL, metallic=0.6)
    for x in (-length / 2 + 0.03, length / 2 - 0.03):
        for y in (-width / 2 + 0.03, width / 2 - 0.03):
            builder.box((0.05, 0.05, height - 0.04), (x, y, 0), DARK)


@model("charger")
def _charger(builder: ModelBuilder, item: SceneObject):
    builder.box((0.25, 0.5, 0.8), (0, 0, 0), WHITE)
    builder.box((0.02, 0.3, 0.12), (0.13, 0, 0.55), (0.1, 0.7, 0.3), emissive=1.0)


@model("area")
def _area(builder: ModelBuilder, item: SceneObject):
    builder.box(item.size, (0, 0, 0), AREA_COLORS.get(item.style, STEEL), roughness=0.6)


def build_banner(builder: ModelBuilder):
    """A sign on two posts that is high enough to be visible behind machines."""
    width, height, bottom = 6.0, 1.5, 2.2
    for x in (-width / 2 + 0.3, width / 2 - 0.3):
        builder.box((0.1, 0.1, bottom), (x, 0, 0), STEEL, metallic=0.6)
    builder.box((width, 0.08, height), (0, 0, bottom), WHITE)
    builder.picture(width, height, (0, -0.05, bottom + height / 2), f"./{BANNER_IMAGE.name}")


# Machines


def _machine(builder: ModelBuilder, item: SceneObject, accent: Color):
    """A housing with a window in front and an open roof, so that the process remains visible."""
    length, width, height = item.size
    base = TRANSPORT_HEIGHT - 0.06
    builder.box((length, width, base), (0, 0, 0), LIGHT_GREY)
    builder.box((length + 0.01, width + 0.01, 0.12), (0, 0, 0.5), accent)
    builder.box((length, 0.44, 0.04), (0, 0, base), DARK)

    hood = height - base
    for x in (-length / 2 + 0.05, length / 2 - 0.05):
        for y in (-width / 2 + 0.05, width / 2 - 0.05):
            builder.box((0.1, 0.1, hood - 0.06), (x, y, base), LIGHT_GREY)
    for y in (-width / 2 + 0.05, width / 2 - 0.05):
        builder.box((length, 0.1, 0.06), (0, y, height - 0.06), accent)
    builder.box((length - 0.2, 0.02, hood - 0.06), (0, -width / 2 + 0.03, base), GLASS, opacity=0.2, roughness=0.05)
    builder.box((0.35, 0.05, 0.25), (length / 2 - 0.3, -width / 2 - 0.03, 1.15), DARK, roughness=0.2)


@model("printer")
def _printer(builder: ModelBuilder, item: SceneObject):
    _machine(builder, item, GREEN)


@model("inspection")
def _inspection(builder: ModelBuilder, item: SceneObject):
    _machine(builder, item, PURPLE)


@model("placer")
def _placer(builder: ModelBuilder, item: SceneObject):
    _machine(builder, item, BLUE)
    length, width, _ = item.size
    for index in range(int((length - 0.6) / 0.14)):
        x = -length / 2 + 0.37 + index * 0.14
        builder.wheel(0.12, 0.05, (x, width / 2 + 0.05, 1.0))
        builder.box((0.08, 0.3, 0.04), (x, width / 2 - 0.2, TRANSPORT_HEIGHT - 0.06), STEEL)


@model("reflow_oven")
def _reflow_oven(builder: ModelBuilder, item: SceneObject):
    """The front is a window, because boards are moving while they are processed."""
    length, width, height = item.size
    base = TRANSPORT_HEIGHT - 0.06
    hood = height - base
    builder.box((length, width, base), (0, 0, 0), LIGHT_GREY)
    builder.box((length + 0.01, width + 0.01, 0.12), (0, 0, 0.5), RED)
    builder.box((length, 0.44, 0.04), (0, 0, base), DARK)
    builder.box((length, 0.3, hood), (0, width / 2 - 0.15, base), LIGHT_GREY)
    builder.box((length, 0.02, hood), (0, -width / 2 + 0.03, base), GLASS, opacity=0.2, roughness=0.05)

    # temperature profile with preheating, soaking, reflow and cooling
    colors = [(0.7, 0.25, 0.05)] * 3 + [(0.8, 0.35, 0.05)] * 3 + [(1.0, 0.12, 0.02)] * 2 + [(0.1, 0.4, 0.9)] * 2
    pitch = length / len(colors)
    for index, color in enumerate(colors):
        x = -length / 2 + (index + 0.5) * pitch
        builder.box((pitch * 0.7, 0.06, 0.2), (x, width / 2 - 0.33, base + 0.2), color, emissive=1.5)
    for x in (-length / 3, length / 3):
        builder.box((0.25, 0.25, 0.7), (x, width / 2 - 0.15, height), STEEL, metallic=0.6)


def _magazine_station(builder: ModelBuilder, item: SceneObject, accent: Color):
    length, width, height = item.size
    builder.box((length, width, 0.45), (0, 0, 0), LIGHT_GREY)
    builder.box((length + 0.01, width + 0.01, 0.1), (0, 0, 0.3), accent)
    for x in (-length / 2 + 0.04, length / 2 - 0.04):
        for y in (-width / 2 + 0.04, width / 2 - 0.04):
            builder.box((0.08, 0.08, height - 0.5), (x, y, 0.45), accent)
    for y in (-width / 2 + 0.04, width / 2 - 0.04):
        builder.box((length, 0.08, 0.05), (0, y, height - 0.05), LIGHT_GREY)
    for y in (-0.16, 0.16):
        builder.box((length, 0.04, 0.03), (0, y, TRANSPORT_HEIGHT - 0.03), STEEL, metallic=0.8)


@model("magazine_loader")
def _magazine_loader(builder: ModelBuilder, item: SceneObject):
    _magazine_station(builder, item, ORANGE)


@model("magazine_unloader")
def _magazine_unloader(builder: ModelBuilder, item: SceneObject):
    _magazine_station(builder, item, GREEN)


# Tools


@dataclass(frozen=True)
class Tool:
    """A part of a machine that repeats a motion while the machine is processing.

    The motion is given by positions relative to the machine, which are reached after a share of the period.
    """
    build: Callable[[ModelBuilder], None]
    period: float
    motion: list[tuple[float, Vec3]]


def _placement_head(builder: ModelBuilder):
    builder.box((0.2, 0.24, 0.16), (0, 0, 0.1), WHITE)
    builder.box((0.21, 0.25, 0.04), (0, 0, 0.16), BLUE)
    for x in (-0.06, 0.0, 0.06):
        builder.box((0.02, 0.02, 0.1), (x, 0, 0), STEEL, metallic=0.8)


def _squeegee(builder: ModelBuilder):
    builder.box((0.5, 0.05, 0.14), (0, 0, 0), STEEL, metallic=0.8, roughness=0.35)
    builder.box((0.12, 0.12, 0.2), (0, 0, 0.14), DARK)


def _camera_head(builder: ModelBuilder):
    builder.box((0.16, 0.16, 0.2), (0, 0, 0.05), DARK)
    builder.box((0.1, 0.1, 0.05), (0, 0, 0), (0.9, 0.2, 0.9), emissive=2.0)


TOOLS = {
    # picks components from a feeder, and places them at different positions of the board
    "placer": Tool(_placement_head, 6.0, [
        (0.10, (-0.5, 0.65, 1.1)), (0.25, (-0.10, 0.05, 1.05)), (0.33, (0.05, -0.05, 1.05)),
        (0.45, (0.2, 0.65, 1.1)), (0.58, (0.08, 0.06, 1.05)), (0.66, (-0.06, -0.04, 1.05)),
        (0.78, (0.6, 0.65, 1.1)), (0.92, (0.0, 0.0, 1.05)), (1.00, (0.10, -0.06, 1.05)),
    ]),
    "printer": Tool(_squeegee, 9.0, [(0.45, (0, 0.2, 1.0)), (0.5, (0, 0.2, 1.05)), (0.95, (0, -0.2, 1.0)), (1.0, (0, -0.2, 1.05))]),
    "inspection": Tool(_camera_head, 7.0, [
        (0.15, (-0.12, -0.08, 1.2)), (0.4, (0.12, -0.08, 1.2)), (0.5, (0.12, 0.08, 1.2)), (0.75, (-0.12, 0.08, 1.2)),
        (1.0, (-0.12, -0.08, 1.2)),
    ]),
}
