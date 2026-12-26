// SPDX-License-Identifier: MIT
// Branch-free Q1_0 x Q8_0 kernel. Each 32-lane block sum is
// 2 * sum(a & -bit) - sum(a), with sum(a) computed once per Q8_0 block
// and shared by every row. FP32 results use the fork's accumulation order.

#include "q1_0.h"

void q1_0_opt_layer(int rows,
                    int cols,
                    const uint32_t *signs,
                    const uint16_t *wscales,
                    const uint8_t *acts,
                    int32_t *sumi_block,
                    float *out)
{
    const int q8_blocks = cols / Q8_0_QK;
    const int q1_blocks = cols / Q1_0_QK;
    int32_t act_sum[16];
    int32_t act_lane[16][32];
    float d1[16];

    for (int qb = 0; qb < q8_blocks; qb++) {
        const uint8_t *yb = acts + qb * Q8_0_BYTES;
        int32_t sum = 0;
        d1[qb] = q1_0_fp16_to_fp32(q1_0_load_u16(yb));
        for (int lane = 0; lane < 32; lane++) {
            int32_t a = (int8_t) yb[2 + lane];
            act_lane[qb][lane] = a;
            sum += a;
        }
        act_sum[qb] = sum;
    }

    for (int row = 0; row < rows; row++) {
        float sumf = 0.0f;
        for (int i = 0; i < q1_blocks; i++) {
            const float d0 = q1_0_fp16_to_fp32(wscales[row * q1_blocks + i]);
            float sumi = 0.0f;
            for (int k = 0; k < 4; k++) {
                const int qb = i * 4 + k;
                const uint32_t word = signs[row * q8_blocks + qb];
                int32_t masked = 0;
                for (int lane = 0; lane < 32; lane++) {
                    const int32_t bit = (int32_t) ((word >> lane) & 1u);
                    masked += act_lane[qb][lane] & -bit;
                }
                const int32_t block = 2 * masked - act_sum[qb];
                sumi_block[row * q8_blocks + qb] = block;
                sumi += d1[qb] * (float) block;
            }
            sumf += d0 * sumi;
        }
        out[row] = sumf;
    }
}
