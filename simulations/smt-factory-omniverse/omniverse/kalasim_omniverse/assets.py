"""Manages the 3D models of a scene, and allows replacing procedural models with existing USD assets."""

import csv
import re
from dataclasses import dataclass
from pathlib import Path

from pxr import Gf, Sdf, Usd, UsdGeom

from .models import ModelBuilder, build_model
from .trace import SceneObject, TraceError


@dataclass(frozen=True)
class AssetOverride:
    path: str
    scale: float
    yaw: float
    z: float


# keys are pairs of type and style
Overrides = dict[tuple[str, str], AssetOverride]


class AssetLibrary:
    """Creates one prototype for each kind of object. All objects of a kind are instances of it."""

    ROOT = Sdf.Path("/Prototypes")

    def __init__(self, stage: Usd.Stage, overrides: Overrides | None = None):
        self.stage = stage
        self.overrides = overrides or {}
        self._prototypes: dict[tuple, Sdf.Path] = {}
        # classes are not rendered, but can be referenced
        stage.CreateClassPrim(self.ROOT)

    def prototype(self, item: SceneObject) -> Sdf.Path:
        key = (item.type, item.style, item.size, tuple(sorted(item.params.items())))
        if key not in self._prototypes:
            name = re.sub(r"\W", "_", f"{item.type}_{item.style}_{len(self._prototypes) + 1}")
            path = self.ROOT.AppendChild(name)
            UsdGeom.Xform.Define(self.stage, path)

            override = self.override(item)
            if override:
                self._add_reference(path.AppendChild("Asset"), override)
            else:
                build_model(ModelBuilder(self.stage, path), item)

            self._prototypes[key] = path
        return self._prototypes[key]

    def override(self, item: SceneObject) -> AssetOverride | None:
        return self.overrides.get((item.type, item.style)) or self.overrides.get((item.type, ""))

    def _add_reference(self, path: Sdf.Path, override: AssetOverride):
        # the additional level preserves transformations that are part of the asset
        parent = UsdGeom.Xform.Define(self.stage, path)
        parent.AddTranslateOp().Set(Gf.Vec3d(0, 0, override.z))
        parent.AddRotateZOp().Set(override.yaw)
        parent.AddScaleOp().Set(Gf.Vec3f(override.scale))
        self.stage.DefinePrim(path.AppendChild("Reference")).GetReferences().AddReference(override.path)


def load_overrides(path: Path) -> Overrides:
    """Reads a csv file that maps object types to USD assets. Relative paths are resolved from its directory."""
    overrides = {}
    with Path(path).open(newline="", encoding="utf-8") as file:
        for row in csv.DictReader(file):
            asset_path = row["asset"]
            if "://" not in asset_path:
                resolved = (Path(path).parent / asset_path).resolve()
                if not resolved.is_file():
                    raise TraceError(f"asset {resolved} does not exist")
                asset_path = resolved.as_posix()
            overrides[row["type"], row["style"]] = AssetOverride(
                asset_path, float(row["scale"] or 1), float(row["yaw"] or 0), float(row["z"] or 0)
            )
    return overrides
