# Parcel Sorting and Palletizing

A distribution center with 24 connected conveyors, simulated with `kalasim` and animated in the browser with [PixiJS](https://pixijs.com/).

[![Parcel sorting and palletizing in the browser](.README_images/viewer.png)](https://www.youtube.com/watch?v=vkZvEmQ05tU)

*Click the image to [watch the video](https://www.youtube.com/watch?v=vkZvEmQ05tU).*

## Getting started

The only requirement is a JDK 25. Run from this directory (`simulations/parcel-sorting`):

```bash
./gradlew run        # Linux, macOS, Git Bash
.\gradlew.bat run    # Windows PowerShell
```

This simulates one hour, writes the recording, starts a local web server, and opens the animation in your browser. If the browser does not open, use the URL printed on the console. Press `Ctrl+C` to stop.

In IntelliJ, open this directory as a project, and run `main` in `ParcelSortingApp.kt`.

Options are passed with `--args`:

```bash
./gradlew run --args="--minutes 180 --iat 14 --seed 7"
```

| Option | Description | Default |
|---|---|---|
| `--minutes <n>` | Simulated time in minutes | 60 |
| `--iat <seconds>` | Mean time between arrivals at each of the 3 infeeds. The plant is overloaded below about 16 seconds | 17 |
| `--seed <n>` | Random seed | 42 |
| `--no-breakdowns` | Disable machine failures | |
| `--out <file>` | Recording to be written | `build/recordings/parcel-sorting.jsonl` |
| `--port <n>` | Preferred port. Another free port is used if it is taken | 8090 |
| `--no-browser` | Start the viewer without opening the browser | |
| `--no-viewer` | Write the recording only | |

### Using the viewer

* Drag to pan, use the mouse wheel to zoom, and press `F` to show the entire plant
* Press space to play or pause, and the arrow keys to jump by 10 seconds
* Click a parcel or pallet to trace its route
* Red marks above the time slider indicate breakdowns
* Parcels that have been waiting for more than 3 seconds are outlined

To link to a certain situation, append the initial state to the URL, e.g. `#t=1470&speed=1&paused`.

## Process

| Step | Equipment | Handover |
|---|---|---|
| 1. Merge | 3 infeeds, main line | Two merges, where parcels compete for the same conveyor zone |
| 2. Scan | Scanner, recoding desk | Parcels with an unreadable label (5%) take a detour, and merge back downstream of the scanner |
| 3. Pack | Turntable, 3 packing cells | The turntable aligns with the origin, and then with the least loaded cell |
| 4. Lift | Shuttle, 2 lifts | The shuttle collects parcels from all cells. The lifts bring them to the mezzanine |
| 5. Sort | Sorter loop, 6 chutes | Parcels take another round if their chute is congested |
| 6. Palletize | 3 robots, 2 AGVs | Each robot serves two lanes. AGVs replace full pallets, and bring them to the pallet line |
| 7. Wrap and ship | Wrapper, labeler, 3 docks | Trucks depart with 3 pallets |

Six machines may break down. They share a single technician, so failures can overlap.

## Model

Each conveyor is divided into zones, which are resources with a capacity of 1. An item claims the next zone before it leaves the current one:

```kotlin
request(next, priority = priority)
zone?.let { awaitRunning(it.belt) }
awaitRunning(next.belt)
moveAll(next.position, next.belt.speed, this@Item)
occupy(next) // releases the previous zone
```

Accumulation, blocking and starvation are not modelled explicitly, but emerge from this rule. Two further rules rule out deadlocks:

* Items claim their target zone before they claim the shuttle, a lift or the turntable. A loaded device can thus always be unloaded.
* The number of parcels on the sorter loop is limited, so there is always a free zone to keep it moving.

Simplifications: devices move with constant speed, AGVs may pass through each other, and items complete their move to the next zone when a conveyor fails.

| File | Content |
|---|---|
| `SortingPlant.kt` | Layout, configuration, arrivals and breakdowns |
| `Items.kt` | Processes of parcels and pallets, including all handovers |
| `Vehicles.kt` | AGVs, docks and trucks |
| `Equipment.kt` | Conveyors, carriers, turntable and stations |
| `PlantEvents.kt`, `Recording.kt` | Events for the animation, and their export |
| `ParcelSortingApp.kt` | Command line and web server |
| `src/main/resources/viewer/` | PixiJS viewer. No build step is needed, and PixiJS is included for offline use |

## Recording format

The model publishes its events on the `kalasim` event bus, and `Recorder` writes them as [JSON lines](https://jsonlines.org/). Movements are recorded with start and end, and the viewer interpolates in between. The first line contains the layout. The other lines are not sorted by time.

```json
{"type":"spawn","t":7.737,"id":"Parcel.2","kind":"parcel","group":4,"at":[0,4,0]}
{"type":"move","t":7.737,"t1":17.737,"id":"Parcel.2","from":[0,4,0],"to":[10,4,0]}
{"type":"status","t":496.647,"id":"PACKER-B","status":"down"}
```

Further types are `despawn`, `rotate`, `process` and `kpi`. Times are in seconds, and positions are `[x, y, z]` in meters.

The layout of conveyors and machines is part of the recording, so most changes in `SortingPlant.kt` do not require changes of the viewer.

## Application Architecture

`ParcelSortingApp.kt` uses the small HTTP server built into the JDK (`com.sun.net.httpserver.HttpServer`), so there is no web framework or Node involved.

1. **Simulate first:** `main` runs the whole simulation and writes the result to `build/recordings/parcel-sorting.jsonl`.
2. **Start the server:** `serveViewer()` listens on `localhost:8090`. If that port is taken, `createServer()` picks any free one. It binds to the loopback address only, so other machines can't reach it.
3. **Answer requests:** a single handler serves two kinds of content:
   - `/recording.jsonl` is the recording, read from disk on each request.
   - Everything else is a static viewer file (`index.html`, `viewer.js`, `style.css`, PixiJS) from `src/main/resources/viewer`, loaded from the classpath. `/` maps to `index.html`, and unknown paths return 404.
4. **Open the browser:** `openBrowser()` opens the URL using Java's `Desktop` API, or prints it if that fails.

After that, the browser does all the work. `viewer.js` fetches the full recording once, and PixiJS animates it locally. Play, pause, seek and speed never contact the server.

The server's thread keeps the JVM alive after `main` returns, which is why `gradlew run` keeps running until you press `Ctrl+C`. Responses are sent with `Cache-Control: no-store`, so reloading the page after a new run always shows the new recording.

For live streaming, you would add another endpoint here (e.g. server-sent events) that sends the events while the simulation runs. The viewer would also need changes, since it currently expects the complete recording up front.

## Record a video

The scripts in `film` turn the default run into a guided tour with captions, a title and an end card. They require Node.js, Google Chrome, Python and [ffmpeg](https://ffmpeg.org).

Start the viewer with `./gradlew run`. Then, in another terminal:

```bash
cd film
npm install
node capture_film.mjs http://localhost:8090/ ../build/film/frames

pip install pillow
python ../../smt-factory-omniverse/omniverse/compose_film.py ../build/film/frames ../../../docs/userguide/docs/images/logo/kalasim-banner-dark.png ../build/film/parcel_sorting.mp4 "Parcel Sorting and Palletizing" "Simulated with kalasim, animated in the browser with PixiJS"
```

Rendering the 1,140 frames takes about a minute. Camera, speed and captions are defined by `SCENES` in `capture_film.mjs`. To preview changes, add `60` as last argument to render every 60th frame only.

## Tests

```bash
./gradlew test
```

The tests overload the plant with several seeds to confirm that all parcels are eventually palletized, and check that parcels never overlap.
