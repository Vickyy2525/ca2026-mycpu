# Lab 3 Task 5 — AXI4-Lite System-on-Chip (MyCPU)

- **Student ID:** N26140820
- **Task:** `5-soc` (T4 pipeline behind two AXI4-Lite masters, crossbar, ROM/RAM/CLINT/UART/SimCtrl/VGA, protocol checker)
- **Tools:** Chisel 7.16.0, Verilator 5.054, rv32emu v1.3
- **Core `make test`:** 116/116 passed (2026-12-16)

---

## 0. Assigned report parameters (`make my-params`)

| ID | Parameter | Value |
|----|-----------|-------|
| **T5.Q1** | `BENCHMARK` / `VARIANT` | **`qrcode-table-M` / `EarlyBranch`** |
| **T5.Q2** | `RAM_WAIT` / `BENCHMARK` | **`3` / `qrcode-table-L`** |
| **T5.Q3** | `DEVICE` | **`PUTC (SimCtrl)`** → MMIO `SIMCTRL_BASE+SIMCTRL_PUTC` = **`0x10001004`** |

Predictions commit: **`57057d0`** (`notes/t5-q1.md` … `t5-q3.md`). Measurements below do **not** edit those files.
SHA: `notes/t5-measurements/pred.sha`.

Raw logs: `notes/t5-verify-20261216-012406.log`, `notes/t5-measurements/`, `notes/t5-logs/t5.csv`.
Q3 program: `software/programs/q3-putc/`.

---

## 1. Test logs

### 1.1 `make test` (ChiselSim)

```
Tests: succeeded 116, failed 0, canceled 0, ignored 0, pending 0
All tests passed.
```

Source: `notes/t5-verify-20261216-012406.log` (step 1; ~44 min).

### 1.2 `make test-riscv-tests` (default `VARIANT=Forward`)

```
rv32ui / rv32um / t3mi / t5bus: All tests passed.
```

### 1.3 Mutants (`make test-riscv-tests MUTANT=…`, must fail)

| MUTANT | Result (summary) |
|--------|------------------|
| `no-decerr` | FAIL (as expected) |
| `ram-wstrb-reversed` | FAIL (as expected) |
| `vga-no-id` | FAIL (as expected) |
| `uart-no-hold` | FAIL — `t5bus-uart` |
| `sra` | FAIL — `rv32ui` sra/srai (among others) |

### 1.4 `make test-programs` (`VARIANT=Forward`)

Core MANIFEST programs up through T5 (add…perf, vgatest path via other targets) **PASS**. Failures left:

| Program | Note |
|---------|------|
| quiz-\* | stubs until `routines.S` |
| `q2-lnnu` / `q3-mcycle` | T4 measurement programs without T5 `expected.txt` |
| `q1-irqdiv` / `q3-hpm` | T3 cycle-sensitive expected text |

Not core SoC regressions.

### 1.5 `make check-rv32emu`

```
check-model (rv32emu): PASS (17 programs, T5, rv32im_zicsr)
```

### 1.6 `make cosim-programs`

All listed programs PASS vs golden model (incl. boot ROM path, `vgatest`, quizzes’ exit codes).

### 1.7 `make check-obs`

```
PASS obs add / lw / beq / muldiv / uart / dhrystone
obs-tests: all cases behaved as expected
PASS obs dhrystone: 10000 cycles … (budget 12000000)
```

### 1.8 `make check-uart`

```
PASS uart (console on the UART): 62 bytes echoed …
PASS uart (console on PUTC): 62 bytes echoed …
check-model (uart): PASS
```

### 1.9 `make check-vga` / `check-qr`

```
OK      check-vga   (golden frames + VGA_SHIFT=1 must differ)
OK      check-qr    (6 styles decode + golden; QR_MUTANT=1 does not decode)
```

Note: first `check-qr` in the overnight log failed on macOS because BSD `od` padded spaces into `QR_TEXT` octal escapes (`software/Makefile`); after the portable `awk` fix and installing `uv`, `check-qr` passes (re-run 2026-12-16).

### 1.10 `make bench`

Wrote `build/bench/t5.csv` (60 rows). Copy: `notes/t5-logs/t5.csv`.

### 1.11 `make act4`

Same Mac host limitation as T3/T4 (UDB/`libz3` Linux ELF). Re-run on course Linux / CI for `build/act4/run/mycpu-t5-<variant>/summary.log`.

