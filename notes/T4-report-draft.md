# Lab 3 Task 4 — Five-Stage Pipeline (MyCPU)

- **Student ID:** N26140820
- **Task:** `4-pipeline` (RV32IM + Zicsr + Zicntr + Zihpm + Zifencei; Stall / Forward / EarlyBranch)
- **Tools:** Chisel 7.16.0, Verilator 5.054, rv32emu v1.3
- **Core `make test`:** 44/44 passed (2026-12-15)

---

## 0. Assigned report parameters (`make my-params`)

| ID | Parameter | Value |
|----|-----------|-------|
| **T4.Q1** | `I_WAIT` / `D_WAIT` / `VARIANT` | **`3` / `4` / `Forward`** |
| **T4.Q2** | `SEQUENCE` | **`load-nop-nop-use`** (`lw a1, 0(t2); nop; nop; add s0, a1, t1`) |
| **T4.Q3** | `COUNTER` | **`mcycle`** |

Predictions commit: **`96464a8`** (`notes/t4-q1.md` … `t4-q3.md`). Measurements below do **not** edit those files.
SHA: `notes/t4-measurements/pred.sha`.

Raw logs: `notes/t4-logs/`, `notes/t4-measurements/`. Q2/Q3 programs: `software/programs/q2-lnnu/`, `q3-mcycle/`.

---

## 1. Test logs

### 1.1 `make test` (ChiselSim)

```
Tests: succeeded 44, failed 0, canceled 0, ignored 0, pending 0
All tests passed.
```

### 1.2 `make test-riscv-tests` (default `VARIANT=Forward`)

```
rv32ui: 40 of 40 passed
rv32um: 8 of 8 passed
t3mi: 9 of 9 passed
All tests passed.
```

### 1.3 Mutants (`make test-riscv-tests MUTANT=…`, must fail)

| MUTANT | Result (summary) |
|--------|------------------|
| `sra` | FAIL — `rv32ui-lui`, `sra`, `srai` (37/40 ui) |
| `no-forward-mem` | FAIL — essentially every `rv32ui` / `rv32um` |
| `no-flush` | FAIL — essentially every `rv32ui` / `rv32um` |
| `mtip-bit5` | FAIL — `t3mi-mtip`, `t3mi-wfi` (among t3mi) |

Log: `notes/t4-logs/verify-20261215-222349.log`. (`MutantSpec` inside `make test` covers the same set.)

### 1.4 `make test-programs` (`VARIANT=Forward`)

| Program | Result | Cycles | Instret |
|---------|--------|-------:|--------:|
| add | PASS | 1046 | 573 |
| lw | PASS | 642 | 358 |
| beq | PASS | 377 | 214 |
| fibonacci | PASS | 2872588 | 2552643 |
| quicksort | PASS | 33717 | 25609 |
| sb | PASS | 18554 | 10040 |
| strings | PASS | 17118 | 8573 |
| muldiv | PASS | 210910 | 92357 |
| jit | PASS (exit 42) | 1247 | 795 |
| qrcode | PASS | 4807481 | 3216210 |
| dhrystone | PASS | 389505 | 273127 |
| duremark | PASS | 1298923 | 941127 |
| ecall | PASS | 6743 | 4745 |
| irqtrap | PASS | 43780 | 31550 |
| hazards | PASS | 699 | 504 |
| perf | PASS | 23452 | 12912 |

Quiz stubs still FAIL `expected.txt` until `routines.S`. T3 experiment programs `q1-irqdiv` / `q3-hpm` also mismatch T4 cycle-sensitive expected text (not core failures).

### 1.5 `make check-rv32emu`

```
check-model (rv32emu): PASS (17 programs, T4, rv32im_zicsr)
```

### 1.6 `make cosim-programs`

All listed programs PASS vs golden model (incl. `ecall`, `irqtrap`, `perf`, quizzes).

### 1.7 `make check-obs`

```
PASS obs add / lw / beq / muldiv / uart / dhrystone
obs-tests: all cases behaved as expected
PASS obs dhrystone: 10000 cycles … (budget 9000000)
```

### 1.8 `make check-uart`

