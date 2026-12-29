# Development log

## 2026-12-27 — M0 steps 1–11 (baseline)

Commit: `56e97e35ba1f08c4fed0a43dba3b739ccc510e08` (`term-project-bonsai`)

### Step 1. Check out the base and confirm T1–T5 blanks

- Command: `git branch --show-current && git rev-parse HEAD`
- Exit status: 0
- Output: `results/m0/env-check.log`
- Result: branch `term-project-bonsai`, HEAD `56e97e35ba1f08c4fed0a43dba3b739ccc510e08`. `student.json` is absent.

- Command: `make check-blanks`
- Exit status: 1
- Output: `results/m0/check-blanks.log`
- Result: every task reports `0 blanks`. The script exits 1 because `EXERCISES.md` still lists the original handout blanks. A second count of Scala `?` tokens found 0 unfilled blanks (`results/m0/blanks-and-yosys.log`).

### Step 2. Clone the PrismML fork

- Command: `git clone -b prism https://github.com/PrismML-Eng/llama.cpp external/prism-llama.cpp && git -C external/prism-llama.cpp checkout cefef7c9d1415814ef2d00ca721ee1b8a6984d55`
- Exit status: 0
- Output: `results/m0/clone-fork.log`
- Result: `cefef7c9d1415814ef2d00ca721ee1b8a6984d55`

### Step 3. Download the model

- Command: `curl -L --fail --retry 3 -o models/Bonsai-1.7B-Q1_0.gguf https://huggingface.co/prism-ml/Bonsai-1.7B-gguf/resolve/210a9e99f79cb184909d49595906526eb2b3dd9a/Bonsai-1.7B-Q1_0.gguf`
- Exit status: 0
- Output: `results/m0/download-model.log`
- Result: `models/Bonsai-1.7B-Q1_0.gguf`, 248302272 B

The request text concatenated the revision with the SHA-256 prefix. The download used the PDF Starting point revision `210a9e99f79cb184909d49595906526eb2b3dd9a`.

### Step 4. Ignore `/external/` and `/models/`

- Change: added `/external/` and `/models/` to `.gitignore`. `/externals` is unchanged.

### Step 5. Record the model SHA-256

- Command: `shasum -a 256 models/Bonsai-1.7B-Q1_0.gguf`
- Exit status: 0
- Output: `results/m0/model.sha256`, `results/m0/model-sha256.log`
- Result: `3d7c6c90dd98717a203adb22d5eacd2581850e40aa5327e144b97766cae5f7e3`, identical to PDF page 4 (Starting point). Size 248302272 B matches.

### Step 6. Python venv and `gguf-py`

- Command: `python3 -m venv external/.venv && external/.venv/bin/pip install numpy pyyaml tqdm requests`
- Exit status: 0
- Output: `results/m0/venv.log`
- Environment: `PYTHONPATH=$PWD/external/prism-llama.cpp/gguf-py`
- Result: NumPy 2.5.5. `gguf.__file__` is `.../external/prism-llama.cpp/gguf-py/gguf/__init__.py`.

### Step 7. Fetch course externals

- Command: `make fetch`
- Exit status: 0
- Output: `results/m0/fetch.log`
- Result: bootcamp, ACT4, rv32emu, and Sail were already present. `fetch-repo` warned that `externals/rv32emu` has deleted tracked files under `build/*.elf` (`results/m0/fetch-extra.log`). HEAD remains the pin `73265fcc3eba2d7d643fb2f66f1a7ffefebf5e64`.

### Step 8. Record toolchain versions

- Command: version commands listed in the handout, with the venv `python3` and `PYTHONPATH` set
- Exit status: 0
- Output: `results/toolchain.txt`, `results/m0/toolchain.log`
- Result: see `results/toolchain.txt`. `yosys` is not installed.

### Step 9. Build the Verilator model

- Command: `make -C 5-soc verilator RAM_WAIT=0`
- First exit status: 2 (`ld: library 'lz4' not found`)
- First output: `results/m0/verilator-lz4-fail.log`
- Retry: same command with Homebrew library paths (`LIBRARY_PATH=/opt/homebrew/lib`, `LDFLAGS=-L/opt/homebrew/lib`)
- Retry exit status: 0
- Output: `results/m0/verilator.log`
- Result: `build/t5-forward/Vsim`

### Step 10. Run riscv-tests

- Command: `make -C 5-soc test-riscv-tests`
- Exit status: 0
- Output: `results/m0/riscv-tests.log`
- Result: Stall, Forward, and EarlyBranch each passed rv32ui 40/40, rv32um 8/8, t3mi 9/9, t5bus 4/4.

