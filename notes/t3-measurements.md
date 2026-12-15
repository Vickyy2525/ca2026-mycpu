# T3 Q1–Q3 measurements (after prediction push `b2f9c1b`)

Predictions not modified — see `notes/t3-measurements/pred.sha`.

## Q1 `q1-irqdiv` PERIOD=2000
- whole: cycles=151411 instret=41495
- hpm: mcycle 144548 minstret 37488; e1=103102 e2=3896 e3=8 e8=3958; partition OK
- 3 MTI: kill remu (idle 32), after rem (pc+4), kill remu (idle 25)

## Q2 TICK_DIVISOR=44
- irqtrap: 35528/31550 → 531997/399076; perf timed region unchanged 3552/1410
- cosim-programs TICK_DIVISOR=44: PASS

## Q3 `q3-hpm`
- A: 1372/284 e1=1088 e2=47; B: +6/+6; e2 matches .dis (~31 back-edge + conditionals + call)
