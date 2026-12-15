// SPDX-License-Identifier: MIT
// T3 Q1: irqtrap-style timer interrupts with a hardware division inside
// checksum, so an MTI can land while the divider is busy (kill + restart).
// Also reports the whole-run HPM partition (events 1..8).
//
// Class privileged: CLINT and interrupts, MyCPU with Zicsr only.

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

#define PERIOD 2000
#define TICKS 6
#define MCAUSE_MTI 0x80000007u
#define MIP_MTIP (1u << 7)
#define MSTATUS_MIE (1u << 3)
#define INHIBIT_ALL 0x7fdu

static volatile unsigned ticks;
static volatile unsigned limit;
static volatile unsigned in_work;
static volatile int computing;
static volatile uint32_t bad_cause;

static uint64_t mtime(void)
{
    uint32_t h, l, h2;

    do {
        h = mmio_read32(CLINT_BASE + CLINT_MTIME_HI);
        l = mmio_read32(CLINT_BASE + CLINT_MTIME_LO);
        h2 = mmio_read32(CLINT_BASE + CLINT_MTIME_HI);
    } while (h != h2);
    return ((uint64_t) h << 32) | l;
}

static void set_mtimecmp(uint64_t t)
{
    mmio_write32(CLINT_BASE + CLINT_MTIMECMP_LO, 0xffffffffu);
    mmio_write32(CLINT_BASE + CLINT_MTIMECMP_HI, (uint32_t) (t >> 32));
    mmio_write32(CLINT_BASE + CLINT_MTIMECMP_LO, (uint32_t) t);
}

__attribute__((used)) void timer_trap(void)
{
    uint32_t cause;

    __asm__ volatile(ZICSR_ON "csrr %0, mcause" ZICSR_OFF : "=r"(cause));
    if (cause != MCAUSE_MTI) {
        bad_cause = cause;
        mmio_write32(SIMCTRL_BASE + SIMCTRL_EXIT, 2);
        for (;;)
            ;
    }
    ticks++;
    if (computing)
        in_work++;

    set_mtimecmp(ticks < limit ? mtime() + PERIOD : ~0ull);
}

__attribute__((naked, aligned(4))) static void trap_vector(void)
{
    __asm__(
        "    addi    sp, sp, -64\n"
        "    sw      ra, 0(sp)\n    sw t0, 4(sp)\n    sw t1, 8(sp)\n"
        "    sw      t2, 12(sp)\n   sw a0, 16(sp)\n   sw a1, 20(sp)\n"
        "    sw      a2, 24(sp)\n   sw a3, 28(sp)\n   sw a4, 32(sp)\n"
        "    sw      a5, 36(sp)\n   sw a6, 40(sp)\n   sw a7, 44(sp)\n"
        "    sw      t3, 48(sp)\n   sw t4, 52(sp)\n   sw t5, 56(sp)\n"
        "    sw      t6, 60(sp)\n"
        "    call    timer_trap\n"
        "    lw      ra, 0(sp)\n    lw t0, 4(sp)\n    lw t1, 8(sp)\n"
        "    lw      t2, 12(sp)\n   lw a0, 16(sp)\n   lw a1, 20(sp)\n"
        "    lw      a2, 24(sp)\n   lw a3, 28(sp)\n   lw a4, 32(sp)\n"
        "    lw      a5, 36(sp)\n   lw a6, 40(sp)\n   lw a7, 44(sp)\n"
        "    lw      t3, 48(sp)\n   lw t4, 52(sp)\n   lw t5, 56(sp)\n"
        "    lw      t6, 60(sp)\n"
        "    addi    sp, sp, 64\n"
        "    mret\n");
}

// Volatile so GCC cannot strength-reduce rem to mul/shift (need a real remu).
static volatile uint32_t rem_div = 97;

// Checksum with a non-special rem each iteration (divisor never 0/1/-1).
static uint32_t checksum(int n)
{
    uint32_t x = 12345, sum = 0;
    uint32_t d = rem_div;

    for (int i = 0; i < n; i++) {
        x = x * 1103515245u + 12345u;
        sum = (sum << 5 | sum >> 27) ^ (x >> 9);
        sum ^= x % d;  // remu: DIV_LATENCY stall; MTI may kill mid-iteration
    }
    return sum;
}

static void hpm_arm(void)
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

static void hpm_report(void)
{
    uint32_t c[10];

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

    printf("hpm: mcycle %u minstret %u\n", (unsigned) c[0], (unsigned) c[1]);
    printf("hpm: e1 %u e2 %u e3 %u e4 %u e5 %u e6 %u e7 %u e8 %u\n",
           (unsigned) c[2], (unsigned) c[3], (unsigned) c[4], (unsigned) c[5],
           (unsigned) c[6], (unsigned) c[7], (unsigned) c[8], (unsigned) c[9]);
    printf("hpm: cycles-instret %u partition %u\n", (unsigned) (c[0] - c[1]),
           (unsigned) (c[2] + c[5] + c[6] + c[7] + c[8] + c[9]));
}

int main(void)
{
    uint32_t mie, mip;

    __asm__ volatile(ZICSR_ON "csrw mtvec, %0" ZICSR_OFF : : "r"(trap_vector));
    hpm_arm();

    limit = TICKS;
    set_mtimecmp(mtime() + PERIOD);
    __asm__ volatile(ZICSR_ON "csrw mie, %0" ZICSR_OFF : : "r"(MIP_MTIP));
    __asm__ volatile(ZICSR_ON "csrs mstatus, %0" ZICSR_OFF
                     :
                     : "r"(MSTATUS_MIE));

    computing = 1;
    uint32_t sum = checksum(3000);
    computing = 0;
    printf("checksum: %08x\n", (unsigned) sum);

    while (ticks < TICKS)
        ;
    printf("ticks: %u\n", ticks);

    unsigned sleeps = 0;
    __asm__ volatile(ZICSR_ON "csrc mstatus, %0" ZICSR_OFF
                     :
                     : "r"(MSTATUS_MIE));
    limit = TICKS + 2;
    set_mtimecmp(mtime() + PERIOD);
    while (ticks < limit) {
        __asm__ volatile("wfi");
        __asm__ volatile(ZICSR_ON
                         "csrs mstatus, %0\n\tcsrc mstatus, %0" ZICSR_OFF
                         :
                         : "r"(MSTATUS_MIE));
        sleeps++;
    }
    printf("wfi: %u more ticks, woken %s\n", ticks - TICKS,
           sleeps >= 2 ? "at least twice" : "too rarely");

    __asm__ volatile(ZICSR_ON "csrc mstatus, %0" ZICSR_OFF
                     :
                     : "r"(MSTATUS_MIE));
    __asm__ volatile(ZICSR_ON "csrc mie, %0" ZICSR_OFF : : "r"(MIP_MTIP));
    __asm__ volatile(ZICSR_ON "csrr %0, mie" ZICSR_OFF : "=r"(mie));

    set_mtimecmp(mtime());
    do {
        __asm__ volatile(ZICSR_ON "csrr %0, mip" ZICSR_OFF : "=r"(mip));
    } while (!(mip & MIP_MTIP));
    printf("mie: %08x, mip.MTIP: %u, bad causes: %u\n", (unsigned) mie,
           (unsigned) ((mip & MIP_MTIP) != 0), (unsigned) bad_cause);
    printf("perf: %u of %u ticks landed in the checksum\n", in_work, ticks);

    hpm_report();
    return ticks == TICKS + 2 ? 0 : 1;
}
