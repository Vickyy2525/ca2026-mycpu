# Reference and host notes

## ACT4 UDB `libz3` is a Linux ELF on this Mac

`make -C 5-soc act4` first failed in UDB config validation:

```
Could not open library '.../Users/chi/.cache/udb/z3/z3-5.1.0/arm64/libz3.so.4.8':
... (not a mach-o file)
```

Command: `make -C 5-soc act4`
Log: `results/m0/act4-z3-fail.log`

The cached file is the UDB release `libz3-arm64.so`, an ELF 64-bit LSB shared object for GNU/Linux. The Ruby `z3` gem loads `libz3.so.4.8` from that cache. On Darwin the file must be Mach-O.

Workaround used for M0, recorded here and in `results/development-log.md`:

1. `brew install z3` built Homebrew z3 5.5.0 (`results/m0/brew-z3.log`).
2. The Linux ELF was kept in `~/.cache/udb/z3/z3-5.1.0/arm64/linux-elf-backup/`.
3. The Mach-O `libz3.5.5.0.0.dylib` was copied into the cache as `libz3.so`, `libz3.so.4.8`, and `libz3.dylib` (`results/m0/udb-z3-macos.log`).
4. `make -C 5-soc act4` then reported `PASS: 101 tests in 10 suites` (`results/m0/act4.log`).

## ACT4 pin check and generated `ExceptionsVx` on macOS

`make -C 5-soc act4` first failed with:

```
act4: .../externals/riscv-arch-test has local changes:
?? tests/priv/ExceptionsVx/
```

Log: `results/m0/act4-pin-fail.log`

`externals/riscv-arch-test/.gitignore` ignores `tests/priv/**/*.S` and then un-ignores `tests/priv/*Sv*/**/*.S`. With `core.ignorecase=true` on this Mac, `*Sv*` matches `ExceptionsVx`, so the generated vector-exception sources showed up as untracked. They were removed from the clone before the successful ACT4 run. After that run, `git -C externals/riscv-arch-test status --porcelain` was empty.

## Verilator link needs Homebrew `liblz4` on the library path

The first `make -C 5-soc verilator RAM_WAIT=0` compiled the model, then failed at link:

```
ld: library 'lz4' not found
```

Log: `results/m0/verilator-lz4-fail.log`

`lz4` 1.11.1 is installed by Homebrew, and `/opt/homebrew/lib/liblz4.dylib` exists. This shell did not search `/opt/homebrew/lib`. Re-running with `LIBRARY_PATH=/opt/homebrew/lib` and `LDFLAGS=-L/opt/homebrew/lib` produced `build/t5-forward/Vsim` (`results/m0/verilator.log`).

## T5 `test-programs` failures outside the Bonsai baselines

Command: `make -C 5-soc test-programs VARIANT=Forward RAM_WAIT=0`
Log: `results/t1/test-programs.log`

`bonsai_naive` and `bonsai_opt` passed. The same run also reported:

- `FAIL q1-irqdiv` and `FAIL q3-hpm`: console HPM lines differ from the committed `expected.txt`. Instruction counts matched; cycle and some event counts did not. The expected files were left unchanged.
- `FAIL q2-lnnu`, `FAIL q3-mcycle`, `FAIL q3-putc`: `missing programs/<name>/expected.txt`.

These programs are not part of the T1 pass conditions. Their files were not edited.

## `yosys` is not installed

M0 records `yosys -V` in `results/toolchain.txt`. The command is not on `PATH`. Yosys is used by optional T8, not by the M0 pass conditions.
