<!-- HackMD draft for Task 2. Fill YOUR §3/§4 prose before publishing.
     Do NOT run T2 Q1–Q3 non-default sims until notes/t2-q*.md predictions are
     committed and pushed. Q1 uses QR_TEXT; Q2 uses LOOPS=200; Q3 has no my-params value. -->

# Lab 3 Task 2 — RV32IM Multiplier and Stalling Divider (MyCPU)

- **Student ID:** N26140820
- **Task:** `2-rv32im` (RV32I + Zifencei + M; `DIV_LATENCY` 34 / 66)
- **Tools:** Chisel 7.16.0, Verilator 5.054, rv32emu v1.3
- **Core `make test`:** 70/70 passed (2026-12-15)

---

## 0. Assigned report parameters (`make my-params`)

| ID | Parameter | Value |
|----|-----------|-------|
| **T2.Q1** | `QR_TEXT` | `MYCPU N26140820 671` |
| **T2.Q2** | `LOOPS` | `200` |
| **T2.Q3** | *(no my-params)* | Pick a non-first division from the Q1 run by cycle; waveform + hand check |

Predictions commit: **`dcc465a`** (`notes/t2-q1.md` … `t2-q3.md`). Measurements below do **not** edit those files.

---

## 1. Test logs

### 1.1 `make test` (ChiselSim)

```
Tests: succeeded 70, failed 0, canceled 0, ignored 0, pending 0
All tests passed.
```

Includes rv32ui 40/40, rv32um 8/8, Mul/Div/Stall/CoSim/Mutants, both divider latencies.

### 1.2 `make test-riscv-tests`

```
rv32ui: 40 of 40 passed
rv32um: 8 of 8 passed
All tests passed.
```

### 1.3 `make test-riscv-tests MUTANT=no-div-stall` (must fail)

```
*** 1 TEST FAILED ***
rv32ui: 40 of 40 passed
rv32um: 4 of 8 passed
```

Failed (as expected): **`rv32um-div`**, **`rv32um-divu`**, **`rv32um-rem`**, **`rv32um-remu`** — core writes `rd=0` in cycle 4 while the golden model still has the real quotient/remainder (divider not waited for).

### 1.3b `MUTANT=no-sign-fix` (must fail)

```
*** 1 TEST FAILED ***
rv32ui: 40 of 40 passed
rv32um: 6 of 8 passed
```

Failed: **`rv32um-div`**, **`rv32um-rem`** (sign fix-up skipped — e.g. `rem` of −20 and 6 yields `+2` instead of `−2`).

### 1.3c `MUTANT=mulh-unsigned` (must fail)

```
*** 1 TEST FAILED ***
rv32ui: 40 of 40 passed
rv32um: 7 of 8 passed
```

Failed: **`rv32um-mulh`** only (treats `mulh` like unsigned high half).

### 1.4 `make test-programs`

| Program | Result | Exit | Cycles | Instret | run CPI |
|---------|--------|-----:|-------:|--------:|--------:|
| add | PASS | 0 | 570 | 570 | 1.000 |
| lw | PASS | 0 | 355 | 355 | 1.000 |
| beq | PASS | 0 | 211 | 211 | 1.000 |
| fibonacci | PASS | 0 | 2552640 | 2552640 | 1.000 |
| quicksort | PASS | 0 | 26150 | 25606 | 1.021 |
| sb | PASS | 0 | 14661 | 10037 | 1.461 |
| strings | PASS | 0 | 13602 | 8570 | 1.587 |
| **muldiv** | PASS | 0 | **176920** | **92354** | **1.916** |
| jit | PASS | 42 | 792 | 792 | 1.000 |
| qrcode | PASS | 0 | 3704176 | 3205294 | 1.156 |
| dhrystone | PASS | 0 | 272217 | 270653 | 1.006 |
| duremark | PASS | 0 | 941560 | 938432 | 1.003 |

Quiz stubs still fail `expected.txt` (`quiz-arith` / `quiz-sine` / `quiz-nn` / `quiz-enc`) — same as T1 until `routines.S` is written.

### 1.5 `make check-rv32emu`

All regular programs PASS vs rv32emu (console / exit / `a0`), including quizzes that share identical failure text.
**`quiz-nn` FAIL** only on absolute address in the stub message (`0x80006b08` vs `0x80006e58`) — not a core mismatch (cosim agrees).

### 1.6 `make cosim-programs`

All listed programs PASS against the golden model (idle cycles = divider wait), including quizzes and `muldiv` (92354 records / 176920 cycles).

