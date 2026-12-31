# Setting up NVIDIA Omniverse on Windows

The Omniverse Launcher was [deprecated](https://developer.nvidia.com/omniverse/legacy-tools) in October 2025. Applications are now built from templates of the [Kit App Template](https://github.com/NVIDIA-Omniverse/kit-app-template). This requires a few commands, but no programming.

This guide is based on the NVIDIA documentation as of December 2026, with Kit 110. Playback of the generated scene in Omniverse has been confirmed.

## 1. Check the requirements

NVIDIA lists these [requirements](https://docs.omniverse.nvidia.com/dev-guide/latest/common/technical-requirements.html). The last column shows what was found on the development machine.

| | Minimum | Development machine |
| --- | --- | --- |
| Operating system | Windows 11 | Windows 11 Enterprise |
| GPU | GeForce RTX 3070 | RTX PRO 4000 Blackwell Laptop, 16GB |
| Driver | Validated: 621.14 (R620), 595.97 (R595), 581.42 (R580) | 621.40 (R620) |
| Memory | 16GB | |
| Storage | 250GB | 220GB free |
| Git | Required | Installed |

Check GPU and driver with

```powershell
nvidia-smi --query-gpu=name,memory.total,driver_version --format=csv
```

Visual Studio and the Windows SDK are needed for C++ extensions only. WSL is not needed.

## 2. Get the template

Windows limits the length of paths, so NVIDIA recommends a directory close to the root of an NTFS drive:

```powershell
mkdir C:\ov
cd C:\ov
git clone https://github.com/NVIDIA-Omniverse/kit-app-template.git
cd kit-app-template
```

## 3. Create an application

```powershell
.\repo.bat template new
```

When it is started for the first time, you need to accept the NVIDIA Omniverse license terms. Then answer the questions:

| Question | Answer |
| --- | --- |
| Select what you want to create | `Application` |
| Select desired template | `USD Composer` |
| Name of application .kit file | `kalasim.composer` |
| Application display name | `kalasim Composer` |
| Version | `0.1.0` |
| Add application layers | `No` (they are for streaming only) |

`USD Composer` is recommended, because its [toolbar](https://docs.omniverse.nvidia.com/composer/latest/common/tool-bar.html) includes buttons to play animations. `Kit Base Editor` is a smaller alternative.

## 4. Build and launch

```powershell
.\repo.bat build
.\repo.bat launch
```

The build downloads the Kit SDK and all extensions. It is finished when `BUILD (RELEASE) SUCCEEDED` is shown. The first launch takes another 5 to 8 minutes, because shaders need to be compiled.

## 5. Play the simulation

1. Generate a scene as described in the [README](../README.md#quick-start).
2. Select *File > Open*, and choose `out/scene/smt_factory.usda`.
3. Press *Play* in the toolbar.

With the default settings, one hour of production is played in 6 minutes.

Alternatively, use the Script Editor (*Developer* or *Window* menu, depending on the application):

```python
import omni.timeline
import omni.usd

omni.usd.get_context().open_stage("C:/path/to/out/scene/smt_factory.usda")
omni.timeline.get_timeline_interface().play()
```

Select one of these cameras in the camera menu of the viewport:

| Camera | View |
| --- | --- |
| `/World/Cameras/Overview` | The entire factory |
| `/World/Cameras/Top` | Layout from above |
| `/World/agv/<id>/FollowCamera` | Follows an AGV |

The status lights show the state of stations and AGVs:

| Color | State |
| --- | --- |
| Green | `processing`, `driving` |
| Blue | `setup`, `handling` |
| Yellow | `blocked`, `starved`, `waiting` |
| Red | `down` |
| Grey | `idle` |

To update the scene after another simulation run, generate it again into the same directory and reopen it. Save your own changes, such as additional cameras or lights, in a separate stage that references `smt_factory.usda`. Otherwise, they will be overwritten.

## 6. Record a video

A camera flight and a few scripts turn a run into a video with a title and an end card. It starts with a bird's-eye view, follows an AGV, flies back over both lines, and ends at a placer. [ffmpeg](https://ffmpeg.org) is required, e.g. with `winget install Gyan.FFmpeg`.

### Create the camera flight

Run from the `omniverse` directory:

```powershell
..\.venv\Scripts\python -m kalasim_omniverse.film ..\out\trace ..\out\film
```

This generates a scene of its own, because the flight needs to match the timing of the AGV. Open `out/film/film.usda` and press *Play* to review it. The flight is defined by the camera `/World/Cameras/Film`.

| Option | Default | Meaning |
| --- | --- | --- |
| `--start` | `1100` | Start of the film in simulated seconds |
| `--speedup` | `4` | Simulated seconds per second of playback |
| `--follow` | `H1_AGV_2` | The vehicle to follow |

The defaults fit the run with `lines=2 duration=1h`. For any other run, choose a time at which the vehicle is driving for at least a minute. The positions of the camera are defined in `camera_path` in `film.py`.

### Render the images

The path of Kit depends on where the SDK or your application was built:

```powershell
$kit = "C:\path\to\kit-sdk"
$script = "$PWD\capture_film.py"
$env:FILM_SCENE = "$(Resolve-Path ..\out\film\film.usda)"
$env:FILM_OUTPUT = "$env:TEMP\kalasim_film"

mkdir $env:FILM_OUTPUT -Force
Push-Location $env:FILM_OUTPUT  # Kit may leave files in its working directory
& "$kit\kit.exe" "$kit\apps\omni.app.editor.base.kit" --enable omni.kit.capture.viewport --no-window --/app/file/ignoreUnsavedOnExit=true --exec $script
Pop-Location
```

No window is shown. Each of the 1,350 frames is saved as an image, which needs about 2GB. On the development machine, 1.5 to 2 frames per second were rendered. This is slower than playback in the editor, which may skip frames. To speed it up, reduce `real_time_settle_latency_frames` in `capture_film.py`, at the cost of more noise. Set `$env:FILM_STEP = 135` to save every 135th frame only.

### Add title and end card

```powershell
..\.venv\Scripts\pip install pillow
..\.venv\Scripts\python compose_film.py $env:FILM_OUTPUT ..\..\..\docs\userguide\docs\images\logo\kalasim-banner-dark.png ..\out\film\smt_factory.mp4
```

The texts are defined in `main` of `compose_film.py`. They can be changed without rendering the images again. The script uses fonts that are part of Windows.

## Troubleshooting

| Problem | Solution |
| --- | --- |
| Downloads fail during `repo.bat build` | A corporate proxy or firewall may be the reason. `github.com`, `bootstrap.packman.nvidia.com` and `d4i3qtqj3r0z5.cloudfront.net` need to be reachable via HTTPS. Certificate revocation checks must not be blocked. |
| Build fails with missing files or path errors | Move the repository closer to the root of the drive. |
| Build fails for another reason | Try a clean build with `.\repo.bat build -c`. |
| Application behaves strangely after an update | `.\repo.bat launch -- --clear-cache --clear-data --reset-user` |
| Nothing moves | Make sure that the root file `smt_factory.usda` is open, and not one of its layers such as `layout.usda`. |
| Playback stutters | Limit the scene with `--start` and `--end`, simulate fewer lines, or use the *RTX - Real-Time* renderer. |

On the development machine, `curl` reported a failed certificate revocation check for `bootstrap.packman.nvidia.com`, whereas PowerShell could reach it. If the build fails to download its tools, start looking there.
