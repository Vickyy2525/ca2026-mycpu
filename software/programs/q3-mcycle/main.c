// SPDX-License-Identifier: MIT
// T4 Q3: loop that reads mcycle with csrr each iteration (serialization).
// Class privileged: uses mcountinhibit around the measured region.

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
#define N 128

static volatile uint32_t sink;

static uint32_t work(void)
{
    uint32_t last = 0;
    uint32_t sum = 0;
    for (int i = 0; i < N; i++) {
        uint32_t cyc;
        __asm__ volatile(ZICSR_ON "csrr %0, mcycle" ZICSR_OFF : "=r"(cyc));
        sum += cyc - last;
        last = cyc;
        sink = sum;
    }
    return sum;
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
    c[5] = CSRR(mhpmcounter6);
    c[6] = CSRR(mhpmcounter7);
    c[7] = CSRR(mhpmcounter8);
    c[8] = CSRR(mhpmcounter9);
    c[9] = CSRR(mhpmcounter10);

    printf("q3-mcycle: delta_sum %u N %d\n", (unsigned) result, N);
    printf("q3-mcycle: mcycle %u\n", (unsigned) c[0]);
    printf("q3-mcycle: minstret %u\n", (unsigned) c[1]);
    printf("q3-mcycle: LoadUseStall %u\n", (unsigned) c[5]);
    printf("q3-mcycle: FlushBubble %u\n", (unsigned) c[6]);
    printf("q3-mcycle: Other %u\n", (unsigned) c[9]);
    printf("q3-mcycle: cpi %u/%u\n", (unsigned) c[0], (unsigned) c[1]);
    printf("q3-mcycle: other_per_csrr_approx %u\n",
           (unsigned) (c[9] / (N > 0 ? N : 1)));

    CSRW(mcountinhibit, 0);
    return 0;
}
