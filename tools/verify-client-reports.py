#!/usr/bin/env python3
"""Check schema-5 JSON/JUnit evidence or a supervised launch. Invalid evidence exits 2."""
import argparse
import json
from pathlib import Path
import sys
import xml.etree.ElementTree as ET

from hqa_cli.reports import verify, verify_launch


def main():
    parser = argparse.ArgumentParser(description=__doc__)
    parser.add_argument("directory", type=Path)
    parser.add_argument("--tests", default="")
    parser.add_argument("--selection-mode", choices=("prefix", "exact", "manual"),
                        help="selector policy (default prefix). For manual batches supply the full case IDs with --tests")
    parser.add_argument("--earliest", type=float, default=0)
    parser.add_argument("--launch-id", help="expected supervisor launch ID")
    parser.add_argument("--supervised", action="store_true", help=argparse.SUPPRESS)
    args = parser.parse_args()
    try:
        if args.supervised:
            result, problem = verify_launch(args.directory.resolve(), json.load(sys.stdin.buffer))
            if problem:
                raise ValueError(problem)
        else:
            result = verify(args.directory, args.tests, args.earliest, args.launch_id, args.selection_mode)
        code = result["exitCode"]
        if "counts" in result:
            message = f"Horizon-QA {result['status']} exit={code} counts={result['counts']}"
        else:
            message = f"Horizon-QA preview exit={code} selected={len(result['tests'])}"
        if args.supervised:
            print(message, file=sys.stderr)
            print(f"{result['launchId']}:{code}")
        else:
            print(message)
        return code
    except (ValueError, OSError, ET.ParseError, KeyError, TypeError) as error:
        print(f"Horizon-QA evidence rejected: {error}", file=sys.stderr)
        return 2


if __name__ == "__main__":
    sys.exit(main())