```
PASS uart (console on the UART): 62 bytes echoed in order, cycles=16788 instret=11719
PASS uart (console on PUTC): 62 bytes echoed in order, cycles=12063 instret=8440
check-model (uart): PASS
```

### 1.9 `make bench`

Wrote `build/bench/t4.csv` (60 rows: 10 workloads × 3 variants × 2 arches). Copy: `notes/t4-logs/t4.csv`.

### 1.10 `make act4`

Same Mac host limitation as T3 (UDB/`libz3` Linux ELF). Re-run on course Linux / CI for `build/act4/run/mycpu-t4-<variant>/summary.log` (expected 101/101 per variant).

---

## 2. Benchmarks (`build/bench/t4.csv`)

HPM IDs: **1** divider, **2** taken branch/jump, **3** trap, **4** LoadUseStall, **5** FlushBubble, **6** InstructionWait, **7** DataWait, **8** Other.
Identity: `hpm_cycles − hpm_instret = hpm1 + hpm4 + … + hpm8`.

### 2.1 Selected rows (`rv32im_zicsr`)

| variant | benchmark | cycles | instret | cpi | hpm1 | hpm2 | hpm4 | hpm5 |
|---------|-----------|-------:|--------:|----:|-----:|-----:|-----:|-----:|
| Stall | dhrystone | 449539 | 243020 | 1.850 | 0 | 43509 | 119500 | 87018 |
| Forward | dhrystone | 341539 | 243020 | 1.405 | 0 | 43509 | 11500 | 87018 |
| EarlyBranch | dhrystone | 321538 | 243020 | 1.323 | 0 | 43509 | 35000 | 43509 |
| Stall | duremark | 1610536 | 921133 | 1.748 | 0 | 142033 | 405503 | 284066 |
| Forward | duremark | 1264259 | 921133 | 1.373 | 0 | 142033 | 59183 | 284066 |
| EarlyBranch | duremark | 1226074 | 921133 | 1.331 | 0 | 142033 | 163009 | 142033 |
| Stall | qrcode-table-L | 1279552 | 630122 | 2.031 | 92174 | 83410 | 390408 | 166820 |
| Forward | qrcode-table-L | 932478 | 630122 | 1.480 | 92174 | 83410 | 43334 | 166820 |
| EarlyBranch | qrcode-table-L | 912172 | 630122 | 1.448 | 92174 | 83410 | 106436 | 83410 |

Matches README reference table. Flush column: Stall/Forward `hpm5 = 2 × hpm2`; EarlyBranch `hpm5 = hpm2`. `minstret` identical across variants for a given benchmark; **`mcycle(Stall) > mcycle(Forward)`**, and EarlyBranch is usually lowest when flush savings dominate.

Default wait states: `hpm6 = hpm7 = 0`.

---

## 3. Exercise explanations

### 3.1 Exercise 4.2 — hazards and forwarding into ID/EX

`HazardUnit(variant)` decides ID `stall`; `CPU` chooses `id_from_mem` (what ID may take from EX/MEM) per variant table.

- **Stall:** no EX/MEM → ID forward (`id_from_mem = no_result`); RAW on any producer in EX/MEM stalls ID until the value is in WB (write-through).
- **Forward:** EX/MEM and MEM/WB forward into EX; ID still stalls one cycle on **load-use** (`late` producer in EX) because the load value appears only in MEM.
- **EarlyBranch:** same as Forward for ALU, plus branches/`jalr` resolved in ID need operands there → stall when the producer is still in EX (or a late load).

Evidence (`q2-lnnu`, SEQUENCE with two nops between load and use) — see §5 Q2: with `D_WAIT=0`, the `lw`→`add` pair itself shows **no** `idle` between them on Stall/Forward/EarlyBranch (two nops cover the load-use distance). Extra stalls come from neighboring RAW (Stall ALU–ALU) or EarlyBranch’s loop `bnez` reading `s0` produced in EX.

### 3.2 Exercises 4.5 / 4.6 — MEM commit and precise interrupts

Commit is in MEM: `completes` / `trap` / `commit` / `mem_free` (4.5). An interrupt is taken on the oldest uncommitted instruction, except while `mem_waiting` (access already on the data port, or WFI waiting) (4.6).

