# Lab 3 Task 3 — Zicsr, Traps, Interrupts, Counters, CLINT (MyCPU)

- **Student ID:** N26140820
- **Task:** `3-csr-trap` (RV32IM + Zicsr + Zicntr + Zihpm + Zifencei; M-mode; `DIV_LATENCY` 34 / 66)
- **Tools:** Chisel 7.16.0, Verilator 5.054, rv32emu v1.3
- **Core `make test`:** 141/141 passed (2026-12-15)

---

## 0. Assigned report parameters (`make my-params`)

| ID | Parameter | Value / notes |
|----|-----------|---------------|
| **T3.Q1** | *(no my-params number)* | Own `irqtrap`-based privileged program: choose `PERIOD`, put a division in `checksum`, `+retire-log`; account for 3 interrupts + `cycles−instret` by HPM events |
| **T3.Q2** | `TICK_DIVISOR` | **`44`** — predict `irqtrap` cycles vs default, then `make verilator TICK_DIVISOR=44` + `irqtrap` / `perf` / cosim (**predict + push `notes/t3-q2.md` first**) |
| **T3.Q3** | *(no my-params number)* | Own short C (div + loop); measure like `perf` (8 events + partition); predict event 2 from `*.dis`; then move final `csrw mcountinhibit` |

Predictions commit: **`b2f9c1b`** (`notes/t3-q1.md` … `t3-q3.md`). Measurements below do **not** edit those files.
SHA: see `notes/t3-measurements/pred.sha`.

Raw logs: `notes/t3-logs/`, `notes/t3-measurements/`. Obs: `build/t3/obs/{ecall,irqtrap,perf}/`. Q1/Q3 programs: `software/programs/q1-irqdiv/`, `q3-hpm/`.

---

## 1. Test logs

### 1.1 `make test` (ChiselSim)

```
Tests: succeeded 141, failed 0, canceled 0, ignored 0, pending 0
All tests passed.
```

### 1.2 `make test-riscv-tests`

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
| `no-sign-fix` | FAIL — `rv32um-div`, `rem` (6/8 um) |
| `mtip-bit5` | FAIL — `t3mi-mtip`, `t3mi-wfi` (7/9 t3mi) |
| `mret-no-mpie` | FAIL — `t3mi-mret`, `t3mi-vectored` (7/9 t3mi) |
| `no-illegal-csr` | FAIL — `t3mi-illegal` (8/9 t3mi) |
| `csr-always-writes` | FAIL — essentially every program (CSR write the model does not make) |
| `mtval-zero` | FAIL — `t3mi-ebreak`, `illegal`, `misaligned` (6/9 t3mi) |

Logs: `notes/t3-logs/mutant-*.log`. (`MutantSpec` inside `make test` already covers the same set.)

### 1.4 `make test-programs`

| Program | Result | Exit | Cycles | Instret | run CPI |
|---------|--------|-----:|-------:|--------:|--------:|
| add | PASS | 0 | 573 | 573 | 1.000 |
| lw | PASS | 0 | 358 | 358 | 1.000 |
| beq | PASS | 0 | 214 | 214 | 1.000 |
| fibonacci | PASS | 0 | 2552643 | 2552643 | 1.000 |
| quicksort | PASS | 0 | 26153 | 25609 | 1.021 |
| sb | PASS | 0 | 14664 | 10040 | 1.461 |
| strings | PASS | 0 | 13605 | 8573 | 1.587 |
| muldiv | PASS | 0 | 176923 | 92357 | 1.916 |
| jit | PASS | 42 | 795 | 795 | 1.000 |
| qrcode | PASS | 0 | 3722192 | 3215286 | 1.158 |
| dhrystone | PASS | 0 | 276147 | 272951 | 1.012 |
| duremark | PASS | 0 | 945691 | 940863 | 1.005 |
| **ecall** | PASS | 0 | **4889** | **4745** | 1.030 |
| **irqtrap** | PASS | 0 | **35528** | **31550** | 1.126 |
| **perf** | PASS | 0 | **17028** | **12846** | 1.325 |

Quiz stubs still FAIL `expected.txt` (`quiz-arith` / `quiz-sine` / `quiz-nn` / `quiz-enc`) until `routines.S` — same as T1/T2. Make exits nonzero because of quizzes only.

### 1.5 `make check-rv32emu`

