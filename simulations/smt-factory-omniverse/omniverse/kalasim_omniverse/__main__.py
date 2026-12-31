import argparse
import sys
from pathlib import Path

from .assets import load_overrides
from .scene import SceneOptions, write_scene
from .trace import TraceError, load_trace


def main() -> int:
    parser = argparse.ArgumentParser(
        prog="kalasim_omniverse", description="Converts a simulation trace into an animated OpenUSD scene."
    )
    parser.add_argument("trace", type=Path, help="directory with the csv files written by the simulation")
    parser.add_argument("output", type=Path, help="directory of the scene")
    parser.add_argument("--speedup", type=float, default=10, help="simulated seconds per second of playback")
    parser.add_argument("--fps", type=float, default=30, help="frames per second of playback")
    parser.add_argument("--start", type=float, default=0, help="start of the scene in simulated seconds")
    parser.add_argument("--end", type=float, help="end of the scene in simulated seconds")
    parser.add_argument("--assets", type=Path, help="csv file that maps object types to USD assets")
    args = parser.parse_args()

    try:
        trace = load_trace(args.trace)
        overrides = load_overrides(args.assets) if args.assets else None
        options = SceneOptions(args.speedup, args.fps, args.start, args.end)
        scene = write_scene(trace, args.output, options, overrides)
    except (TraceError, OSError) as error:
        print(f"error: {error}", file=sys.stderr)
        return 1

    playback = ((min(args.end or trace.duration, trace.duration)) - args.start) / args.speedup
    print(f"{len(trace.objects)} objects, {playback:.0f}s playback at {args.speedup:g}x speed")
    print(f"Open in Omniverse: {scene.resolve()}")
    return 0


if __name__ == "__main__":
    sys.exit(main())
