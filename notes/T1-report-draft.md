<!-- HackMD draft for Task 1. Fill YOUR explanations / screenshots before publishing.
     Predictions: only in t1-q1.md / t1-q2.md / t1-q3.md (already pushed — must be rewritten
     with real derivations in a NEW commit+push BEFORE any UART_DIVIDER / RAM_BYTES run).
     Measurements: put in §5 tables below or notes/t1-measurements.md — never edit prediction files. -->

# Lab 3 Task 1 — Single-Cycle RV32I CPU (MyCPU)

- **Student ID:** N26140820
- **Predictions commit (filled, pushed before sims):** `0344fa4` (2026-12-15 16:32:33 +0800)
- **Task:** `1-single-cycle` (RV32I + Zifencei)
- **Tools:** Chisel 7.16.0, Verilator 5.054, rv32emu v1.3

---

## 1. Test logs

### 1.1 `make test` (ChiselSim)

```
Tests: succeeded 60, failed 0, canceled 0, ignored 0, pending 0
All tests passed.
```

### 1.2 `make test-riscv-tests`

```
rv32ui: 40 of 40 passed
All tests passed.
```

### 1.3 `make test-riscv-tests MUTANT=sra` (must fail — harness check)

```
The T1 core
- should pass every rv32ui test of the bootcamp (mutant sra: must fail) *** FAILED ***
  + rv32ui: 37 of 40 passed
*** 1 TEST FAILED ***
```

Failed tests (as expected for the `sra` mutant): **`lui`**, **`sra`**, **`srai`**.

Example mismatches (sign bit shifted in as 0 instead of the sign):

- `srai`: core `0x7ffff800` / `0x40000000` vs model `0xfffff800` / `0xc0000000`
- `sra`: core `0x40000000` vs model `0xc0000000`

This shows the test harness can fail when the ALU is wrong.

### 1.4 `make test-programs`

Regular MANIFEST user programs (against `expected.txt`):

| Program | Result | Exit | Cycles | Instret |
|---------|--------|-----:|-------:|--------:|
| add | PASS | 0 | 570 | 570 |
| lw | PASS | 0 | 355 | 355 |
| beq | PASS | 0 | 211 | 211 |
| fibonacci | PASS | 0 | 2554443 | 2554443 |
| quicksort | PASS | 0 | 31237 | 31237 |
| sb | PASS | 0 | 22097 | 22097 |
| strings | PASS | 0 | 33624 | 33624 |
| muldiv | PASS | 0 | 578296 | 578296 |
| jit | PASS | 42 | 932 | 932 |
| qrcode | PASS | 0 | 5569372 | 5569372 |
| dhrystone | PASS | 0 | 276699 | 276699 |
| duremark | PASS | 0 | 1940413 | 1940413 |

Quiz programs (`routines.S` still stubs) fail `expected.txt` by design for now:

- `quiz-arith` / `quiz-sine` / `quiz-nn` / `quiz-enc` — FAILED (assembly not implemented yet)

### 1.5 `make check-rv32emu`

Regular programs matched rv32emu on console / exit / `a0`.
`quiz-nn` can still differ on absolute addresses in failure strings while stubs remain.
*(Re-paste your full PASS list from an earlier run if needed.)*

### 1.6 `make check-uart`

```
PASS uart (console on the UART): 62 bytes echoed in order, cycles=16734 instret=16734
PASS uart (console on PUTC): 62 bytes echoed in order, cycles=11791 instret=11791
check-model (uart): PASS
```

### 1.7 `make cosim-programs`

```
PASS fibonacci: 2554443 records … exit 0
PASS quicksort: 31237 records … exit 0
PASS sb: 22097 records … exit 0
PASS strings: 33624 records … exit 0
PASS jit: 932 records … exit 42
PASS quiz-arith / quiz-sine / quiz-nn / quiz-enc (agree with golden model)
```

### 1.8 Bootcamp

Attach `build/bootcamp.patch` from `make bootcamp-patch` at the repository root.

### 1.9 Observation (`make check-obs`)

PASS: add, lw, beq, muldiv, uart, dhrystone (bundles under `build/t1/obs/`).

---

## 2. Benchmarks (`build/bench/t1.csv`)

