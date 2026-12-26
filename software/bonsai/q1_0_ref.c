/*
MIT License

Copyright (c) 2023-2026 The ggml authors

Permission is hereby granted, free of charge, to any person obtaining a copy
of this software and associated documentation files (the "Software"), to deal
in the Software without restriction, including without limitation the rights
to use, copy, modify, merge, publish, distribute, sublicense, and/or sell
copies of the Software, and to permit persons to whom the Software is
furnished to do so, subject to the following conditions:

The above copyright notice and this permission notice shall be included in all
copies or substantial portions of the Software.

THE SOFTWARE IS PROVIDED "AS IS", WITHOUT WARRANTY OF ANY KIND, EXPRESS OR
IMPLIED, INCLUDING BUT NOT LIMITED TO THE WARRANTIES OF MERCHANTABILITY,
FITNESS FOR A PARTICULAR PURPOSE AND NONINFRINGEMENT. IN NO EVENT SHALL THE
AUTHORS OR COPYRIGHT HOLDERS BE LIABLE FOR ANY CLAIM, DAMAGES OR OTHER
LIABILITY, WHETHER IN AN ACTION OF CONTRACT, TORT OR OTHERWISE, ARISING FROM,
OUT OF OR IN CONNECTION WITH THE SOFTWARE OR THE USE OR OTHER DEALINGS IN THE
SOFTWARE.
*/
// Port of ggml_vec_dot_q1_0_q8_0_generic. Returns the per-block integer sums
// and the FP32 result in the fork's accumulation order.

#include "q1_0.h"

void q1_0_ref_dot(int n,
                  const uint8_t *q1,
                  const uint8_t *q8,
                  int32_t *sumi_block,
                  float *s)
{
    const int nb = n / Q1_0_QK;
    float sumf = 0.0f;
    int bi = 0;

    for (int i = 0; i < nb; i++) {
        const uint8_t *xb = q1 + i * Q1_0_BYTES;
        const float d0 = q1_0_fp16_to_fp32(q1_0_load_u16(xb));
        float sumi = 0.0f;

        for (int k = 0; k < 4; k++) {
            const uint8_t *yb = q8 + (i * 4 + k) * Q8_0_BYTES;
            const float d1 = q1_0_fp16_to_fp32(q1_0_load_u16(yb));
            int32_t block = 0;
            const uint8_t *bits = xb + 2 + k * 4;
            const int8_t *qy = (const int8_t *) (yb + 2);

            for (int b = 0; b < 4; ++b, qy += 8) {
                const unsigned mask = bits[b];
                block += ((mask & 0x01) ? qy[0] : -qy[0]) +
                         ((mask & 0x02) ? qy[1] : -qy[1]) +
                         ((mask & 0x04) ? qy[2] : -qy[2]) +
                         ((mask & 0x08) ? qy[3] : -qy[3]) +
                         ((mask & 0x10) ? qy[4] : -qy[4]) +
                         ((mask & 0x20) ? qy[5] : -qy[5]) +
                         ((mask & 0x40) ? qy[6] : -qy[6]) +
                         ((mask & 0x80) ? qy[7] : -qy[7]);
            }

            sumi_block[bi++] = block;
            sumi += d1 * (float) block;
        }

        sumf += d0 * sumi;
    }

    *s = sumf;
}

void q1_0_ref_layer(const uint8_t *tile,
                    const uint8_t *acts,
                    int32_t *sumi_block,
                    float *out)
{
    const int blocks_per_row = 512 / Q1_0_QK;

    for (int row = 0; row < 256; row++) {
        q1_0_ref_dot(512, tile + row * blocks_per_row * Q1_0_BYTES, acts,
                     sumi_block + row * 16, &out[row]);
    }
}