### Step 11. Run ACT4

- Command: `make -C 5-soc act4`
- First exit status: 2 (generated `tests/priv/ExceptionsVx/` treated as a local change)
- First output: `results/m0/act4-pin-fail.log`
- Second exit status: 2 (UDB could not load the Linux `libz3.so` on Darwin)
- Second output: `results/m0/act4-z3-fail.log`
- Host workaround: see `results/reference-notes.md`
- Retry exit status: 0
- Output: `results/m0/act4.log`
- Result: `PASS: 101 tests in 10 suites`

M0 steps 1–11 stop here. `busbench` is recorded in the next section.

## 2026-12-27 — M0 baseline recheck before `busbench`

Commit: `56e97e35ba1f08c4fed0a43dba3b739ccc510e08` (`term-project-bonsai`)

- Command: inspect `results/toolchain.txt`, `results/m0/model.sha256`, `results/m0/verilator.log`, `results/m0/riscv-tests.log`, `results/m0/act4.log`, `results/development-log.md`, and re-hash the GGUF
- Exit status: 0
- Output: `results/m0/baseline-recheck.log`
- Result: HEAD still `56e97e35ba1f08c4fed0a43dba3b739ccc510e08`. Model size 248302272 B and SHA-256 `3d7c6c90dd98717a203adb22d5eacd2581850e40aa5327e144b97766cae5f7e3` match PDF page 4. `build/t5-forward/Vsim` is present. Verilator log names that model. riscv-tests log ends `All tests passed.` ACT4 log ends `PASS: 101 tests in 10 suites`. Toolchain record still lists the fork pin, Verilator 5.054, GCC 15.2.0, and NumPy 2.5.5.

## 2026-12-27 — M0 bus benchmark (`busbench`)

Commit: `56e97e35ba1f08c4fed0a43dba3b739ccc510e08` (`term-project-bonsai`)

### Sources

- Added `software/programs/busbench/main.c` and `software/programs/busbench/expected.txt` (`busbench done`).
- Registered `busbench vga T5` in `software/programs/MANIFEST`.
- Added `tools/bonsai/perf2csv.py`.

### Build software

- Command: `make -C 5-soc software-rv32im_zicsr`
- Exit status: 0
- Output: `results/m0/busbench-build.log`
- Result: `build/sw/mycpu/rv32im_zicsr/busbench.elf` and `.dis`

### Disassembly check

- Command: count `lw`/`sw` in the timed loop bodies of `build/sw/mycpu/rv32im_zicsr/busbench.dis`
- Exit status: 0
- Output: `results/m0/busbench-disasm.log`
- Result: `lw_once` loop body has 16 `lw`; `lwsw_once` has 16 `lw` and 16 `sw` to `0x20000040`; `sw_once` has 16 `sw` of zero to `0x20000040`.

### Forward Verilator model

- Command: `make -C 5-soc verilator VARIANT=Forward RAM_WAIT=0`
- First exit status: 2 (sandbox could not read the bootcamp clone)
- First output: `results/m0/verilator-forward-sandbox-fail.log`
- Retry exit status: 0
- Output: `results/m0/verilator-forward.log`, `results/m0/verilator-forward-check.log`
- Result: `build/t5-forward/Vsim` already present and up to date from M0 step 9.

### Two Forward runs

- Command: `make -s --no-print-directory -C 5-soc sim VARIANT=Forward RAM_WAIT=0 ELF=$PWD/build/sw/mycpu/rv32im_zicsr/busbench.elf`
- Exit status: 0 (both runs)
- Output: `results/m0/busbench-1.log`, `results/m0/busbench-2.log`
- Result: both runs printed `perf: lw=13600`, `perf: lwsw=25630`, `perf: sw=13595`, then `busbench done`. Totals are identical.

### CSV and pass conditions

- Command: `python3 tools/bonsai/perf2csv.py results/m0/busbench-1.log -o results/m0/busbench.csv`
- Exit status: 0
- Output: `results/m0/busbench.csv`, `results/m0/busbench-csv.log`, `results/m0/busbench-pass.log`
- Result:

```
name,cycles_per_word
lw,3.320
lwsw,6.257
sw,3.319
```

All three figures are present and positive. `sw` is 3.319 cycles/word, which is `>= 2.0`. Both runs give identical totals. `perf2csv.py` exits 1 on a missing key, a duplicate key, and a malformed `perf:` line (`results/m0/busbench-pass.log`).

