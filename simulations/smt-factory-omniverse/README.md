# SMT Factory in NVIDIA Omniverse

How can a production simulation be shown as an animated 3D factory without modeling anything by hand? This example simulates an electronics production with kalasim, and generates an OpenUSD scene for NVIDIA Omniverse from it.

![Preview of two lines](docs/preview.png)

*Two generated lines, drawn from the USD scene with a simple software renderer. Omniverse adds materials, light and shadows.*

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

## Generate your own factory

No 3D skills are needed. What to change depends on what you want to achieve:

| Goal | What to do |
| --- | --- |
| Different stations, sizes or processing times | Edit `masterdata/stations.csv` |
| Different products | Edit `masterdata/products.csv` |
| More lines | `--args="lines=100"` |
| Better looking or new machines | Let a generative model create them, see [connector guide](docs/connector.md#generating-3d-models-with-ai) |

A line begins with a station that is supplied with boards, and ends with one that collects them. So `boards_per_load` is mandatory for the first and the last station. Any other station with `boards_per_load` is supplied with component reels. Station widths are limited to 2m.

## Scaling

All objects of the same kind share one 3D model. A run with 100 lines and a duration of 1h resulted in 16,977 objects and an animation file of 35MB. Simulation and export took 34s, and the scene was generated in 75s. How smoothly Omniverse plays a scene of this size has not been measured yet.

Use `--start` and `--end` of the connector to limit the scene to the interesting part of a run.

## Status

| Phase | State |
| --- | --- |
| Omniverse environment | [Guide](docs/omniverse_setup.md) available, installation pending |
| Factory generator, SMT line from master data | Done |
| Visual enrichment | Stylized procedural models, can be replaced with assets |
| Import of simulation data, animation generator | Done, based on CSV instead of JSON |
| Playback in Omniverse | Scene passes the OpenUSD validators, not tested in Omniverse yet |
| Live connection via REST | Open |
| Large factories | Generation tested with 100 lines |

## Tests

```powershell
.\gradlew.bat test

.\.venv\Scripts\pip install pytest
cd omniverse
..\.venv\Scripts\python -m pytest
```
