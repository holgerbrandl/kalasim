# The Omniverse connector

The connector in `omniverse/kalasim_omniverse` turns a simulation trace into an animated OpenUSD scene. It knows nothing about SMT lines or kalasim. Any simulation that writes the csv files described below can be visualized.

See the [README](../README.md) for the SMT factory itself, and the [quick start](../README.md#quick-start) for how to run the entire workflow.

| Module | Responsibility |
| --- | --- |
| `trace.py` | Reads and validates the csv files |
| `tracks.py` | Computes keyframes from movements and attachments |
| `models.py` | Procedural 3D models and tool motions |
| `assets.py` | Instancing, replacement of models with USD assets |
| `scene.py` | Writes layout, animation, lights and cameras |
| `film.py` | Adds a camera flight to [record a video](omniverse_setup.md#6-record-a-video). In contrast to the other modules, it is made for SMT lines. |

## Usage

```powershell
python -m kalasim_omniverse <trace directory> <scene directory> [options]
```

| Option | Default | Meaning |
| --- | --- | --- |
| `--speedup` | `10` | Simulated seconds per second of playback |
| `--fps` | `30` | Frames per second |
| `--start`, `--end` | entire run | Limits the scene to a part of the run, in simulated seconds |
| `--assets` | | Replaces models with USD assets, see [below](#using-existing-assets) |

## From simulation to csv

The model reports what is visible on the shop floor as custom kalasim events, such as `MovementEvent` and `AttachEvent`. States of stations and AGVs are regular kalasim `State` objects, so their changes are already part of the event stream. `CsvTrace` collects these events, and writes them at the end of a run. Changes to kalasim itself are not needed.

```kotlin
val factory = SmtFactory(MasterData.load(Path("masterdata")), numLines = 2)
val trace = CsvTrace(factory)  // needs to be created before the simulation is started

factory.run(1.hours)
trace.export(Path("out/trace"))
```

## CSV format

Lengths are in meters, angles in degrees, and times in seconds since the start of the simulation. The z axis points up. Values must not contain commas.

### `meta.csv`

Pairs of `key` and `value`:

| Key | Meaning |
| --- | --- |
| `schema_version` | Must be `1` |
| `name` | File name of the scene |
| `duration_s` | Duration of the run |
| `size_x`, `size_y` | Extent of the scene, which is used to position the cameras |

### `objects.csv`

One row for each object that is visible at any time.

| Column | Meaning |
| --- | --- |
| `id` | Unique name with letters, digits and underscores. Must not start with a digit. |
| `type` | Selects the 3D model. The same naming rules apply. Types without a model are shown as boxes. |
| `style` | Variant of the model, e.g. the product |
| `x`, `y`, `z`, `yaw` | Initial position of the center of the footprint, and rotation around z. With a `yaw` of 0, objects face towards +x. |
| `size_x`, `size_y`, `size_z` | Optional size, used by models with variable dimensions |
| `params` | Optional numbers for the model, e.g. `bays=10;levels=3` |
| `appears_s`, `disappears_s` | Empty for objects that are visible from the beginning, or until the end |

### `movements.csv`

One row for each movement along a straight line with constant speed.

| Column | Meaning |
| --- | --- |
| `id` | The moving object |
| `start_s`, `end_s` | Start and end time |
| `x0`, `y0`, `z0`, `x1`, `y1`, `z1` | Start and end position |
| `reverse` | `1` if a vehicle is driving backwards |

### `attachments.csv`

One row for each period in which an object is carried by another one.

| Column | Meaning |
| --- | --- |
| `id`, `carrier_id` | The load and its carrier |
| `start_s`, `end_s` | An empty end means until the end of the run |
| `forward`, `left`, `up` | Position of the load relative to the carrier |

### `states.csv`

One row for each state change with `id`, `time_s` and `state`. All objects start with the state `idle`.

### Rules

The connector rejects a trace if

* a file is missing, or the schema version is not supported,
* an object id is not unique, or is used without being listed in `objects.csv`,
* movements and attachments of the same object overlap.

## Animation

Each building block is driven by data. The same trace always results in the same animation.

| Building block | Source | Result |
| --- | --- | --- |
| Transport | `movements.csv` | Boards and AGVs move. Vehicles turn into the direction of travel during the first second of a movement. |
| Pick and place | `attachments.csv` | Loads follow their carrier, including rotations. |
| Equipment state | `states.csv` | A status light shows the current state. |
| Processing | `states.csv` | Tools such as the placement head repeat their motion as long as the state is `processing`. |
| Lifecycle | `objects.csv` | Objects appear and disappear. |

> The motion of tools is illustrative. For instance, the simulation provides the time at which a placer starts to process a board, but not the position of each component. So the placement head repeats a fixed 6s loop. See the README for [what else is designed](../README.md#what-is-simulated-and-what-is-designed) rather than simulated.

The orientation of an object that is carried at any time is determined by its carriers. It does not turn when it is moved on its own.

## Structure of the scene

The scene consists of layers, with the strongest one listed first:

| File | Content |
| --- | --- |
| `smt_factory.usda` | Root with time range, units and start camera, which combines all others. Open this one. |
| `look.usda` | Lights, cameras and the kalasim banner |
| `animation.usdc` | All time samples of positions, rotations, visibility and tools |
| `layout.usda` | Objects with their initial positions |
| `assets.usda` | 3D models and materials |
| `kalasim-banner.png` | Image of the banner on the floor. Keep it next to `look.usda` when copying the scene. |

`.usda` is readable text, whereas `.usdc` is the binary variant of the same format. Only the animation is binary, because it holds most of the data in large factories. Use `usdcat animation.usdc` to read it as text, if the USD command-line tools are installed.

As appearance is separated from layout and animation, visual improvements can't change positions, ids or times. Objects are located at `/World/<type>/<id>`, with the ids of the simulation.

All objects of the same kind are instances of one prototype, which is essential for large factories. The prototypes are located below `class "Prototypes"` in `assets.usda`. A class is not rendered itself, but can be referenced by the objects in `layout.usda`.

## Generating 3D models with AI

There is no need to model anything by hand. The models in `models.py` were written by a language model, and there are two ways to get more of them.

### Procedural models

A coding agent such as Claude Code can add or improve models, which are short functions made of boxes and cylinders. For example:

> Add a model for the type `washer` to `omniverse/kalasim_omniverse/models.py`. It is an inline cleaning system for circuit boards with a stainless steel housing, a large front window, two spray arms and an exhaust pipe. Follow the conventions of the other machines: use `item.size`, and leave an opening at transport height. Then add the station to `masterdata/stations.csv`, run the tests, and generate the scene.

This is the best option for machines with variable dimensions. It also supports moving parts, see `TOOLS`.

The same applies to master data. A description such as *"a line with two printers, three placers and a selective soldering system"* is sufficient for an agent to write `stations.csv`.

### Text-to-3D and image-to-3D

Generative 3D models create detailed meshes from a text or a photo, which are typically exported as GLB:

1. Generate the machine, e.g. from a photo of the real one.
2. Convert it to USD. In Omniverse, this can be done with the [asset converter](https://docs.omniverse.nvidia.com/extensions/latest/ext_asset-converter.html), which supports GLB, glTF, FBX, OBJ and others.
3. Add the result to the asset list as described in the next section.

The dimensions of generated meshes are arbitrary and need to be adjusted with `scale`. Check the license of the service before you publish the results.

## Using existing assets

Assets are assigned with a csv file, which is passed with `--assets`:

```csv
type,style,asset,scale,yaw,z
agv,,assets/agv.usd,1.0,90,0
placer,Placer_1,assets/placer.usd,0.01,0,0
```

| Column | Meaning |
| --- | --- |
| `type`, `style` | The objects to be replaced. An empty style refers to all styles. The style of a station is its name. |
| `asset` | URL, or path relative to the csv file |
| `scale` | Factor to convert the asset into meters, e.g. `0.01` for centimeters |
| `yaw`, `z` | Rotation and vertical shift to match the conventions |

Assets need to have a default prim, and their z axis must point up. USD does not convert units or axes of referenced files automatically. Moving tools are omitted for replaced machines, because they are part of the procedural models.

## Visualizing another production system

1. Write the csv files, e.g. by adapting `CsvTrace`.
2. Run the connector. Unknown object types are shown as boxes, so you can check layout and animation right away.
3. Add models or assets for the new types.

## Why Python, and not Kotlin?

Pixar provides its OpenUSD API for C++ and Python only. The full API is large, but the connector uses just a small part of it. The concepts take more effort than the calls:

* **Layer strength** determines which file wins if several define the same value.
* **Instancing** requires each prototype to include its own materials, because references can't point to materials outside of their target.
* **Bulk writes** of the animation use the low-level `Sdf` API for speed.
* **Time codes** are frames, so simulated seconds need to be converted.

Writing USD from Kotlin is possible, but not implemented here:

| Option | Effort | Consequences |
| --- | --- | --- |
| Write `.usda` text directly, e.g. with a small DSL | Low for the writer | No Python needed. Animations are larger as text, there is no validation by the library, and models and keyframe computation need to be ported. |
| Call the C++ library via Java's Foreign Function & Memory API | High | Needs a C wrapper, and native binaries for each platform |

The CSV files keep the simulation independent of USD, and allow other simulators to use the same connector.

## Outlook: live connection

A trace covers a completed run. For a live view, a Kit extension could receive the same movements, attachments and states via REST, and apply them to the scene at runtime. Layout and models would remain unchanged.
