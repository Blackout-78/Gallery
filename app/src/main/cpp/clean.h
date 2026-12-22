// Cleans a picture before it is enlarged, so the model does not draw the picture's dots and block pattern as detail.
// Pure C++ (no Android): the same code is tested on a computer.
#pragma once
#include <algorithm>
#include <cmath>
#include <stdint.h>
#include <vector>

namespace clean {

inline int reflect(int i, int n) {   // mirror at the edges without repeating the edge pixel
    if (n == 1) return 0;
    while (i < 0 || i >= n) {
        if (i < 0) i = -i;
        if (i >= n) i = 2 * (n - 1) - i;
    }
    return i;
}

// Light: a gentle blur (sigma 1). RGBA, 4 bytes a pixel, in place. The alpha channel is left alone.
inline void blur(uint8_t* px, int w, int h, int stride, float sigma = 1.0f) {
    const int r = (int)std::ceil(sigma * 3);
    std::vector<float> k(2 * r + 1);
    float sum = 0;
    for (int i = -r; i <= r; i++) sum += k[i + r] = std::exp(-(i * i) / (2 * sigma * sigma));
    for (float& v : k) v /= sum;
    std::vector<float> tmp((size_t)w * h * 3);
#pragma omp parallel for
    for (int y = 0; y < h; y++) {
        const uint8_t* row = px + (size_t)y * stride;
        for (int x = 0; x < w; x++)
            for (int c = 0; c < 3; c++) {
                float a = 0;
                for (int i = -r; i <= r; i++) a += k[i + r] * row[reflect(x + i, w) * 4 + c];
                tmp[((size_t)y * w + x) * 3 + c] = a;
            }
    }
#pragma omp parallel for
    for (int y = 0; y < h; y++) {
        uint8_t* row = px + (size_t)y * stride;
        for (int x = 0; x < w; x++)
            for (int c = 0; c < 3; c++) {
                float a = 0;
                for (int i = -r; i <= r; i++) a += k[i + r] * tmp[((size_t)reflect(y + i, h) * w + x) * 3 + c];
                row[x * 4 + c] = (uint8_t)std::min(255.f, std::max(0.f, a + 0.5f));
            }
    }
}

// Strong: non-local means. Every pixel becomes the average of look-alike places nearby, which
// removes dots and blocks but keeps edges. Patch 5x5, search 11x11. Each shift is done for the
// whole picture at once with running sums, so the work is the same for every pixel.
inline void smooth(uint8_t* px, int w, int h, int stride, float strength = 16.0f) {
    const int p = 2, s = 5, pad = s + p;
    const int PW = w + 2 * pad, PH = h + 2 * pad, RW = w + 2 * p, RH = h + 2 * p;
    std::vector<float> plane[3];
    for (int c = 0; c < 3; c++) {
        plane[c].resize((size_t)PW * PH);
        for (int y = 0; y < PH; y++) {
            const uint8_t* row = px + (size_t)reflect(y - pad, h) * stride;
            for (int x = 0; x < PW; x++) plane[c][(size_t)y * PW + x] = row[reflect(x - pad, w) * 4 + c];
        }
    }
    const int LUT = 1024;
    std::vector<float> lut(LUT + 1);                       // exp(-t) for t from 0 to 8
    for (int i = 0; i <= LUT; i++) lut[i] = std::exp(-8.0f * i / LUT);
    const float inv = 1.0f / (strength * strength * 3.0f * (2 * p + 1) * (2 * p + 1));
    std::vector<float> d((size_t)RW * RH), hb((size_t)w * RH), acc((size_t)w * h * 3, 0.f), ws((size_t)w * h, 0.f);
    for (int dy = -s; dy <= s; dy++) {
        for (int dx = -s; dx <= s; dx++) {
#pragma omp parallel for
            for (int y = 0; y < RH; y++)
                for (int x = 0; x < RW; x++) {
                    const size_t a = (size_t)(s + y) * PW + (s + x), b = (size_t)(s + dy + y) * PW + (s + dx + x);
                    float t = 0;
                    for (int c = 0; c < 3; c++) { float e = plane[c][a] - plane[c][b]; t += e * e; }
                    d[(size_t)y * RW + x] = t;
                }
#pragma omp parallel for
            for (int y = 0; y < RH; y++) {
                float run = 0;
                for (int i = 0; i < 2 * p + 1; i++) run += d[(size_t)y * RW + i];
                hb[(size_t)y * w] = run;
                for (int x = 1; x < w; x++) {
                    run += d[(size_t)y * RW + x + 2 * p] - d[(size_t)y * RW + x - 1];
                    hb[(size_t)y * w + x] = run;
                }
            }
#pragma omp parallel for
            for (int x = 0; x < w; x++) {
                float run = 0;
                for (int i = 0; i < 2 * p + 1; i++) run += hb[(size_t)i * w + x];
                for (int y = 0; y < h; y++) {
                    if (y > 0) run += hb[(size_t)(y + 2 * p) * w + x] - hb[(size_t)(y - 1) * w + x];
                    const float t = run * inv;
                    if (t >= 8.0f) continue;
                    const float wt = lut[(int)(t * (LUT / 8.0f))];
                    const size_t q = (size_t)(pad + dy + y) * PW + (pad + dx + x);
                    const size_t o = (size_t)y * w + x;
                    ws[o] += wt;
                    for (int c = 0; c < 3; c++) acc[o * 3 + c] += wt * plane[c][q];
                }
            }
        }
    }
#pragma omp parallel for
    for (int y = 0; y < h; y++) {
        uint8_t* row = px + (size_t)y * stride;
        for (int x = 0; x < w; x++) {
            const size_t o = (size_t)y * w + x;
            for (int c = 0; c < 3; c++) row[x * 4 + c] = (uint8_t)std::min(255.f, std::max(0.f, acc[o * 3 + c] / ws[o] + 0.5f));
        }
    }
}

// 0 off, 1 light, 2 strong
inline void apply(uint8_t* px, int w, int h, int stride, int level) {
    if (level == 1) blur(px, w, h, stride);
    else if (level == 2) smooth(px, w, h, stride);
}

}  // namespace clean
