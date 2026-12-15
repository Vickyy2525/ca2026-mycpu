// SPDX-License-Identifier: MIT
// T3 Q3: short loop with divisions + branches, measured like perf with
// mcountinhibit. Runs the same work twice: (A) freeze immediately after work,
// (B) freeze after a few extra instructions, to show the boundary move.
//
// Class privileged: machine-mode counters, MyCPU with Zicsr only.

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
#define N 32

static volatile uint32_t sink;
static volatile uint32_t rem_div = 7;

// Counted loop: one rem per iteration + a taken backward branch each trip
// except the last, plus an if-branch on odd values.
static uint32_t work(void)
{
    uint32_t acc = 1;
    uint32_t d = rem_div;

    for (int i = 1; i <= N; i++) {
        acc += (uint32_t) (1000 + i) % d;
        if (acc & 1)
            acc ^= (uint32_t) i;
        else
            acc += (uint32_t) i;
    }
    return acc;
}

static void arm_and_zero(void)
{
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
}

static void read_counters(uint32_t *c)
{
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
}

static void print_run(const char *tag, uint32_t result, const uint32_t *c)
{
    uint32_t partition = c[2] + c[5] + c[6] + c[7] + c[8] + c[9];

    printf("%s: work %08x\n", tag, (unsigned) result);
    printf("%s: mcycle %u minstret %u\n", tag, (unsigned) c[0],
           (unsigned) c[1]);
    printf("%s: e1 %u e2 %u e3 %u e4 %u e5 %u e6 %u e7 %u e8 %u\n", tag,
           (unsigned) c[2], (unsigned) c[3], (unsigned) c[4], (unsigned) c[5],
           (unsigned) c[6], (unsigned) c[7], (unsigned) c[8], (unsigned) c[9]);
    printf("%s: cycles-instret %u partition %u %s\n", tag,
           (unsigned) (c[0] - c[1]), (unsigned) partition,
           (c[0] - c[1] == partition) ? "OK" : "BAD");
}

int main(void)
{
    uint32_t c_a[10], c_b[10];
    uint32_t ra, rb;

    // --- A: freeze immediately after work() returns ---
    arm_and_zero();
    CSRW(mcountinhibit, 0);
    ra = work();
    CSRW(mcountinhibit, INHIBIT_ALL);
    read_counters(c_a);

    // --- B: same work, then three extra instructions before freeze ---
    arm_and_zero();
    CSRW(mcountinhibit, 0);
    rb = work();
    sink = rb;     // 1: store
    sink ^= 0x1u;  // 2: load/xor (volatile)
    sink += 1u;    // 3: add
    CSRW(mcountinhibit, INHIBIT_ALL);
    read_counters(c_b);

    print_run("A", ra, c_a);
    print_run("B", rb, c_b);
    printf("delta B-A: mcycle %d minstret %d e1 %d e2 %d\n",
           (int) c_b[0] - (int) c_a[0], (int) c_b[1] - (int) c_a[1],
           (int) c_b[2] - (int) c_a[2], (int) c_b[3] - (int) c_a[3]);

    CSRW(mcountinhibit, 0);
    return (ra == rb && (c_a[0] - c_a[1] ==
                         c_a[2] + c_a[5] + c_a[6] + c_a[7] + c_a[8] + c_a[9]))
               ? 0
               : 1;
}
