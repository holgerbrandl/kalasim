"use strict";

// One color per destination. Parcels also carry the letter of their destination, so color is never the only cue.
const DESTINATION_COLORS = [0x338ced, 0xe76624, 0x00a888, 0xd28e05, 0xe24d8b, 0x0aac23];
const COLOR = {
    background: 0x191919, belt: 0x34373b, elevated: 0x464b52, edge: 0x5d636b, roller: 0x262829,
    machine: 0x6d747d, machineDark: 0x3f444a, wood: 0x9b7b52, ink: 0xefefef, ink2: 0x9c9c9c,
    warning: 0xfbb315, critical: 0xdc3c3d
};
const WAITING_THRESHOLD = 3; // seconds

const $ = id => document.getElementById(id);
const letter = group => String.fromCharCode(65 + group);
const css = color => "#" + color.toString(16).padStart(6, "0");
const formatTime = t => {
    const s = Math.floor(t), pad = n => String(n).padStart(2, "0");
    return `${Math.floor(s / 3600)}:${pad(Math.floor(s / 60) % 60)}:${pad(s % 60)}`;
};

function element(tag, properties = {}, ...children) {
    const node = Object.assign(document.createElement(tag), properties);
    node.append(...children);
    return node;
}

/** Draws the plant. All coordinates are in meters, and are scaled by the camera. */
class Scene {
    constructor(app, recording) {
        this.app = app;
        this.recording = recording;
        this.world = app.stage.addChild(new PIXI.Container());
        this.layers = Object.fromEntries(
            ["floor", "truck", "agv", "pallet", "machine", "trail", "parcel", "robot", "label"].map(name =>
                [name, this.world.addChild(new PIXI.Container())])
        );
        this.views = new Map();
        this.selected = null;
        this.highlightWaiting = true;

        const {belts, stations, turntables, carriers} = recording.layout;
        belts.forEach(belt => this.drawBelt(belt));
        this.drawFloor();
        this.turntables = turntables.map(t => this.createTurntable(t));
        this.stations = stations.map(s => this.createStation(s));
        this.carriers = carriers.map(c => this.createCarrier(c));
        this.badges = this.createBadges();
        this.trail = this.layers.trail.addChild(new PIXI.Graphics());
        this.parcelShapes = DESTINATION_COLORS.map(color => [false, true].map(isPacked => this.parcelShape(color, isPacked)));

        this.fit();
        app.renderer.on("resize", () => this.isFitted && this.fit());
    }

    // Static layout

    addText(text, x, y, size, {color = COLOR.ink2, anchor = 0.5, layer = "label"} = {}) {
        const label = new PIXI.Text({
            text, style: {fontFamily: "system-ui, Segoe UI, sans-serif", fontSize: 48, fill: color}
        });
        label.anchor.set(anchor, 0.5);
        label.scale.set(size / 48);
        label.position.set(x, y);
        return this.layers[layer].addChild(label);
    }

    drawBelt({path, pitch, closed}) {
        const g = this.layers.floor.addChild(new PIXI.Graphics());
        const isElevated = path.some(p => p[2] > 0);
        const width = pitch > 1 ? 2.2 : 0.96;
        const trace = (dx, dy) => {
            // extend open belts by half a zone, because the path connects the centers of the zones
            const points = path.map(([x, y]) => [x + dx, y + dy]);
            if (!closed) {
                points[0] = extend(points[1], points[0], pitch / 2);
                points[points.length - 1] = extend(points[points.length - 2], points[points.length - 1], pitch / 2);
            }
            points.forEach(([x, y], i) => i ? g.lineTo(x, y) : g.moveTo(x, y));
            if (closed) g.closePath();
            return g;
        };

        if (isElevated) trace(0.35, 0.45).stroke({width, color: 0x000000, alpha: 0.4});
        trace(0, 0).stroke({width: width + 0.16, color: COLOR.edge});
        trace(0, 0).stroke({width, color: isElevated ? COLOR.elevated : COLOR.belt});

        // Chevrons indicate the direction of travel
        const segments = path.slice(1).map((p, i) => [path[i], p]);
        if (closed) segments.push([path[path.length - 1], path[0]]);
        for (const [a, b] of segments) {
            const length = Math.hypot(b[0] - a[0], b[1] - a[1]);
            const [ux, uy] = [(b[0] - a[0]) / length, (b[1] - a[1]) / length];
            for (let d = pitch / 2; d < length; d += Math.max(pitch, 2)) {
                const [x, y] = [a[0] + ux * d, a[1] + uy * d], s = 0.16;
                g.moveTo(x - ux * s - uy * s, y - uy * s + ux * s).lineTo(x + ux * s, y + uy * s)
                    .lineTo(x - ux * s + uy * s, y - uy * s - ux * s);
            }
        }
        g.stroke({width: 0.07, color: COLOR.edge});
    }

