// SPDX-License-Identifier: MIT
// Host harness: isolation of sumi_block, Q8_0 byte check, and golden rows.

#include <math.h>
#include <stdint.h>
#include <stdio.h>
#include <stdlib.h>
#include <string.h>

#include "ggml-cpu.h"
#include "ggml-cpu/quants.h"
#include "ggml-quants.h"
#include "ggml.h"
#include "q1_0.h"

static uint64_t rng_state;

static uint32_t rng_u32(void)
{
    rng_state = rng_state * 6364136223846793005ull + 1ull;
    return (uint32_t) (rng_state >> 32);
}

static int8_t rng_i8(void)
{
    return (int8_t) (rng_u32() & 0xffu);
}

static uint32_t f32_bits(float f)
{
    union {
        float f;
        uint32_t u;
    } v;
    v.f = f;
    return v.u;
}

static void fill_unit_q8(block_q8_0 *b, const int8_t *qs)
{
    b->d = 0x3c00u;  // FP16 1.0
    if (qs)
        memcpy(b->qs, qs, QK8_0);
    else
        memset(b->qs, 0, QK8_0);
}

static int isolation_one(const char *impl,
                         int32_t want,
                         float got_f,
                         int32_t got_i)
{
    if (got_i != want || (int32_t) got_f != want) {
        fprintf(stderr, "mismatch %s: want %d got_i %d got_f %a\n", impl,
                (int) want, (int) got_i, got_f);
        return 1;
    }
    return 0;
}

static int cmd_isolation(uint32_t seed, int blocks)
{
    ggml_cpu_init();
    rng_state = seed;

    for (int n = 0; n < blocks; n++) {
        block_q1_0 w;
        block_q8_0 y[4];
        int8_t qs_all[128];
        uint32_t signs[4];
        uint16_t wscale = 0x3c00u;  // FP16 1.0
        int32_t ref_sumi[4];
        int32_t opt_sumi[4];
        float ref_out[1];
        float opt_out[1];
        uint8_t acts[4 * Q8_0_BYTES];

        w.d = 0x3c00u;  // FP16 1.0
        memset(w.qs, 0, sizeof(w.qs));
        for (int i = 0; i < 128; i++) {
            qs_all[i] = rng_i8();
            if (rng_u32() & 1u)
                w.qs[i / 8] |= (uint8_t) (1u << (i % 8));
        }
        for (int k = 0; k < 4; k++) {
            signs[k] = (uint32_t) w.qs[k * 4 + 0] |
                       ((uint32_t) w.qs[k * 4 + 1] << 8) |
                       ((uint32_t) w.qs[k * 4 + 2] << 16) |
                       ((uint32_t) w.qs[k * 4 + 3] << 24);
        }

        for (int active = 0; active < 4; active++) {
            for (int k = 0; k < 4; k++)
                fill_unit_q8(&y[k], k == active ? qs_all + k * 32 : NULL);

            int32_t want = 0;
            for (int j = 0; j < 32; j++) {
                int bit = (w.qs[active * 4 + j / 8] >> (j % 8)) & 1;
                int a = qs_all[active * 32 + j];
                want += bit ? a : -a;
            }

            float fork = 0.0f;
            ggml_vec_dot_q1_0_q8_0_generic(128, &fork, 0, &w, 0, y, 0, 1);
            if ((int32_t) fork != want) {
                fprintf(stderr, "mismatch fork: block %d k %d want %d got %a\n",
                        n, active, want, fork);
                return 1;
            }

            uint8_t q1bytes[18];
            memcpy(q1bytes, &w.d, 2);
            memcpy(q1bytes + 2, w.qs, 16);
            uint8_t q8bytes[4 * 34];
            for (int k = 0; k < 4; k++) {
                memcpy(q8bytes + k * 34, &y[k].d, 2);
                memcpy(q8bytes + k * 34 + 2, y[k].qs, 32);
            }
            float pref = 0.0f;
            q1_0_ref_dot(128, q1bytes, q8bytes, ref_sumi, &pref);
            if (isolation_one("ref", want, pref, ref_sumi[active]))
                return 1;
            for (int k = 0; k < 4; k++) {
                int32_t expect = (k == active) ? want : 0;
                if (ref_sumi[k] != expect) {
                    fprintf(stderr,
                            "mismatch ref: block %d k %d want %d got %d\n", n,
                            k, expect, (int) ref_sumi[k]);
                    return 1;
                }
            }

            for (int k = 0; k < 4; k++) {
                uint16_t d = 0x3c00u;
                memcpy(acts + k * 34, &d, 2);
                if (k == active)
                    memcpy(acts + k * 34 + 2, qs_all + k * 32, 32);
                else
                    memset(acts + k * 34 + 2, 0, 32);
            }
            q1_0_opt_layer(1, 128, signs, &wscale, acts, opt_sumi, opt_out);
            if (isolation_one("opt", want, opt_out[0], opt_sumi[active]))
                return 1;
            (void) ref_out;
        }
    }

    printf("PASS fork %d\n", blocks);
    printf("PASS ref %d\n", blocks);
    printf("PASS opt %d\n", blocks);
    return 0;
}

