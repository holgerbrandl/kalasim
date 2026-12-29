"use strict";

/** Index of the last element of `list` with `key(element) <= t`, or -1. The list must be sorted by key. */
function lastIndexBefore(list, t, key = e => e.t) {
    let low = 0, high = list.length;
    while (low < high) {
        const mid = (low + high) >> 1;
        if (key(list[mid]) <= t) low = mid + 1; else high = mid;
    }
    return low - 1;
}

const lastBefore = (list, t) => list[lastIndexBefore(list, t)];

/** Everything that is known about a single entity. Its state can be queried for any time, so replay can go backwards. */
class Track {
    constructor(id) {
        this.id = id;
        this.kind = null;
        this.group = null;
        this.at = null;
        this.start = Infinity;
        this.end = Infinity;
        this.moves = [];
        this.rotations = [];
        this.processes = [];
        this.statuses = [];
    }

    isPresent(t) {
        return this.start <= t && t < this.end;
    }

    /** Position [x, y, z], which is interpolated linearly while moving. */
    positionAt(t) {
        const move = lastBefore(this.moves, t);
        if (!move) return this.at;
        if (t >= move.t1) return move.to;

        const f = (t - move.t) / (move.t1 - move.t);
        return move.from.map((v, i) => v + f * (move.to[i] - v));
    }

    angleAt(t) {
        const turn = lastBefore(this.rotations, t);
        if (!turn) return 0;
        return turn.from + (turn.to - turn.from) * Math.min(1, (t - turn.t) / (turn.t1 - turn.t));
    }

    statusAt(t) {
        return lastBefore(this.statuses, t)?.status ?? null;
    }

    /** Time in seconds since the entity has stopped, or 0 if it is moving. */
    idleTimeAt(t) {
        const move = lastBefore(this.moves, t);
        return Math.max(0, t - (move ? move.t1 : this.start));
    }
}

/** A recording as written by Recorder.kt */
class Recording {
    constructor(text) {
        this.layout = null;
        this.kpis = [];
        this.tracks = new Map();

        for (const line of text.split("\n")) {
            if (line.trim()) this.add(JSON.parse(line));
        }
        if (!this.layout) throw new Error("The recording has no layout.");

        for (const track of this.tracks.values()) {
            for (const list of [track.moves, track.rotations, track.processes, track.statuses]) {
                list.sort((a, b) => a.t - b.t);
            }
        }
    }

    track(id) {
        if (!this.tracks.has(id)) this.tracks.set(id, new Track(id));
        return this.tracks.get(id);
    }

    add(record) {
        switch (record.type) {
            case "layout":
                this.layout = record;
                break;
            case "kpi":
                this.kpis.push(record);
                break;
            case "spawn":
                Object.assign(this.track(record.id), {
                    kind: record.kind, group: record.group ?? null, at: record.at, start: record.t
                });
                break;
            case "despawn":
                this.track(record.id).end = record.t;
                break;
            case "move":
                this.track(record.id).moves.push(record);
                break;
            case "rotate":
                this.track(record.id).rotations.push(record);
                break;
            case "process":
                this.track(record.id).processes.push(record);
                break;
            case "status":
                this.track(record.id).statuses.push(record);
                break;
        }
    }

    /** Intervals in which a machine was not running. */
    downtimes() {
        const result = [];
        for (const {id, statuses} of this.tracks.values()) {
            let start = null;
            for (const {t, status} of statuses) {
                if (status === "down") start = t;
                if (status === "up" && start !== null) {
                    result.push({id, start, end: t});
                    start = null;
                }
            }
            if (start !== null) result.push({id, start, end: this.layout.duration});
        }
        return result;
    }
}