| benchmark | cycles | instret | cpi | score | score_unit |
|-----------|--------|---------|-----|-------|------------|
| dhrystone | 244583 | 244582 | 1.000 | 1163 | DMIPS/MHz*1000 |
| duremark | 1909742 | 1909844 | 1.000 | 10472 | DureMark/MHz*1000 |
| qrcode-table-L | 1071315 | 1071306 | 1.000 | - | - |
| qrcode-table-M | 1061134 | 1061125 | 1.000 | - | - |
| qrcode-table-Q | 1455952 | 1455943 | 1.000 | - | - |
| qrcode-table-H | 1881639 | 1881630 | 1.000 | - | - |
| qrcode-bitwise-L | 1136205 | 1136196 | 1.000 | - | - |
| qrcode-bitwise-M | 1170105 | 1170096 | 1.000 | - | - |
| qrcode-bitwise-Q | 1576484 | 1576475 | 1.000 | - | - |
| qrcode-bitwise-H | 1972512 | 1972503 | 1.000 | - | - |

**Analysis (your words):** On T1, whole-run CPI is 1 (`run_cycles == run_instret`). Small gaps inside the measured window come from how each program reads SimCtrl `CYCLE` / `INSTRET`, not from multi-cycle stalls.

---

## 3. Find-the-bug

### 3.1 Exercise 1.3 — what an instruction does with `rd`

- **File:** `1-single-cycle/src/main/scala/mycpu/singlecycle/InstructionDecode.scala`
- **How I found it:** Running `DecoderSpec` and `SingleCycleCoreSpec` failed on `jalr` instructions because the golden model wrote `pc + 4` to `rd` while the core kept `rd_write` low.
- **Bug:** The `rd_write` condition covered ALU operations, loads, `lui`, `auipc`, and `jal`, but omitted `is_jalr`.
- **Fix and why:** Added `|| is_jalr` (guarded by `rd =/= 0.U`) to `rd_write`. Per the RV32I specification, `jalr` jumps to `(rs1 + imm) & ~1` and writes the return address (`pc + 4`) into `rd`.
- **Evidence:** Confirmed in `beq` retire-log (`pc=80001adc inst=00008067 next=80000030`) and verified by passing all 60 ChiselSim specs and 40/40 `rv32ui` tests.

### 3.2 Exercise 1.7 — address decode and unmapped addresses

- **File:** `1-single-cycle/src/main/scala/mycpu/singlecycle/DataBus.scala`
- **How I found it:** Running `DecodeMapSpec` and `HaltSpec` failed when a load or store accessed an unmapped address outside RAM, UART, and SimCtrl; the core did not raise `HaltCause.BadAddress`.
- **Bug:** `io.dmem.resp.valid` was hardcoded without checking whether the target address matched any valid slave region, and `io.dmem.resp.bits.error` was not asserted on unmapped requests.
- **Fix and why:** Decoded `is_ram`, `is_uart`, and `is_simctrl` from `req.bits.addr`; when `req.valid` is asserted and none of the devices match, `DataBus` responds immediately with `resp.valid := true.B` and `resp.bits.error := true.B`, allowing `MemoryAccess` to assert `fault` and halt the core cleanly.
- **Evidence:** Confirmed in Q2 (`RAM_BYTES=2097152`), where `sw s1,20(sp)` to unmapped address `0x803ffff4` halted with `cause=5 (bad-address)` and exit code `69`.

---

## 4. Datapath walkthroughs

Sources: `build/t1/obs/add/run.log`, `build/t1/obs/beq/run.log`, `build/t1/obs/lw/run.log`, and `notes/measurements/sb.log`.

### 4.1 Exercise 1.1 — sequential PC vs redirect (`next` field)

**Sequential fetch** (`add` obs — `next = pc + 4`):

```
pc=80000000 inst=00003197 next=80000004 rd=3 val=80003000 mem=- ...
pc=80000004 inst=88818193 next=80000008 rd=3 val=80002888 mem=- ...
pc=80000008 inst=00400117 next=8000000c rd=2 val=80400008 mem=- ...
pc=8000000c inst=ff810113 next=80000010 rd=2 val=80400000 mem=- ...
```

**Control transfer** (`beq` obs — `next ≠ pc + 4`):