---

## 2. Benchmarks (`build/bench/t5.csv`)

HPM IDs (same as T4): **1** divider, **2** taken branch/jump, **3** trap, **4** LoadUseStall, **5** FlushBubble, **6** InstructionWait, **7** DataWait, **8** Other.
Identity: `hpm_cycles − hpm_instret = hpm1 + hpm4 + … + hpm8`.

### 2.1 Selected rows (`rv32im_zicsr`, default `RAM_WAIT=0`)

| variant | benchmark | cycles | instret | cpi | hpm1 | hpm2 | hpm4 | hpm5 | hpm6 | hpm7 |
|---------|-----------|-------:|--------:|----:|-----:|-----:|-----:|-----:|-----:|-----:|
| Forward | dhrystone | 546127† | 273310† | — | — | — | — | — | — | — |
| EarlyBranch | dhrystone | 441042 | 243020 | 1.815 | 0 | 43509 | 35000 | 23009 | 43509 | 96503 |
| Forward | qrcode-table-L | 1145968 | 630122 | 1.819 | 92174 | 83410 | 43334 | 166820 | 83410 | 130082 |
| EarlyBranch | qrcode-table-L | 1117811 | 630122 | 1.774 | 92174 | 83410 | 106436 | 75559 | 83410 | 130082 |
| Forward | qrcode-table-M | 1158504 | 637716 | 1.817 | 92548 | 83770 | 43225 | 167540 | 83770 | 133679 |
| EarlyBranch | qrcode-table-M | 1130118 | 637716 | 1.772 | 92548 | 83770 | 106402 | 75975 | 83770 | 133679 |

† whole-run columns from verify `test-programs` / cosim where noted; HPM table uses timed `hpm_*` / benchmark region from `t5.csv`.

At `RAM_WAIT=0`, `hpm6 ≈ hpm2` on EarlyBranch (one InstructionWait bubble per redirect after the bus turnaround) and `hpm7` is large (every load/store waits for registered B/R).

---

## 3. Exercise explanations

### 3.1 Exercises 5.1–5.4 — master, grant, decode, sync RAM word

- **5.1 Master:** each channel’s `VALID` is raised without waiting for `READY` and held (stable payload) until that channel’s own `READY`; AW and W are independent; the core sees `resp` when R (read) or B (write) completes, and may start the next request in that same cycle.
- **5.2 Grant:** on a shared slave, `w_low` / `ar_low` choose which master is passed through; a write holds from the cycle its `AWVALID` shows until its B; a read grant is kept while `ARVALID && !ARREADY`. Same-cycle `B` completion with a new `AWVALID` must be allowed to re-lock `w_held`/`w_owner` (otherwise dual-master random traffic hangs — fixed in the arbiter update that drops an extra `!b.fire` guard).
- **5.3 Way back / DECERR:** responses are steered to the granted master; an address with no region answers `DECERR` on R/B without waiting an extra register beyond the slave path the handout specifies.
- **5.4 Sync RAM RDATA:** the word on R is the registered memory read for the AR that transferred last cycle (so one word/cycle sustained when the next AR fires in the R cycle).

### 3.2 Exercise 5.5 — `Axi4LiteChecker` Protocol Checker Bug Fix:
- **Triggering Run & Signal:** Triggered by `AxiCheckerSpec` (specifically tests where `BVALID` is held high while `BREADY` is low, stalling the write-response handshake).
- **Root Cause (`Axi4LiteChecker.scala`, line 87):** `datas_next` subtracted `(io.axi.b.valid && datas =/= 0.U)` instead of `(b_fire && datas =/= 0.U)`. When a slave asserted `BVALID` while the master kept `BREADY` low (`b.valid && !b.ready`), `datas` decremented repeatedly on every stall cycle before the `B` handshake actually completed (`b.fire`). This caused `datas` to underflow/reach zero prematurely, allowing a subsequent `W` transfer to be accepted without violating the outstanding write bound or corrupting the write-tracking state.
- **Fix:** Changed `io.axi.b.valid` to `b_fire` (`io.axi.b.fire`) in the `datas_next` calculation so that an in-flight `W` transfer is retired only in the single clock cycle when the `B` channel handshake actually occurs (`BVALID && BREADY`), matching `reads_next` (`r_counted` using `r.fire`) and `addresses_next` (`b_fire`).

