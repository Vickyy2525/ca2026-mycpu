// SPDX-License-Identifier: MIT
// T5 Q3: compare stores to SimCtrl::PUTC (0x10001004) vs stores to RAM.
// Class privileged: uses mcountinhibit around the measured regions.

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

static volatile uint32_t ram_cell;

static void measure_putc(void)
{
    for (int i = 0; i < N; i++)
        mmio_write32(SIMCTRL_BASE + SIMCTRL_PUTC, (uint32_t) ('A' + (i & 15)));
}

static void measure_ram(void)
{
    for (int i = 0; i < N; i++)
        ram_cell = (uint32_t) i;
}

static void setup_hpm(void)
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
    CSRW(mcountinhibit, 0);
}

static void report(const char *tag)
{
    uint32_t cyc = CSRR(mcycle);
    uint32_t iret = CSRR(minstret);
    uint32_t h1 = CSRR(mhpmcounter3);
    uint32_t h2 = CSRR(mhpmcounter4);
    uint32_t h3 = CSRR(mhpmcounter5);
    uint32_t h4 = CSRR(mhpmcounter6);
    uint32_t h5 = CSRR(mhpmcounter7);
    uint32_t h6 = CSRR(mhpmcounter8);
    uint32_t h7 = CSRR(mhpmcounter9);
    uint32_t h8 = CSRR(mhpmcounter10);

    CSRW(mcountinhibit, INHIBIT_ALL);
    printf("q3-putc: %s N %d\n", tag, N);
    printf("q3-putc: mcycle %u minstret %u cpi_x1000 %u\n", (unsigned) cyc,
           (unsigned) iret, (unsigned) ((cyc * 1000u) / (iret ? iret : 1u)));
    printf(
        "q3-putc: hpm1 %u hpm2 %u hpm3 %u hpm4 %u hpm5 %u hpm6 %u hpm7 %u hpm8 "
        "%u\n",
        (unsigned) h1, (unsigned) h2, (unsigned) h3, (unsigned) h4,
        (unsigned) h5, (unsigned) h6, (unsigned) h7, (unsigned) h8);
    printf("q3-putc: cycles_per_store_x100 %u\n",
           (unsigned) ((cyc * 100u) / N));
}

int main(void)
{
    printf("q3-putc: PUTC addr 0x%08x RAM cell %p N %d\n",
           (unsigned) (SIMCTRL_BASE + SIMCTRL_PUTC), (void *) &ram_cell, N);

    setup_hpm();
    measure_putc();
    CSRW(mcountinhibit, INHIBIT_ALL);
    report("PUTC");

    setup_hpm();
    measure_ram();
    CSRW(mcountinhibit, INHIBIT_ALL);
    report("RAM");

    return 0;
}
