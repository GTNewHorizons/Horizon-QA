"""Read a saved Horizon-QA layout and its selected data files without a game instance."""

from __future__ import annotations

import errno
import json
import os
import re
import unicodedata
from decimal import Decimal, InvalidOperation
from pathlib import Path

from . import nbt


def _integer(value):
    return type(value) is int and -(2**31) <= value < 2**31


def _coordinates(value):
    return isinstance(value, list) and len(value) == 3 and all(map(_integer, value))


def _unique_object(pairs):
    obj = {}
    for key, value in pairs:
        if key in obj:
            raise ValueError(f"duplicate JSON key {key!r}")
        obj[key] = value
    return obj


def _invalid_constant(token):
    raise ValueError(f"{token} is not a JSON number")


def _palette(entries, error):
    if not isinstance(entries, dict):
        error("$.palette", "expected an object keyed by block symbols")
        return {}
    palette = {}
    for key, entry in entries.items():
        location = f"$.palette[{key!r}]"
        if len(key) != 1 or ord(key) > 0xFFFF or unicodedata.category(key) in ("Cc", "Cs"):
            error(location, "expected a single printable Java character")
        elif key == ".":
            error(location, "'.' is reserved for air")
        elif not isinstance(entry, dict):
            error(location, "expected a block object")
        elif not isinstance(name := entry.get("name"), str) or not name.strip() or not name.isprintable():
            error(location + ".name", "expected a nonempty printable block name")
        elif "meta" in entry and not _integer(entry["meta"]):
            error(location + ".meta", "expected an integer")
        elif "label" in entry and not isinstance(entry["label"], str):
            error(location + ".label", "expected a string")
        else:
            palette[key] = {k: entry[k] for k in ("name", "meta", "label") if k in entry}
    return palette


def _layers(layers, size, palette, error):
    width, height, depth = size or (None, None, None)
    unknown = {}
    if not isinstance(layers, list):
        error("$.layers", "expected an array of layers")
        return
    if height is not None and len(layers) != height:
        error("$.layers", f"expected {height} layers (size Y), found {len(layers)}")
    for y, layer in enumerate(layers):
        if not isinstance(layer, list):
            error(f"$.layers[{y}]", "expected an array of rows")
            continue
        if depth is not None and len(layer) != depth:
            error(f"$.layers[{y}]", f"expected {depth} rows (size Z), found {len(layer)}")
        for z, row in enumerate(layer):
            location = f"$.layers[{y}][{z}]"
            if not isinstance(row, str):
                error(location, "expected a string")
                continue
            if width is not None and len(row) != width:
                error(location, f"expected width {width} (size X), found {len(row)}")
            for x, key in enumerate(row):
                if key != "." and isinstance(palette, dict) and key not in palette:
                    count, first = unknown.get(key, (0, (x, y, z)))
                    unknown[key] = count + 1, first
    for key, (count, (x, y, z)) in unknown.items():
        repeats = f" ({count} occurrences)" if count > 1 else ""
        error(f"$.layers[{y}][{z}][{x}]", f"unknown palette key {key!r} at [{x}, {y}, {z}]{repeats}")


def _labels(annotations, size, error):
    if not isinstance(annotations, dict):
        error("$.annotations", "expected an object")
        return {}
    labels = annotations.get("labels", {})
    if not isinstance(labels, dict):
        error("$.annotations.labels", "expected an object")
        return {}
    positions = {}
    for name, pos in labels.items():
        location = f"$.annotations.labels[{name!r}]"
        if not re.fullmatch(r"[A-Za-z_][A-Za-z0-9_]*", name):
            error(location, "label names must match [A-Za-z_][A-Za-z0-9_]*")
        elif not _coordinates(pos):
            error(location, "expected three integer coordinates [x, y, z]")
        elif size and any(n < 0 or n >= limit for n, limit in zip(pos, size)):
            error(location, f"{pos} is outside size {size}")
        elif size:
            positions[name] = pos
    return positions