M0 `busbench` stops here. T1 data generation is recorded in the next section.

## 2026-12-27 — T1 steps 1–4 and 15 (data generation and lossless repack)

Commit: `56e97e35ba1f08c4fed0a43dba3b739ccc510e08` (`term-project-bonsai`)

C kernels and `ref_harness` are not written yet.

### Step 1. Makefile sources and include path

- Inspected `software/Makefile` `SHARED_SRCS_quiz-*` lines, then added:
  - `SHARED_SRCS_bonsai_naive := bonsai/q1_0_ref.c`
  - `SHARED_SRCS_bonsai_opt := bonsai/q1_0_opt.c`
  - `CFLAGS_bonsai_naive`, `CFLAGS_bonsai_opt`, `CFLAGS_bonsai_kv`, `CFLAGS_bonsai_hw` `:= -Ibonsai`

### Inspect the GGUF

- Command: `PATH=$PWD/external/.venv/bin:$PATH PYTHONPATH=$PWD/external/prism-llama.cpp/gguf-py python3` reading `models/Bonsai-1.7B-Q1_0.gguf`
- Exit status: 0
- Output: `results/t1/inspect-gguf.log`
- Result: `blk.0.attn_q.weight` is Q1_0 shape `(2048, 2048)`, numpy `(2048, 288)`. `token_embd.weight` is Q1_0 shape `(2048, 151669)`, numpy `(151669, 288)`. `blk.0.attn_norm.weight` is F32 `(2048,)`. RMS epsilon field is `qwen3.attention.layer_norm_rms_epsilon` = `9.999999974752427e-07` (`float32(1e-6)`). The first attempt used the system `python3`, which has no NumPy (`results/t1` inspect failed before the venv `PATH` retry). The successful inspect used the M0 venv.

### Step 2–3. Pack the tile

- Command: `python3 tools/bonsai/pack_q1_0.py models/Bonsai-1.7B-Q1_0.gguf --tensor blk.0.attn_q.weight --rows 0:256 --cols 0:512 --out results/t1/`
- Environment: venv `python3` first on `PATH`, `PYTHONPATH=$PWD/external/prism-llama.cpp/gguf-py`
- Exit status: 0
- Output: `results/t1/pack.log`
- Result: `tile_blocks.bin` 18432 B, `signs.bin` 16384 B, `scales.bin` 2048 B, `weights.h` 181947 B

- Command: `cp results/t1/weights.h software/bonsai/weights.h`
- Exit status: 0
- Output: `results/t1/copy-weights.log`

### Step 4. Activations

- Command: `python3 tools/bonsai/make_acts.py models/Bonsai-1.7B-Q1_0.gguf --seed 0 --tokens 300 --out results/t1/`
- Environment: same venv `python3` and `PYTHONPATH`
- Exit status: 0
- Output: `results/t1/make-acts.log`
- Result: first token id 129013. `acts.bin` 544 B, `acts_all.bin` 163200 B, `acts_f32_all.bin` 614400 B. Q8_0 used C `roundf` half-away-from-zero, not `numpy.round`.

- Command: `cp results/t1/acts.h software/bonsai/acts.h`
- Exit status: 0
- Output: `results/t1/copy-acts.log`

`results/t1/window.txt`:

```
emin_w -6
emax_w -4
emin_a -11
emax_a -8
max_sum_abs_terms 1.1957508632913232
```

Tile weight-scale exponents `-6` to `-4` match Starting point. The 300 activation-scale exponents are `-11` to `-8`, inside the layer-0 model-wide range `-11` to `-7`.

### Step 15. Lossless unpack

- Command: `python3 tools/bonsai/unpack_check.py --in results/t1 --out results/t1/rebuilt.bin` then `cmp results/t1/tile_blocks.bin results/t1/rebuilt.bin`
- Exit status: 0
- Output: `results/t1/unpack-check.log`
- Result: `cmp` reported the files identical.

### Size check

- Command: size and copy check of the T1 outputs
- Exit status: 0
- Output: `results/t1/sizes.log`
- Result: all required sizes match. `software/bonsai/weights.h` and `acts.h` match the `results/t1` copies.

T1 steps 1–4 and 15 stop here. T1-Part B is recorded in the next section.

## 2026-12-27 — T1-Part B (steps 5–14 and 16–19)

Commit: `56e97e35ba1f08c4fed0a43dba3b739ccc510e08` (`term-project-bonsai`)

