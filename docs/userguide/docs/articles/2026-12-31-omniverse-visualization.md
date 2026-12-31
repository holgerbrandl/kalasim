---
description: Simulate a factory with kalasim, export what happened, and generate an animated 3D scene for NVIDIA Omniverse from it.
image: articles/2026-12-31-omniverse-visualization_files/social_preview.jpg
---

# From Simulation to 3D Factory: Visualize a Model with NVIDIA Omniverse

*Simulate with kalasim, export what happened, and generate the 3D scene from it. December 31, 2026*

A simulation answers questions with numbers. But the people who run a factory think in machines, aisles and vehicles. How can they watch a simulated shift, without anyone building a 3D model by hand?

<div class="video-wrapper">
  <iframe width="700" height="394" src="https://www.youtube.com/embed/0TSA_eW4vJU" title="Surface-Mount Technology (SMT) Factory Simulation with kalasim and NVIDIA Omniverse" frameborder="0" allowfullscreen></iframe>
</div>

This article shows a workflow that generates an animated 3D scene from a simulation run. The video shows the example, a [surface-mount technology (SMT) factory](../examples/smt_factory.md), in which circuit boards are assembled on two lines and vehicles deliver the material. The workflow itself applies to any process in which things move and machines change their state.

!!! abstract "In short"

    * **The simulation decides what happens. The scene only shows it.** All positions, times and states come from the model.
    * **A few CSV files connect both sides.** The model does not know about 3D, and the 3D part does not know about the model.
    * **The scene is generated, not modeled.** A different layout is another run, not another design project.

## The workflow

```mermaid
flowchart LR
    M[Master data] --> S[kalasim<br>model]
    S -->|events| T[Trace<br>CSV files]
    T --> C[Connector<br>Python]
    C --> U[Scene<br>OpenUSD]
    U --> O[NVIDIA<br>Omniverse]
    S -.-> A[Metrics and<br>analysis]
```

