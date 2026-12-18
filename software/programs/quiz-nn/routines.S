// SPDX-License-Identifier: MIT
// quiz-nn: write the routines of Problem E of the quiz here, in RV32I assembly.
// The contracts are in quiz-nn.h; the checks in main.c say what each routine
// must compute, and `make -C <task> quiz` prints what it costs.
//
// Rules: base RV32I only (no M, no CSR, no ecall: scripts/quiz-check.py reads this
// object file); a0 and a1 carry the arguments and the results; s0 to s11 and sp
// must come back as they were; a routine may call another one of this file.
// quiz_states (the array of states) is defined by main.c: use
// lui/addi with %hi(quiz_states) and %lo(quiz_states). The tables of the network
// come in through the pointer in a1 of quiz_net.
// Every routine below returns zeros, so every check fails until you replace it.

    .text

    .globl quiz_rank
    .type quiz_rank, @function
quiz_rank:                      # a0 = p * 1197 + o, p = a0, o = a1
    # 1197 = 9 * 133 = (8+1) * (128+4+1)
    slli    t0, a0, 3           # 8p
    add     t0, t0, a0          # 9p
    slli    t1, t0, 7           # 1152p
    slli    t2, t0, 2           # 36p
    add     t0, t0, t2          # 45p
    add     t0, t0, t1          # 1197p
    add     a0, t0, a1          # 1197p + o
    ret
    .size quiz_rank, .-quiz_rank

    .globl quiz_slot
    .type quiz_slot, @function
quiz_slot:                      # a0 = quiz_states + 130 * i, i = a0
    lui     t0, %hi(quiz_states)
    addi    t0, t0, %lo(quiz_states)
    slli    t1, a0, 7
    slli    t2, a0, 1
    add     t1, t1, t2
    add     a0, t0, t1
    ret
    .size quiz_slot, .-quiz_slot

    .globl quiz_state_copy
    .type quiz_state_copy, @function
quiz_state_copy:                # 130 bytes, fully unrolled, zero loop branches
    lui     t0, %hi(quiz_states)
    addi    t0, t0, %lo(quiz_states)
    slli    t1, a0, 7
    slli    t2, a0, 1
    add     t1, t1, t2
    add     a0, t0, t1          # dst ptr
    slli    t1, a1, 7
    slli    t2, a1, 1
    add     t1, t1, t2
    add     a1, t0, t1          # src ptr

    # bytes 0..31
    lw      t0, 0(a1);  lw t1, 4(a1);  lw t2, 8(a1);  lw t3, 12(a1)
    lw      t4, 16(a1); lw t5, 20(a1); lw t6, 24(a1); lw a2, 28(a1)
    sw      t0, 0(a0);  sw t1, 4(a0);  sw t2, 8(a0);  sw t3, 12(a0)
    sw      t4, 16(a0); sw t5, 20(a0); sw t6, 24(a0); sw a2, 28(a0)

    # bytes 32..63
    lw      t0, 32(a1); lw t1, 36(a1); lw t2, 40(a1); lw t3, 44(a1)
    lw      t4, 48(a1); lw t5, 52(a1); lw t6, 56(a1); lw a2, 60(a1)
    sw      t0, 32(a0); sw t1, 36(a0); sw t2, 40(a0); sw t3, 44(a0)
    sw      t4, 48(a0); sw t5, 52(a0); sw t6, 56(a0); sw a2, 60(a0)

    # bytes 64..95
    lw      t0, 64(a1); lw t1, 68(a1); lw t2, 72(a1); lw t3, 76(a1)
    lw      t4, 80(a1); lw t5, 84(a1); lw t6, 88(a1); lw a2, 92(a1)
    sw      t0, 64(a0); sw t1, 68(a0); sw t2, 72(a0); sw t3, 76(a0)
    sw      t4, 80(a0); sw t5, 84(a0); sw t6, 88(a0); sw a2, 92(a0)

    # bytes 96..127
    lw      t0, 96(a1);  lw t1, 100(a1); lw t2, 104(a1); lw t3, 108(a1)
    lw      t4, 112(a1); lw t5, 116(a1); lw t6, 120(a1); lw a2, 124(a1)
    sw      t0, 96(a0);  sw t1, 100(a0); sw t2, 104(a0); sw t3, 108(a0)
    sw      t4, 112(a0); sw t5, 116(a0); sw t6, 120(a0); sw a2, 124(a0)

    # remaining 2 bytes (128..129)
    lhu     t0, 128(a1)
    sh      t0, 128(a0)
    ret
    .size quiz_state_copy, .-quiz_state_copy

    .globl quiz_mul16
    .type quiz_mul16, @function
quiz_mul16:                     # a0 = a * b mod 2^32, b in [-4096, 4096] (4x unrolled)
    mv      t2, a1
    bgez    a1, 1f
    neg     a1, a1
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
    slli    t3, t0, 1
    add     a0, a0, t3
22:
    andi    t1, a1, 4
    beqz    t1, 23f
    slli    t3, t0, 2
    add     a0, a0, t3
23:
    andi    t1, a1, 8
    beqz    t1, 24f
    slli    t3, t0, 3
    add     a0, a0, t3
