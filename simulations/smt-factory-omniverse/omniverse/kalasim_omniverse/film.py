"""Creates a scene with a camera flight, which begins with a bird's-eye view, follows a vehicle, and ends at a placer.

    python -m kalasim_omniverse.film ../out/trace ../out/film

The flight is defined in a layer of its own, `film.usda`, on top of the generated scene.
"""

import argparse
import sys
from pathlib import Path

from pxr import Gf, Sdf, Usd, UsdGeom

from .scene import SceneOptions, write_scene
from .trace import Trace, TraceError, Vec3, load_trace
from .tracks import Track, build_tracks

CAMERA = Sdf.Path("/World/Cameras/Film")
FPS = 30.0

Shot = tuple[float, Vec3, Vec3]  # seconds of playback, position of the camera, position it looks at


# The part of the film in which the camera follows a vehicle, in seconds of playback
FOLLOW_START, FOLLOW_END = 6.5, 19.0


def camera_path(trace: Trace, vehicle: str, start: float, speedup: float) -> list[Shot]:
    track = build_tracks(trace).get(vehicle)
    if not track:
        raise TraceError(f"there is no moving object '{vehicle}'")
    placer = next((item for item in trace.objects.values() if item.type == "placer"), None)
    if not placer:
        raise TraceError("the camera flight ends at a placer, but there is none")

    width, depth = trace.size
    x, y = width / 2, depth / 2
    placer_x, placer_y, _ = placer.position

    steps = round((FOLLOW_END - FOLLOW_START) * 2)
    follow_times = [FOLLOW_START + (FOLLOW_END - FOLLOW_START) * step / steps for step in range(steps + 1)]
    return [
        # bird's-eye view, and descent to the vehicle
        (0.0, (x - 0.7, y - 6.0, 38.0), (x - 0.7, y, 0.0)),
        (3.2, (x + 7.0, y - 9.0, 20.0), (x + 4.0, y, 0.0)),
        *((time, *_chase(track, start + time * speedup)) for time in follow_times),
        # climb, and fly back over the lines
        (22.5, (width - 3.0, -4.0, 7.0), (width - 7.0, y, 0.5)),
        (26.5, (width + 3.0, y - 1.0, 8.5), (width - 11.0, y + 1.0, 0.5)),
        (34.0, (placer_x + 11.0, y + 1.0, 6.5), (placer_x + 1.0, y + 1.0, 0.8)),
        # descent to the placer
        (40.0, (placer_x + 3.2, placer_y - 3.6, 3.4), (placer_x + 0.2, placer_y, 0.9)),
        (45.0, (placer_x + 1.2, placer_y - 2.6, 2.7), (placer_x, placer_y, 0.95)),
    ]


def _chase(track: Track, time: float) -> tuple[Vec3, Vec3]:
    """The camera takes the same route as the vehicle with a delay. The route is averaged to round its corners."""

    def average(center: float, radius: float) -> tuple[float, float]:
        positions = [track.at(center + radius * step / 10).position for step in range(-10, 11)]
        return sum(p[0] for p in positions) / 21, sum(p[1] for p in positions) / 21

    return (*average(time - 7.0, 5.0), 3.4), (*average(time + 1.0, 2.0), 0.5)


def write_film(trace: Trace, directory: Path, vehicle: str, start: float, speedup: float) -> Path:
    """Creates the scene and the camera flight, and returns the path of the root layer."""
    shots = camera_path(trace, vehicle, start, speedup)
    end = start + shots[-1][0] * speedup
    if end > trace.duration:
        raise TraceError(f"the camera flight ends at {end}s, but the run at {trace.duration}s")
    scene = write_scene(trace, directory, SceneOptions(speedup, FPS, start, end))

    path = scene.with_name("film.usda")
    layer = (Sdf.Layer.FindOrOpen(str(path)) if path.exists() else None) or Sdf.Layer.CreateNew(str(path))
    layer.TransferContent(Sdf.Layer.FindOrOpen(str(scene)))  # adopt units and time range
    layer.subLayerPaths = [f"./{scene.name}"]

    stage = Usd.Stage.Open(layer)
    camera = UsdGeom.Camera.Define(stage, CAMERA)
    camera.CreateClippingRangeAttr(Gf.Vec2f(0.1, 10000))
    camera.CreateFocalLengthAttr(20)
    transform = camera.AddTransformOp()

    times = [time for time, _, _ in shots]
    eyes = [Gf.Vec3d(*eye) for _, eye, _ in shots]
    targets = [Gf.Vec3d(*target) for _, _, target in shots]
    for frame in range(round(times[-1] * FPS) + 1):
        eye = _interpolate(times, eyes, frame / FPS)
        target = _interpolate(times, targets, frame / FPS)
        transform.Set(Gf.Matrix4d().SetLookAt(eye, target, Gf.Vec3d(0, 0, 1)).GetInverse(), frame)

    layer.customLayerData = {
        "cameraSettings": {
            "boundCamera": str(CAMERA),
            "Perspective": {"position": eyes[0], "target": targets[0]},
        }
    }
    if not layer.Save():
        raise OSError(f"could not save {path}")
    return path


def _interpolate(times: list[float], points: list[Gf.Vec3d], time: float) -> Gf.Vec3d:
    """Cubic Hermite spline, which rests at both ends and has a continuous velocity in between."""

    def velocity(index: int) -> Gf.Vec3d:
        if index in (0, len(points) - 1):
            return Gf.Vec3d(0)
        before = (points[index] - points[index - 1]) / (times[index] - times[index - 1])
        after = (points[index + 1] - points[index]) / (times[index + 1] - times[index])
        # the harmonic mean prevents overshooting
        return Gf.Vec3d(*(2 * a * b / (a + b) if a * b > 0 else 0.0 for a, b in zip(before, after)))

    index = max(i for i in range(len(times) - 1) if times[i] <= time)
    span = times[index + 1] - times[index]
    s = (time - times[index]) / span
    return (
        points[index] * (2 * s**3 - 3 * s**2 + 1)
        + velocity(index) * (span * (s**3 - 2 * s**2 + s))
        + points[index + 1] * (3 * s**2 - 2 * s**3)
        + velocity(index + 1) * (span * (s**3 - s**2))
    )


def main() -> int:
    parser = argparse.ArgumentParser(prog="kalasim_omniverse.film", description="Creates a scene with a camera flight.")
    parser.add_argument("trace", type=Path, help="directory with the csv files written by the simulation")
    parser.add_argument("output", type=Path, help="directory of the scene")
    parser.add_argument("--start", type=float, default=1100, help="start of the film in simulated seconds")
    parser.add_argument("--speedup", type=float, default=4, help="simulated seconds per second of playback")
    parser.add_argument("--follow", default="H1_AGV_2", help="id of the vehicle to follow")
    args = parser.parse_args()

    try:
        film = write_film(load_trace(args.trace), args.output, args.follow, args.start, args.speedup)
    except (TraceError, OSError) as error:
        print(f"error: {error}", file=sys.stderr)
        return 1
    print(f"Open in Omniverse: {film.resolve()}")
    return 0


if __name__ == "__main__":
    sys.exit(main())