**Data-port hold (implementation note):** `MemoryAccess` needs `enable` high until `resp.valid` (`done := !access || resp.valid`). After `req.fire`, outward `io.dmem.req.valid` is gated with `!req_sent` so `WaitStates` does not enqueue a second request, while `enable` stays high so `access`/`mem.valid` on retire stay correct.

**Trap evidence (`ecall` on Forward):** exception 11; younger stages flushed (`idle 3` before handler); no RF/mem/CSR side effect from the ecall itself:

```
pc=800001e4 inst=00000073 next=80000044 … trap=0000000b:00000000 …
idle 3
pc=80000044 …   # handler
```

**MTI (`irqtrap`):** interrupt record `inst=0`, `trap=80000007`, `mip=00000080`, then handler; flush gap again `idle 3`.

---

## 4. Pipeline retire-log walkthroughs

Sources: `notes/t4-measurements/{ecall,irqtrap,q2-lnnu,hazards}-Forward.retire.log`.

### 4.1 Exception → handler (flush bubbles)

After `ecall`, Forward shows **`idle 3`** before the first handler instruction (redirect + fetch refill under EX-resolved control / trap flush). Same pattern after MTI.

### 4.2 Taken branch flush vs EarlyBranch

`hazards` whole-program cycles (instret 504 fixed): Stall **894**, Forward **699**, EarlyBranch **650** — EarlyBranch pays one flush bubble per taken branch instead of two (matches `hpm5 = hpm2` on benches).

### 4.3 Load–nop–nop–use window (Q2 sequence)

Disassembly of the measured loop (`q2-lnnu.dis`):

```
lw   a0, 0(a5)
nop
nop
add  a3, a0, a4
```

**Forward** retire (no idle between `lw` and `add`):

```
pc=800000f0 inst=0007a503 … mem=r:80001ed8:4:00000009   # lw
pc=800000f4 inst=00000013 …
pc=800000f8 inst=00000013 …
pc=800000fc inst=00e506b3 …                             # add uses a0
```

**Stall:** same four instructions back-to-back, then `idle 2` before the next `add` (ALU–ALU on `a3`, not the predicted load-use).

**EarlyBranch:** sequence itself has no idle; `idle 1` appears before the taken `bnez` after `addi s0, s0, -1` (branch needs EX result in ID).

---

## 5. Report questions Q1–Q3 (prediction @ `96464a8` vs measurement)

Artifacts: `notes/t4-measurements/` (do not edit `notes/t4-q*.md`).

### Q1 — `I_WAIT=3`, `D_WAIT=4`, `VARIANT=Forward`

#### Official `make bench-one` → `build/q1.csv` / `notes/t4-measurements/q1.csv`

Stamp: `pred=T4.Q1@96464a8ca0`.

| benchmark | cycles | instret | cpi | hpm4 | hpm5 | hpm6 | hpm7 |
|-----------|-------:|--------:|----:|-----:|-----:|-----:|-----:|
| dhrystone | 859060 | 243020 | **3.535** | 11500 | 87018 | **131527** | **386012** |
| (baseline Forward, no waits) | 341539 | 243020 | **1.405** | 11500 | 87018 | 0 | 0 |

- `hpm4` / `hpm5` unchanged vs zero-wait Forward (same code, same stalls/flushes).
- Extra cycles ≈ `hpm6 + hpm7` (859060 − 341539 = 517521; 131527 + 386012 = 517539).
- Score drops 833 → **331** DMIPS/MHz×1000.

**`perf` timed region** (`I_WAIT=3 D_WAIT=4`, default `fetchDepth=4`):

| | zero-wait (README / prior) | I=3 D=4 measured |
|--|---------------------------:|-----------------:|
| mcycle | 3552 (T3) / ~3875 (T4 README I=2 D=2 was 4385) | **4896** |
| hpm6 | 0 | **513** |
| hpm7 | 0 | **508** |
| hpm1 / hpm2 / hpm4 / hpm5 | — | 2142 / 128 / 63 / 256 |

`hpm7 ≈ (# data accesses in region) × D_WAIT`: 508 / 4 = **127** accesses.
`hpm6` stays nonzero even at `fetchDepth=4` because redirects (`hpm2=128`) empty the fetch queue; sequential issue is covered, but each redirect pays I-side refill under `I_WAIT=3`.

