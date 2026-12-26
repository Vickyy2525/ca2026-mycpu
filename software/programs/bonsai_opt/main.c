// SPDX-License-Identifier: MIT
// T1 baseline 2: the branch-free Q1_0 x Q8_0 kernel on the 256-row tile.

#include <stdint.h>
#include <stdio.h>
#include "acts.h"
#include "mmio.h"
#include "q1_0.h"
#include "weights.h"

static int32_t sumi[4096];
static float out[256];

static uint32_t checksum_sumi(const int32_t *blocks)
{
    uint32_t sum = 0;
    for (uint32_t i = 0; i < 4096; i++)
        sum += (i + 1u) * (uint32_t) blocks[i];
    return sum;
}

int main(void)
{
    bench_mark_start();
    uint64_t c0 = read_cycle();
    uint64_t i0 = read_instret();
    q1_0_opt_layer(BONSAI_ROWS, BONSAI_COLS, bonsai_signs, bonsai_scales,
                   bonsai_acts, sumi, out);
    uint64_t i1 = read_instret();
    uint64_t c1 = read_cycle();
    bench_mark_stop();

    printf("checksum=%08x\n", (unsigned) checksum_sumi(sumi));
    for (unsigned row = 0; row < 256; row++)
        printf("f32 %u %08x\n", row, (unsigned) q1_0_f32_bits(out[row]));
    printf("perf: cycles=%llu\n", (unsigned long long) (c1 - c0));
    printf("perf: instret %llu\n", (unsigned long long) (i1 - i0));
    return 0;
}
