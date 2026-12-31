"""Turns movements and attachments into keyframes. This module is independent of USD."""

from bisect import bisect_right
from dataclasses import dataclass, field
from math import atan2, cos, degrees, hypot, radians, sin

from .trace import Attachment, Movement, SceneObject, Trace, TraceError, Vec3

# Vehicles turn into the direction of travel during the first part of a movement
TURN_SECONDS = 1.0
MAX_TURN_SHARE = 0.4

# A load follows an arc while its carrier is turning, which needs to be approximated by short lines
TURN_SAMPLING_SECONDS = 0.1


@dataclass(frozen=True)
class Key:
    time: float
    position: Vec3
    yaw: float


@dataclass
class Track:
    """Position and yaw of an object over time, with linear interpolation between keys."""

    initial: Key
    keys: list[Key] = field(default_factory=list)

    def add(self, key: Key):
        last = self.keys[-1] if self.keys else None
        if last and key.time <= last.time + 1e-6:
            # keep the time to stay monotonic even if the times in the trace are rounded
            self.keys[-1] = Key(last.time, key.position, key.yaw)
        else:
            self.keys.append(key)

    def at(self, time: float) -> Key:
        index = bisect_right(self.keys, time, key=lambda key: key.time)
        if index == 0:
            return Key(time, self.initial.position, self.initial.yaw)

        previous = self.keys[index - 1]
        if index == len(self.keys):
            return Key(time, previous.position, previous.yaw)

        following = self.keys[index]
        share = (time - previous.time) / (following.time - previous.time)
        return Key(time, _mix(previous.position, following.position, share),
                   previous.yaw + share * (following.yaw - previous.yaw))

    def simplified(self) -> list[Key]:
        """Drops all keys that can be restored by interpolation."""
        result: list[Key] = []
        for index, key in enumerate(self.keys):
            if 0 < index < len(self.keys) - 1 and _is_between(result[-1], key, self.keys[index + 1]):
                continue
            result.append(key)
        return result


def build_tracks(trace: Trace) -> dict[str, Track]:
    """Computes the tracks of all objects that are moving or carried."""
    tracks: dict[str, Track] = {}
    in_progress: set[str] = set()

    def track_of(object_id: str) -> Track:
        if object_id in tracks:
            return tracks[object_id]
        if object_id in in_progress:
            raise TraceError(f"'{object_id}' is directly or indirectly carried by itself")

        in_progress.add(object_id)
        scene_object = trace.objects[object_id]
        movements = trace.movements.get(object_id, [])
        attachments = trace.attachments.get(object_id, [])

        if attachments:
            track = _load_track(scene_object, movements, attachments, track_of)
        else:
            track = _vehicle_track(scene_object, movements)

        in_progress.remove(object_id)
        tracks[object_id] = track
        return track

    for object_id in {**trace.movements, **trace.attachments}:
        track_of(object_id)

    return tracks


def _vehicle_track(scene_object: SceneObject, movements: list[Movement]) -> Track:
    track = Track(Key(0.0, scene_object.position, scene_object.yaw))
    yaw = scene_object.yaw

    # objects that enter the scene are already pointing into the direction of travel
    if scene_object.appears is not None and movements:
        yaw = _heading(movements[0], yaw)

    for move in movements:
        track.add(Key(move.start, move.origin, yaw))

        heading = _heading(move, yaw)
        if abs(heading - yaw) > 1e-6:
            duration = move.end - move.start
            turn = min(TURN_SECONDS, MAX_TURN_SHARE * duration)
            position = _mix(move.origin, move.target, turn / duration) if duration > 0 else move.target
            track.add(Key(move.start + turn, position, heading))
            yaw = heading

        track.add(Key(move.end, move.target, yaw))

    return track


def _load_track(scene_object: SceneObject, movements, attachments, track_of) -> Track:
    """Loads keep their orientation when they are moved, and follow the rotation of their carrier when attached."""
    track = Track(Key(0.0, scene_object.position, scene_object.yaw))
    yaw = scene_object.yaw

    for item in sorted([*movements, *attachments], key=lambda item: (item.start, item.end)):
        if isinstance(item, Movement):
            track.add(Key(item.start, item.origin, yaw))
            track.add(Key(item.end, item.target, yaw))
            continue

        carrier = track_of(item.carrier)
        relative_yaw = yaw - carrier.at(item.start).yaw

        for time in _sample_times(carrier, item):
            pose = carrier.at(time)
            track.add(Key(time, _apply_offset(pose, item.offset), pose.yaw + relative_yaw))

        yaw = track.keys[-1].yaw

    return track


def _sample_times(carrier: Track, attachment: Attachment) -> list[float]:
    first = bisect_right(carrier.keys, attachment.start, key=lambda key: key.time)
    inner = []
    for key in carrier.keys[first:]:
        if key.time >= attachment.end:
            break
        inner.append(key.time)

    boundaries = [attachment.start, *inner, attachment.end]
    times = [attachment.start]
    for start, end in zip(boundaries, boundaries[1:]):
        if abs(carrier.at(end).yaw - carrier.at(start).yaw) > 1e-6:
            steps = max(1, round((end - start) / TURN_SAMPLING_SECONDS))
            times += [start + (end - start) * step / steps for step in range(1, steps)]
        times.append(end)
    return times


def _apply_offset(carrier: Key, offset: Vec3) -> Vec3:
    angle = radians(carrier.yaw)
    forward, left, up = offset
    x, y, z = carrier.position
    return x + forward * cos(angle) - left * sin(angle), y + forward * sin(angle) + left * cos(angle), z + up


def _heading(move: Movement, current: float) -> float:
    """The yaw of a vehicle during a movement. It may exceed 360 degrees to always turn the short way round."""
    dx, dy = move.target[0] - move.origin[0], move.target[1] - move.origin[1]
    if hypot(dx, dy) < 1e-6:
        return current

    heading = degrees(atan2(dy, dx)) + (180 if move.reverse else 0)
    return current + (heading - current + 180) % 360 - 180


def _mix(a: Vec3, b: Vec3, share: float) -> Vec3:
    x, y, z = (p + share * (q - p) for p, q in zip(a, b))
    return x, y, z


def _is_between(before: Key, key: Key, after: Key, tolerance: float = 1e-3) -> bool:
    share = (key.time - before.time) / (after.time - before.time)
    expected = _mix(before.position, after.position, share)
    yaw = before.yaw + share * (after.yaw - before.yaw)
    return abs(yaw - key.yaw) < 0.05 and all(abs(p - q) < tolerance for p, q in zip(expected, key.position))