All 16 user programs PASS vs rv32emu (console / exit / `a0`), including quizzes that share identical stub failure text.

```
check-model (rv32emu): PASS (16 programs, T3, rv32im_zicsr)
```

### 1.6 `make cosim-programs`

All listed programs PASS vs golden model (incl. `ecall` 4753 records / 8 traps, `irqtrap` 31558 / 8 traps, `perf`, quizzes).

### 1.7 `make check-obs`

```
PASS obs add / lw / beq / muldiv / uart / dhrystone
obs-tests: all cases behaved as expected
PASS obs dhrystone: 10000 cycles … (budget 9000000)
```

Also generated report obs: `irqtrap`, `ecall`, `perf` under `build/t3/obs/`.

### 1.8 Bootcamp

Attach `build/bootcamp.patch` from `make bootcamp-patch` (top of tree).

### 1.9 `make check-uart`

```
PASS uart (console on the UART): 62 bytes echoed in order, cycles=16734 instret=16598
PASS uart (console on PUTC): 62 bytes echoed in order, cycles=11771 instret=11635
check-model (uart): PASS
```

### 1.10 `make act4` — **blocked on this Mac host**

First failure: UDB validation loads a **Linux** `libz3.so` from `~/.cache/udb/z3/…/arm64/` (ELF aarch64), which macOS `dlopen` cannot use (`Could not open library '…/libz3.so.4.8'`). Symlinking the name does not help (wrong OS ABI).

Retry also hit `check-pin`: `externals/riscv-arch-test` has untracked `tests/priv/ExceptionsVx/`.

**Action:** re-run `make -C 3-csr-trap act4` on the course Linux environment / CI (or a Linux container with UDB+z3), then paste `build/act4/run/mycpu-t3/summary.log` here. Expected (from README): **101/101** suites PASS.

---

## 2. Benchmarks (`build/bench/t3.csv`)

Copy: `notes/t3-logs/t3.csv`. Three configs: **div34+rv32i_zicsr**, **div34+rv32im_zicsr**, **div66+rv32im_zicsr**.

### 2.1 Selected rows (measured region + HPM)

| variant | arch | benchmark | cycles | instret | cpi | hpm1 | hpm2 | hpm8 | run_cpi |
|---------|------|-----------|-------:|--------:|----:|-----:|-----:|-----:|--------:|
| div34 | rv32i_zicsr | dhrystone | 244521 | 244520 | 1.000 | 0 | 43509 | 0 | 1.000 |
| div34 | rv32i_zicsr | duremark | 1909733 | 1909832 | 1.000 | 0 | 396716 | 0 | 1.000 |
| div34 | rv32i_zicsr | qrcode-table-L | 1071313 | 1071305 | 1.000 | 0 | 194121 | 0 | 1.000 |
| div34 | rv32im_zicsr | dhrystone | 243021 | 243020 | 1.000 | 0 | 43509 | 0 | 1.012 |
| div34 | rv32im_zicsr | duremark | 921034 | 921133 | 1.000 | 0 | 142033 | 0 | 1.005 |
| div34 | rv32im_zicsr | qrcode-table-L | 722304 | 630122 | 1.146 | **92174** | 83410 | 0 | 1.158 |
| div66 | rv32im_zicsr | qrcode-table-L | 809056 | 630122 | 1.284 | **178926** | 83410 | 0 | 1.306 |

Identity check (README): `hpm_cycles − hpm_instret = hpm1 + hpm4…+hpm8`.
QR table L @34: `722312 − 630138 = 92174 = hpm1`.

Scores: Dhrystone **1163 / 1170** DMIPS/MHz×1000; DureMark **10472 / 21714** (`rv32i_zicsr` / `rv32im_zicsr`) — matches README reference.

### 2.2 `perf` program output (default model)

```
work: 50cc2483
perf: mcycle 3552
perf: minstret 1410
perf: event 1 (divider busy) 2142
perf: event 2 (taken branch or jump) 128
perf: event 3 (trap taken) 0
perf: event 4..7 0
perf: event 8 (other) 0
partition: mcycle - minstret equals the sum of events 1, 4, 5, 6, 7, 8
```

`3552 − 1410 = 2142` (= hpm1).

---

## 3. Exercise explanations (from obs + Q1 retire-log)

### 3.1 Exercise 3.9 — interrupt at an instruction boundary (kill / WFI)