def _layout(path, report, error):
    def ignored_keys(obj, known, location):
        if isinstance(obj, dict):
            for key in obj:
                if key not in known:
                    report["skipped"].append(f"The loader ignores {location}[{key!r}] in {path}")

    root = json.loads(
        path.read_text(encoding="utf-8-sig", errors="replace"),
        object_pairs_hook=_unique_object,
        parse_constant=_invalid_constant,
        parse_float=Decimal,
        # StructureExporter leaves some control characters in display labels unescaped.
        strict=False,
    )
    if not isinstance(root, dict):
        raise ValueError("expected a JSON object")
    ignored_keys(root, ("format_version", "size", "palette", "layers", "annotations"), "$")
    version = root.get("format_version", 1)
    if type(version) not in (int, Decimal) or version not in (1, 2):
        error("$.format_version", "expected integer version 1 or 2")
    else:
        report["formatVersion"] = int(version)
    size = root.get("size")
    if not _coordinates(size) or min(size) <= 0:
        error("$.size", "expected three positive integers [x, y, z]")
        report["skipped"].append("Layer dimensions, label bounds and tile bounds require a valid size")
    else:
        report["size"] = size
    report["palette"] = _palette(root.get("palette"), error)
    for symbol, block in report["palette"].items():
        ignored_keys(root["palette"][symbol], block, f"$.palette[{symbol!r}]")
    if not isinstance(root.get("palette"), dict):
        report["skipped"].append("Palette references require a palette object")
    if not isinstance(root.get("layers"), list):
        report["skipped"].append("Row widths and palette references require an array of layers")
    _layers(root.get("layers"), report["size"], root.get("palette"), error)
    annotations = root.get("annotations", {})
    report["labels"] = _labels(annotations, report["size"], error)
    ignored_keys(annotations, ("labels",), "$.annotations")


def _data_files(path):
    # Match HybridStructureLoader.readStructureData. Only absence permits fallback.
    if not path.name:
        return
    # Python 3.14 treats names such as "....json" as extensionless.
    stem = path.name.rsplit(".", 1)[0] or path.name
    for suffix, kind in (
        (".snbt", "combined"),
        (".nbt", "combined"),
        ("_tiles.nbt", "tiles"),
        ("_entities.nbt", "entities"),
    ):
        candidate = path.with_name(stem + suffix)
        try:
            candidate.stat()
        except FileNotFoundError:
            continue
        except OSError as exc:
            # A legacy suffix may exceed the directory's filename limit even when the JSON fits.
            if exc.errno == errno.ENAMETOOLONG and "PC_NAME_MAX" in getattr(os, "pathconf_names", {}):
                limit = os.pathconf(path.parent, "PC_NAME_MAX")
                if 0 < limit < len(os.fsencode(candidate.name)):
                    continue
            raise
        yield candidate, kind
        if kind == "combined":
            return


def inspect_fixture(file: str | Path) -> dict:
    """Return one JSON-compatible offline report. Never write files or resolve registry names."""
    path = Path(file)
    errors = []
    report = {
        "schemaVersion": 1,
        "file": str(path),
        "formatVersion": None,
        "size": None,
        "palette": {},
        "labels": {},
        "dataFiles": [],
        "errors": errors,
        "skipped": [],
        "unverified": [
            "Block, item and entity registry lookups",
            "Block support for tile entities and entity spawning",
            "Mod-specific naming schemes and NBT",
            "Machine formation and behavior",
        ],
    }

    def error(location, message, source=path):
        errors.append({"file": str(source), "location": location, "message": message})

    try:
        _layout(path, report, error)
    except (OSError, ValueError, InvalidOperation, RecursionError) as exc:
        if isinstance(exc, json.JSONDecodeError):
            error(f"line {exc.lineno}, column {exc.colno}", exc.msg)
        else:
            error("$", str(exc))
        report["skipped"].append("Layout checks require a readable JSON object")

    try:
        for data_file, kind in _data_files(path):
            report["dataFiles"].append(str(data_file))
            try:
                nbt.validate(data_file, kind, report["formatVersion"], report["size"], report["skipped"])
            except nbt.InvalidData as exc:
                error(exc.location, str(exc), data_file)
            except (OSError, ValueError, RecursionError) as exc:
                error("$", str(exc), data_file)
    except (OSError, ValueError) as exc:
        error("$", str(exc), getattr(exc, "filename", None) or path)
        report["skipped"].append("Could not finish selecting data files")
    if report["dataFiles"] and report["formatVersion"] is None:
        report["skipped"].append("Legacy numeric ItemStack checks require a valid format version")
    report["valid"] = not errors
    report["exitCode"] = 2 if errors else 0
    return report
