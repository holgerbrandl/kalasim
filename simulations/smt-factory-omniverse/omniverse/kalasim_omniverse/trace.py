"""Reads and validates the csv files written by a simulation. See docs/connector.md for the format."""

import csv
from collections import defaultdict
from dataclasses import dataclass, field
from pathlib import Path

SCHEMA_VERSION = "1"

Vec3 = tuple[float, float, float]


class TraceError(ValueError):
    """The trace violates the contract between simulation and connector."""


@dataclass(frozen=True)
class SceneObject:
    id: str
    type: str
    style: str
    position: Vec3
    yaw: float
    size: Vec3 | None
    params: dict[str, float]
    appears: float | None
    disappears: float | None


@dataclass(frozen=True)
class Movement:
    start: float
    end: float
    origin: Vec3
    target: Vec3
    reverse: bool


@dataclass(frozen=True)
class Attachment:
    carrier: str
    start: float
    end: float
    offset: Vec3


@dataclass
class Trace:
    name: str
    duration: float
    size: tuple[float, float]
    objects: dict[str, SceneObject]
    movements: dict[str, list[Movement]] = field(default_factory=dict)
    attachments: dict[str, list[Attachment]] = field(default_factory=dict)
    states: dict[str, list[tuple[float, str]]] = field(default_factory=dict)


def load_trace(directory: Path) -> Trace:
    directory = Path(directory)

    meta = {row["key"]: row["value"] for row in _read(directory, "meta.csv")}
    if meta.get("schema_version") != SCHEMA_VERSION:
        raise TraceError(f"unsupported schema version {meta.get('schema_version')}, expected {SCHEMA_VERSION}")

    duration = float(meta["duration_s"])

    objects = {}
    for row in _read(directory, "objects.csv"):
        if row["id"] in objects:
            raise TraceError(f"duplicated object id '{row['id']}'")
        objects[row["id"]] = SceneObject(
            id=row["id"],
            type=row["type"],
            style=row["style"],
            position=_vec(row, "x", "y", "z"),
            yaw=float(row["yaw"]),
            size=_vec(row, "size_x", "size_y", "size_z") if row["size_x"] else None,
            params=_params(row["params"]),
            appears=_optional(row["appears_s"]),
            disappears=_optional(row["disappears_s"]),
        )

    movements = defaultdict(list)
    for row in _read(directory, "movements.csv"):
        movements[row["id"]].append(Movement(
            float(row["start_s"]), float(row["end_s"]),
            _vec(row, "x0", "y0", "z0"), _vec(row, "x1", "y1", "z1"),
            row["reverse"] == "1",
        ))

    attachments = defaultdict(list)
    for row in _read(directory, "attachments.csv"):
        end = _optional(row["end_s"])
        attachments[row["id"]].append(Attachment(
            row["carrier_id"], float(row["start_s"]), max(duration, float(row["start_s"])) if end is None else end,
            _vec(row, "forward", "left", "up"),
        ))

    states = defaultdict(list)
    for row in _read(directory, "states.csv"):
        states[row["id"]].append((float(row["time_s"]), row["state"]))

    trace = Trace(
        name=meta.get("name", "simulation"),
        duration=duration,
        size=(float(meta["size_x"]), float(meta["size_y"])),
        objects=objects,
        movements={key: sorted(value, key=lambda m: m.start) for key, value in movements.items()},
        attachments={key: sorted(value, key=lambda a: a.start) for key, value in attachments.items()},
        states={key: sorted(value, key=lambda s: s[0]) for key, value in states.items()},
    )
    _validate(trace)
    return trace


def _validate(trace: Trace):
    carriers = {a.carrier for items in trace.attachments.values() for a in items}
    referenced = {*trace.movements, *trace.attachments, *trace.states, *carriers}
    unknown = referenced - trace.objects.keys()
    if unknown:
        raise TraceError(f"unknown object ids: {', '.join(sorted(unknown)[:5])}")

    # an object is either moving on its own, or it is carried by exactly one other object
    for object_id in {*trace.movements, *trace.attachments}:
        intervals = sorted(
            (item.start, item.end)
            for item in [*trace.movements.get(object_id, []), *trace.attachments.get(object_id, [])]
        )
        for (start, end), (next_start, _) in zip(intervals, intervals[1:]):
            if end < start or next_start < end - 0.002:  # times are rounded to milliseconds
                raise TraceError(f"overlapping movements or attachments of '{object_id}' at {next_start}s")


def _read(directory: Path, name: str) -> list[dict[str, str]]:
    path = directory / name
    if not path.is_file():
        raise TraceError(f"missing file {path}")
    with path.open(newline="", encoding="utf-8") as file:
        return list(csv.DictReader(file))


def _vec(row: dict[str, str], *columns: str) -> Vec3:
    x, y, z = (float(row[column]) for column in columns)
    return x, y, z


def _optional(value: str) -> float | None:
    return float(value) if value else None


def _params(value: str) -> dict[str, float]:
    return {key: float(number) for key, number in (item.split("=") for item in value.split(";") if item)}