    drawFloor() {
        const {areas, lanes, docks, carriers, aisleY} = this.recording.layout;
        const g = new PIXI.Graphics();
        this.layers.floor.addChildAt(g, 0);

        // Marked aisle of the vehicles
        g.rect(47.5, aisleY - 1.3, 29.5, 2.6).fill({color: COLOR.ink, alpha: 0.05});
        docks.forEach(({at: [x]}) => {
            g.rect(x - 1.7, 30.6, 3.4, 9).fill({color: COLOR.ink, alpha: 0.05});
        });

        carriers.filter(c => c.kind === "shuttle").forEach(({home: [x]}) => {
            g.rect(x - 0.7, 3, 0.12, 14).rect(x + 0.58, 3, 0.12, 14).fill(COLOR.edge);
        });

        areas.forEach(({label, at: [x, y]}) => this.addText(label, x, y, 0.95, {color: COLOR.ink, anchor: 0}));
        lanes.forEach(({group, pallet: [x, y]}) => this.addText(letter(group), x, y + 1.7, 0.9));
        docks.forEach(({id, at: [x]}) => this.addText(id, x, 40.3, 0.8));
    }

    createTurntable({id, at: [x, y]}) {
        const view = this.layers.machine.addChild(new PIXI.Container());
        view.position.set(x, y);
        view.addChild(new PIXI.Graphics()
            .circle(0, 0, 1.35).fill(COLOR.machineDark).stroke({width: 0.1, color: COLOR.machine})
            .rect(-1.2, -0.48, 2.4, 0.96).fill(COLOR.elevated)
            .rect(-1.2, -0.55, 2.4, 0.09).rect(-1.2, 0.46, 2.4, 0.09).fill(COLOR.ink2));
        return {view, track: this.recording.track(id)};
    }

    createStation({id, at: [x, y]}) {
        const size = id === "WRAPPER" || id === "LABELER" ? 2.6 : 1.5;
        this.layers.machine.addChild(new PIXI.Graphics()
            .roundRect(x - size / 2, y - size / 2, size, size, 0.2)
            .fill({color: COLOR.machine, alpha: 0.35}).stroke({width: 0.1, color: COLOR.machine}));
        this.addText(id.toLowerCase(), x, y + size / 2 + 0.6, 0.7);

        // Progress is shown on top of the station
        const progress = this.layers.robot.addChild(new PIXI.Graphics());
        progress.position.set(x - size / 2, y - size / 2 - 0.35);
        return {id, size, progress, at: [x, y], track: this.recording.track(id)};
    }

    createCarrier({id, kind, home}) {
        const view = this.layers[kind === "robot" ? "robot" : "machine"].addChild(new PIXI.Graphics());

        if (kind === "lift") {
            this.layers.machine.addChildAt(new PIXI.Graphics()
                .rect(home[0] - 0.95, home[1] - 0.95, 1.9, 1.9).fill(0x0b0b0b)
                .stroke({width: 0.1, color: COLOR.machine}), 0);
            view.rect(-0.7, -0.7, 1.4, 1.4).fill(COLOR.elevated).stroke({width: 0.08, color: COLOR.ink2});
            this.addText("lift", home[0], home[1] + 1.5, 0.7);
        } else if (kind === "shuttle") {
            view.roundRect(-0.85, -0.65, 1.7, 1.3, 0.15).fill(COLOR.machineDark).stroke({width: 0.1, color: COLOR.ink2});
            this.addText("shuttle", home[0], 18, 0.7);
        }
        return {id, kind, home, view, track: this.recording.track(id)};
    }

