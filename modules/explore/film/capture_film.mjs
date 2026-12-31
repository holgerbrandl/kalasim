// Renders the animation of the article about explore() as png images, see README.md
//
//     node capture_film.mjs <output directory> [every nth frame]
//
// Each frame is rendered for its exact point in time, so the result does not depend on the speed of the computer.
// Set CHROME if Chrome is not installed in its default location.

import {mkdir} from "node:fs/promises";
import {join} from "node:path";
import puppeteer from "puppeteer-core";

const FPS = 30, WORKERS = 4;
const PAGE = new URL("../../../docs/userguide/docs/articles/2026-12-31-simulation-snapshots_files/explore_animation.html#film", import.meta.url);

const [output, step = "1"] = process.argv.slice(2);
if (!output) {
    console.error("usage: node capture_film.mjs <output directory> [every nth frame]");
    process.exit(1);
}
await mkdir(output, {recursive: true});

let count = 0;
const browsers = [];
try {
    // A page in the background is not rendered, so each worker needs its own browser
    await Promise.all([...Array(WORKERS).keys()].map(async worker => {
        const browser = await puppeteer.launch({
            headless: true, ...(process.env.CHROME ? {executablePath: process.env.CHROME} : {channel: "chrome"})
        });
        browsers.push(browser);
        const page = await browser.newPage();
        // Results in 1920 x 1080 pixels
        await page.setViewport({width: 1280, height: 720, deviceScaleFactor: 1.5});
        await page.goto(PAGE.href);

        const total = Math.round(await page.evaluate(() => window.film.duration) * FPS);
        const frames = [...Array(total).keys()].filter(frame => frame % Number(step) === 0);
        for (const frame of frames.filter((_, i) => i % WORKERS === worker)) {
            await page.evaluate(seconds => window.film.render(seconds), frame / FPS);
            await page.screenshot({path: join(output, `film_${String(frame).padStart(5, "0")}.png`)});
            count++;
        }
    }));
} finally {
    await Promise.all(browsers.map(browser => browser.close()));
}
console.log(`Captured ${count} frames`);
