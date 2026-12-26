// SPDX-License-Identifier: MIT
// Shared layout of the T1 Q1_0 / Q8_0 tile and the two C kernels.

#pragma once

#include <stdint.h>

#define Q1_0_QK 128
#define Q1_0_BYTES 18
#define Q8_0_QK 32
#define Q8_0_BYTES 34

static inline uint16_t q1_0_load_u16(const uint8_t *p)
{
    return (uint16_t) p[0] | ((uint16_t) p[1] << 8);
}

static inline uint32_t q1_0_f32_bits(float f)
{
    union {
        float f;
        uint32_t u;
    } v;
    v.f = f;
    return v.u;
}

// Portable FP16-to-FP32 conversion, same bit results as
// ggml_compute_fp16_to_fp32.
static inline float q1_0_fp16_to_fp32(uint16_t h)
{
    const uint32_t w = (uint32_t) h << 16;
    const uint32_t sign = w & 0x80000000u;
    const uint32_t two_w = w + w;
    const uint32_t exp_offset = 0xE0u << 23;
    union {
        uint32_t u;
        float f;
    } normalized, denormalized, out;
    const float exp_scale = 0x1.0p-112f;

    normalized.u = (two_w >> 4) + exp_offset;
    normalized.f *= exp_scale;

    denormalized.u = (two_w >> 17) | (126u << 23);
    denormalized.f -= 0.5f;

    out.u = sign | (two_w < (1u << 27) ? q1_0_f32_bits(denormalized.f)
                                       : q1_0_f32_bits(normalized.f));
    return out.f;
}

void q1_0_ref_dot(int n,
                  const uint8_t *q1,
                  const uint8_t *q8,
                  int32_t *sumi_block,
                  float *s);
void q1_0_ref_layer(const uint8_t *tile,
                    const uint8_t *acts,
                    int32_t *sumi_block,
                    float *out);

void q1_0_opt_layer(int rows,
                    int cols,
                    const uint32_t *signs,
                    const uint16_t *wscales,
                    const uint8_t *acts,
                    int32_t *sumi_block,
                    float *out);