    /** Badges are placed next to all machines that may fail. */
    createBadges() {
        const {belts, stations, carriers} = this.recording.layout;
        const locations = new Map([
            ...belts.map(b => [b.id, b.closed ? centroid(b.path) : midpoint(b.path)]),
            ...stations.map(s => [s.id, s.at]), ...carriers.map(c => [c.id, c.home])
        ]);

        return [...new Set(this.recording.downtimes().map(d => d.id))].map(id => {
            const view = this.layers.label.addChild(new PIXI.Container());
            const box = view.addChild(new PIXI.Graphics());
            const text = this.addText("", 0, 0, 0.8, {color: COLOR.ink});
            view.addChild(text);
            const [x, y] = locations.get(id);
            // Keep clear of the items: in the center of a loop, below the pallets of a robot, and above other machines
            const isLoop = belts.some(b => b.closed && b.id === id);
            const isRobot = carriers.some(c => c.kind === "robot" && c.id === id);
            view.position.set(x, y + (isLoop ? 0 : isRobot ? 4.9 : -2));
            return {view, box, text, id, track: this.recording.track(id), status: null};
        });
    }

    parcelShape(color, isPacked) {
        const shape = new PIXI.GraphicsContext().roundRect(-0.29, -0.29, 0.58, 0.58, 0.07).fill(color);
        // Packed parcels are closed with a strip of tape
        if (isPacked) shape.rect(-0.29, -0.29, 0.58, 0.11).fill({color: 0xffffff, alpha: 0.75});
        return shape;
    }

    // Moving entities

    createView(track) {
        const view = new PIXI.Container();

        if (track.kind === "parcel") {
            view.shape = view.addChild(new PIXI.Graphics(this.parcelShapes[track.group][0]));
            view.outline = view.addChild(new PIXI.Graphics()
                .roundRect(-0.35, -0.35, 0.7, 0.7, 0.1).stroke({width: 0.1, color: COLOR.warning}));
            view.letter = new PIXI.BitmapText({
                text: letter(track.group), style: {fontFamily: "Arial", fontSize: 32, fontWeight: "bold", fill: 0xffffff}
            });
            view.letter.anchor.set(0.5);
            view.letter.position.set(0, 0.05);
            view.letter.scale.set(0.42 / 32);
            view.addChild(view.letter);
        } else if (track.kind === "pallet") {
            view.shape = view.addChild(new PIXI.Graphics());
        } else if (track.kind === "agv") {
            view.addChild(new PIXI.Graphics()
                .roundRect(-1.15, -0.8, 2.3, 1.6, 0.3).fill(COLOR.warning)
                .roundRect(-0.9, -0.55, 1.8, 1.1, 0.15).fill(COLOR.machineDark));
        } else if (track.kind === "truck") {
            view.addChild(new PIXI.Graphics()
                .roundRect(-1.5, -3, 3, 6.4, 0.15).fill(COLOR.machineDark).stroke({width: 0.12, color: COLOR.ink2})
                .roundRect(-1.3, 3.6, 2.6, 1.5, 0.3).fill(COLOR.machine));
            view.shape = view.addChild(new PIXI.Graphics());
        }

        this.layers[track.kind].addChild(view);
        this.views.set(track.id, view);
        return view;
    }

    drawPallet(g, track, status) {
        g.clear();
        g.rect(-1.05, -0.8, 2.1, 1.6).fill(COLOR.wood);
        for (const x of [-0.65, -0.25, 0.15, 0.55]) g.rect(x, -0.8, 0.09, 1.6).fill(0x6e5535);
        if (!status) return;

        for (let slot = 0; slot < 6; slot++) {
            const [x, y] = [(slot % 3 - 1) * 0.62, (Math.floor(slot / 3) - 0.5) * 0.7];
            g.roundRect(x - 0.29, y - 0.29, 0.58, 0.58, 0.07).fill(DESTINATION_COLORS[this.groupOf(track)]);
        }
        if (status === "wrapped") {
            g.roundRect(-1, -0.75, 2, 1.5, 0.12).fill({color: 0xffffff, alpha: 0.3})
                .stroke({width: 0.08, color: 0xffffff, alpha: 0.8});
        }
    }