**WFI wake (stock `irqtrap`, `build/t3/obs/irqtrap/run.log`).** With `MIE` clear, `wfi` waits until `mip & mie` is nonzero (`irq.wake`). It then retires; the next cycle `csrs mstatus` sets `MIE`, and `take_interrupt` fires before the following instruction (`mepc` = PC after the WFI):

```
idle 1485
pc=800002d8 inst=10500073 …                 # wfi retires
pc=800002dc inst=3006a073 … csr=300:00001888 … mip=00000080
pc=800002e0 inst=00000000 … trap=80000007:00000000 …
…
pc=800000d0 inst=30200073 next=800002e0 …   # mret → after WFI
```

While `wfi_waiting` is set, `take_interrupt` stays low so the WFI can retire first; the interrupt is taken on the next instruction boundary (matches `WfiSpec`).

**Divider kill (Q1 `q1-irqdiv`, `notes/t3-measurements/q1-irqdiv.log`).** An MTI during a non-special `remu` at `pc=800002d8` shows a truncated stall (`idle 32` / `idle 25`), then an interrupt record (`inst=0`, `trap=80000007`), then after `mret` a **full** `idle 34` and the same `remu` retires — the divider was `kill`ed and restarted from scratch:

```
idle 32
pc=800002d8 inst=00000000 … trap=80000007:00000000 …   # kill mid-division
…
pc=800000d0 inst=30200073 next=800002d8 …              # mret → remu PC
idle 34
pc=800002d8 inst=0307f6b3 …                            # remu completes (restart)
```

Lost progress ≈ the truncated `idle N` cycles; the restart pays another full 34-cycle latency.

### 3.2 Exercises 3.2 / 3.7 — `ecall` trap entry, precise effects, `mret`

Evidence: `build/t3/obs/ecall/run.log`.

An `ecall` raises exception 11 with `mtval=0`. In that cycle `commit` is low and `trap` is high: no RF write, no data-port access, no CSR write from the faulting instruction (`PreciseTrapSpec` / 3.7). `CsrFile` (3.2) stores `mepc` = ecall PC, `mcause` = 11, clears `MIE` and saves it in `MPIE`, then `handler_pc` = `mtvec` (`0x80000044`):

```
pc=800001e4 inst=00000073 next=80000044 … trap=0000000b:00000000 …
pc=80000044 inst=fc010113 …                              # handler
…
pc=800000d4 inst=30200073 next=800001e8 …                # mret
pc=800001e8 …                                            # resumes at ecall+4
```

`mret` restores `MIE ← MPIE` and sets `MPIE ← 1`, returning to `mepc` (here advanced by the handler to the instruction after the syscall). Seven such `mcause=11` traps appear in the program’s console summary.

---

## 4. Datapath walkthroughs — retire-log evidence

Sources: `build/t3/obs/ecall/run.log`, `irqtrap/run.log`, `perf/run.out`.

### 4.1 Exception: `ecall` → handler → `mret`

First syscall trap (`mcause` = 11, `mtval` = 0); handler at `mtvec` `0x80000044`; later `mret` (`inst=30200073`) returns to `pc+4` of the ecall:

```
pc=800001e4 inst=00000073 next=80000044 … trap=0000000b:00000000 …
pc=80000044 inst=fc010113 …                    # handler
…
pc=800000d4 inst=30200073 next=800001e8 …       # mret
pc=800001e8 …
```

Console: `calls served: 7 (mcause 11)`.

### 4.2 Timer interrupt (MTI) on a user instruction

`irqtrap`: interrupt record with `inst=00000000`, `trap=80000007:00000000`, `mip=00000080`, then handler, clear/rearm `mtimecmp`, **`mret`**:

```
pc=8000024c inst=00000000 next=80000044 … trap=80000007:00000000 … mip=00000080
pc=80000044 …                                 # handler
…
pc=800000d0 inst=30200073 next=8000024c …     # mret → interrupted PC
```

Program summary: `ticks: 6`, `wfi: 2 more ticks`, `perf: 6 of 8 ticks landed in the checksum`.

### 4.3 WFI wait then interrupt (`idle` + `wfi`)

Long wait as event-8 / WFI (`idle 1485`), then `wfi` retires (`10500073`), enable interrupts (`csrs mstatus`), next cycle takes MTI:

