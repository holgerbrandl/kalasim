from math import dist
from pathlib import Path

import pytest
from pxr import Usd, UsdGeom, UsdShade, UsdValidation

from kalasim_omniverse.assets import load_overrides
from kalasim_omniverse.scene import SceneOptions, write_scene
from kalasim_omniverse.trace import TraceError, load_trace
from kalasim_omniverse.tracks import build_tracks

FILES = {
    "meta.csv": "key,value\nschema_version,1\nname,test\nduration_s,40\nsize_x,20\nsize_y,20\n",
    "objects.csv": "id,type,style,x,y,z,yaw,size_x,size_y,size_z,params,appears_s,disappears_s\n"
                   "Floor,area,floor,10,10,-0.1,0,20,20,0.1,,,\n"
                   "Washer,washer,default,5,15,0,0,4,2,1.5,,,\n"  # a type without a model
                   "AGV,agv,default,0,0,0,0,,,,,,\n"
                   "Placer,placer,default,5,10,0,0,2.4,1.9,1.6,,,\n"
                   "Box,reel_box,default,2,0,0,0,,,,,,30\n",
    "movements.csv": "id,start_s,end_s,x0,y0,z0,x1,y1,z1,reverse\n"
                     "AGV,10,20,0,0,0,10,0,0,0\n"
                     "AGV,20,30,10,0,0,10,10,0,0\n",
    "attachments.csv": "id,carrier_id,start_s,end_s,forward,left,up\nBox,AGV,5,,2,0,0\n",
    "states.csv": "id,time_s,state\nAGV,10,driving\nAGV,30,idle\nPlacer,10,processing\nPlacer,20,idle\n",
}


@pytest.fixture
def trace_dir(tmp_path):
    directory = tmp_path / "trace"
    directory.mkdir()
    for name, content in FILES.items():
        (directory / name).write_text(content)
    return directory


def append(directory, name, line):
    with (directory / name).open("a") as file:
        file.write(line + "\n")


def position(stage, path, time_code):
    prim = stage.GetPrimAtPath(path)
    assert prim, path
    return tuple(UsdGeom.Xformable(prim).ComputeLocalToWorldTransform(time_code).ExtractTranslation())


def test_vehicles_turn_into_the_direction_of_travel(trace_dir):
    track = build_tracks(load_trace(trace_dir))["AGV"]

    assert track.at(15).position == pytest.approx((5, 0, 0))
    assert track.at(15).yaw == pytest.approx(0)
    assert track.at(20.5).yaw == pytest.approx(45)
    assert track.at(25).yaw == pytest.approx(90)


def test_reversing_vehicles_keep_their_orientation(trace_dir):
    append(trace_dir, "movements.csv", "AGV,30,35,10,10,0,10,5,0,1")
    track = build_tracks(load_trace(trace_dir))["AGV"]

    assert track.at(33).yaw == pytest.approx(90)


def test_loads_follow_their_carrier(trace_dir):
    tracks = build_tracks(load_trace(trace_dir))

    assert tracks["Box"].at(15).position == pytest.approx((7, 0, 0))
    assert tracks["Box"].at(28).position == pytest.approx((10, 10, 0))

    # the distance to the carrier must not change while turning
    for step in range(100):
        time = 20 + step / 100
        assert dist(tracks["Box"].at(time).position, tracks["AGV"].at(time).position) == pytest.approx(2, abs=0.01)


def test_scene_reproduces_the_trace(trace_dir, tmp_path):
    scene = write_scene(load_trace(trace_dir), tmp_path / "scene", SceneOptions(speedup=10, fps=30))
    stage = Usd.Stage.Open(str(scene))

    assert stage.GetEndTimeCode() == 120  # 40s at 10x speed and 30 fps
    assert position(stage, "/World/agv/AGV", 45) == pytest.approx((5, 0, 0))
    assert position(stage, "/World/reel_box/Box", 45) == pytest.approx((7, 0, 0))

    def is_visible(path, time_code):
        return UsdGeom.Imageable(stage.GetPrimAtPath(path)).ComputeVisibility(time_code) != "invisible"

    assert [is_visible("/World/agv/AGV/Status/driving", t) for t in (0, 45, 100)] == [False, True, False]
    assert [is_visible("/World/agv/AGV/Status/idle", t) for t in (0, 45, 100)] == [True, False, True]
    assert [is_visible("/World/reel_box/Box", t) for t in (0, 89, 91)] == [True, True, False]