T2 is not started.

### Steps 5–9. Kernels and programs

- Added `software/bonsai/q1_0.h`, `q1_0_ref.c` (fork MIT notice, port of `ggml_vec_dot_q1_0_q8_0_generic`), and `q1_0_opt.c` (`2 * sum(a & -bit) - sum(a)`, `sum(a)` once per Q8_0 block).
- Added `software/programs/bonsai_naive/main.c` and `software/programs/bonsai_opt/main.c`. Timing uses `bench_mark_start()` / `read_cycle()` / `read_instret()` / `bench_mark_stop()` as in `dhrystone.c`.

### Steps 10–13. Host harness

- Command: `cmake -S external/prism-llama.cpp -B external/prism-llama.cpp/build-ref -DBUILD_SHARED_LIBS=OFF -DGGML_OPENMP=OFF -DCMAKE_C_FLAGS=-ffp-contract=off`
- Exit status: 0
- Output: `results/t1/cmake-ref.log`

- Command: `cmake --build external/prism-llama.cpp/build-ref -j --target ggml ggml-cpu ggml-base`
- Exit status: 0
- Output: `results/t1/cmake-build-ref.log`

- Link line (also recorded in `results/toolchain.txt`): `cc -ffp-contract=off -I external/prism-llama.cpp/ggml/include -I external/prism-llama.cpp/ggml/src -I external/prism-llama.cpp/ggml/src/ggml-cpu -I software/bonsai tools/bonsai/ref_harness.c software/bonsai/q1_0_ref.c software/bonsai/q1_0_opt.c external/prism-llama.cpp/build-ref/ggml/src/libggml.a external/prism-llama.cpp/build-ref/ggml/src/libggml-cpu.a external/prism-llama.cpp/build-ref/ggml/src/libggml-base.a -lm -lpthread -lc++ -framework Accelerate -o results/t1/ref_harness`
- First compile exit status: 1 (`GGML_FP32_TO_FP16` undeclared)
- First output: `results/t1/ref-harness-build.log` was overwritten by the retry
- Retry: store FP16 1.0 as `0x3c00u`
- Retry exit status: 0
- Output: `results/t1/ref-harness-build.log`

- Command: `results/t1/ref_harness isolation --seed 0 --blocks 10000`
- Exit status: 0
- Output: `results/t1/isolation.log`
- Result: `PASS fork 10000`, `PASS ref 10000`, `PASS opt 10000`

- Command: `results/t1/ref_harness q8_0 results/t1/`
- Exit status: 0
- Output: `results/t1/q8-check.log`
- Result: `q8_0: 4800 blocks, 0 mismatches`

- Command: `results/t1/ref_harness rows results/t1/`
- Exit status: 0
- Output: `results/t1/ref-rows.log`, `results/t1/ref-rows.txt`
- Result: `checksum=00444908` and 256 `f32` lines from `ggml_vec_dot_q1_0_q8_0_generic`. Checksum `sumi_block` values came from isolation calls of that kernel.

### Step 14. expected.txt and MANIFEST

- Command: copy `results/t1/ref-rows.txt` to both programs' `expected.txt`
- Exit status: 0
- Output: `results/t1/copy-expected.log`
- Registered `bonsai_naive user T5` and `bonsai_opt user T5` in `software/programs/MANIFEST`.

### Software build and Forward model

- Command: `make -C 5-soc software-rv32im_zicsr`
- Exit status: 0
- Output: `results/t1/software-build.log`

- Command: `make -C 5-soc verilator VARIANT=Forward RAM_WAIT=0`
- Exit status: 0
- Output: `results/t1/verilator-forward.log`
- Result: `build/t5-forward/Vsim` already present.

### Step 16. test-programs

- Command: `make -C 5-soc test-programs VARIANT=Forward RAM_WAIT=0`
- Exit status: 2
- Output: `results/t1/test-programs.log`
- Result: `PASS bonsai_naive` and `PASS bonsai_opt` against `ref-rows.txt`. The same log also has unrelated failures: `q1-irqdiv` and `q3-hpm` HPM counts differ from their committed `expected.txt`, and `q2-lnnu`, `q3-mcycle`, and `q3-putc` have no `expected.txt`. Those files were not edited. See `results/reference-notes.md`.

### Step 17. Forward sim