#### `fetchDepth` sweep (same I=3 D=4 Forward; models `t4-forward-i3-d4-fd{1,2,4,8}`)

| fetchDepth | `add` cycles (instret 573) | `perf` mcycle | hpm6 | hpm7 |
|-----------:|---------------------------:|--------------:|-----:|-----:|
| 1 | 3132 | 9131 | **4752** | 508 |
| 2 | 2244 | 6147 | **1765** | 508 |
| 4 | 1946 | 4896 | **513** | 508 |
| 8 | 1940 | 4767 | **384** | 508 |

**vs prediction:** minimum depth for 1 instr/cycle sequential fetch is **`1 + I_WAIT = 4`**. Depths 1–2 inflate `hpm6` sharply; 4 vs 8: almost same on `add`, small further `hpm6` drop on `perf` (more prefetch before redirects). `hpm7` independent of `fetchDepth` (D-side only).

### Q2 — `SEQUENCE=load-nop-nop-use` (program `q2-lnnu`, N=256)

Prediction: **0** LoadUseStall cycles for the `lw`–`nop`–`nop`–`add` dependency on all three variants (`D_WAIT=0`).

| variant | mcycle | minstret | LoadUseStall | stall/iter (HPM) | Sequence `lw…add` in retire-log |
|---------|-------:|---------:|-------------:|-----------------:|----------------------------------|
| Stall | 4106 | 2054 | 1538 | 6 | **0 idle** between `lw` and use-`add`; later ALU–ALU `idle 2` |
| Forward | 2568 | 2054 | **0** | **0** | **0 idle** (matches prediction) |
| EarlyBranch | 2569 | 2054 | 256 | 1 | **0 idle** on sequence; `idle 1` on loop `bnez` (EX→ID) |

**Comparison:** the predicted dependency itself is covered by two nops on every variant (measurement agrees). Whole-loop HPM counts extra stalls (Stall RAW elsewhere; EarlyBranch branch-in-ID). Forward remains **0** LoadUseStall for the whole region.

### Q3 — `COUNTER=mcycle` (program `q3-mcycle`, N=128 `csrr mcycle` / iter)

| variant | mcycle | minstret | CPI | LoadUseStall | FlushBubble | Other |
|---------|-------:|---------:|----:|-------------:|------------:|------:|
| Stall | 1288 | 516 | 2.50 | 256 | 254 | 262 |
| Forward | **1032** | 516 | **2.00** | 0 | 254 | 262 |
| EarlyBranch | 1160 | 516 | 2.25 | 128 | 127 | 389 |

- **`mcycle(Stall) > mcycle(Forward)`** on the same `minstret` — matches prediction / `t4.csv` pattern.
- Each `csrr` is **serializing** (waits for EX/MEM empty): those bubbles are charged to **Other** (and related pipeline gaps), **not** LoadUseStall — a younger reader of the CSR result waits for serialization / WB of the CSR instruction, which is why Forward still shows ~2 CPI with `LoadUseStall=0`.
- EarlyBranch halves FlushBubble vs Forward but adds LoadUseStall + more Other on this CSR-heavy loop → **higher** `mcycle` than Forward here (flush savings do not win).

From `t4.csv` (same story at benchmark scale): Dhrystone `mcycle` Stall 449539 > Forward 341539 > EarlyBranch 321538, with EarlyBranch trading `hpm5↓` for `hpm4↑`.

---

## 6. Files touched for measurements (not prediction text)

| Path | Role |
|------|------|
| `software/programs/q2-lnnu/` | Q2 sequence loop + HPM |
| `software/programs/q3-mcycle/` | Q3 `csrr mcycle` loop + HPM |
| `software/programs/MANIFEST` | `q2-lnnu` / `q3-mcycle` privileged T4 |
| `notes/t4-measurements/*` | logs, `q1.csv`, retire-logs |
| `notes/t4-logs/t4.csv` | copy of default bench |
| `build/q1.csv` | Q1 `bench-one` output |

Predictions `notes/t4-q1.md` … `t4-q3.md` unchanged.
