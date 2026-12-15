// SPDX-License-Identifier: MIT
// T4 Q2: SEQUENCE load-nop-nop-use in a measured loop (Stall / Forward /
// EarlyBranch). Class user: no traps required; HPM/counters need Zicsr (built
// with rv32im_zicsr).

#include <mmio.h>
#include <stdint.h>
#include <stdio.h>

#define ZICSR_ON ".option push\n.option arch, +zicsr\n"
#define ZICSR_OFF "\n.option pop"

#define CSRR(csr)                                                         \
    ({                                                                    \
        uint32_t v_;                                                      \
        __asm__ volatile(ZICSR_ON "csrr %0, " #csr ZICSR_OFF : "=r"(v_)); \
        v_;                                                               \
    })
#define CSRW(csr, v) \
    __asm__ volatile(ZICSR_ON "csrw " #csr ", %0" ZICSR_OFF : : "r"(v))

#define INHIBIT_ALL 0x7fdu

static volatile uint32_t cell = 9;
static volatile uint32_t sink;

#define N 256

static uint32_t work(void)
{
    uint32_t acc = 0;
    for (int i = 0; i < N; i++) {
        uint32_t a1, s0;
        __asm__ volatile(
            "lw   %0, 0(%2)\n"
            "nop\n"
            "nop\n"
            "add  %1, %0, %3\n"
            : "=&r"(a1), "=&r"(s0)
            : "r"(&cell), "r"(7)
            :);
        acc += s0;
        sink = acc;
    }
    return acc;
}

int main(void)
{
    uint32_t c[10];

    CSRW(mcountinhibit, INHIBIT_ALL);
    CSRW(mhpmevent3, HPM_EVENT_DIVIDER_BUSY);
    CSRW(mhpmevent4, HPM_EVENT_TAKEN_BRANCH);
    CSRW(mhpmevent5, HPM_EVENT_TRAP_TAKEN);
    CSRW(mhpmevent6, HPM_EVENT_LOAD_USE_STALL);
    CSRW(mhpmevent7, HPM_EVENT_FLUSH_BUBBLE);
    CSRW(mhpmevent8, HPM_EVENT_INSTRUCTION_WAIT);
    CSRW(mhpmevent9, HPM_EVENT_DATA_WAIT);
    CSRW(mhpmevent10, HPM_EVENT_OTHER);
    CSRW(mcycle, 0);
    CSRW(minstret, 0);
    CSRW(mhpmcounter3, 0);
    CSRW(mhpmcounter4, 0);
    CSRW(mhpmcounter5, 0);
    CSRW(mhpmcounter6, 0);
    CSRW(mhpmcounter7, 0);
    CSRW(mhpmcounter8, 0);
    CSRW(mhpmcounter9, 0);
    CSRW(mhpmcounter10, 0);
    CSRW(mcountinhibit, 0);

    uint32_t result = work();

    CSRW(mcountinhibit, INHIBIT_ALL);
    c[0] = CSRR(mcycle);
    c[1] = CSRR(minstret);
    c[2] = CSRR(mhpmcounter3);
    c[3] = CSRR(mhpmcounter4);
    c[4] = CSRR(mhpmcounter5);
    c[5] = CSRR(mhpmcounter6);  // load-use stall
    c[6] = CSRR(mhpmcounter7);
    c[7] = CSRR(mhpmcounter8);
    c[8] = CSRR(mhpmcounter9);
    c[9] = CSRR(mhpmcounter10);

    printf("q2-lnnu: result %u N %d\n", (unsigned) result, N);
    printf("q2-lnnu: mcycle %u\n", (unsigned) c[0]);
    printf("q2-lnnu: minstret %u\n", (unsigned) c[1]);
    printf("q2-lnnu: LoadUseStall %u\n", (unsigned) c[5]);
    printf("q2-lnnu: FlushBubble %u\n", (unsigned) c[6]);
    printf("q2-lnnu: DataWait %u\n", (unsigned) c[8]);
    printf("q2-lnnu: Other %u\n", (unsigned) c[9]);
    printf("q2-lnnu: stall_per_iter %u\n", (unsigned) (c[5] / N));

    CSRW(mcountinhibit, 0);
    return 0;
}
