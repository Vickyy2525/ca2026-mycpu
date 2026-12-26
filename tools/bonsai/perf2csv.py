#!/usr/bin/env python3
# SPDX-License-Identifier: MIT
"""Parse `perf:` lines from a simulation log into a CSV of cycles per word."""

from __future__ import annotations

import argparse
import csv
import re
import sys

PERF_RE = re.compile(r"^perf:\s+([A-Za-z0-9_]+)=(-?[0-9]+)\s*$")


def parse_perf(path: str) -> dict[str, int]:
    found: dict[str, int] = {}
    with open(path, encoding="utf-8", errors="replace") as handle:
        for lineno, raw in enumerate(handle, 1):
            line = raw.rstrip("\n")
            if not line.startswith("perf:"):
                continue
            match = PERF_RE.match(line)
            if match is None:
                raise SystemExit(f"{path}:{lineno}: malformed perf line: {line!r}")
            name, value = match.group(1), int(match.group(2))
            if name in found:
                raise SystemExit(f"{path}:{lineno}: duplicate perf key {name!r}")
            found[name] = value
    return found


def main() -> int:
    parser = argparse.ArgumentParser(description=__doc__)
    parser.add_argument("log", help="simulation log containing perf: lines")
    parser.add_argument("-o", "--output", required=True, help="CSV path to write")
    parser.add_argument(
        "--keys",
        default="lw,lwsw,sw",
        help="comma-separated keys required in this order (default: lw,lwsw,sw)",
    )
    parser.add_argument(
        "--header",
        default="name,cycles_per_word",
        help="CSV header (default: name,cycles_per_word)",
    )
    parser.add_argument(
        "--divisor",
        type=float,
        default=4096.0,
        help="divide each total by this before writing (default: 4096)",
    )
    parser.add_argument(
        "--decimals",
        type=int,
        default=3,
        help="decimal places (default: 3)",
    )
    args = parser.parse_args()

    keys = [k for k in args.keys.split(",") if k]
    if not keys:
        print("perf2csv: --keys is empty", file=sys.stderr)
        return 1
    if args.divisor == 0:
        print("perf2csv: --divisor must not be 0", file=sys.stderr)
        return 1

    try:
        found = parse_perf(args.log)
    except OSError as exc:
        print(f"perf2csv: {exc}", file=sys.stderr)
        return 1

    missing = [k for k in keys if k not in found]
    if missing:
        print(f"perf2csv: missing keys: {', '.join(missing)}", file=sys.stderr)
        return 1

    fmt = f"{{:.{args.decimals}f}}"
    with open(args.output, "w", encoding="utf-8", newline="") as handle:
        writer = csv.writer(handle, lineterminator="\n")
        writer.writerow(args.header.split(","))
        for key in keys:
            writer.writerow([key, fmt.format(found[key] / args.divisor)])
    return 0


if __name__ == "__main__":
    sys.exit(main())
