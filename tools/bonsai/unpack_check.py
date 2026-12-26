#!/usr/bin/env python3
# SPDX-License-Identifier: MIT
"""Rebuild Q1_0 blocks from planar signs and scales and write the bytes."""

from __future__ import annotations

import argparse
import sys
from pathlib import Path

import numpy as np

Q1_0_BYTES = 18
N_BLOCKS = 1024


def main() -> int:
    parser = argparse.ArgumentParser(description=__doc__)
    parser.add_argument("--in", dest="indir", required=True)
    parser.add_argument("--out", required=True)
    args = parser.parse_args()

    indir = Path(args.indir)
    signs = np.fromfile(indir / "signs.bin", dtype="<u4")
    scales = np.fromfile(indir / "scales.bin", dtype="<u2")
    if signs.size != 4096:
        raise SystemExit(f"signs.bin has {signs.size} words, expected 4096")
    if scales.size != N_BLOCKS:
        raise SystemExit(f"scales.bin has {scales.size} values, expected {N_BLOCKS}")

    rebuilt = bytearray()
    for i in range(N_BLOCKS):
        rebuilt += np.uint16(scales[i]).tobytes()
        rebuilt += signs[i * 4 : (i + 1) * 4].astype("<u4").tobytes()
        if len(rebuilt) != (i + 1) * Q1_0_BYTES:
            raise SystemExit("internal block size mismatch")

    Path(args.out).write_bytes(bytes(rebuilt))
    print(f"rebuilt {len(rebuilt)} B from {N_BLOCKS} blocks")
    return 0


if __name__ == "__main__":
    sys.exit(main())
