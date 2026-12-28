"""Command-line entry point for offline fixture checks."""

import argparse
import json
import sys
from pathlib import Path

from . import inspect_fixture


def format_text(report, *, inspect):
    status = "Invalid" if report["errors"] else "Valid offline"
    lines = [f"{status}  {report['file']}"]
    if inspect:
        if report["formatVersion"]:
            lines.append(f"Format version  {report['formatVersion']}")
        if report["size"]:
            lines.append("Size (X × Y × Z)  " + " × ".join(map(str, report["size"])))
        if report["palette"]:
            lines.append("Palette")
        for key, block in report["palette"].items():
            meta = f" (meta {block['meta']})" if "meta" in block else ""
            label = f"  {block['label']!r}" if block.get("label") else ""
            lines.append(f"  {key}  {block['name']}{meta}{label}")
        if report["labels"]:
            lines.append("Labels")
        for name, pos in report["labels"].items():
            lines.append(f"  {name}  {pos}")
    lines.append("Data files  " + (", ".join(report["dataFiles"]) or "none"))
    for issue in report["errors"]:
        lines.append(f"Error  {issue['file']} {issue['location']}  {issue['message']}")
    lines.extend(f"Skipped  {reason}" for reason in report["skipped"])
    lines.append("Unverified until the pack loads")
    lines.extend(f"  {check}" for check in report["unverified"])
    return "\n".join(lines)


def main(argv=None):
    parser = argparse.ArgumentParser(
        prog="python3 -m tools.hqa_fixture", description="Check a Horizon-QA export without starting Minecraft."
    )
    parser.add_argument("command", choices=("inspect", "validate"), help="inspect also lists blocks and labels")
    parser.add_argument("file", type=Path, help="path to the structure JSON")
    parser.add_argument("--json", action="store_true", help="print one versioned JSON report")
    args = parser.parse_args(argv)
    report = inspect_fixture(args.file)
    print(json.dumps(report) if args.json else format_text(report, inspect=args.command == "inspect"))
    return report["exitCode"]


if __name__ == "__main__":
    sys.stdout.reconfigure(errors="backslashreplace")
    raise SystemExit(main())