```
idle 1485
pc=800002d8 inst=10500073 …                   # wfi completes
pc=800002dc inst=3006a073 … csr=300:00001888 … mip=00000080
pc=800002e0 inst=00000000 … trap=80000007:00000000 …
…
pc=800000d0 inst=30200073 next=800002e0 …     # mret
```

### 4.4 Divider stall still present (T2 path)

`idle 34` appears in `irqtrap` / `perf` / `muldiv` obs when a non-special division runs (same T2 handshake).

---

## 5. Report questions Q1–Q3 (prediction @ `b2f9c1b` vs measurement)

Artifacts: `notes/t3-measurements/` (Q1 retire-log `q1-irqdiv.log` is large — keep local if needed).

### Q1 — `q1-irqdiv` (`PERIOD=2000`, `remu` in checksum)

Program: `software/programs/q1-irqdiv/` (MANIFEST: privileged T3).

| Whole sim | Value |
|-----------|------:|
| cycles | **151411** |
| instret | **41495** |

HPM window (armed after `mtvec`, frozen before exit):

| mcycle | minstret | e1 | e2 | e3 | e4–e7 | e8 | cycles−instret |
|-------:|---------:|---:|---:|---:|------:|---:|---------------:|
| 144548 | 37488 | **103102** | 3896 | **8** | 0 | **3958** | **107060** (= e1+e8) |

**Three MTI landings** (`+retire-log`):

| # | Interrupted PC | Context | After `mret` |
|---|----------------|---------|--------------|
| 1 | `0x800002d8` (`remu`) | `idle 32` then trap — **kill mid-division** | `idle 34` + same `remu` retires (full restart; ~32 stall cycles discarded) |
| 2 | `0x800002dc` (insn after `remu`) | prior `remu` completed (`idle 34`) | resumes at `0x800002dc` (no restart) |
| 3 | `0x800002d8` (`remu`) | `idle 25` then trap — **kill** again | `idle 34` + `remu` restart |

`perf:` line: `6 of 8` ticks during checksum (2 during WFI). Matches prediction: kill + restart; partition = e1 + e8 (e4–e7 = 0).

### Q2 — `TICK_DIVISOR=44` vs default `1`

Stamp includes `pred=T3.Q2@b2f9c1b53e`. Model: `build/t3-tick44/Vsim`.

| Program | tick=1 cycles / instret | tick=44 cycles / instret | Notes |
|---------|------------------------:|-------------------------:|-------|
| **irqtrap** | 35528 / 31550 | **531997 / 399076** | checksum unchanged; `perf: 0 of 8` in checksum @44 (timer too slow — busy-wait + long WFI) |
| **perf** (timed region) | mcycle **3552**, minstret **1410**, e1 2142 | **identical** | no dependency on `mtime` |
| **perf** whole run | 17028 / 12846 | **17028 / 12846** | unchanged |

`make cosim-programs TICK_DIVISOR=44`: **all PASS** (e.g. irqtrap 399084 records / 531997 cycles). `ClintModel` uses the same divisor.

Rough WFI/busy scale: each `PERIOD` of `mtime` is 44× longer in clocks → large `event 8` / spin cost; `instret` rises because the busy `while (ticks < TICKS)` loop runs until the slow ticks arrive.

### Q3 — `q3-hpm` (N=32, volatile `rem_div=7`)

Program: `software/programs/q3-hpm/`. Disassembly: `build/sw/mycpu/rv32im_zicsr/q3-hpm.dis` (`<work>`).

| Run | mcycle | minstret | e1 | e2 | partition |
|-----|-------:|---------:|---:|---:|----------:|
| **A** (freeze right after `work`) | 1372 | 284 | 1088 | **47** | 1088 OK |
| **B** (3 extra volatile ops before freeze) | 1378 | 290 | 1088 | 47 | 1088 OK |
| **Δ (B−A)** | **+6** | **+6** | 0 | 0 | — |

- **e1:** `1088 = 32 × 34` — one non-special `remu` per iteration at latency 34.
- **e2 from `.dis`:** loop `bne` back-edge taken **31** times; `beqz` taken on odd `acc` (~16); plus `jal`/`ret` around `work` → measured **47** (matches).
- Moving the final `csrw mcountinhibit` later by the three stores/ALU ops adds **6** to both `mcycle` and `minstret` (no extra divider/branch in that tail).