```
# backward jal (reset loop helper)
pc=80000028 inst=ff5ff06f next=8000001c rd=0 val=00000000 mem=- ...

# taken beq: skip from 8000001c to 8000002c
pc=8000001c inst=0062f863 next=8000002c rd=0 val=00000000 mem=- ...

# jal to helper, then jalr return
pc=8000002c inst=2b1010ef next=80001adc rd=1 val=80000030 mem=- ...
pc=80001adc inst=00008067 next=80000030 rd=0 val=00000000 mem=- ...
```

- **Cycle-by-cycle walkthrough:**
  - At `pc = 0x80000000` (`auipc x3, 0x3`), the instruction is not a branch or jump, so `Execute` keeps `redirect.valid = 0`. `InstructionFetch` selects `next_pc = pc_plus4` (`0x80000004`). Because `has_inst` and `memory.io.done` are high with no halt cause, `commit` is asserted and `pc` updates to `0x80000004` on the next clock edge.
  - At `pc = 0x8000001c` (`beq`), `BranchUnit` evaluates `taken = 1` and the ALU computes the aligned target `0x8000002c` (`raw_target(1,0) == 0`). `Execute` asserts `redirect.valid = 1` and `redirect.bits = 0x8000002c`, so `next_pc` selects `redirect.bits` and jumps to `0x8000002c` upon `commit`.
  - At `pc = 0x80001adc` (`jalr x0, 0(x1)`), `Execute` clears bit 0 of the ALU sum (`Cat(alu.io.out(31,1), 0.U(1.W))`), checks alignment, and asserts `redirect.valid = 1` with `redirect.bits = 0x80000030`, returning execution to `0x80000030`.

### 4.2 Exercise 1.5 / 1.6 — `sb` lanes + `lw` / `lb` loads

**Word loads** (`lw` obs — `mem=r:addr:size:data`):

```
pc=80000054 inst=0002a303 next=80000058 rd=6 val=11223344 mem=r:80002070:4:11223344 ...
pc=80000058 inst=0042a383 next=8000005c rd=7 val=deadbeef mem=r:80002074:4:deadbeef ...
```

**Byte stores then reassembled word** (`sb` program retire-log):

```
# sb to successive byte lanes of the same word (size=1 in mem= field)
pc=80000054 inst=00f18a23 next=80000058 ... mem=w:8000232c:1:00000081 ...
pc=80000080 inst=00f480a3 next=80000084 ... mem=w:8000232d:1:00000092 ...
pc=80000088 inst=00f48123 next=8000008c ... mem=w:8000232e:1:000000a3 ...
pc=80000090 inst=00f481a3 next=80000094 ... mem=w:8000232f:1:000000b4 ...

# lw of the same word sees little-endian merge 0xb4a39281
pc=80000094 inst=8141a583 next=80000098 rd=11 val=b4a39281 mem=r:8000232c:4:b4a39281 ...
```

- **Cycle-by-cycle walkthrough:**
  - During the four `sb` instructions (`0x8000232c` through `0x8000232f`), `MemoryAccess` sends the word-aligned address `0x8000232c` on `dmem.req.bits.addr`, while `offset = addr(1,0)` advances from `0` to `3`. With `size = 0` (`bytes = 1`), `lane_strobe` activates `0001`, `0010`, `0100`, and `1000` in turn, routing `rs2(7,0)` (`0x81`, `0x92`, `0xa3`, `0xb4`) into the respective byte lane.
  - At `pc = 0x80000094` (`lw x11, ...`), `io.access` asserts `dmem.req.valid = 1` with `wstrb = 0000`. RAM responds in the same cycle (`dmem.resp.valid = 1`), `io.done` goes high, and `LoadExtend` passes the full 32-bit little-endian word `0xb4a39281` to `WriteBack` for `rd = 11`.

---

## 5. Report questions Q1–Q3 (prediction vs measurement)

**Assigned (`make my-params` for N26140820):**

| ID | Parameter | Value |
|----|-----------|------:|
| T1.Q1 | `UART_DIVIDER` | 62 |
| T1.Q2 | `RAM_BYTES` | 2097152 |
| T1.Q3 | `LOOPS` | 1800, 1400 |

```bash
git log --format='%h %ad %s' --date=iso -- notes/
```

