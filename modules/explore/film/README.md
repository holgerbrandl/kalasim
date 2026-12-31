# Film about explore()

The [article about `explore()`](../../../docs/userguide/docs/articles/2026-12-31-simulation-snapshots.md) contains an [animation](../../../docs/userguide/docs/articles/2026-12-31-simulation-snapshots_files/explore_animation.html). It is a web page without external dependencies, and can be opened directly in a browser. Drawing functions and player are shared with a [second animation](../../../docs/userguide/docs/articles/2026-12-31-simulation-snapshots_files/two_components.html) about several components, which is not part of the film. The scripts in this directory turn it into a video. They require Node.js, Google Chrome, Python and [ffmpeg](https://ffmpeg.org).

```bash
npm install
node capture_film.mjs ../build/film/frames

pip install pillow
python ../../../simulations/smt-factory-omniverse/omniverse/compose_film.py ../build/film/frames ../../../docs/userguide/docs/images/logo/kalasim-banner-dark.png ../build/film/explore.mp4 "Let Your Simulation Try Every Option" "Before it decides which one to take"
```

To preview changes, add `60` as last argument of `capture_film.mjs` to render every 60th frame only.

Scenes, captions and durations are defined by `SCENES` in the HTML file. The loads and costs are results of [`LoopSorter.kt`](../src/test/kotlin/org/kalasim/explore/examples/parcels/LoopSorter.kt), and need to be updated if the model changes.