static int read_file(const char *path, void *dst, size_t n)
{
    FILE *f = fopen(path, "rb");
    if (!f) {
        perror(path);
        return -1;
    }
    size_t got = fread(dst, 1, n, f);
    fclose(f);
    if (got != n) {
        fprintf(stderr, "%s: read %zu of %zu\n", path, got, n);
        return -1;
    }
    return 0;
}

static int cmd_q8_0(const char *dir)
{
    ggml_cpu_init();
    char path[512];
    float f32[300 * 512];
    uint8_t acts[300 * 544];
    block_q8_0 got[16];
    int mismatches = 0;
    int nblocks = 0;

    snprintf(path, sizeof(path), "%s/acts_f32_all.bin", dir);
    if (read_file(path, f32, sizeof(f32)))
        return 1;
    snprintf(path, sizeof(path), "%s/acts_all.bin", dir);
    if (read_file(path, acts, sizeof(acts)))
        return 1;

    for (int t = 0; t < 300; t++) {
        quantize_row_q8_0_ref(f32 + t * 512, got, 512);
        for (int b = 0; b < 16; b++) {
            nblocks++;
            if (memcmp(&got[b], acts + t * 544 + b * 34, 34) != 0)
                mismatches++;
        }
    }
    printf("q8_0: %d blocks, %d mismatches\n", nblocks, mismatches);
    return mismatches ? 1 : 0;
}

static int cmd_rows(const char *dir)
{
    ggml_cpu_init();
    char path[512];
    uint8_t tile_bytes[18432];
    uint8_t acts_bytes[544];
    block_q1_0 tile[1024];
    block_q8_0 acts[16];
    FILE *out;

    snprintf(path, sizeof(path), "%s/tile_blocks.bin", dir);
    if (read_file(path, tile_bytes, sizeof(tile_bytes)))
        return 1;
    snprintf(path, sizeof(path), "%s/acts.bin", dir);
    if (read_file(path, acts_bytes, sizeof(acts_bytes)))
        return 1;
    memcpy(tile, tile_bytes, sizeof(tile_bytes));
    memcpy(acts, acts_bytes, sizeof(acts_bytes));

    snprintf(path, sizeof(path), "%s/ref-rows.txt", dir);
    out = fopen(path, "w");
    if (!out) {
        perror(path);
        return 1;
    }

    uint32_t checksum = 0;
    uint32_t index = 0;
    float rows[256];

    for (int row = 0; row < 256; row++) {
        const block_q1_0 *w = tile + row * 4;
        const block_q8_0 *y = acts;
        float sum = 0.0f;
        ggml_vec_dot_q1_0_q8_0_generic(512, &sum, 0, w, 0, y, 0, 1);
        rows[row] = sum;

        for (int qb = 0; qb < 16; qb++) {
            block_q1_0 iso_w = w[qb / 4];
            block_q8_0 iso_y[4];
            iso_w.d = 0x3c00u;  // FP16 1.0
            for (int k = 0; k < 4; k++) {
                iso_y[k].d = 0x3c00u;  // FP16 1.0
                if (k == (qb % 4))
                    memcpy(iso_y[k].qs, y[qb].qs, 32);
                else
                    memset(iso_y[k].qs, 0, 32);
            }
            float s = 0.0f;
            ggml_vec_dot_q1_0_q8_0_generic(128, &s, 0, &iso_w, 0, iso_y, 0, 1);
            int32_t sumi = (int32_t) s;
            checksum += (index + 1u) * (uint32_t) sumi;
            index++;
        }
    }

    fprintf(out, "checksum=%08x\n", checksum);
    for (int row = 0; row < 256; row++)
        fprintf(out, "f32 %d %08x\n", row, f32_bits(rows[row]));
    fclose(out);
    return 0;
}

int main(int argc, char **argv)
{
    if (argc >= 2 && strcmp(argv[1], "isolation") == 0) {
        uint32_t seed = 0;
        int blocks = 10000;
        for (int i = 2; i < argc; i++) {
            if (strcmp(argv[i], "--seed") == 0 && i + 1 < argc)
                seed = (uint32_t) strtoul(argv[++i], NULL, 10);
            else if (strcmp(argv[i], "--blocks") == 0 && i + 1 < argc)
                blocks = atoi(argv[++i]);
        }
        return cmd_isolation(seed, blocks);
    }
    if (argc == 3 && strcmp(argv[1], "q8_0") == 0)
        return cmd_q8_0(argv[2]);
    if (argc == 3 && strcmp(argv[1], "rows") == 0)
        return cmd_rows(argv[2]);
    fprintf(stderr,
            "usage: ref_harness isolation --seed N --blocks N\n"
            "       ref_harness q8_0 DIR\n"
            "       ref_harness rows DIR\n");
    return 1;
}
