"""Renders the camera flight of `film.usda` as png images. To be executed by Kit with `--exec`.

Settings are read from the environment: FILM_SCENE, FILM_OUTPUT, and optionally FILM_STEP to render every nth frame only.
"""

import asyncio
import os
import traceback
from pathlib import Path

import omni.kit.app
import omni.usd
from omni.kit.capture.viewport import CaptureExtension, CaptureOptions, CaptureRangeType, CaptureRenderPreset
from omni.kit.viewport.utility import get_active_viewport

CAMERA = "/World/Cameras/Film"


async def capture(film: str, output: str, step: int):
    app = omni.kit.app.get_app()
    for _ in range(30):
        await app.next_update_async()

    context = omni.usd.get_context()
    success, error = await context.open_stage_async(film)
    if not success:
        raise RuntimeError(f"could not open {film}: {error}")
    stage = context.get_stage()

    viewport = get_active_viewport()
    viewport.camera_path = CAMERA
    await viewport.wait_for_rendered_frames(60)

    extension = CaptureExtension.get_instance()
    extension.options = CaptureOptions(
        camera=CAMERA, range_type=CaptureRangeType.FRAMES, fps=int(stage.GetTimeCodesPerSecond()),
        start_frame=int(stage.GetStartTimeCode()), end_frame=int(stage.GetEndTimeCode()),
        capture_every_nth_frames=step, res_width=1920, res_height=1080,
        render_preset=CaptureRenderPreset.REAL_TIME_PATHTRACING, real_time_settle_latency_frames=4,
        output_folder=output, file_name="film", overwrite_existing_frames=True,
    )
    if not extension.start():
        raise RuntimeError("capture did not start")
    while not extension.done:
        await app.next_update_async()
    print(f"Captured {len(list(Path(output).rglob('*.png')))} images", flush=True)


async def main():
    code = 1
    try:
        await capture(os.environ["FILM_SCENE"], os.environ["FILM_OUTPUT"], int(os.environ.get("FILM_STEP", 1)))
        code = 0
    except Exception:
        traceback.print_exc()
    omni.kit.app.get_app().post_quit(code)


asyncio.ensure_future(main())