### 3.3 Exercises 5.6–5.8 — VGA timing, pixel fetch, vblank swap

- **5.6 Timing:** scan counters produce `hsync`/`vsync`/`active` for the visible 160×120 window inside the larger total timing.
- **5.7 Pixel fetch:** framebuffer address from scaled (x,y); pipeline alignment so `rgb` is valid when `active && tick`.
- **5.8 Swap:** buffer swap only at vertical blanking so a frame is never torn mid-scan; `check-vga` golden frames and `VGA_SHIFT=1` negative check catch misaligned fetch.

Evidence: `make check-vga` / `check-qr` (six styles decode to the repo URL and match golden PPMs).

---

## 4. Bus / SoC simulation analysis

### 4.1 What the bus costs (T4 → T5, same core)

Private zero-wait RAM (T4) vs AXI masters + sync `Axi4LiteRam` (T5, `ramWait=0`): every RAM access has at least a **one-cycle registered** R/B after the address/data handshake. Redirects empty the fetch queue and pay InstructionWait; loads/stores pay DataWait in MEM. See §5 Q1 for numbers on `qrcode-table-M` / EarlyBranch.

### 4.2 Device path (`MemPortSlave`)

CLINT / UART / SimCtrl / VGA sit behind `MemPortSlave`: AW/W (or AR) enqueue, one device cycle, then registered B/R. A store to **PUTC** therefore shows **AW+W in cycle \(t\)**, device in \(t+1\), **B in \(t+2\)** (AW→B latency 2) — §5 Q3 obs dump.

### 4.3 Dual-master arbitration

`SocBusSpec` random I+D traffic stalled until write grant re-armed on the same cycle as `b.fire` when a new `AWVALID` was already present (§3.1 / 5.2). Directed interconnect tests alone did not expose it.

---

## 5. Report questions Q1–Q3 (prediction @ `57057d0` vs measurement)

Artifacts: `notes/t5-measurements/` (**do not edit** `notes/t5-q*.md`).

### Q1 — Price of the bus (`qrcode-table-M`, `EarlyBranch`, `RAM_WAIT=0`)

#### Official `make -C 5-soc bench-one VARIANT=EarlyBranch ARCH=rv32im_zicsr BENCH_OUT=../build/q1.csv`

→ `notes/t5-measurements/q1.csv`.

| task | variant | cycles | instret | cpi | hpm1 | hpm2 | hpm4 | hpm5 | hpm6 | hpm7 | hpm8 |
|------|---------|-------:|--------:|----:|-----:|-----:|-----:|-----:|-----:|-----:|-----:|
| **T4** | EarlyBranch | 920466 | 637716 | **1.443** | 92548 | 83770 | 106402 | 83770 | **0** | **0** | 35 |
| **T5** | EarlyBranch | 1130118 | 637716 | **1.772** | 92548 | 83770 | 106402 | 75975 | **83770** | **133679** | 34 |
| T5 | Forward (other) | 1158504 | 637716 | 1.817 | 92548 | 83770 | 43225 | 167540 | 83770 | 133679 | 34 |

- `minstret` identical (same ISA region).
- Δ`mcycle` = 1130118 − 920466 = **209652** (~**+22.8%**).
- On T5, `hpm6 = hpm2 = 83770` (≈ one InstructionWait per taken branch/jump after bus turnaround).
- `hpm7 = 133679` (DataWait on every load/store through registered B/R).
- `hpm5` falls slightly vs T4 (75975 vs 83770): flush accounting interacts with MEM waits; the dominant extras are still `hpm6+hpm7`.
- Check: Δcycles ≈ Δ(`hpm6`+`hpm7`) − Δ`hpm5` → \(83770+133679\) − \(83770-75975\) = **209654**.

**vs prediction (`notes/t5-q1.md`):** direction matches (same `minstret`, higher `mcycle`/CPI from `hpm6`/`hpm7`). Predicted CPI band ~1.8–2.1; measured **1.772** on EarlyBranch (slightly under the band). Forward on T5 is **1.817** — same `hpm6`/`hpm7`, more flush/`LoadUse` mix.

### Q2 — Wait states (`RAM_WAIT=3`, `qrcode-table-L`, `Forward`)

Gate: `PREDICT T5.Q2: notes/t5-q2.md at 57057d010e, pushed`.