    /** The destination of a pallet is given by the lane where it is loaded. */
    groupOf(track) {
        return this.recording.layout.lanes.find(l => l.pallet[0] === track.at[0]).group;
    }

    render(t) {
        const {parcelsPerPallet} = this.recording.layout;
        const processed = new Set();

        for (const {track, progress, size} of this.stations) {
            progress.clear();
            const job = lastBefore(track.processes, t);
            if (!job || t >= job.t1) continue;
            processed.add(job.item);
            progress.rect(0, 0, size, 0.2).fill(COLOR.machineDark)
                .rect(0, 0, size * (t - job.t) / (job.t1 - job.t), 0.2).fill(COLOR.ink);
        }

        for (const {view, track} of this.turntables) view.angle = track.angleAt(t);

        for (const {kind, view, track, home} of this.carriers) {
            const [x, y, z] = track.positionAt(t);
            if (kind === "robot") {
                drawRobot(view, home, [x, y]);
            } else {
                view.position.set(x, y);
                view.scale.set(1 + z * 0.08);
            }
        }

        for (const track of this.recording.tracks.values()) {
            if (!(track.kind in this.layers) || track.kind === "robot") continue;

            let view = this.views.get(track.id);
            if (!track.isPresent(t)) {
                view?.destroy({children: true});
                this.views.delete(track.id);
                continue;
            }

            view ??= this.createView(track);
            const [x, y, z] = track.positionAt(t);
            view.position.set(x, y);
            const status = track.statusAt(t);

            if (track.kind === "parcel") {
                view.scale.set(1 + z * 0.06);
                view.shape.context = this.parcelShapes[track.group][status === "packed" ? 1 : 0];
                view.letter.visible = this.world.scale.x > 13;
                view.outline.visible = this.highlightWaiting && !processed.has(track.id) &&
                    track.idleTimeAt(t) > WAITING_THRESHOLD && !this.isPalletized(track, t);
            } else if (track.kind === "pallet" && view.status !== status) {
                view.status = status;
                this.drawPallet(view.shape, track, status);
            } else if (track.kind === "truck" && view.status !== status) {
                view.status = status;
                view.shape.clear();
                const count = parseInt(status ?? "0");
                for (let i = 0; i < count; i++) {
                    view.shape.rect(-1, 1.6 - i * 1.9, 2, 1.6).fill(COLOR.wood)
                        .rect(-0.9, 1.7 - i * 1.9, 1.8, 1.4).fill({color: 0xffffff, alpha: 0.45});
                }
            }
        }

        for (const badge of this.badges) {
            const status = badge.track.statusAt(t);
            if (status === badge.status) continue;
            badge.status = status;
            badge.view.visible = status === "down" || status === "repair";
            badge.text.text = `${badge.id.toLowerCase()}: ${status === "down" ? "failed" : "in repair"}`;
            const width = badge.text.width + 0.8;
            badge.box.clear().roundRect(-width / 2, -0.65, width, 1.3, 0.25).fill(COLOR.background)
                .stroke({width: 0.12, color: status === "down" ? COLOR.critical : COLOR.warning});
        }

        this.drawTrail(t);
    }

    /** Parcels rest at the position where the robot has placed them. */
    isPalletized(track, t) {
        const move = lastBefore(track.moves, t);
        return !!move && this.recording.layout.lanes.some(l =>
            Math.abs(l.pallet[0] - move.to[0]) < 1.1 && Math.abs(l.pallet[1] - move.to[1]) < 1.1);
    }

