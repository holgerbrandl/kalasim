// Drawing functions and player of the animations in this directory.
//
// An animation consists of scenes, and of a function that returns the SVG content for the time t in seconds. As it only
// depends on t, you can jump to any position, and modules/explore/film/capture_film.mjs can turn it into a video.

const BLUE = "#5fb4f0", AMBER = "#ffc02e", GREEN = "#3fd6a6", RED = "#ff6b57", MUTED = "#a9b8d3", WHITE = "#f4f5f8";
const BACKGROUND = "#101a2e", PANEL = "#17243d", DARK = "#0d1730", LINE = "#33466b";

const clamp = x => Math.min(1, Math.max(0, x));
const ease = x => { const f = clamp(x); return f * f * (3 - 2 * f); };
const mix = (a, b, f) => a + (b - a) * f;
const escapeXml = s => String(s).replace(/&/g, "&amp;").replace(/</g, "&lt;").replace(/>/g, "&gt;");

const text = (x, y, s, {size = 16, fill = WHITE, weight = 400, anchor = "start", opacity = 1, mono = false} = {}) =>
    `<text x="${x}" y="${y}" font-size="${size}" fill="${fill}" font-weight="${weight}" text-anchor="${anchor}" opacity="${opacity}"${mono ? ' class="mono"' : ""}>${escapeXml(s)}</text>`;
const rect = (x, y, w, h, {fill = "none", stroke = "none", opacity = 1, r = 6, width = 1.5, dash = ""} = {}) =>
    `<rect x="${x}" y="${y}" width="${w}" height="${h}" rx="${r}" fill="${fill}" stroke="${stroke}" stroke-width="${width}" stroke-dasharray="${dash}" opacity="${opacity}"/>`;
const path = (d, {stroke = LINE, fill = "none", width = 2, dash = "", opacity = 1} = {}) =>
    `<path d="${d}" stroke="${stroke}" fill="${fill}" stroke-width="${width}" stroke-dasharray="${dash}" opacity="${opacity}"/>`;
const dot = (x, y, r, fill, opacity = 1) => `<circle cx="${x}" cy="${y}" r="${r}" fill="${fill}" opacity="${opacity}"/>`;
const group = (opacity, content) => opacity <= 0 ? "" : `<g opacity="${opacity}">${content}</g>`;
/** The number of a JVM */
const badge = (x, y, jvm, color, r = 12) => dot(x, y, r, color) +
    text(x, y + r * 0.42, jvm, {size: r * 1.25, weight: 700, fill: BACKGROUND, anchor: "middle"});

const highlight = line => escapeXml(line).replace(/\b(val)\b|\b(explore)\b|\b\d+\b/g, (match, keyword, call) =>
    `<tspan fill="${keyword ? "#c792ea" : call ? AMBER : "#7fd1f5"}"${call ? ' font-weight="700"' : ""}>${match}</tspan>`);

// ---------------------------------------------------------------- timeline

/** Adds the begin in seconds to each scene. */
function timeline(scenes) {
    let begin = 0;
    for (const scene of scenes) { scene.begin = begin; begin += scene.duration; }
    return scenes;
}

const durationOf = scenes => scenes.at(-1).begin + scenes.at(-1).duration;
const sceneAt = (scenes, t) => scenes.findLastIndex(scene => scene.begin <= Math.min(t, durationOf(scenes) - 0.001));

// ---------------------------------------------------------------- player

const $ = id => document.getElementById(id);

/** Add the controls to the page. `preview` is the time of the still image which is shown until the animation is started. */
function startPlayer(scenes, render, preview) {
    $("stage").insertAdjacentHTML("afterend", `
    <footer>
        <button id="play" aria-label="Play">&#9654;</button>
        <button id="back" aria-label="Previous step">&#9664;&#9664;</button>
        <button id="next" aria-label="Next step">&#9654;&#9654;</button>
        <input id="seek" type="range" min="0" step="0.05" aria-label="Position">
        <span id="time"></span>
        <button id="full" aria-label="Full screen">&#x26F6;</button>
    </footer>`);
    const total = durationOf(scenes), isFilm = location.hash === "#film";
    const draw = t => { $("stage").innerHTML = render(t); };
    let time = 0, isPlaying = false, last = 0;
    let isPreview = !isFilm; // shows a still image until the animation is started

    function show(t) {
        time = Math.min(total, Math.max(0, t));
        draw(time);
        $("seek").value = isPreview ? 0 : time;
        const format = x => `${Math.floor(x / 60)}:${String(Math.floor(x % 60)).padStart(2, "0")}`;
        $("time").textContent = `${format(isPreview ? 0 : time)} / ${format(total)}`;
    }

    function toggle() {
        const start = isPreview || time >= total;
        isPreview = false;
        if (start) show(0);
        setPlaying(!isPlaying);
    }

    function setPlaying(value) {
        if (value && !isPlaying) { last = performance.now(); requestAnimationFrame(tick); }
        isPlaying = value;
        $("play").textContent = value ? "\u275A\u275A" : "\u25B6";
        $("play").setAttribute("aria-label", value ? "Pause" : "Play");
    }

    function tick(now) {
        if (!isPlaying) return;
        show(time + Math.min(0.25, Math.max(0, now - last) / 1000));
        last = now;
        if (time >= total) setPlaying(false); else requestAnimationFrame(tick);
    }

    /** Jump to the previous or the next scene. */
    function step(direction) {
        if (isPreview) { isPreview = false; return show(0); }
        const index = sceneAt(scenes, time);
        if (direction > 0) show(scenes[index + 1]?.begin ?? total);
        else show(scenes[time - scenes[index].begin > 1.5 ? index : Math.max(0, index - 1)].begin);
    }

    $("seek").max = total;
    $("play").onclick = $("stage").onclick = toggle;
    $("back").onclick = () => step(-1);
    $("next").onclick = () => step(1);
    $("full").onclick = () => document.fullscreenElement ? document.exitFullscreen() : document.documentElement.requestFullscreen();
    $("seek").oninput = event => { isPreview = false; setPlaying(false); show(Number(event.target.value)); };
    document.onkeydown = event => {
        if (event.target.matches("input, button")) return;
        if (event.key === " ") { event.preventDefault(); toggle(); }
        if (event.key === "ArrowLeft") step(-1);
        if (event.key === "ArrowRight") step(1);
    };

    if (isFilm) document.documentElement.classList.add("film");
    window.film = {render: draw, duration: total};
    show(isFilm ? 0 : preview);
}
