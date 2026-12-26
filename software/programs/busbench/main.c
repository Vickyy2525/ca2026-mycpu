// SPDX-License-Identifier: MIT
// M0 bus benchmark: cycles of a streamed lw, of lw then sw, and of a palette
// sw.

#include <stdint.h>
#include <stdio.h>
#include "mmio.h"

#define NWORDS 4096
#define UNROLL 16

static uint32_t ram[NWORDS] __attribute__((aligned(4)));
static volatile uint32_t sink;

static void init_ram(void)
{
    volatile uint32_t *p = ram;
    for (uint32_t i = 0; i < NWORDS; i++)
        p[i] = i;
}

static uint32_t lw_once(void)
{
    volatile uint32_t *p = ram;
    uint32_t acc = 0;
    for (uint32_t i = 0; i < NWORDS; i += UNROLL) {
        acc += p[i + 0];
        acc += p[i + 1];
        acc += p[i + 2];
        acc += p[i + 3];
        acc += p[i + 4];
        acc += p[i + 5];
        acc += p[i + 6];
        acc += p[i + 7];
        acc += p[i + 8];
        acc += p[i + 9];
        acc += p[i + 10];
        acc += p[i + 11];
        acc += p[i + 12];
        acc += p[i + 13];
        acc += p[i + 14];
        acc += p[i + 15];
    }
    sink = acc;
    return acc;
}

static void lwsw_once(void)
{
    volatile uint32_t *src = ram;
    volatile uint32_t *pal =
        (volatile uint32_t *) (uintptr_t) (VGA_BASE + VGA_PALETTE);
    for (uint32_t i = 0; i < NWORDS; i += UNROLL) {
        *pal = src[i + 0];
        *pal = src[i + 1];
        *pal = src[i + 2];
        *pal = src[i + 3];
        *pal = src[i + 4];
        *pal = src[i + 5];
        *pal = src[i + 6];
        *pal = src[i + 7];
        *pal = src[i + 8];
        *pal = src[i + 9];
        *pal = src[i + 10];
        *pal = src[i + 11];
        *pal = src[i + 12];
        *pal = src[i + 13];
        *pal = src[i + 14];
        *pal = src[i + 15];
    }
}

static void sw_once(void)
{
    volatile uint32_t *pal =
        (volatile uint32_t *) (uintptr_t) (VGA_BASE + VGA_PALETTE);
    for (uint32_t i = 0; i < NWORDS; i += UNROLL) {
        *pal = 0;
        *pal = 0;
        *pal = 0;
        *pal = 0;
        *pal = 0;
        *pal = 0;
        *pal = 0;
        *pal = 0;
        *pal = 0;
        *pal = 0;
        *pal = 0;
        *pal = 0;
        *pal = 0;
        *pal = 0;
        *pal = 0;
        *pal = 0;
        (void) i;
    }
}

int main(void)
{
    init_ram();

    (void) lw_once();
    uint64_t t0 = read_cycle();
    (void) lw_once();
    uint64_t lw = read_cycle() - t0;

    lwsw_once();
    t0 = read_cycle();
    lwsw_once();
    uint64_t lwsw = read_cycle() - t0;

    sw_once();
    t0 = read_cycle();
    sw_once();
    uint64_t sw = read_cycle() - t0;

    printf("perf: lw=%u\n", (unsigned) lw);
    printf("perf: lwsw=%u\n", (unsigned) lwsw);
    printf("perf: sw=%u\n", (unsigned) sw);
    printf("busbench done\n");
    return 0;
}