def test_scene_is_valid_and_instanced(trace_dir, tmp_path):
    scene = write_scene(load_trace(trace_dir), tmp_path / "scene")
    stage = Usd.Stage.Open(str(scene))

    validators = UsdValidation.ValidationRegistry().GetOrLoadAllValidators()
    errors = UsdValidation.ValidationContext(validators).Validate(stage)
    assert [error.GetErrorAsString() for error in errors] == []

    assert stage.GetCompositionErrors() == []
    models = [prim for prim in stage.Traverse() if prim.GetName() == "Model"]
    assert len(models) == 5 and all(prim.IsInstance() for prim in models)
    # every instance needs to have geometry, including the one without a model
    assert all(any(child.IsA(UsdGeom.Gprim) for child in prim.GetPrototype().GetChildren()) for prim in models)


def test_banner_uses_an_image_in_the_scene_directory(trace_dir, tmp_path):
    scene = write_scene(load_trace(trace_dir), tmp_path / "scene")
    stage = Usd.Stage.Open(str(scene))

    picture, = (prim for prim in stage.GetPrimAtPath("/World/Banner").GetChildren() if prim.IsA(UsdGeom.Mesh))
    material, _ = UsdShade.MaterialBindingAPI(picture).ComputeBoundMaterial()
    texture = UsdShade.Shader(material.GetPrim().GetChild("Texture")).GetInput("file").Get()
    assert Path(texture.resolvedPath).samefile(scene.parent / "kalasim-banner.png")


def test_tools_move_only_while_processing(trace_dir, tmp_path):
    scene = write_scene(load_trace(trace_dir), tmp_path / "scene", SceneOptions(speedup=1, fps=10))
    stage = Usd.Stage.Open(str(scene))
    positions = [position(stage, "/World/placer/Placer/Tool", time_code) for time_code in range(400)]

    assert len(set(positions[:101])) == 1
    assert len(set(positions[101:200])) > 50
    assert len(set(positions[200:])) == 1


def test_scene_can_be_overwritten_and_clipped(trace_dir, tmp_path):
    trace = load_trace(trace_dir)
    write_scene(trace, tmp_path / "scene")
    scene = write_scene(trace, tmp_path / "scene", SceneOptions(speedup=1, fps=30, start=10, end=20))

    stage = Usd.Stage.Open(str(scene))
    assert stage.GetEndTimeCode() == 300
    assert position(stage, "/World/agv/AGV", 0) == pytest.approx((0, 0, 0))
    assert position(stage, "/World/agv/AGV", 150) == pytest.approx((5, 0, 0))

    with pytest.raises(TraceError):
        write_scene(trace, tmp_path / "scene", SceneOptions(start=50))


def test_assets_replace_models_without_moving_objects(trace_dir, tmp_path):
    asset = Usd.Stage.CreateNew(str(tmp_path / "custom.usda"))
    asset.SetDefaultPrim(UsdGeom.Cube.Define(asset, "/Custom").GetPrim())
    asset.Save()
    mapping = tmp_path / "assets.csv"
    mapping.write_text("type,style,asset,scale,yaw,z\nagv,,custom.usda,0.5,90,0.5\n")

    trace = load_trace(trace_dir)
    scene = write_scene(trace, tmp_path / "scene", overrides=load_overrides(mapping))
    stage = Usd.Stage.Open(str(scene))

    assert position(stage, "/World/agv/AGV", 45) == pytest.approx((5, 0, 0))
    bounds = UsdGeom.BBoxCache(45, ["default"]).ComputeWorldBound(stage.GetPrimAtPath("/World/agv/AGV/Model"))
    assert tuple(bounds.ComputeAlignedRange().GetSize()) == pytest.approx((1, 1, 1))


@pytest.mark.parametrize("file, line, message", [
    ("movements.csv", "Ghost,0,1,0,0,0,1,0,0,0", "unknown object"),
    ("movements.csv", "AGV,15,25,0,0,0,1,0,0,0", "overlapping"),
    ("objects.csv", "AGV,agv,default,0,0,0,0,,,,,,", "duplicated"),
])
def test_invalid_traces_are_rejected(trace_dir, file, line, message):
    append(trace_dir, file, line)
    with pytest.raises(TraceError, match=message):
        load_trace(trace_dir)