24:
    slli    t0, t0, 4
    srli    a1, a1, 4
    bnez    a1, 2b
4:
    bgez    t2, 5f
    neg     a0, a0
5:
    ret
    .size quiz_mul16, .-quiz_mul16

    .globl quiz_net
    .type quiz_net, @function
quiz_net:                       # a0 = sine of u in Q4.12, u = a0, tables at a1 (inlined mul)
    addi    sp, sp, -16
    sw      s0, 12(sp)
    sw      s1, 8(sp)
    sw      s2, 4(sp)
    sw      s3, 0(sp)

    mv      s0, a0              # u
    mv      s1, a1              # p base
    lh      t0, 48(s1)          # B2
    slli    s2, t0, 12          # acc = B2 * 4096
    addi    s3, s1, 16          # end pointer for W[0..7]

1:
    # 1) prod = W[j] * u (u >= 0)
    lh      t0, 0(s1)           # W[j]
    mv      t1, s0              # u
    li      a0, 0
    beqz    t1, 2f
11:
    andi    t2, t1, 1
    beqz    t2, 12f
    add     a0, a0, t0
12:
    andi    t2, t1, 2
    beqz    t2, 13f
    slli    t5, t0, 1
    add     a0, a0, t5
13:
    andi    t2, t1, 4
    beqz    t2, 14f
    slli    t5, t0, 2
    add     a0, a0, t5
14:
    andi    t2, t1, 8
    beqz    t2, 15f
    slli    t5, t0, 3
    add     a0, a0, t5
15:
    slli    t0, t0, 4
    srli    t1, t1, 4
    bnez    t1, 11b
2:
    srai    a0, a0, 12
    lh      t2, 16(s1)          # B[j]
    add     t0, a0, t2          # z

    # 2) ref_act(z)
    li      t1, 16384
    add     t0, t0, t1          # t = z + 16384
    bgez    t0, 21f
    li      t0, 0
21:
    li      t1, 32767
    ble     t0, t1, 22f
    mv      t0, t1
22:
    srli    t1, t0, 10          # i = t >> 10
    andi    t3, t0, 1023        # f = t & 1023 (>= 0)

    slli    t1, t1, 1
    add     t1, a1, t1          # p + 2*i
    lh      t4, 50(t1)          # tab[i]
    lh      t2, 52(t1)          # tab[i+1]
    sub     t0, t2, t4          # diff = tab[i+1] - tab[i]

    # prod = diff * f (f >= 0)
    li      a0, 0
    beqz    t3, 3f
31:
    andi    t2, t3, 1
    beqz    t2, 32f
    add     a0, a0, t0
32:
    andi    t2, t3, 2
    beqz    t2, 33f
    slli    t5, t0, 1
    add     a0, a0, t5
33:
    andi    t2, t3, 4
    beqz    t2, 34f
    slli    t5, t0, 2
    add     a0, a0, t5
34:
    andi    t2, t3, 8
    beqz    t2, 35f
    slli    t5, t0, 3
    add     a0, a0, t5
35:
    slli    t0, t0, 4
    srli    t3, t3, 4
    bnez    t3, 31b
3:
    srai    a0, a0, 10
    add     t3, t4, a0          # act (>= 0 since TAB >= -4093? wait: TAB can be negative!)

    # 3) prod = V[j] * act (act can be negative, so handle sign of act)
    lh      t0, 32(s1)          # V[j]
    mv      t4, t3              # save sign of act
    bgez    t3, 40f
    neg     t3, t3
40:
    li      a0, 0
    beqz    t3, 4f
41:
    andi    t2, t3, 1
    beqz    t2, 42f
    add     a0, a0, t0
42:
    andi    t2, t3, 2
    beqz    t2, 43f
    slli    t5, t0, 1
    add     a0, a0, t5
43:
    andi    t2, t3, 4
    beqz    t2, 44f
    slli    t5, t0, 2
    add     a0, a0, t5
44:
    andi    t2, t3, 8
    beqz    t2, 45f
    slli    t5, t0, 3
    add     a0, a0, t5
45:
    slli    t0, t0, 4
    srli    t3, t3, 4
    bnez    t3, 41b
4:
    bgez    t4, 46f
    neg     a0, a0
46:
    add     s2, s2, a0          # acc += V[j] * act

    addi    s1, s1, 2
    bne     s1, s3, 1b

    srai    a0, s2, 12

    lw      s3, 0(sp)
    lw      s2, 4(sp)
    lw      s1, 8(sp)
    lw      s0, 12(sp)
    addi    sp, sp, 16
    ret
    .size quiz_net, .-quiz_net

    .globl quiz_dfs
    .type quiz_dfs, @function
quiz_dfs:                       # a0 = sum over m = n..0 of (x ^ m), n = a0, x = a1
    beqz    a0, 1f
    addi    sp, sp, -16
    sw      ra, 12(sp)
    xor     t0, a1, a0
    sw      t0, 8(sp)
    addi    a0, a0, -1
    call    quiz_dfs
    lw      t0, 8(sp)
    add     a0, a0, t0
    lw      ra, 12(sp)
    addi    sp, sp, 16
    ret
1:
    mv      a0, a1
    ret
    .size quiz_dfs, .-quiz_dfs