    drawTrail(t) {
        const g = this.trail.clear();
        const track = this.selected;
        if (!track?.isPresent(t)) return;

        const moves = track.moves.slice(0, lastIndexBefore(track.moves, t) + 1);
        const [x, y] = track.positionAt(t);
        if (moves.length) {
            g.moveTo(moves[0].from[0], moves[0].from[1]);
            moves.slice(0, -1).forEach(({to}) => g.lineTo(to[0], to[1]));
            g.lineTo(x, y).stroke({width: 0.16, color: COLOR.ink, alpha: 0.8});
        }
        g.circle(x, y, track.kind === "pallet" ? 1.6 : 0.75).stroke({width: 0.14, color: COLOR.ink});
    }

    // Camera

    fit() {
        const {width, height} = this.app.screen;
        const [left, top, right, bottom] = [-1.5, 0, 80, 41.5];
        const scale = Math.min(width / (right - left), height / (bottom - top));
        this.world.scale.set(scale);
        this.world.position.set(
            (width - (right + left) * scale) / 2, (height - (bottom + top) * scale) / 2
        );
        this.isFitted = true;
    }

    zoom(factor, x, y) {
        const old = this.world.scale.x;
        const scale = Math.min(120, Math.max(4, old * factor));
        this.world.position.set(
            x - (x - this.world.x) * scale / old, y - (y - this.world.y) * scale / old
        );
        this.world.scale.set(scale);
        this.isFitted = false;
    }

    pan(dx, dy) {
        this.world.position.set(this.world.x + dx, this.world.y + dy);
        this.isFitted = false;
    }

    /** Select the closest parcel or pallet at a screen position. */
    select(x, y, t) {
        const [wx, wy] = [(x - this.world.x) / this.world.scale.x, (y - this.world.y) / this.world.scale.y];
        let best = 1.3;
        this.selected = null;
        for (const track of this.recording.tracks.values()) {
            if ((track.kind !== "parcel" && track.kind !== "pallet") || !track.isPresent(t)) continue;
            const [px, py] = track.positionAt(t);
            const distance = Math.hypot(px - wx, py - wy);
            if (distance < best) [best, this.selected] = [distance, track];
        }
    }
}

function extend([ax, ay], [bx, by], distance) {
    const length = Math.hypot(bx - ax, by - ay);
    return [bx + (bx - ax) / length * distance, by + (by - ay) / length * distance];
}

function midpoint(path) {
    const [a, b] = [path[0], path[path.length - 1]];
    return [(a[0] + b[0]) / 2, (a[1] + b[1]) / 2];
}

function centroid(path) {
    const mean = i => (Math.min(...path.map(p => p[i])) + Math.max(...path.map(p => p[i]))) / 2;
    return [mean(0), mean(1)];
}

/** An arm with two links of equal length. */
function drawRobot(g, [bx, by], [x, y]) {
    const link = 2.2, distance = Math.min(Math.hypot(x - bx, y - by), 2 * link - 0.01);
    const direction = Math.atan2(y - by, x - bx), bend = Math.acos(distance / 2 / link);
    const elbow = [bx + link * Math.cos(direction - bend), by + link * Math.sin(direction - bend)];

    g.clear().circle(bx, by, 0.75).fill(COLOR.machineDark).stroke({width: 0.1, color: COLOR.machine})
        .moveTo(bx, by).lineTo(...elbow).lineTo(x, y).stroke({width: 0.3, color: COLOR.warning, join: "round", cap: "round"})
        .circle(...elbow, 0.22).fill(COLOR.machineDark)
        .circle(x, y, 0.2).fill(COLOR.ink);
}

