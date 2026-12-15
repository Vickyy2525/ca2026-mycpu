// SPDX-License-Identifier: MIT
// quiz-enc: write the instruction builders of Problem A of the quiz here, in RV32I
// assembly. The contracts are in quiz-enc.h; the checks in main.c say what each
// routine must return, and `make -C <task> quiz` prints what it costs.
//
// Rules: base RV32I only (no M, no CSR, no ecall: scripts/quiz-check.py reads this
// object file); the arguments are in a0, a1, ... and the word comes back in a0; s0 to
// s11 and sp must come back as they were; a routine may call another one of this file.
// Every routine below returns zero, so every check fails until you replace it.

    .text

    .globl quiz_mk_i
    .type quiz_mk_i, @function
quiz_mk_i:                      # a0 = opcode, a1 = funct3, a2 = rd, a3 = rs1, a4 = imm
    slli    a1, a1, 12
    slli    a2, a2, 7
    slli    a3, a3, 15
    slli    a4, a4, 20
    or      a0, a0, a1
    or      a2, a2, a3
    or      a0, a0, a4
    or      a0, a0, a2
    ret
    .size quiz_mk_i, .-quiz_mk_i

    .globl quiz_mk_s
    .type quiz_mk_s, @function
quiz_mk_s:                      # a0 = funct3, a1 = rs1, a2 = rs2, a3 = imm
    slli    a0, a0, 12
    ori     a0, a0, 0x23
    slli    a1, a1, 15
    slli    a2, a2, 20
    slli    t0, a3, 27
    srli    t0, t0, 20
    srli    t1, a3, 5
    slli    t1, t1, 25
    or      a0, a0, a1
    or      a2, a2, t0
    or      a0, a0, t1
    or      a0, a0, a2
    ret
    .size quiz_mk_s, .-quiz_mk_s

    .globl quiz_mk_b
    .type quiz_mk_b, @function
quiz_mk_b:                      # a0 = funct3, a1 = rs1, a2 = rs2, a3 = off
    slli    a0, a0, 12
    ori     a0, a0, 0x63
    slli    a1, a1, 15
    slli    a2, a2, 20
    or      a0, a0, a1
    or      a0, a0, a2
    andi    t0, a3, 0x1e        # off[4:1] -> w[11:8]
    slli    t0, t0, 7
    slli    t1, a3, 21          # off[10:5] -> w[30:25]
    srli    t1, t1, 26
    slli    t1, t1, 25
    or      t0, t0, t1
    slli    t2, a3, 20          # off[11] -> w[7]
    srli    t2, t2, 31
    slli    t2, t2, 7
    srli    t3, a3, 12          # off[12] -> w[31]
    slli    t3, t3, 31
    or      t2, t2, t3
    or      a0, a0, t0
    or      a0, a0, t2
    ret
    .size quiz_mk_b, .-quiz_mk_b

    .globl quiz_mk_j
    .type quiz_mk_j, @function
quiz_mk_j:                      # a0 = rd, a1 = off
    slli    a0, a0, 7
    ori     a0, a0, 0x6f
    lui     t0, 0xff            # 0x000ff000
    and     t0, a1, t0          # w[19:12] = off[19:12]
    or      a0, a0, t0
    srli    t1, a1, 11
    andi    t1, t1, 1
    slli    t1, t1, 20          # w[20] = off[11]
    or      a0, a0, t1
    slli    t2, a1, 21
    srli    t2, t2, 22
    slli    t2, t2, 21          # w[30:21] = off[10:1]
    or      a0, a0, t2
    srli    t3, a1, 20
    slli    t3, t3, 31          # w[31] = off[20]
    or      a0, a0, t3
    ret
    .size quiz_mk_j, .-quiz_mk_j

    .globl quiz_mk_u
    .type quiz_mk_u, @function
quiz_mk_u:                      # a0 = opcode, a1 = rd, a2 = imm20
    slli    a1, a1, 7
    slli    a2, a2, 12
    or      a0, a0, a1
    or      a0, a0, a2
    ret
    .size quiz_mk_u, .-quiz_mk_u