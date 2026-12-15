# T1 Q1–Q3 measurements

- Student ID: N26140820
- Predictions commit (do not edit): `0344fa4` (`notes/t1-q1.md` … `t1-q3.md`)
- Raw files: `notes/measurements/`

## Q1 — UART_DIVIDER

| UART_DIVIDER | cycles | instret | vs baseline 33624 |
|-------------:|-------:|--------:|-------------------|
| 62 | 149808 | 149808 | +116184 each |
| 124 | 282493 | 282493 | +248869 each |

Hardware stall cycles: 0 (`cycles == instret`). Stamp: `pred=T1.Q1@0344fa43fc`.

## Q2 — RAM_BYTES=2097152

```
sim: halted: cause=5 (bad-address) pc=0x80000194 cycles=820 instret=819
```

Harness exit 69. Last record: `sw s1,20(sp)` at `pc=80000194`, `sp=803fffe0` → EA `0x803ffff4`, `halt=5`.
Stamp: `pred=T1.Q2@0344fa43fc`. Log: `notes/measurements/q2.log`.

## Q3 — LOOPS

| LOOPS | perf cycles | perf instret | cycles/loop | a | b |
|------:|------------:|-------------:|------------:|--:|--:|
| 1800 | 880283 | 880282 | 489 | 489 | 83 |
| 1400 | 684683 | 684682 | 489 | 489 | 83 |

`a = (880283-684683)/400 = 489`, `b = 880283 - 489*1800 = 83`.
