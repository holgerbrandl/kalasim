// Renders a guided tour of the parcel sorting and palletizing animation as png images.
//
//     npm install
//     node capture_film.mjs <url of the viewer> <output directory> [every nth frame]
//
// Each frame is rendered for its exact point in time, so the result does not depend on the speed of the computer.
// The scenes fit the default run (one hour, seed 42). Set CHROME if Chrome is not installed in its default location.

import {mkdir} from "node:fs/promises";
import {join} from "node:path";
import puppeteer from "puppeteer-core";

const FPS = 30;
const TRANSITION = 1.8; // seconds to move the camera to the next scene
const START = 2250; // simulated seconds
const WORKERS = 3;

const OVERVIEW = {x: 39.25, y: 20.75, width: 81.5};

// Duration in seconds, simulated seconds per second, visible part of the plant in meters, and caption
const SCENES = [
    {duration: 7, speed: 20, view: OVERVIEW, caption: "24 conveyors, a turntable, a shuttle, lifts and robots"},
    {duration: 7, speed: 8, view: {x: 64, y: 18.5, width: 44}, caption: "The busiest part is the sorting loop"},
    {duration: 8, speed: 28, view: OVERVIEW, caption: "But the jam builds up on the other side"},
    {duration: 9, speed: 6, view: {x: 39, y: 11.5, width: 32}, caption: "The parcels are waiting for the shuttle"},
    {
        duration: 7, speed: 15, view: OVERVIEW,
        caption: "A shuttle twice as fast: a third fewer parcels on the conveyors",
        note: "Average of 20 simulated hours for each option"
    }
];

const ease = f => f * f * (3 - 2 * f);
const mix = (a, b, f) => a + (b - a) * f;

/** Simulation time, camera and caption at a given time of the film. */
function stateAt(seconds) {
    let time = START, begin = 0, index = 0;
    while (index < SCENES.length - 1 && seconds >= begin + SCENES[index].duration) {
        time += SCENES[index].duration * SCENES[index].speed;
        begin += SCENES[index++].duration;
    }

    const scene = SCENES[index], previous = SCENES[Math.max(0, index - 1)].view;
    const elapsed = seconds - begin;
    const f = ease(Math.min(1, elapsed / TRANSITION));
    return {
        time: time + elapsed * scene.speed,
        // The width is interpolated on a log scale, which results in a constant zoom
        view: {
            x: mix(previous.x, scene.view.x, f), y: mix(previous.y, scene.view.y, f),
            width: Math.exp(mix(Math.log(previous.width), Math.log(scene.view.width), f))
        },
        caption: scene.caption, note: scene.note ?? "",
        opacity: Math.min(1, Math.max(0, Math.min((elapsed - 0.4) / 0.4, (scene.duration - elapsed) / 0.3)))
    };
}

/** Hide the controls, and add a caption. */
function preparePage() {
    const style = document.createElement("style");
    style.textContent = `
        #fit, #play, footer label, aside section:last-child, .check input { display: none !important; }
        aside { gap: 10px !important; padding-top: 8px !important; }
        #film-caption { position: absolute; left: 0; right: 0; bottom: 22px; text-align: center; }
        #film-caption div { display: inline-block; padding: 10px 22px; border-radius: 8px; background: #0b0b0be6;
            font-size: 25px; font-weight: 600; line-height: 1.3; }
        #film-caption small { display: block; font-size: 16px; font-weight: 400; color: #b8b8b8; }
        #film-caption small:empty { display: none; }`;
    document.head.append(style);

    document.querySelector(".check").lastChild.textContent = "Waiting parcel";

    const caption = document.createElement("div");
    caption.id = "film-caption";
    caption.innerHTML = "<div><span></span><small></small></div>";
    document.getElementById("stage").append(caption);

    // Frames are rendered on request only
    window.viewer.app.ticker.stop();
}

async function showFrame({time, view, caption, note, opacity}) {
    const {app, scene, seek, update} = window.viewer;
    const {width, height} = app.screen, scale = width / view.width;
    scene.isFitted = false;
    scene.world.scale.set(scale);
    scene.world.position.set(width / 2 - view.x * scale, height / 2 - view.y * scale);

    const box = document.getElementById("film-caption");
    box.querySelector("span").textContent = caption;
    box.querySelector("small").textContent = note;
    box.style.opacity = opacity;

    seek(time);
    update();
    app.render();
    await new Promise(done => requestAnimationFrame(() => requestAnimationFrame(done)));
}

const [url, output, step = "1"] = process.argv.slice(2);
if (!output) {
    console.error("usage: node capture_film.mjs <url of the viewer> <output directory> [every nth frame]");
    process.exit(1);
}
await mkdir(output, {recursive: true});

const total = SCENES.reduce((sum, scene) => sum + scene.duration, 0) * FPS;
const frames = [...Array(total).keys()].filter(frame => frame % Number(step) === 0);

const browsers = [];
try {
    // A page in the background is not rendered, so each worker needs its own browser
    await Promise.all([...Array(WORKERS).keys()].map(async worker => {
        const browser = await puppeteer.launch({
            headless: true, args: ["--enable-gpu"],
            ...(process.env.CHROME ? {executablePath: process.env.CHROME} : {channel: "chrome"})
        });
        browsers.push(browser);
        const page = await browser.newPage();
        // Results in 1920 x 1080 pixels, with larger text
        await page.setViewport({width: 1280, height: 720, deviceScaleFactor: 1.5});
        await page.goto(`${url}#paused`);
        await page.waitForFunction(() => window.viewer);
        await page.evaluate(preparePage);

        for (const frame of frames.filter((_, i) => i % WORKERS === worker)) {
            await page.evaluate(showFrame, stateAt(frame / FPS));
            await page.screenshot({path: join(output, `film_${String(frame).padStart(5, "0")}.png`)});
        }
    }));
} finally {
    await Promise.all(browsers.map(browser => browser.close()));
}
console.log(`Captured ${frames.length} of ${total} frames`);
