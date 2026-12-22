// Upscales a picture in small tiles so a phone never needs much memory.
// Pure C++ (no Android): the same code is tested on a computer.
#pragma once
#include <algorithm>
#include <functional>
#include <stdint.h>
#include "net.h"

// src and dst are RGBA, 4 bytes a pixel. The model makes 4x; scale 2 averages every 2x2 block down.
// dst must hold (w*scale) x (h*scale). progress(done, total) returns false to stop.
// Returns 0 done, 1 stopped, -1 the network failed.
inline int upscale(ncnn::Net& net, const uint8_t* src, int w, int h, int sstride,
                   uint8_t* dst, int dstride, int scale,
                   const std::function<bool(int, int)>& progress) {
    const int TILE = 128, PAD = 10, M = 4;
    const float norm[3] = {1 / 255.f, 1 / 255.f, 1 / 255.f};
    const int nx = (w + TILE - 1) / TILE, ny = (h + TILE - 1) / TILE, total = nx * ny;
    int done = 0;
    if (!progress(0, total)) return 1;
    for (int ty = 0; ty < ny; ty++) {
        for (int tx = 0; tx < nx; tx++) {
            const int x0 = tx * TILE, y0 = ty * TILE;
            const int tw = std::min(TILE, w - x0), th = std::min(TILE, h - y0);
            const int px0 = std::max(x0 - PAD, 0), py0 = std::max(y0 - PAD, 0);
            const int px1 = std::min(x0 + tw + PAD, w), py1 = std::min(y0 + th + PAD, h);
            ncnn::Mat in = ncnn::Mat::from_pixels_roi(src, ncnn::Mat::PIXEL_RGBA2RGB, w, h, sstride,
                                                      px0, py0, px1 - px0, py1 - py0);
            in.substract_mean_normalize(0, norm);
            ncnn::Extractor ex = net.create_extractor();
            ex.input("data", in);
            ncnn::Mat out;
            if (ex.extract("output", out) != 0) return -1;
            const int ox = (x0 - px0) * M, oy = (y0 - py0) * M;   // where the tile itself starts inside the output
            const int step = M / scale;                           // 1 for 4x, 2 for 2x
            for (int j = 0; j < th * scale; j++) {
                uint8_t* row = dst + (size_t)(y0 * scale + j) * dstride + (size_t)x0 * scale * 4;
                for (int i = 0; i < tw * scale; i++) {
                    for (int c = 0; c < 3; c++) {
                        const float* ch = out.channel(c);
                        float sum = 0;
                        for (int dy = 0; dy < step; dy++)
                            for (int dx = 0; dx < step; dx++)
                                sum += ch[(size_t)(oy + j * step + dy) * out.w + (ox + i * step + dx)];
                        float v = sum / (step * step) * 255.f + 0.5f;
                        row[i * 4 + c] = (uint8_t)(v < 0.f ? 0 : (v > 255.f ? 255 : v));
                    }
                    row[i * 4 + 3] = 255;
                }
            }
            done++;
            if (!progress(done, total)) return 1;
        }
    }
    return 0;
}
