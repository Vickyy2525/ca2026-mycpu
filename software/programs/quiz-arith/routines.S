// SPDX-License-Identifier: MIT
// quiz-arith: write the routines of Problem C of the quiz here, in RV32I
// assembly. The contracts are in quiz-arith.h; the checks in main.c say what each
// routine must compute, and `make -C <task> quiz` prints what it costs.
//
// Rules: base RV32I only (no M, no CSR, no ecall: scripts/quiz-check.py reads this
// object file); a0 and a1 carry the arguments and the results; s0 to s11 and sp
// must come back as they were; a routine may call another one of this file.
// Every routine below returns zeros, so every check fails until you replace it.

    .text

    .globl quiz_mulu
    .type quiz_mulu, @function
quiz_mulu:                      # a0 = a * b mod 2^32 (4x unrolled, skip slli on 0)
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
    ret
    .size quiz_mulu, .-quiz_mulu

    .globl quiz_qmul15
    .type quiz_qmul15, @function
quiz_qmul15:                    # a0 = round((a * b) / 2^15), tie away from zero (4x unrolled)
    xor     t2, a0, a1
    bgez    a0, 1f
    neg     a0, a0
1:
    bgez    a1, 2f
    neg     a1, a1
2:
    bgeu    a0, a1, 3f
    mv      t0, a0
    mv      a0, a1
    mv      a1, t0
3:
    mv      t0, a0
    li      a0, 0
    beqz    a1, 5f
4:
    andi    t1, a1, 1
    beqz    t1, 41f
    add     a0, a0, t0
41:
    andi    t1, a1, 2
    beqz    t1, 42f
    slli    t3, t0, 1
    add     a0, a0, t3
42:
    andi    t1, a1, 4
    beqz    t1, 43f
    slli    t3, t0, 2
    add     a0, a0, t3
43:
    andi    t1, a1, 8
    beqz    t1, 44f
    slli    t3, t0, 3
    add     a0, a0, t3
44:
    slli    t0, t0, 4
    srli    a1, a1, 4
    bnez    a1, 4b
5:
    li      t1, 0x4000
    add     a0, a0, t1
    srli    a0, a0, 15
    bgez    t2, 6f
    neg     a0, a0
6:
    ret
    .size quiz_qmul15, .-quiz_qmul15

# Internal leaf CLZ helper: a0 (nonzero) -> clz in a0, returns to t6; clobbers t0, t1, t2
.Lclz_t6:
    lui     t2, %hi(.Lclz8_tab)
    srli    t1, a0, 16
    beqz    t1, 2f
    srli    t0, t1, 8
    beqz    t0, 1f
    add     t2, t2, t0
    lbu     a0, %lo(.Lclz8_tab)(t2)
    jr      t6
1:
    add     t2, t2, t1
    lbu     a0, %lo(.Lclz8_tab)(t2)
    addi    a0, a0, 8
    jr      t6
2:
    srli    t0, a0, 8
    beqz    t0, 3f
    add     t2, t2, t0
    lbu     a0, %lo(.Lclz8_tab)(t2)
    addi    a0, a0, 16
    jr      t6
3:
    add     t2, t2, a0
    lbu     a0, %lo(.Lclz8_tab)(t2)
    addi    a0, a0, 24
    jr      t6

    .globl quiz_udivmod
    .type quiz_udivmod, @function
quiz_udivmod:                   # a0 = n / d, a1 = n % d (unsigned, d != 0)
    bgeu    a0, a1, 1f
    mv      a1, a0              # n < d -> q = 0, r = n
    li      a0, 0
    ret
1:
    mv      t3, a0              # n (nonzero since n >= d > 0)
    mv      t4, a1              # d
    jal     t6, .Lclz_t6
    mv      t5, a0              # clz(n)
    mv      a0, t4
    jal     t6, .Lclz_t6        # clz(d)
    sub     t2, a0, t5          # shift = clz(d) - clz(n) >= 0
    sll     t0, t4, t2          # d << shift
    li      t1, 1
    sll     t1, t1, t2          # bit = 1 << shift
    mv      a1, t3              # rem = n
    li      a0, 0               # q = 0
4:
    bltu    a1, t0, 5f
    sub     a1, a1, t0
    or      a0, a0, t1
5:
    srli    t0, t0, 1
    srli    t1, t1, 1
    beqz    t1, 7f
    bltu    a1, t0, 6f
    sub     a1, a1, t0
    or      a0, a0, t1
6:
    srli    t0, t0, 1
    srli    t1, t1, 1
    bnez    t1, 4b
7:
    ret
    .size quiz_udivmod, .-quiz_udivmod

    .globl quiz_isqrt
    .type quiz_isqrt, @function
quiz_isqrt:                     # a0 = floor(sqrt(x)), a1 = x - a0 * a0
    bnez    a0, 1f
    li      a1, 0
    ret
1:
    mv      t3, a0              # x (nonzero)
    jal     t6, .Lclz_t6        # clz(x)
    li      t2, 31
    sub     t2, t2, a0
    andi    t2, t2, -2          # even bit position <= msb(x)
    li      t0, 1
    sll     t0, t0, t2          # bit = 1 << ((31 - clz(x)) & ~1)
    mv      a1, t3              # rem = x
    li      a0, 0               # root = 0
2:
    add     t1, a0, t0
    srli    a0, a0, 1
    bltu    a1, t1, 3f
    sub     a1, a1, t1
    add     a0, a0, t0
3:
    srli    t0, t0, 2
    beqz    t0, 5f
    add     t1, a0, t0
    srli    a0, a0, 1
    bltu    a1, t1, 4f
    sub     a1, a1, t1
    add     a0, a0, t0
4:
    srli    t0, t0, 2
    bnez    t0, 2b
5:
    ret
    .size quiz_isqrt, .-quiz_isqrt

    .globl quiz_smin
    .type quiz_smin, @function
quiz_smin:                      # a0 = min(a0, a1) signed
    blt     a0, a1, 1f
    mv      a0, a1
1:
    ret
    .size quiz_smin, .-quiz_smin

    .globl quiz_clz5
    .type quiz_clz5, @function
quiz_clz5:                      # a0 = leading zeros of a0 (a0 != 0), 8-bit LUT
    lui     t2, %hi(.Lclz8_tab)
    srli    t1, a0, 16
    beqz    t1, 2f
    srli    t0, t1, 8
    beqz    t0, 1f
    add     t2, t2, t0
    lbu     a0, %lo(.Lclz8_tab)(t2)
    ret
1:
    add     t2, t2, t1
    lbu     a0, %lo(.Lclz8_tab)(t2)
    addi    a0, a0, 8
    ret
2:
    srli    t0, a0, 8
    beqz    t0, 3f
    add     t2, t2, t0
    lbu     a0, %lo(.Lclz8_tab)(t2)
    addi    a0, a0, 16
    ret
3:
    add     t2, t2, a0
    lbu     a0, %lo(.Lclz8_tab)(t2)
    addi    a0, a0, 24
    ret
    .size quiz_clz5, .-quiz_clz5

    .section .rodata
.Lclz8_tab:
    .byte   8, 7
    .fill   2, 1, 6
    .fill   4, 1, 5
    .fill   8, 1, 4
    .fill   16, 1, 3
    .fill   32, 1, 2
    .fill   64, 1, 1
    .fill   128, 1, 0