### 1.7 `make check-obs`

```
PASS obs add / lw / beq / muldiv / uart / dhrystone
obs-tests: all cases behaved as expected
PASS obs dhrystone: 10000 cycles … (budget 9000000)
```

### 1.8 Bootcamp

Attach `build/bootcamp.patch` from `make bootcamp-patch`.

### 1.9 `make check-uart`

```
PASS uart (console on the UART): 62 bytes echoed in order, cycles=16731 instret=16595
PASS uart (console on PUTC): 62 bytes echoed in order, cycles=11768 instret=11632
check-model (uart): PASS
```

(CPI > 1 on UART console path: divider stalls in the UART software stack, unlike T1.)

---

## 2. Benchmarks (`build/bench/t2.csv`) + T1 comparison

`make bench` wrote three configurations: **div34+rv32i**, **div34+rv32im**, **div66+rv32im**.

### 2.1 Full `t2.csv` (measured region)

| variant | arch | benchmark | cycles | instret | cpi | run_cycles | run_instret | run_cpi |
|---------|------|-----------|-------:|--------:|----:|-----------:|------------:|--------:|
| div34 | rv32i | dhrystone | 244583 | 244582 | 1.000 | 276699 | 276699 | 1.000 |
| div34 | rv32i | duremark | 1909742 | 1909844 | 1.000 | 1940413 | 1940413 | 1.000 |
| div34 | rv32i | qrcode-table-L | 1071315 | 1071306 | 1.000 | 5569372 | 5569372 | 1.000 |
| div34 | rv32im | dhrystone | 243083 | 243082 | 1.000 | 272217 | 270653 | 1.006 |
| div34 | rv32im | duremark | 921043 | 921145 | 1.000 | 941560 | 938432 | 1.003 |
| div34 | rv32im | qrcode-table-L | 722306 | 630123 | 1.146 | 3704176 | 3205294 | 1.156 |
| div66 | rv32im | dhrystone | 243083 | 243082 | 1.000 | 273689 | 270653 | 1.011 |
| div66 | rv32im | duremark | 921043 | 921145 | 1.000 | 944504 | 938432 | 1.006 |
| div66 | rv32im | qrcode-table-L | 809058 | 630123 | 1.284 | 4173866 | 3205316 | 1.302 |

*(Remaining qrcode-table/bitwise rows are in `build/bench/t2.csv` — same pattern.)*

### 2.2 T1 (`t1.csv` / T1 programs) vs T2 whole-run

| Workload | T1 (rv32i SW) cycles / instret | T2 div34 rv32im cycles / instret | Cycle speedup (T1/T2) | Notes |
|----------|-------------------------------:|---------------------------------:|----------------------:|-------|
| **dhrystone** | 276699 / 276699 | 272217 / 270653 | **1.016×** | Few divides; CPI rises to 1.006 |
| **duremark** | 1940413 / 1940413 | 941560 / 938432 | **2.061×** | Big win from HW M |
| **qrcode** (full run) | 5569372 / 5569372 | 3704176 / 3205294 | **1.503×** | Many divs → CPI 1.156 |
| **muldiv** (from `test-programs`, not in csv) | 578296 / 578296 | 176920 / 92354 | **3.269×** | CPI 1.916; instret ~6.3× lower |