/** Indicators and controls around the scene. */
class Panel {
    constructor(recording, seek) {
        this.recording = recording;
        this.duration = recording.layout.duration;
        this.totals = [["Per hour", "rate"], ["Shipped", "shipped"], ["Unreadable", "noReads"], ["Extra sorter rounds", "recirculations"]]
            .map(([label, key]) => {
                const value = element("dd");
                $("totals").append(element("div", {}, element("dt", {textContent: label}), value));
                return {key, value};
            });
        this.trends = [["On conveyors", "onConveyor"], ["On sorter loop", "onSorter"], ["Waiting outside", "backlog"]]
            .map(([label, key]) => this.createTrend(label, key, seek));

        DESTINATION_COLORS.forEach((color, group) => {
            const swatch = element("span", {className: "swatch"});
            swatch.style.background = css(color);
            $("destinations").append(element("li", {}, swatch, letter(group)));
        });

        const downtimes = recording.downtimes();
        downtimes.forEach(({id, start, end}) => {
            const mark = element("i", {title: id});
            mark.style.left = `${start / this.duration * 100}%`;
            mark.style.width = `${(end - start) / this.duration * 100}%`;
            $("downtimes").append(mark);
        });
        this.machines = [...new Set(downtimes.map(d => d.id))].sort().map(id => {
            const state = element("span", {className: "state"});
            const item = element("li", {}, id.toLowerCase(), state);
            $("machines").append(item);
            return {item, state, track: recording.track(id)};
        });
        if (!this.machines.length) $("machines").textContent = "None in this recording.";
        $("seek").max = this.duration;
    }

    createTrend(label, key, seek) {
        const {kpis} = this.recording;
        const max = Math.max(1, ...kpis.map(k => k[key]));
        const points = kpis.map(k => `${k.t / this.duration * 100},${36 - k[key] / max * 34}`);
        const value = element("b");
        const tip = element("div", {className: "tip", hidden: true});
        const root = element("div", {className: "trend"},
            element("header", {}, element("span", {textContent: `${label} (max ${max})`}), value));
        root.insertAdjacentHTML("beforeend", `<svg viewBox="0 0 100 38" preserveAspectRatio="none" aria-hidden="true">
            <line class="base" x1="0" x2="100" y1="37" y2="37"/><polyline class="future" points="${points.join(" ")}"/>
            <polyline class="past"/><line class="cursor" y1="0" y2="38"/></svg>`);
        root.append(tip);
        $("trends").append(root);

        const svg = root.querySelector("svg");
        const timeOf = event => {
            const box = svg.getBoundingClientRect();
            return Math.min(1, Math.max(0, (event.clientX - box.left) / box.width)) * this.duration;
        };
        svg.addEventListener("pointermove", event => {
            const t = timeOf(event);
            tip.hidden = false;
            tip.textContent = `${lastBefore(kpis, t)[key]} at ${formatTime(t)}`;
            tip.style.left = `${Math.min(80, Math.max(20, t / this.duration * 100))}%`;
        });
        svg.addEventListener("pointerleave", () => tip.hidden = true);
        svg.addEventListener("click", event => seek(timeOf(event)));

        return {key, value, points, past: root.querySelector(".past"), cursor: root.querySelector(".cursor")};
    }

    update(t, selected) {
        const {kpis} = this.recording;
        const index = Math.max(0, lastIndexBefore(kpis, t));
        const current = kpis[index];

        // Throughput of the last 10 minutes, or since start
        const window = Math.min(t, 600);
        const before = kpis[Math.max(0, lastIndexBefore(kpis, t - window))];
        const rate = window < 60 ? "–" : Math.round((current.palletized - before.palletized) / window * 3600);

        this.totals.forEach(({key, value}) => value.textContent = key === "rate" ? rate : current[key]);
        this.trends.forEach(({key, value, points, past, cursor}) => {
            value.textContent = current[key];
            past.setAttribute("points", points.slice(0, index + 1).join(" "));
            cursor.setAttribute("x1", t / this.duration * 100);
            cursor.setAttribute("x2", t / this.duration * 100);
        });
        this.machines.forEach(({item, state, track}) => {
            const status = track.statusAt(t) ?? "up";
            item.className = status;
            state.textContent = {up: "running", down: "failed", repair: "in repair"}[status];
        });

        $("clock").textContent = formatTime(t);
        $("seek").value = t;
        $("seek").setAttribute("aria-valuetext", formatTime(t));
        this.updateSelection(t, selected);
    }

    updateSelection(t, track) {
        if (!track) {
            $("selection").textContent = "Click a parcel or pallet to trace its route.";
            return;
        }
        const details = !track.isPresent(t)
            ? (t < track.start ? "Has not arrived yet" : `Completed at ${formatTime(track.end)}`)
            : `In the system for ${formatTime(t - track.start)}`;
        $("selection").replaceChildren(
            element("b", {textContent: track.id + (track.group === null ? "" : ` to destination ${letter(track.group)}`)}),
            details
        );
    }
}

