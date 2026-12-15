// SPDX-License-Identifier: MIT
// quiz-sine: write the routines of Problem D of the quiz here, in RV32I
// assembly. The contracts are in quiz-sine.h; the checks in main.c say what each
// routine must compute, and `make -C <task> quiz` prints what it costs.
//
// Rules: base RV32I only (no M, no CSR, no ecall: scripts/quiz-check.py reads this
// object file); a0 and a1 carry the arguments and the results; s0 to s11 and sp
// must come back as they were; a routine may call another one of this file.
// The harness gives no table: the coefficients A, B and C of quiz_sinq are yours
// to derive and to place (quiz-sine.h says how), and so is Q = 1024.
// Every routine below returns zeros, so every check fails until you replace it.

    .text

    .globl quiz_f32_to_bf16
    .type quiz_f32_to_bf16, @function
quiz_f32_to_bf16:               # a0 = BF16 pattern of binary32 pattern a0
    srli    t0, a0, 16
    andi    t0, t0, 1
    li      t1, 0x7fff
    add     t0, t0, t1
    add     a0, a0, t0
    srli    a0, a0, 16
    ret
    .size quiz_f32_to_bf16, .-quiz_f32_to_bf16

    .globl quiz_fold
    .type quiz_fold, @function
quiz_fold:                      # a0 = r (0..1024), a1 = neg (0..1)
    srli    a1, a0, 11
    andi    a1, a1, 1           # neg = bit 11
    slli    a0, a0, 21
    srli    a0, a0, 21          # p = angle & 0x7ff (0..2047)
    li      t0, 1024
    bleu    a0, t0, 1f          # if p <= 1024, done!
    slli    t0, t0, 1           # t0 = 2048
    sub     a0, t0, a0          # r = 2048 - p
1:
    ret
    .size quiz_fold, .-quiz_fold

    .globl quiz_mulq15
    .type quiz_mulq15, @function
quiz_mulq15:                    # a0 = (a0 * a1) >> 15, unsigned floor
    bgeu    a0, a1, 1f
    mv      t0, a0
    mv      a0, a1
    mv      a1, t0
1:
    mv      t0, a0
    li      a0, 0
    beqz    a1, 4f
2:
    andi    t1, a1, 1
    beqz    t1, 3f
    add     a0, a0, t0
3:
    slli    t0, t0, 1
    srli    a1, a1, 1
    bnez    a1, 2b
4:
    srli    a0, a0, 15
    ret
    .size quiz_mulq15, .-quiz_mulq15

    .globl quiz_sinq
    .type quiz_sinq, @function
quiz_sinq:                      # a0 = P(x / Q) in Q15, x in 0..1024 (inlined multiplies)
    slli    t3, a0, 5           # t3 = u = x << 5

    # u2 = (u * u) >> 15 (2 bits per iteration)
    mv      t0, t3
    mv      t1, t3
    li      t4, 0
    beqz    t1, 2f
1:
    andi    t2, t1, 1
    beqz    t2, 11f
    add     t4, t4, t0
11:
    slli    t0, t0, 1
    andi    t2, t1, 2
    beqz    t2, 12f
    add     t4, t4, t0
12:
    slli    t0, t0, 1
    srli    t1, t1, 2
    bnez    t1, 1b
2:
    srli    t4, t4, 15          # t4 = u2

    # prod1 = (C * u2) >> 15, C = 2269
    li      t0, 2269
    mv      t1, t4
    li      a0, 0
    beqz    t1, 4f
3:
    andi    t2, t1, 1
    beqz    t2, 31f
    add     a0, a0, t0
31:
    slli    t0, t0, 1
    andi    t2, t1, 2
    beqz    t2, 32f
    add     a0, a0, t0
32:
    slli    t0, t0, 1
    srli    t1, t1, 2
    bnez    t1, 3b
4:
    srli    a0, a0, 15
    li      t0, 20922           # B = 20922
    sub     t1, t0, a0          # t1 = t = B - ((C * u2) >> 15)

    # prod2 = (u2 * t) >> 15
    mv      t0, t4
    li      a0, 0
    beqz    t1, 6f
5:
    andi    t2, t1, 1
    beqz    t2, 51f
    add     a0, a0, t0
51:
    slli    t0, t0, 1
    andi    t2, t1, 2
    beqz    t2, 52f
    add     a0, a0, t0
52:
    slli    t0, t0, 1
    srli    t1, t1, 2
    bnez    t1, 5b
6:
    srli    a0, a0, 15
    li      t0, 51421           # A = 51421
    sub     t1, t0, a0          # t1 = t = A - ((u2 * t) >> 15)

    # p = (u * t) >> 15
    mv      t0, t3
    li      a0, 0
    beqz    t1, 8f
7:
    andi    t2, t1, 1
    beqz    t2, 71f
    add     a0, a0, t0
71:
    slli    t0, t0, 1
    andi    t2, t1, 2
    beqz    t2, 72f
    add     a0, a0, t0
72:
    slli    t0, t0, 1
    srli    t1, t1, 2
    bnez    t1, 7b
8:
    srli    a0, a0, 15
    ret
    .size quiz_sinq, .-quiz_sinq