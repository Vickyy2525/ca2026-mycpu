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
    andi    a0, a0, 0x7ff       # p = angle & 0x7ff (1 insn instead of slli+srli)
    li      t0, 1024
    bleu    a0, t0, 1f
    slli    t0, t0, 1           # t0 = 2048
    sub     a0, t0, a0          # r = 2048 - p
1:
    ret
    .size quiz_fold, .-quiz_fold

    .globl quiz_mulq15
    .type quiz_mulq15, @function
quiz_mulq15:                    # a0 = (a0 * a1) >> 15, unsigned floor (4x unrolled, skip slli on 0)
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
    beqz    t1, 21f
    add     a0, a0, t0
21:
    andi    t1, a1, 2
    beqz    t1, 22f
    slli    t2, t0, 1
    add     a0, a0, t2
22:
    andi    t1, a1, 4
    beqz    t1, 23f
    slli    t2, t0, 2
    add     a0, a0, t2
23:
    andi    t1, a1, 8
    beqz    t1, 24f
    slli    t2, t0, 3
    add     a0, a0, t2
24:
    slli    t0, t0, 4
    srli    a1, a1, 4
    bnez    a1, 2b
4:
    srli    a0, a0, 15
    ret
    .size quiz_mulq15, .-quiz_mulq15

    .globl quiz_sinq
    .type quiz_sinq, @function
quiz_sinq:                      # a0 = P(x / Q) in Q15, x in 0..1024 (u = x << 5)
    beqz    a0, 9f
    mv      t3, a0              # t3 = x (0..1024, only 11 bits)

    # 1) u2 = (u * u) >> 15 == (x * x) >> 5
    mv      t0, t3
    mv      t1, t3
    li      t4, 0
1:
    andi    t2, t1, 1
    beqz    t2, 11f
    add     t4, t4, t0
11:
    andi    t2, t1, 2
    beqz    t2, 12f
    slli    t5, t0, 1
    add     t4, t4, t5
12:
    andi    t2, t1, 4
    beqz    t2, 13f
    slli    t5, t0, 2
    add     t4, t4, t5
13:
    andi    t2, t1, 8
    beqz    t2, 14f
    slli    t5, t0, 3
    add     t4, t4, t5
14:
    slli    t0, t0, 4
    srli    t1, t1, 4
    bnez    t1, 1b
    srli    t4, t4, 5           # t4 = u2

    # 2) prod1 = (2269 * u2) >> 15; 2269 = 2048 + 256 - 32 - 3
    slli    t0, t4, 1           # 2*u2
    add     t0, t0, t4          # 3*u2
    slli    t1, t4, 5           # 32*u2
    add     t0, t0, t1          # 35*u2
    slli    t1, t4, 11          # 2048*u2
    slli    t2, t4, 8           # 256*u2
    add     t1, t1, t2          # 2304*u2
    sub     a0, t1, t0          # 2269*u2
    srli    a0, a0, 15
    li      t0, 20922           # B = 20922
    sub     t1, t0, a0          # t1 = B - ((C * u2) >> 15)

    # 3) prod2 = (u2 * t1) >> 15 (smaller operand drives the loop)
    mv      t0, t4
    bgeu    t0, t1, 30f
    mv      t2, t0
    mv      t0, t1
    mv      t1, t2
30:
    li      a0, 0
    beqz    t1, 4f
3:
    andi    t2, t1, 1
    beqz    t2, 31f
    add     a0, a0, t0
31:
    andi    t2, t1, 2
    beqz    t2, 32f
    slli    t5, t0, 1
    add     a0, a0, t5
32:
    andi    t2, t1, 4
    beqz    t2, 33f
    slli    t5, t0, 2
    add     a0, a0, t5
33:
    andi    t2, t1, 8
    beqz    t2, 34f
    slli    t5, t0, 3
    add     a0, a0, t5
34:
    slli    t0, t0, 4
    srli    t1, t1, 4
    bnez    t1, 3b
4:
    srli    a0, a0, 15
    li      t0, 51421           # A = 51421
    sub     t0, t0, a0          # t0 = A - ((u2 * t) >> 15)

    # 4) p = (u * t) >> 15 == (x * t) >> 10
    mv      t1, t3
    li      a0, 0
5:
    andi    t2, t1, 1
    beqz    t2, 51f
    add     a0, a0, t0
51:
    andi    t2, t1, 2
    beqz    t2, 52f
    slli    t5, t0, 1
    add     a0, a0, t5
52:
    andi    t2, t1, 4
    beqz    t2, 53f
    slli    t5, t0, 2
    add     a0, a0, t5
53:
    andi    t2, t1, 8
    beqz    t2, 54f
    slli    t5, t0, 3
    add     a0, a0, t5
54:
    slli    t0, t0, 4
    srli    t1, t1, 4
    bnez    t1, 5b
    srli    a0, a0, 10
9:
    ret
    .size quiz_sinq, .-quiz_sinq