#### `make -C 5-soc bench-one VARIANT=Forward ARCH=rv32im_zicsr RAM_WAIT=3 BENCH_OUT=../build/q2.csv`

→ `notes/t5-measurements/q2.csv` (model `t5-forward-w3`).

| RAM_WAIT | cycles | instret | cpi | hpm1 | hpm2 | hpm4 | hpm5 | hpm6 | hpm7 |
|---------:|-------:|--------:|----:|-----:|-----:|-----:|-----:|-----:|-----:|
| **0** (from `t5.csv`) | 1145968 | 630122 | **1.819** | 92174 | 83410 | 43334 | 166820 | 83410 | 130082 |
| **3** | 2953148 | 630122 | **4.687** | 92174 | 83410 | 43334 | 166820 | **1500394** | **520328** |

- `minstret` / `hpm1` / `hpm2` / `hpm4` / `hpm5` unchanged (same code / hazards).
- Δ`hpm6` = 1500394 − 83410 = **1416984**; Δ`hpm7` = 520328 − 130082 = **390246**; Δ`mcycle` = **1807180** ≈ sum of those.
- Response latency becomes \(1+3=4\) cycles after AR/AW+W; InstructionWait grows far beyond `3×hpm2` because the fetch queue (`fetchDepth=4`) is only barely enough for sequential fill, and redirects + outstanding structural effects multiply I-side bubbles. DataWait rises by about **3×** the zero-wait DataWait baseline shape (130082 → 520328 ≈ ×4 total wait per access region).

**vs prediction:** sign and “`hpm1`/`hpm2`/`hpm4` stable, extras in `hpm6`/`hpm7`” match; the predicted ~0.5–0.7M cycle increase **underestimated** the measured **~1.81M** — primarily `hpm6` (I-side) exploding under `RAM_WAIT=3`, not only `3×(hpm2+N_mem)`.

### Q3 — Device access (`PUTC` @ `0x10001004`)

Program: `software/programs/q3-putc` (N=128 stores to PUTC, then N stores to RAM).
Run: Forward `Vsim` + `+obs-trace` → `notes/t5-measurements/q3-putc/`.

#### Timed regions (HPM)

| region | mcycle | minstret | hpm6 | hpm7 (DataWait) | DataWait / N |
|--------|-------:|---------:|-----:|----------------:|-------------:|
| **PUTC** | 1291 | 647 | 128 | **256** | **2.00** |
| **RAM** | 905 | 389 | 128 | **128** | **1.00** |

Device stores pay **2** DataWait cycles each; RAM stores (`ramWait=0`, sync) pay **1**.

#### Obs bus walkthrough (first PUTC store)

From `notes/t5-measurements/q3-putc/bus-putc-walk.txt`:

| cycle | AW | W | B | Event |
|------:|----|---|----|--------|
| 173 | 1/1/`10001004` | 1/1/`'q'`/f | 0/1/0 | **AW+W fire** |
| 174 | 0/… | 0/… | 0/1/0 | MemPortSlave → SimCtrl |
| 175 | 0/… | 0/… | **1/1/0** | **B fire (OKAY)** |

AW→B latency = **2** cycles → total three-cycle transaction \(t\), \(t+1\), \(t+2\), matching the prediction’s structure.
(Note: prediction text used base `0x10001000`; the PUTC register is **`+0x04`** per `mmio.h`. Measurement uses `0x10001004`.)

RAM store sample in the same trace: AW+W at cycle 28, B at 29 (OKAY) — one-cycle B turnaround.

**vs prediction:** handshake order and 3-cycle device store confirmed; RAM is shorter by one registered B delay (no MemPortSlave device cycle).

---

## 6. Files touched for measurements (not prediction text)

| Path | Role |
|------|------|
| `software/programs/q3-putc/` | Q3 PUTC vs RAM store loops + HPM |
| `software/programs/MANIFEST` | `q3-putc` privileged T5 |
| `software/Makefile` | macOS-safe `QR_TEXT` octal header (`awk`) |
| `notes/t5-measurements/*` | `q1.csv`, `q2.csv`, q3-putc obs/console, `pred.sha` |
| `notes/t5-logs/t5.csv` | copy of default bench |
| `notes/t5-verify-20261216-012406.log` | overnight verify transcript |
| `build/q1.csv` / `build/q2.csv` | official `bench-one` outputs |

Predictions `notes/t5-q1.md` … `t5-q3.md` **unchanged**.