- Command: `make -s --no-print-directory -C 5-soc sim VARIANT=Forward RAM_WAIT=0 ELF=$PWD/build/sw/mycpu/rv32im_zicsr/bonsai_naive.elf`
- Exit status: 0
- Output: `results/t1/naive-forward.log`
- Result: `checksum=00444908`, `perf: cycles=3116175`, `perf: instret 2179160`. Non-`perf:` output matches `expected.txt` (`results/t1/naive-expected-diff.log`).

- Command: `make -s --no-print-directory -C 5-soc sim VARIANT=Forward RAM_WAIT=0 ELF=$PWD/build/sw/mycpu/rv32im_zicsr/bonsai_opt.elf`
- Exit status: 0
- Output: `results/t1/opt-forward.log`
- Result: `checksum=00444908`, `perf: cycles=3292710`, `perf: instret 2329497`. Non-`perf:` output matches `expected.txt` (`results/t1/opt-expected-diff.log`).

### Steps 18–19. bench-xcheck

- Change: `scripts/bench-xcheck.py` `COUNTS` and default `benches` now include `bonsai_naive` and `bonsai_opt`.

- Command: `make rv32emu`
- Exit status: 0
- Output: `results/t1/rv32emu.log`

- Command: `make bench-xcheck XCHECK_MODELS=T5/Forward XCHECK_ARCHS=rv32im_zicsr`
- Exit status: 0
- Output: `results/t1/xcheck.log`, `build/bench/xcheck.csv`
- Result: `PASS T5/Forward rv32im_zicsr bonsai_naive: instret 2179160 = 2179160 (rv32emu)` and `PASS T5/Forward rv32im_zicsr bonsai_opt: instret 2329497 = 2329497 (rv32emu)`. `bench-xcheck: PASS`.

### T1 fixed pass conditions

1. Lossless repack: `cmp` of `tile_blocks.bin` and `rebuilt.bin` is identical.
2. Isolation: `PASS` for fork, ref, and opt over 10,000 blocks.
3. Floats: both programs pass `test-programs` against `ref-rows.txt`.
4. Both baselines run on Forward; `test-programs.log` shows both passing.
5. Instruction counts equal rv32emu: `xcheck.log` has a `PASS` line for each.
6. Activation quantizer: `q8_0: 4800 blocks, 0 mismatches`.

T1-Part B stops here. T2 is recorded in the next section.

## 2026-12-27 — T2 (32-lane engine and scale unit)

Commit: `56e97e35ba1f08c4fed0a43dba3b739ccc510e08` (`term-project-bonsai`)

T3/DMA is not started.

### Step 1–2. `BonsaiEngine`

- Added `5-soc/src/main/scala/mycpu/soc/BonsaiEngine.scala` with `SignTree`, `ScaleUnit`, and `class BonsaiEngine(mutant: Option[String] = None)`.
- `BonsaiEngine.mutants` is `Set("bonsai-lane31")`. The mutant drops the control bit of lane 31.
- LSB and `OUT_SHIFT` are the T3 reset values 40 and 16.

### Step 3–4. Spec

- Added `5-soc/src/test/scala/mycpu/soc/BonsaiEngineSpec.scala`. Fixed seed `20261227`.

- Command: `sbt "soc/testOnly mycpu.soc.BonsaiEngineSpec"`
- Exit status: 0
- Output: `results/t2/spec.log`, `results/t2/spec.txt`
- Result: `negate 100000`, `mask 100000`, ten corners each printed with `PASS`, `corners 10`, `mismatches 0`, `mutant bonsai-lane31 killed`.

### Step 5. LSB inequalities

- Command: check both T2 inequalities on `results/t1/window.txt` for `LSB = 40`
- Exit status: 0
- Output: `results/t2/lsb.log`, `results/t2/lsb.txt`
- Result: `-6 + (-11) - 20 = -37 >= -40` PASS; `2^(23) = 8388608 > 1.1957508632913232` PASS. LSB stays 40.

### Step 6. Golden

- Command: `python3 tools/bonsai/golden.py --data results/t1/ --lsb 40 --out results/t2/`
- Exit status: 0
- Output: `results/t2/golden.log`, `results/t2/golden_rows.txt`, `results/t2/golden_acts300.txt`
- Result: `golden_rows.txt` has 256 lines; `golden_acts300.txt` has 76,800 lines. Token 0 of `golden_acts300.txt` matches `golden_rows.txt` (`results/t2/golden-sanity.log`).

### T2 fixed pass conditions