**div34 vs div66 (rv32im):** same `instret` on dhrystone/duremark measured region; qrcode-table-L measured cycles 722306 → 809058 (+32 cycles × #non-special divisions, as README describes).

**Analysis (your words):** HW multiply is 1-cycle; each non-special divide adds ~33 idle cycles on the 34-latency model. Soft-float / libgcc paths (T1 / rv32i) burn many more instructions; that is why duremark/muldiv/qrcode speed up far more than dhrystone.

---

## 3. Find-the-bug / exercise explanations

### 3.1 Exercise 2.6 — stall of a division

- **File:** `2-rv32im/src/main/scala/mycpu/rv32im/Execute.scala`
- **How found:** Running `StallSpec` and `T2CpuSpec` failed immediately when a division instruction was issued, because the core retired the division in its very first cycle (`rd = 0` or stale data) before the multi-cycle divider finished computing.
- **Bug:** `io.done` was driven by `!io.m.div || divider.io.req.ready` instead of waiting for the divider's response valid signal. Because `divider.io.req.ready` is high in `DivState.Idle` (the cycle the request is accepted), `io.done` asserted immediately on cycle 0, causing `CPU` to advance `pc` and retire the instruction prematurely.
- **Fix and why:** Changed `io.done` to `!io.m.div || divider.io.resp.valid`. `divider.io.resp.valid` pulses high for a single cycle only when the divider reaches `DivState.Finish` (cycle 34 or 66) or early-outs in `DivState.Setup` for special cases, keeping `completes` low and stalling PC, register writes, and retire records until the quotient/remainder is ready.
- **Evidence:** Confirmed by passing `StallSpec` and `T2CpuSpec` (70/70 tests), and observed in `muldiv` / `qrcode` retire-logs (`idle 34` before each normal division retires).

### 3.2 Exercise 2.2 — single 33×33 signed multiplier for all four M multiply ops

- **File:** `2-rv32im/src/main/scala/mycpu/rv32im/Multiplier.scala`
- **Design & rationale:** Instead of instantiating separate signed and unsigned multipliers, both 32-bit inputs `a` and `b` are extended to 33-bit `SInt` values by prepending `a(31)` (for `Mul`, `Mulh`, `Mulhsu`) or `0` (for `Mulhu`), and `b(31)` (for `Mul`, `Mulh`) or `0` (for `Mulhsu`, `Mulhu`). A single 33×33 signed product covers all signed/unsigned combinations in one combinational cycle, returning `product(31, 0)` for `Mul` and `product(63, 32)` for the upper-half variants.

---

## 4. Datapath walkthroughs

Sources: `build/t2/obs/muldiv/run.log` and `build/t2/obs/dhrystone/run.log`.

### 4.1 Multiplication — one cycle, no stall

`mul` (`inst=02c586b3`) retires immediately between two stores — **no `idle` line**:

```
pc=800000d4 inst=05f12423 next=800000d8 ... mem=w:803fffb8:4:00000000 ...
pc=800000d8 inst=02c586b3 next=800000dc rd=13 val=00000000 mem=- ...   # mul
pc=800000dc inst=04512623 next=800000e0 ... mem=w:803fffbc:4:00000000 ...
pc=800000e0 inst=02c59733 next=800000e4 rd=14 val=00000000 mem=- ...   # mulh (also 1 cycle)
```

- **Cycle-by-cycle walkthrough:**
  - At `pc = 0x800000d8` (`mul x13, x11, x12`), `Decode` sets `rd_write = 1`, `rd_source = ResultSource.Mul`, and `div = 0`.
  - `Multiplier` computes the 33×33 product combinationally within the same cycle and `Execute` routes `product(31, 0)` to `io.result`. Because `io.m.div` is false, `execute.io.done` is immediately `1`, so `completes` and `commit` assert in the same cycle, writing `rd = 13` and advancing `pc` to `0x800000dc` without any `idle` cycles.

### 4.2 Division / rem — multi-cycle stall

`remu` (`inst=033577b3`) after **`idle 34`** (34 cycles with no retire while the divider runs):

```
pc=80001184 inst=01810d13 next=80001188 rd=26 val=803ffed8 ...
pc=80001188 inst=a15ff06f next=80000b9c rd=0 ...                 # jal to remu site
idle 34
pc=80000b9c inst=033577b3 next=80000ba0 rd=15 val=00000000 ...   # remu retires
pc=80000ba0 inst=001d8d93 next=80000ba4 ...
```

- **Cycle-by-cycle walkthrough:**
  - **Cycle 0 (Issue):** At `pc = 0x80000b9c` (`remu`), `Execute` asserts `divider.io.req.valid`. `Divider` is in `DivState.Idle` (`req.ready = 1`), accepts the operands on `req.fire`, and transitions to `Setup`. Meanwhile `resp.valid = 0` keeps `execute.io.done = 0` and `completes = 0`, freezing `pc` at `0x80000b9c`, keeping `regs.wen = 0`, and suppressing `io.retire.valid`.
  - **Cycles 1–33 (`Setup` and 32 `Iterate` steps):** `Divider` holds `busy = 1` and `req.ready = 0` while performing 32 restoring subtraction iterations. No instructions retire (`idle 34` in the log).
  - **Cycle 34 (`Finish`):** `Divider` asserts `resp.valid = 1` with the remainder on `resp.bits`. `execute.io.done` and `commit` assert for one cycle, writing the result to `rd = 15`, emitting a single retire record, and advancing `pc` to `0x80000ba0`.

---

## 5. Report questions Q1–Q3 (prediction @ `dcc465a` vs measurement)

Raw artifacts: `notes/t2-measurements/` (Q1 retire-log `q1-34.log` is ~250 MB — keep local; do not need to commit).

### Q1 — QR_TEXT `MYCPU N26140820 671`

| | `DIV_LATENCY=34` | `DIV_LATENCY=66` | Δ |
|--|-----------------:|-----------------:|--:|
| Whole-run **cycles** | **3208488** | **3622972** | **+414484** |
| Whole-run **instret** | **2768426** | **2768470** | **+44** |
| Stall cycles (`cycles−instret`) | 440062 | 854502 | +414440 |

`perf:` ECC windows (instret identical across latencies):

| ECC | cycles@34 | cycles@66 | instret |
|-----|----------:|----------:|--------:|
| L | 957328 | 1074640 | 832675 |
| M | 946205 | 1063517 | 821552 |
| Q | 1225559 | 1402679 | 1037360 |
| H | *(version=none — not encoded)* | same | — |

**From `+retire-log` (`q1-34.log`):**

- **`idle 34` count = 12943** → **12943** normal divisions (`div`/`divu`/`rem`/`remu`)
- **`idle 1` count = 0** → **0** special-case divisions in this run
- Expected extra cycles at latency 66: `12943 × 32 = 414176`
- Measured whole-run Δcycles `414484` (− residual ~308 cycles, consistent with the tiny instret Δ of 44 on the failed H / exit path)

**vs prediction:** `instret` nearly unchanged (not bit-identical: +44); cycles grow by ≈32 per normal division; special-case count 0.

### Q2 — Dhrystone `LOOPS=200`

| Build | `perf: cycles` | `perf: instret` | `perf: cycles/loop` | Whole `cycles` | Whole `instret` | Whole CPI |
|-------|---------------:|----------------:|--------------------:|---------------:|----------------:|----------:|
| **rv32i** | 97883 | 97882 | 489 | **129518** | **129518** | **1.000** |
| **rv32im** | 97283 | 97282 | 486 | **126085** | **124793** | **1.010** |

HW M lowers measured `instret`/`cycles` only slightly (Dhrystone timed loop is mul-heavy, few divides). Whole-run rv32im shows CPI 1.010 from divider stalls outside / around the timed region (`+retire-log`: `q2-im.log`).

### Q3 — Non-first normal division + restoring hand check

Picked from Q1@34 retire-log (5th `idle 34`; first overall was at `pc=80000d84`). RF reconstructed up to the retire of this instruction:

| Field | Value |
|-------|-------|
| Instruction | **`rem`** `x7, x17, x7` (`funct3=0b110`) |
| `pc` | `0x8000076c` |
| `inst` | `0x0278e3b3` |
| `rs1` (x17, dividend) | **11** (`0x0000000b`) |
| `rs2` (x7, divisor) | **3** (`0x00000003`) |
| `rd` (x7) result | **2** (`0x00000002`) |
| Preceding | `idle 34` |

**Restoring division on magnitudes** (both ≥0 → `mag_a=11`, `mag_b=3`, `negate_result=false` for rem):

Each of 32 iterations: left-shift `{remainder, quotient}`, trial-subtract divisor; if `remainder ≥ 3` keep the difference and set qbit=1, else restore (qbit=0).

| Step | rem after shift | trial fit? | qbit | rem after commit/restore | quot (low bits) |
|-----:|----------------:|:----------:|:----:|-------------------------:|----------------:|
| 0 | 0 | no | 0 | 0 | 22 |
| 1 | 0 | no | 0 | 0 | 44 |
| … | 0 | no | 0 | 0 | … |
| 28 | 1 | no | 0 | 1 | … |
| 29 | 2 | no | 0 | 2 | … |
| 30 | 5 → trial | yes | 1 | **2** | … |
| 31 | 5 → trial | yes | 1 | **2** | **3** |

Unsigned `(q,r)=(3,2)`; `rem` returns remainder **2** → matches retire `val`.
(`11 = 3×3 + 2`.)

**If `completes` ignored EX `done`:** PC would advance during the stall, younger instructions would execute / write RF early, and `T2CpuSpec` / `StallSpec` would fail first (retire timing / RF / dmem while busy).

---

## 6. Checklist

- [x] `make test` 70/70
- [x] `test-riscv-tests` + mutants `no-div-stall` / `no-sign-fix` / `mulh-unsigned`
- [x] `test-programs` / `check-rv32emu` / `cosim-programs` / `check-obs` / `bench` / `check-uart`
- [x] Q1–Q3 measurements filled (§5); predictions untouched
- [ ] Write §3–§4 in your own words + HackMD
- [ ] Commit report/measurements (**without** editing `t2-q*.md`)
- [ ] Start Task 3 (`3-csr-trap`)
