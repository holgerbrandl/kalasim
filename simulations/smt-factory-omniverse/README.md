# SMT Factory in NVIDIA Omniverse

How can a production simulation be shown as an animated 3D factory without modeling anything by hand? This example simulates a surface-mount technology (SMT) factory, which assembles circuit boards, with kalasim, and generates an OpenUSD scene for NVIDIA Omniverse from it.

[![Two generated lines, rendered in NVIDIA Omniverse](../../docs/userguide/docs/articles/2026-12-31-omniverse-visualization_files/lines.jpg)](https://www.youtube.com/watch?v=0TSA_eW4vJU)

*Two generated lines, rendered in Omniverse. Click the image to [watch the video](https://www.youtube.com/watch?v=0TSA_eW4vJU), or read the [article](../../docs/userguide/docs/articles/2026-12-31-omniverse-visualization.md) about the workflow.*

```
masterdata/*.csv ──> kalasim model ──> out/trace/*.csv ──> Python connector ──> out/scene/*.usda ──> Omniverse
```

kalasim is the only source of truth: All positions, times and states in the scene originate from the simulation. The connector just translates them.

## The model

A line consists of a magazine loader, a solder paste printer, solder paste inspection (SPI), two placers, a reflow oven, optical inspection (AOI) and a magazine unloader. The stations are connected by conveyors.

* **Boards** move from zone to zone. As each zone has room for one board only, boards queue up in front of slow or failed stations.
* **Stations** have changeovers, failures and material consumption. Their state is `idle`, `processing`, `setup`, `down`, `starved`, `blocked` or `handling`.
* **AGVs** supply magazines and component reels, and collect finished magazines. They claim lane nodes one by one, so they never collide.
* **Halls** have up to 10 lines, a material store and their own fleet. Larger factories consist of multiple halls.

## Quick start

A JDK 25 and Python 3.11 or later are required. Run in PowerShell from this directory:

```powershell
# 1. simulate and export
.\gradlew.bat run --args="lines=2 duration=1h"

# 2. prepare the connector (only once)
py -m venv .venv
.\.venv\Scripts\pip install -r omniverse\requirements.txt

# 3. generate the scene
cd omniverse
..\.venv\Scripts\python -m kalasim_omniverse ..\out\trace ..\out\scene --speedup 10
```

Open `out/scene/smt_factory.usda` in Omniverse, and press *Play*. See the [setup guide](docs/omniverse_setup.md) for how to install it.

## How the USD files are generated

1. **Simulation:** `SmtFactoryApp.kt` runs the model. `CsvTrace.kt` collects movements, attachments, state changes, and objects that appear or disappear. It writes them to `out/trace` at the end of the run.
2. **Conversion:** The Python connector reads the trace, and `scene.py` writes the scene to `out/scene` with Pixar's OpenUSD API (`pxr`). Omniverse is not needed for this step.

The scene consists of [five layers](docs/connector.md#structure-of-the-scene), which separate models, layout, animation and look. `smt_factory.usda` combines them.

All files in `out` are ignored by Git and overwritten by the next run, so don't edit them by hand. Changes to master data require a new simulation run and conversion. For changes to models, lights or connector options, repeating the conversion is sufficient. See the connector guide for the [CSV format](docs/connector.md#csv-format), all [options](docs/connector.md#usage), and [why the connector is written in Python](docs/connector.md#why-python-and-not-kotlin).

## Generate your own factory

No 3D skills are needed. What to change depends on what you want to achieve:

| Goal | What to do |
| --- | --- |
| Different stations, sizes or processing times | Edit `masterdata/stations.csv` |
| Different products | Edit `masterdata/products.csv` |
| More lines | `--args="lines=100"` |
| Better looking or new machines | Let a generative model create them, see [connector guide](docs/connector.md#generating-3d-models-with-ai) |
| A video of your factory | Follow the [recording guide](docs/omniverse_setup.md#6-record-a-video) |

A line begins with a station that is supplied with boards, and ends with one that collects them. So `boards_per_load` is mandatory for the first and the last station. Any other station with `boards_per_load` is supplied with component reels. Station widths are limited to 2m.

## What is simulated, and what is designed

Layout, station sizes, object movements, timings and states originate from master data and simulation. The appearance is designed in code, and not based on CAD data:

* **Shapes** are made of boxes and cylinders, see `models.py`.
* **Decorative details** such as colors, the banner, oven chimneys and AGV wheels have no counterpart in the simulation.
* **Tool motions** are [illustrative](docs/connector.md#animation), and repeat a fixed loop.
* **Visual cues** make the process readable: Glass fronts and open roofs show the boards, colored oven zones indicate the temperature profile, and status lights show the equipment state.

For a more realistic look, replace individual models with [existing USD assets](docs/connector.md#using-existing-assets). The simulation remains unchanged.

## Scaling

All objects of the same kind [share one 3D model](docs/connector.md#structure-of-the-scene). A run with 100 lines and a duration of 1h resulted in 16,977 objects and an animation file of 35MB. Simulation and export took 34s, and the scene was generated in 75s. How smoothly Omniverse plays a scene of this size has not been measured yet.

Use `--start` and `--end` of the connector to limit the scene to the interesting part of a run.

## Status

| Phase | State |
| --- | --- |
| Omniverse environment | Done, see [setup guide](docs/omniverse_setup.md) |
| Factory generator, SMT line from master data | Done |
| Visual enrichment | Stylized procedural models, can be replaced with assets |
| Import of simulation data, animation generator | Done, based on CSV instead of JSON |
| Playback in Omniverse | Done, confirmed in Omniverse |
| Live connection via REST | Open |
| Large factories | Generation tested with 100 lines |

## Tests

```powershell
.\gradlew.bat test

.\.venv\Scripts\pip install pytest
cd omniverse
..\.venv\Scripts\python -m pytest
```
