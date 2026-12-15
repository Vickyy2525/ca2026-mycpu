# T2 Q1–Q3 measurements (after prediction push `dcc465a`)

Predictions (`notes/t2-q1.md` … `t2-q3.md`) were **not** modified.
SHA at measure time (see `notes/t2-measurements/pred.sha`):

```
62c762ee786f5531bef6e4b88552bde1710cc411  notes/t2-q1.md
2d815c3b87a8f553ec9c2b13eccabc993fa84f7f  notes/t2-q2.md
3148e79c324417b42f1245cba69c129a97b07e5d  notes/t2-q3.md
```

Raw logs: `notes/t2-measurements/` (`q1-34.log` ~250 MB — local only).

## Q1 — `QR_TEXT='MYCPU N26140820 671'`

| | DIV_LATENCY=34 | DIV_LATENCY=66 | Δ |
|--|---------------:|---------------:|--:|
| cycles | 3208488 | 3622972 | +414484 |
| instret | 2768426 | 2768470 | +44 |

| ECC | cycles@34 | cycles@66 | instret |
|-----|----------:|----------:|--------:|
| L | 957328 | 1074640 | 832675 |
| M | 946205 | 1063517 | 821552 |
| Q | 1225559 | 1402679 | 1037360 |
| H | version=none | — | — |

From `q1-34.log`: **`idle 34` × 12943**, **`idle 1` × 0** → 12943 normal divisions, 0 special.
Expected Δcycles ≈ `12943 × 32 = 414176` (measured whole-run Δ `414484`).

## Q2 — Dhrystone `LOOPS=200`

| Arch | perf cycles | perf instret | cycles/loop | whole cycles | whole instret | CPI |
|------|------------:|-------------:|------------:|-------------:|--------------:|----:|
| rv32i | 97883 | 97882 | 489 | 129518 | 129518 | 1.000 |
| rv32im | 97283 | 97282 | 486 | 126085 | 124793 | 1.010 |

## Q3 — sample from Q1@34 (5th `idle 34`)

- `rem x7, x17, x7` @ `pc=0x8000076c` `inst=0x0278e3b3`
- operands (RF replay): rs1=11, rs2=3 → rem result **2**
- restoring: unsigned (q,r)=(3,2); `11 = 3×3 + 2`

## Extra (report §1)

- `make check-uart`: PASS (UART 16731/16595, PUTC 11768/11632)
- `MUTANT=no-sign-fix`: fails `rv32um-div`, `rv32um-rem`
- `MUTANT=mulh-unsigned`: fails `rv32um-mulh`
