#!/usr/bin/env python3
# SPDX-License-Identifier: MIT
"""Exact T2 golden of the 256-row tile in units of 2^-LSB."""

from __future__ import annotations

import argparse
from pathlib import Path

Q8_0_BYTES = 34
Q8_0_QK = 32
ROWS = 256
BLOCKS_PER_ROW = 16
Q1_BLOCKS_PER_ROW = 4


def fp16_decode(bits: int) -> tuple[int, int, int]:
    bits &= 0xFFFF
    sign = -1 if bits & 0x8000 else 1
    exp = (bits >> 10) & 31
    frac = bits & 1023
    if exp != 0:
        return sign, 1024 + frac, exp - 25
    return sign, frac, -24


def align_term(sumi: int, scale_w: int, scale_a: int, lsb: int) -> int:
    sign_w, mant_w, exp_w = fp16_decode(scale_w)
    sign_a, mant_a, exp_a = fp16_decode(scale_a)
    mag = mant_w * mant_a * abs(sumi)
    signed = mag if (sumi >= 0) == (sign_w == sign_a) else -mag
    if sumi == 0 or mag == 0:
        signed = 0
    shift = exp_w + exp_a + lsb
    if shift >= 0:
        return signed << shift
    return signed >> (-shift)


def sumi_block(sign_word: int, qs: bytes) -> int:
    total = 0
    for lane in range(32):
        bit = (sign_word >> lane) & 1
        a = int.from_bytes(qs[lane : lane + 1], "little", signed=True)
        total += a if bit else -a
    return total


def unpack_q8(blob: bytes) -> tuple[list[int], list[bytes]]:
    if len(blob) % Q8_0_BYTES:
        raise SystemExit(f"Q8_0 blob length {len(blob)} is not a multiple of {Q8_0_BYTES}")
    n = len(blob) // Q8_0_BYTES
    scales = []
    qs = []
    for i in range(n):
        off = i * Q8_0_BYTES
        scales.append(int.from_bytes(blob[off : off + 2], "little"))
        qs.append(blob[off + 2 : off + Q8_0_BYTES])
    return scales, qs


def saturate64(value: int) -> int:
    hi = (1 << 63) - 1
    lo = -(1 << 63)
    if value > hi:
        return hi
    if value < lo:
        return lo
    return value


def row_golden(
    signs: list[int],
    wscales: list[int],
    a_scales: list[int],
    a_qs: list[bytes],
    row: int,
    lsb: int,
) -> tuple[int, int]:
    acc = 0
    sum_abs = 0
    for qb in range(BLOCKS_PER_ROW):
        sumi = sumi_block(signs[row * BLOCKS_PER_ROW + qb], a_qs[qb])
        term = align_term(sumi, wscales[row * Q1_BLOCKS_PER_ROW + qb // 4], a_scales[qb], lsb)
        acc = saturate64(acc + term)
        sum_abs += abs(term)
    return acc, sum_abs


def main() -> int:
    parser = argparse.ArgumentParser(description=__doc__)
    parser.add_argument("--data", required=True)
    parser.add_argument("--lsb", type=int, required=True)
    parser.add_argument("--out", required=True)
    args = parser.parse_args()

    data = Path(args.data)
    out = Path(args.out)
    out.mkdir(parents=True, exist_ok=True)

    signs = [
        int.from_bytes(data.joinpath("signs.bin").read_bytes()[i : i + 4], "little")
        for i in range(0, ROWS * BLOCKS_PER_ROW * 4, 4)
    ]
    wscales = [
        int.from_bytes(data.joinpath("scales.bin").read_bytes()[i : i + 2], "little")
        for i in range(0, ROWS * Q1_BLOCKS_PER_ROW * 2, 2)
    ]
    acts0 = data.joinpath("acts.bin").read_bytes()
    acts_all = data.joinpath("acts_all.bin").read_bytes()
    if len(signs) != ROWS * BLOCKS_PER_ROW or len(wscales) != ROWS * Q1_BLOCKS_PER_ROW:
        raise SystemExit("signs.bin or scales.bin has the wrong size")
    if len(acts0) != BLOCKS_PER_ROW * Q8_0_BYTES:
        raise SystemExit("acts.bin has the wrong size")
    if len(acts_all) % (BLOCKS_PER_ROW * Q8_0_BYTES):
        raise SystemExit("acts_all.bin has the wrong size")
    n_vec = len(acts_all) // (BLOCKS_PER_ROW * Q8_0_BYTES)

    a_scales, a_qs = unpack_q8(acts0)
    rows_path = out / "golden_rows.txt"
    with rows_path.open("w", encoding="utf-8") as fh:
        for row in range(ROWS):
            acc, sum_abs = row_golden(signs, wscales, a_scales, a_qs, row, args.lsb)
            fh.write(f"{row} {acc} {sum_abs}\n")

    acts_path = out / "golden_acts300.txt"
    lines = 0
    with acts_path.open("w", encoding="utf-8") as fh:
        for vec in range(n_vec):
            blob = acts_all[vec * BLOCKS_PER_ROW * Q8_0_BYTES : (vec + 1) * BLOCKS_PER_ROW * Q8_0_BYTES]
            scales, qs = unpack_q8(blob)
            for row in range(ROWS):
                acc, sum_abs = row_golden(signs, wscales, scales, qs, row, args.lsb)
                fh.write(f"{vec} {row} {acc} {sum_abs}\n")
                lines += 1

    print(f"golden_rows.txt {ROWS} lines")
    print(f"golden_acts300.txt {lines} lines")
    print(f"lsb {args.lsb}")
    return 0


if __name__ == "__main__":
    raise SystemExit(main())