1. Zero mismatches in the block sums and in the accumulator: `results/t2/spec.log` shows `mismatches 0`.
2. Printed case counts: `results/t2/spec.txt` has `negate 100000`, `mask 100000`, `corners 10`, `mismatches 0`.
3. The corners pass: each of the ten names is printed with `PASS`.
4. The lane-31 mutant is killed: `mutant bonsai-lane31 killed` is in `results/t2/spec.log`.
5. Both inequalities hold for LSB 40 in `results/t2/lsb.txt`.

T2 stops here.

## 2026-12-27 — T3 (DMA master and RAM sharing)

Commit: `80fb84224721d6899d0f974dd46acf6566714344` (`term-project-bonsai`)

The mode-1 `scores` pass of `stream` is left for T4. Every other T3 requirement is in this section.

### Steps 1–7. Hardware, map, registers, mutant

- Added `5-soc/src/main/scala/mycpu/soc/BonsaiDma.scala`: AXI4-Lite master, one transaction outstanding, back-to-back reads, row results held until a later row-boundary write.
- `BonsaiDma` takes `MemMap.ramBase` and `config.ramBytes`. Addresses outside that window set `ERR` and issue no bus request.
- `MemMap.bonsaiBase = 0x20200000L`, `bonsaiSize = 0x1000L`.
- `Soc.scala`: `Axi4LiteArbiter` in front of `ram.io.d` (`io.high` = crossbar RAM D, `io.low` = DMA). `Axi4LiteXbar` is unchanged. `Soc.Bonsai = 7`, `Soc.Ram = 6`. `0x3000_0000` stays unmapped.
- Checkers: DMA master bound 1, `ramArb.io.slave` bound 2.
- `bonsai-arb-swap` is in `BonsaiDma.mutants` and `SocConfig.mutants`. It is not in `MUTANTS` in `5-soc/Makefile`.
- `software/runtime/include/mmio.h`: offsets `0x00`–`0x44`, reset `LSB = 40`, `OUT_SHIFT = 16`.
- `SocSpec.scala:111`: checker count `4 + Axi4LiteXbar.ports(...)`.

### Step 8. `BonsaiDmaSpec`

- Command: `sbt "soc/testOnly mycpu.soc.BonsaiDmaSpec"`
- Exit status: 0
- Output: `results/t3/dma-spec.log`
- Result: `mutant bonsai-arb-swap killed`; `dma: words=4608 cyc_stream=4800 cyc_busy=6545`; `monitor: words=4608 cyc_stream=4800`; `fallback: words=4608 cyc_stream=4800 cyc_busy=6545`; `errors: 11 rejected, 0 bus requests`; `fault-restart: 16 runs, 0 mismatches`; `shapes: 12 runs, 0 mismatches`. 8 tests passed.

### Steps 9–12. Existing suite

- Command: `make -C 5-soc lint`
- Exit status: 0
- Output: `results/t3/lint.log`
- Result: `SimTop.sv: no warnings`.

- Command: `make -C 5-soc test`
- Exit status: 0
- Output: `results/t3/test.log`
- Result: 125 tests, 0 failed. `BonsaiDmaSpec` and `SocSpec` both passed.

- Command: `make -C 5-soc test-riscv-tests`
- Exit status: 0
- Output: `results/t3/riscv-tests.log`
- Result: Stall, Forward and EarlyBranch each passed rv32ui 40/40, rv32um 8/8, t3mi 9/9, t5bus 4/4.

- Command: `make -C 5-soc act4`
- Exit status: 0
- Output: `results/t3/act4.log`
- Result: `All 101 tests passed.`

### Step 13. `dma.csv`

- Source: the `dma:` line of the linear `stream` case.
- Output: `results/t3/dma.csv`
- Result: `words=4608`, `cyc_stream=4800`, `cyc_busy=6545`, `ratio=0.9600` (`4608/4800`). The tunable floor 0.9 holds; the threshold was not changed.

### T3 fixed pass conditions

1. Checkers stay quiet: `make -C 5-soc test` and `BonsaiDmaSpec` both exit 0.
2. `lint` reports zero warnings; `test`, `test-riscv-tests` and `act4` pass.
3. `errors`: every invalid descriptor sets `ERR` with 0 bus requests; the RAM-end buffer completes; injected `SLVERR` stops with `ERR`.
4. `fault-restart` and `shapes` report 0 mismatches; `monitor:` equals the DMA counters.
5. `mutant bonsai-arb-swap killed` is in `results/t3/dma-spec.log`.
6. `WORDS / CYC_STREAM = 0.9600 >= 0.9`.

T3 stops here, except the T4 `scores` stream pass. T4 is not started.