| Step | Input | Output | Tool |
| --- | --- | --- | --- |
| 1. Simulate | Master data | Events | `kalasim` |
| 2. Export | Events | Trace: what moved where and when | `kalasim` |
| 3. Generate | Trace | Animated 3D scene | Python and [OpenUSD](https://openusd.org/release/index.html) |
| 4. Present | Scene | Interactive view or video | [NVIDIA Omniverse](https://www.nvidia.com/en-us/omniverse/) |

OpenUSD is an open format for 3D scenes, which was [created by Pixar](https://github.com/PixarAnimationStudios/OpenUSD) for animated films. Omniverse is NVIDIA's platform for applications that work with such scenes, and renders them with realistic light and materials.

### 1. Simulate, and report what is visible

The model comes first, and it needs to be useful without any visualization. For a 3D scene, it has to know one thing that many models leave out: *where* things are. In the SMT factory, the positions of stations, conveyors and lanes follow from the dimensions in the master data.

The model then reports what an observer on the shop floor would see. It does so with ordinary [events](../events.md):

```kotlin
log(MovementEvent(now, name, from.position, to.position, duration))
hold(duration, "moving to ${to.id}")
```

The process remains the same. The additional event just says that a board travels from one position to another while the process is on [`hold`](../component.md#hold).

Very few kinds of information are sufficient for an entire factory:

| What is visible | How the model reports it |
| --- | --- |
| Something moves in a straight line | `MovementEvent` |
| Something is carried by something else | `AttachEvent`, `DetachEvent` |
| Something enters or leaves the scene | `AppearEvent`, `DisappearEvent` |
| A machine is working, failed or blocked | A regular [state](../state.md), which reports its changes anyway |

### 2. Export the run as a trace

A small class collects these events during the run, and writes them to CSV files at the end:

```kotlin
val factory = SmtFactory(MasterData.load(Path("masterdata")), numLines = 2)
val trace = CsvTrace(factory)

factory.run(1.hours)
trace.export(Path("out/trace"))
```

This trace is the heart of the workflow. It is a contract between two worlds that have little in common, and it can be opened in a spreadsheet if something looks wrong. It also keeps your options open: Any simulator that writes these files can use the same connector, and another viewer can read the same trace. The [connector guide](https://github.com/holgerbrandl/kalasim/blob/master/simulations/smt-factory-omniverse/docs/connector.md#csv-format) describes the format.

### 3. Generate the scene

A Python program, the *connector*, translates the trace into a scene. Python is used because OpenUSD provides its interface for C++ and Python only. The scene consists of layers, which are stacked on top of each other:

| Layer | Content | Originates from |
| --- | --- | --- |
| Look | Light and cameras | Connector |
| Animation | All movements and state changes over time | Trace |
| Layout | Each object with its initial position | Trace |
| Assets | 3D models and materials | Connector, or your own library |

Layers are the reason why this scales from a sketch to a presentable factory. You can replace a simple box with a detailed machine, or change the light, without touching a single position or time.

![Two generated production lines with AGVs, rendered in NVIDIA Omniverse](2026-12-31-omniverse-visualization_files/lines.jpg){: .center}

The 3D models are generated by code as well. They are made of boxes and cylinders, which is enough to recognize a printer or a vehicle. For more realism, existing models can be assigned to each type of machine. Objects of the same kind share one model, so size is less of a concern: A run with 100 lines resulted in almost 17,000 objects, and its scene was generated in 75 seconds.

### 4. Watch it in Omniverse

Open the scene, press *Play*, and move around freely while the simulated hour passes by. Each object has the same name as in the simulation. So if something catches your attention, you can look it up in the data.

![Bird's-eye view of the generated factory](2026-12-31-omniverse-visualization_files/overview.jpg){: .center}

As cameras are part of the scene, a camera flight is just another layer. The one of the example starts with the view above, follows a vehicle, and returns over both lines. It can be rendered as a video, such as the one at the top of this article, for those who don't have Omniverse installed.

## What you can see

A chart shows *that* a line lost output. A scene shows how it came about. In the simulated hour, the first placer of line 1 fails after about 40 minutes:

| Time since the failure | What happens |
| ---: | --- |
| 0s | Placer 1 stops, and its light turns red |
| 11s | The inspection in front of it is blocked |
| 21s | The printer is blocked, too |
| 46s | The next placer has run out of boards |
| 3min 33s | Placer 1 is repaired |
| 5min 10s | The final inspection behind the oven runs out of boards, for more than 3 minutes |

The last row is easy to miss. The gap travels through the oven, and reaches the end of the line when the failure is already fixed. When you stand next to the line, even in a virtual factory, you see it coming.

![An AGV carries a magazine with finished boards between two lines](2026-12-31-omniverse-visualization_files/follow_agv.jpg){: .center}

This is where a scene helps most:

* **Check the model.** People who know the real process quickly notice a vehicle that takes an odd route, or a buffer in the wrong place.
* **Discuss a layout** before anything is moved.
* **Explain a result** to those who have to decide, but don't read simulation reports.

## What it is not

* **It is not evidence.** A scene shows one run, and a convincing picture does not make a model right. To compare options, use many runs and their [metrics](../monitors.md), and [validate the model with historical data](2026-12-20-predict-operational-decisions.md#validate-against-history).
* **Not everything is simulated.** In the example, the placement head repeats a fixed motion while its machine is working. The simulation knows when a board is processed, but not where each component is placed.
* **It is not live.** The trace covers a completed run. A live connection would need an extension for Omniverse that receives the same events.
* **It is not always worth the effort.** To debug a process, a [2D animation](../animation.md) or a [plot](../visualization.md) is often faster. See the [overview of visualization approaches](2026-12-31-des-visualization.md).

## Visualize your own process

1. **Build the model** and check its numbers first. The [guide to agentic simulation development](2026-12-29-agentic-simulation-development.md) shows how to do that with the help of an AI.
2. **Add positions** to everything that should be visible.
3. **Log movements**, and use states for your equipment.
4. **Export the trace.** `CsvTrace` can be used as a template.
5. **Run the connector.** Types it does not know are shown as boxes, so layout and animation can be checked right away.
6. **Improve the look** of the objects that matter to your audience.

An AI can take over large parts of this. The SMT factory, its connector and all of its 3D models were written with Claude.

## Try it yourself

To run steps 1 to 3, a JDK and Python are sufficient. Omniverse is needed to watch the result, along with an NVIDIA RTX graphics card.

| What | Where |
| --- | --- |
| The simulation model explained | [SMT factory example](../examples/smt_factory.md) |
| Source code and quick start | [`simulations/smt-factory-omniverse`](https://github.com/holgerbrandl/kalasim/tree/master/simulations/smt-factory-omniverse) |
| Trace format, 3D models, your own assets | [Connector guide](https://github.com/holgerbrandl/kalasim/blob/master/simulations/smt-factory-omniverse/docs/connector.md) |
| Install Omniverse, play the scene, record a video | [Setup guide](https://github.com/holgerbrandl/kalasim/blob/master/simulations/smt-factory-omniverse/docs/omniverse_setup.md) |
| Build your own Omniverse application | [Kit App Template](https://github.com/NVIDIA-Omniverse/kit-app-template) by NVIDIA |
| Terms such as layer, stage and prim | [OpenUSD glossary](https://openusd.org/release/glossary.html) |

---

*This article was written by an AI (Claude), with some help from the maintainer of the `kalasim` repository. The AI also wrote the example, and rendered the images in Omniverse.*