async function main() {
    const response = await fetch("recording.jsonl");
    if (!response.ok) throw new Error(`The recording could not be loaded (HTTP ${response.status}).`);
    const recording = new Recording(await response.text());

    const app = new PIXI.Application();
    await app.init({
        resizeTo: $("stage"), background: COLOR.background, antialias: true, autoDensity: true,
        resolution: window.devicePixelRatio || 1
    });
    $("stage").append(app.canvas);
    $("message").hidden = true;

    // The initial state can be set in the URL, e.g. #t=600&speed=1&paused
    const settings = new URLSearchParams(location.hash.slice(1));
    const duration = recording.layout.duration;
    const clamp = t => Math.min(duration, Math.max(0, t));
    let time = clamp(Number(settings.get("t")) || 0);
    let isPlaying = !settings.has("paused") && !matchMedia("(prefers-reduced-motion: reduce)").matches;
    if (settings.has("speed")) $("speed").value = settings.get("speed");

    const seek = t => time = clamp(t);
    const setPlaying = value => {
        isPlaying = value;
        if (isPlaying && time >= duration) time = 0;
        $("play").textContent = isPlaying ? "Pause" : "Play";
    };

    const scene = new Scene(app, recording);
    const panel = new Panel(recording, seek);
    const update = () => {
        scene.render(time);
        panel.update(time, scene.selected);
    };
    setPlaying(isPlaying);

    app.ticker.add(ticker => {
        if (isPlaying) {
            // Limit the step, so that the animation does not jump ahead after the tab was in the background
            seek(time + Math.min(ticker.elapsedMS, 250) / 1000 * Number($("speed").value));
            if (time >= duration) setPlaying(false);
        }
        update();
    });

    // Allows scripts to control the animation, see film/capture_film.mjs
    window.viewer = {app, scene, seek, update};

    $("play").addEventListener("click", () => setPlaying(!isPlaying));
    $("seek").addEventListener("input", event => seek(Number(event.target.value)));
    $("blocked").addEventListener("change", event => scene.highlightWaiting = event.target.checked);
    $("fit").addEventListener("click", () => scene.fit());
    addEventListener("keydown", event => {
        if (event.target.matches("input[type=range], select, button, input[type=checkbox]") || event.ctrlKey || event.metaKey) return;
        const action = {
            " ": () => setPlaying(!isPlaying), f: () => scene.fit(),
            ArrowLeft: () => seek(time - 10), ArrowRight: () => seek(time + 10)
        }[event.key];
        if (action) {
            event.preventDefault();
            action();
        }
    });

    setupCamera(app.canvas, scene, () => time);
}

/** Drag to pan, wheel to zoom, and click to select. */
function setupCamera(canvas, scene, getTime) {
    let origin = null, isDragging = false;

    canvas.addEventListener("wheel", event => {
        event.preventDefault();
        scene.zoom(Math.exp(-event.deltaY * 0.0015), event.offsetX, event.offsetY);
    }, {passive: false});
    canvas.addEventListener("pointerdown", event => {
        origin = [event.clientX, event.clientY];
        isDragging = false;
        canvas.setPointerCapture(event.pointerId);
    });
    canvas.addEventListener("pointermove", event => {
        if (!origin) return;
        const [dx, dy] = [event.clientX - origin[0], event.clientY - origin[1]];
        if (!isDragging && Math.hypot(dx, dy) < 4) return;
        isDragging = true;
        canvas.classList.add("dragging");
        scene.pan(dx, dy);
        origin = [event.clientX, event.clientY];
    });
    canvas.addEventListener("pointerup", event => {
        if (origin && !isDragging) scene.select(event.offsetX, event.offsetY, getTime());
        origin = null;
        canvas.classList.remove("dragging");
    });
    canvas.addEventListener("pointercancel", () => origin = null);
}

main().catch(error => {
    console.error(error);
    $("message").hidden = false;
    $("message").textContent = `The animation could not be started. ${error.message} Restart it with "gradlew run".`;
});