| Commit | Date | Subject |
|--------|------|---------|
| 4449eef | 2026-12-15 15:49:47 +0800 | Add T1 report question predictions *(skeleton)* |
| **0344fa4** | **2026-12-15 16:32:33 +0800** | **Fill T1 Q1-Q3 predictions with derivations** |
| *(this draft / measurements)* | 2026-12-15 | Q1–Q3 measurements (do **not** edit `t1-q*.md`) |

Raw logs: `notes/measurements/` (`q1-62.err`, `q1-124.err`, `q2.log`, `q3-1800.out`, `q3-1400.out`, `sb.log`).

### Q1 — UART console

| Item | Prediction (`t1-q1.md` @ 0344fa4) | Measurement |
|------|-----------------------------------|-------------|
| Hardware stall? | No; `cycles == instret` | **Yes matched:** 62 → `149808 == 149808`; 124 → `282493 == 282493` |
| Hardware wait cycles | `0` | **`0`** (CPI 1.000 both runs) |
| vs SimCtrl baseline 33624 | Both counts much higher (UART poll overhead) | **62:** 149808 / 149808 (**+116184**); **124:** 282493 / 282493 (**+248869**) |
| Second divider `124` | Still no stall; overhead ~2× | Overhead ratio `248869 / 116184 ≈ 2.14` (near 2×; leftover from FIFO / fixed code) |
| Write TXDATA without STATUS | Would stall (`cycles > instret`); Ex 1.6 + 1.1 | Not re-measured here (see `T1UartSpec` / prediction) |

Stamp on Q1 runs: `pred=T1.Q1@0344fa43fc`.

### Q2 — Smaller RAM

| Item | Prediction | Measurement |
|------|------------|-------------|
| Outcome | Fault / halt (`BadAddress`) at startup stack | **Matched:** halt before sorting |
| Address | Near `0x803ffffc` | **`sw s1,20(sp)`** with `sp=0x803fffe0` → EA **`0x803ffff4`** (`main+4`) |
| Exit / harness | Exit `69` (`64+5`) | **`sim: halted: cause=5 (bad-address) pc=0x80000194`** → make exit **69** |
| Last retire record | Stack store, `halt=BadAddress`, `next=pc` | `pc=80000194 inst=00912a23 next=80000194 ... halt=5` then `end cycles=820 instret=819 halt=5` |
| Non-RTL fix | Set linker `LENGTH=2M` (or stack top `0x80200000`) | Same plan (not applied in this measurement) |

Stamp: `pred=T1.Q2@0344fa43fc`. Last log lines:

```
pc=80000190 inst=fe010113 next=80000194 rd=2 val=803fffe0 ...  # addi sp,sp,-32
pc=80000194 inst=00912a23 next=80000194 rd=0 val=00000000 mem=- ... halt=5
end cycles=820 instret=819 halt=5
```

### Q3 — Counting loops

Measured **perf:** region (not whole-run harness totals):

| LOOPS | `perf: cycles` | `perf: instret` | `perf: cycles/loop` | Whole-run cycles/instret |
|------:|---------------:|----------------:|--------------------:|-------------------------:|
| 1800 | **880283** | **880282** | **489** | 913023 / 913023 |
| 1400 | **684683** | **684682** | **489** | 717335 / 717335 |

From the two measurements alone:

- \(a = (880283 - 684683) / 400 = 489\) → equals `perf: cycles/loop`
- \(b = 880283 - 489 \times 1800 = 83\) outside-loop cycles in the timed window

`perf: cycles` − `perf: instret` = **1** on both builds (CPI 1 overall; counter read order).
`mark` lines in `q3-1800.log`: `mark cycle=11030 instret=11030` … `mark cycle=891396 instret=891396` (891396−11030 = 880366 ≈ timed span including mark plumbing). SimCtrl loads use `mem=r:10001008` (CYCLE_LO) and `mem=r:10001010` (INSTRET_LO).

---

## 6. Next actions checklist

- [x] Fill + push predictions (`0344fa4`)
- [x] Run Q1 / Q2 / Q3 sims; fill §5
- [x] Collect retire-log snippets for §4
- [ ] Write §3 Find-the-bug in your own words + screenshots
- [ ] Expand §4 prose for the oral defense
- [ ] Copy to HackMD (readable by everyone)
- [ ] Commit measurements/report draft (**without** editing `t1-q*.md`)
- [ ] Start Task 2 (`2-rv32im`)
