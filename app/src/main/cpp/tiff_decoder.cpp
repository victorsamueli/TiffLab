#include "tiff_decoder.h"

#include <tiffio.h>
#include <unistd.h>
#include <algorithm>
#include <cmath>
#include <cstring>
#include <limits>
#include <vector>

namespace tifflab {

namespace {

constexpr uint64_t kMaxFullResPixels = 16'000'000ULL;

struct TiffHandle {
    TIFF* tif = nullptr;
    explicit TiffHandle(int fd) {
        if (fd >= 0) {
            int dupFd = dup(fd);
            if (dupFd >= 0) {
                lseek(dupFd, 0, SEEK_SET);
                tif = TIFFFdOpen(dupFd, "tifflab.tif", "r");
                if (!tif) {
                    close(dupFd);
                }
            }
        }
    }
    ~TiffHandle() {
        if (tif) {
            TIFFClose(tif);
        }
    }
    TiffHandle(const TiffHandle&) = delete;
    TiffHandle& operator=(const TiffHandle&) = delete;
};

void computeAutoPercentiles(const std::vector<float>& pixels, int channels,
                            float& outAutoMin, float& outAutoMax) {
    constexpr int kBins = 4096;
    std::vector<uint64_t> hist(kBins, 0);
    uint64_t count = 0;

    if (channels == 1) {
        for (float v : pixels) {
            float c = std::clamp(v, 0.0f, 1.0f);
            int idx = std::min(kBins - 1, static_cast<int>(c * (kBins - 1)));
            hist[idx]++;
            count++;
        }
    } else {
        for (size_t i = 0; i + 3 < pixels.size(); i += 4) {
            float lum = 0.2126f * pixels[i] + 0.7152f * pixels[i + 1] + 0.0722f * pixels[i + 2];
            float c = std::clamp(lum, 0.0f, 1.0f);
            int idx = std::min(kBins - 1, static_cast<int>(c * (kBins - 1)));
            hist[idx]++;
            count++;
        }
    }

    if (count == 0) {
        outAutoMin = 0.0f;
        outAutoMax = 1.0f;
        return;
    }

    uint64_t lowTarget = static_cast<uint64_t>(count * 0.005);
    uint64_t highTarget = static_cast<uint64_t>(count * 0.998);
    uint64_t cumulative = 0;
    int lowBin = 0;
    int highBin = kBins - 1;
    bool foundLow = false;

    for (int i = 0; i < kBins; ++i) {
        cumulative += hist[i];
        if (!foundLow && cumulative >= lowTarget) {
            lowBin = i;
            foundLow = true;
        }
        if (cumulative >= highTarget) {
            highBin = i;
            break;
        }
    }

    outAutoMin = static_cast<float>(lowBin) / static_cast<float>(kBins - 1);
    outAutoMax = static_cast<float>(highBin) / static_cast<float>(kBins - 1);
    if (outAutoMax - outAutoMin < 1e-4f) {
        outAutoMin = 0.0f;
        outAutoMax = 1.0f;
    }
}

float readScalarSample(const uint8_t* ptr, int sampleIndex, uint16_t bitsPerSample,
                       uint16_t sampleFormat) {
    if (bitsPerSample == 8) {
        if (sampleFormat == SAMPLEFORMAT_INT) {
            int8_t v = reinterpret_cast<const int8_t*>(ptr)[sampleIndex];
            return static_cast<float>(v) + 128.0f;
        }
        return static_cast<float>(ptr[sampleIndex]);
    }
    if (bitsPerSample == 16) {
        if (sampleFormat == SAMPLEFORMAT_INT) {
            int16_t v = reinterpret_cast<const int16_t*>(ptr)[sampleIndex];
            return static_cast<float>(v) + 32768.0f;
        }
        uint16_t v = reinterpret_cast<const uint16_t*>(ptr)[sampleIndex];
        return static_cast<float>(v);
    }
    if (bitsPerSample == 32) {
        if (sampleFormat == SAMPLEFORMAT_IEEEFP) {
            float v = reinterpret_cast<const float*>(ptr)[sampleIndex];
            return std::isfinite(v) ? v : 0.0f;
        }
        if (sampleFormat == SAMPLEFORMAT_INT) {
            int32_t v = reinterpret_cast<const int32_t*>(ptr)[sampleIndex];
            return static_cast<float>(v);
        }
        uint32_t v = reinterpret_cast<const uint32_t*>(ptr)[sampleIndex];
        return static_cast<float>(v);
    }
    return 0.0f;
}

}  // namespace

TiffMetadata inspectTiffFd(int fd, int32_t pageIndex) {
    TiffMetadata meta;
    TIFFSetErrorHandler(nullptr);
    TIFFSetWarningHandler(nullptr);

    TiffHandle handle(fd);
    if (!handle.tif) {
        meta.error = "Unable to open TIFF stream.";
        return meta;
    }

    int pageCount = TIFFNumberOfDirectories(handle.tif);
    if (pageCount <= 0) pageCount = 1;
    meta.pageCount = pageCount;

    int32_t targetPage = std::clamp(pageIndex, 0, pageCount - 1);
    if (!TIFFSetDirectory(handle.tif, static_cast<uint16_t>(targetPage))) {
        meta.error = "Failed to select TIFF directory.";
        return meta;
    }
    meta.currentPage = targetPage;

    uint32_t w = 0, h = 0;
    uint16_t bps = 8, spp = 1, fmt = SAMPLEFORMAT_UINT, photo = PHOTOMETRIC_MINISBLACK;
    TIFFGetFieldDefaulted(handle.tif, TIFFTAG_IMAGEWIDTH, &w);
    TIFFGetFieldDefaulted(handle.tif, TIFFTAG_IMAGELENGTH, &h);
    TIFFGetFieldDefaulted(handle.tif, TIFFTAG_BITSPERSAMPLE, &bps);
    TIFFGetFieldDefaulted(handle.tif, TIFFTAG_SAMPLESPERPIXEL, &spp);
    TIFFGetFieldDefaulted(handle.tif, TIFFTAG_SAMPLEFORMAT, &fmt);
    TIFFGetFieldDefaulted(handle.tif, TIFFTAG_PHOTOMETRIC, &photo);

    meta.width = static_cast<int32_t>(w);
    meta.height = static_cast<int32_t>(h);
    meta.bitDepth = static_cast<int32_t>(bps);
    meta.sampleFormat = static_cast<int32_t>(fmt);
    meta.channels = (spp >= 3 || photo == PHOTOMETRIC_RGB || photo == PHOTOMETRIC_PALETTE) ? 4 : 1;
    meta.isMinIsWhite = (photo == PHOTOMETRIC_MINISWHITE);
    return meta;
}

DecodedTiffPage decodeTiffFd(int fd, int32_t pageIndex) {
    DecodedTiffPage out;
    TIFFSetErrorHandler(nullptr);
    TIFFSetWarningHandler(nullptr);

    TiffHandle handle(fd);
    if (!handle.tif) {
        out.error = "Unable to open TIFF file.";
        return out;
    }

    int pageCount = TIFFNumberOfDirectories(handle.tif);
    if (pageCount <= 0) pageCount = 1;
    out.pageCount = pageCount;

    int32_t targetPage = std::clamp(pageIndex, 0, pageCount - 1);
    if (!TIFFSetDirectory(handle.tif, static_cast<uint16_t>(targetPage))) {
        out.error = "Failed to navigate to TIFF page.";
        return out;
    }
    out.currentPage = targetPage;

    uint32_t origW = 0, origH = 0;
    uint16_t bps = 8, spp = 1, fmt = SAMPLEFORMAT_UINT, photo = PHOTOMETRIC_MINISBLACK;
    uint16_t planar = PLANARCONFIG_CONTIG;

    TIFFGetFieldDefaulted(handle.tif, TIFFTAG_IMAGEWIDTH, &origW);
    TIFFGetFieldDefaulted(handle.tif, TIFFTAG_IMAGELENGTH, &origH);
    TIFFGetFieldDefaulted(handle.tif, TIFFTAG_BITSPERSAMPLE, &bps);
    TIFFGetFieldDefaulted(handle.tif, TIFFTAG_SAMPLESPERPIXEL, &spp);
    TIFFGetFieldDefaulted(handle.tif, TIFFTAG_SAMPLEFORMAT, &fmt);
    TIFFGetFieldDefaulted(handle.tif, TIFFTAG_PHOTOMETRIC, &photo);
    TIFFGetFieldDefaulted(handle.tif, TIFFTAG_PLANARCONFIG, &planar);

    if (origW == 0 || origH == 0) {
        out.error = "Invalid TIFF dimensions.";
        return out;
    }

    out.originalWidth = static_cast<int32_t>(origW);
    out.originalHeight = static_cast<int32_t>(origH);
    out.bitDepth = static_cast<int32_t>(bps);
    out.sampleFormat = static_cast<int32_t>(fmt);
    out.isMinIsWhite = (photo == PHOTOMETRIC_MINISWHITE);

    uint64_t totalPixels = static_cast<uint64_t>(origW) * static_cast<uint64_t>(origH);
    uint32_t step = 1;
    if (totalPixels > kMaxFullResPixels) {
        double ratio = std::sqrt(static_cast<double>(totalPixels) / static_cast<double>(kMaxFullResPixels));
        step = std::max<uint32_t>(2, static_cast<uint32_t>(std::ceil(ratio)));
    }

    uint32_t outW = (origW + step - 1) / step;
    uint32_t outH = (origH + step - 1) / step;
    out.width = static_cast<int32_t>(outW);
    out.height = static_cast<int32_t>(outH);

    bool supportedGrayScalar =
        (spp == 1) &&
        (bps == 8 || bps == 16 || bps == 32) &&
        (photo == PHOTOMETRIC_MINISBLACK || photo == PHOTOMETRIC_MINISWHITE);

    bool supportedContigRgb16 =
        (spp >= 3) &&
        (bps == 16) &&
        (planar == PLANARCONFIG_CONTIG) &&
        (photo == PHOTOMETRIC_RGB) &&
        !TIFFIsTiled(handle.tif);

    if (supportedGrayScalar) {
        out.channels = 1;
        out.pixels.assign(static_cast<size_t>(outW) * outH, 0.0f);

        float rawMin = std::numeric_limits<float>::max();
        float rawMax = std::numeric_limits<float>::lowest();

        if (TIFFIsTiled(handle.tif)) {
            uint32_t tileW = 0, tileH = 0;
            TIFFGetField(handle.tif, TIFFTAG_TILEWIDTH, &tileW);
            TIFFGetField(handle.tif, TIFFTAG_TILELENGTH, &tileH);
            std::vector<uint8_t> tileBuf(static_cast<size_t>(TIFFTileSize(handle.tif)));

            for (uint32_t ty = 0; ty < origH; ty += tileH) {
                for (uint32_t tx = 0; tx < origW; tx += tileW) {
                    if (TIFFReadTile(handle.tif, tileBuf.data(), tx, ty, 0, 0) < 0) continue;
                    uint32_t maxY = std::min(tileH, origH - ty);
                    uint32_t maxX = std::min(tileW, origW - tx);
                    for (uint32_t ly = 0; ly < maxY; ++ly) {
                        uint32_t y = ty + ly;
                        if (y % step != 0) continue;
                        uint32_t oy = y / step;
                        const uint8_t* rowPtr = tileBuf.data() + static_cast<size_t>(ly) * tileW * (bps / 8);
                        for (uint32_t lx = 0; lx < maxX; ++lx) {
                            uint32_t x = tx + lx;
                            if (x % step != 0) continue;
                            uint32_t ox = x / step;
                            float val = readScalarSample(rowPtr, static_cast<int>(lx), bps, fmt);
                            rawMin = std::min(rawMin, val);
                            rawMax = std::max(rawMax, val);
                            out.pixels[static_cast<size_t>(oy) * outW + ox] = val;
                        }
                    }
                }
            }
        } else {
            std::vector<uint8_t> scanline(static_cast<size_t>(TIFFScanlineSize(handle.tif)));
            for (uint32_t y = 0; y < origH; ++y) {
                if (TIFFReadScanline(handle.tif, scanline.data(), y, 0) < 0) {
                    out.error = "Error reading TIFF scanline.";
                    return out;
                }
                if (y % step != 0) continue;
                uint32_t oy = y / step;
                for (uint32_t x = 0, ox = 0; x < origW && ox < outW; x += step, ++ox) {
                    float val = readScalarSample(scanline.data(), static_cast<int>(x), bps, fmt);
                    rawMin = std::min(rawMin, val);
                    rawMax = std::max(rawMax, val);
                    out.pixels[static_cast<size_t>(oy) * outW + ox] = val;
                }
            }
        }

        if (rawMin > rawMax) {
            rawMin = 0.0f;
            rawMax = 1.0f;
        }
        out.dataMin = rawMin;
        out.dataMax = rawMax;

        if (bps == 8) {
            out.nominalMax = 255.0f;
            for (float& p : out.pixels) {
                float n = std::clamp(p / 255.0f, 0.0f, 1.0f);
                p = out.isMinIsWhite ? (1.0f - n) : n;
            }
        } else if (bps == 16) {
            out.nominalMax = 65535.0f;
            for (float& p : out.pixels) {
                float n = std::clamp(p / 65535.0f, 0.0f, 1.0f);
                p = out.isMinIsWhite ? (1.0f - n) : n;
            }
        } else {
            // 32-bit int/float: normalize by observed range
            float span = rawMax - rawMin;
            out.nominalMax = rawMax;
            if (span > 1e-12f) {
                for (float& p : out.pixels) {
                    float n = std::clamp((p - rawMin) / span, 0.0f, 1.0f);
                    p = out.isMinIsWhite ? (1.0f - n) : n;
                }
            } else {
                std::fill(out.pixels.begin(), out.pixels.end(), 0.0f);
            }
        }
    } else if (supportedContigRgb16) {
        out.channels = 4;
        out.nominalMax = 65535.0f;
        out.pixels.assign(static_cast<size_t>(outW) * outH * 4, 1.0f);

        float rawMin = std::numeric_limits<float>::max();
        float rawMax = std::numeric_limits<float>::lowest();
        std::vector<uint8_t> scanline(static_cast<size_t>(TIFFScanlineSize(handle.tif)));

        for (uint32_t y = 0; y < origH; ++y) {
            if (TIFFReadScanline(handle.tif, scanline.data(), y, 0) < 0) {
                out.error = "Error reading 16-bit RGB TIFF scanline.";
                return out;
            }
            if (y % step != 0) continue;
            uint32_t oy = y / step;
            const auto* row16 = reinterpret_cast<const uint16_t*>(scanline.data());
            for (uint32_t x = 0, ox = 0; x < origW && ox < outW; x += step, ++ox) {
                size_t srcIdx = static_cast<size_t>(x) * spp;
                size_t dstIdx = (static_cast<size_t>(oy) * outW + ox) * 4;
                for (int c = 0; c < 3; ++c) {
                    float v = static_cast<float>(row16[srcIdx + c]);
                    rawMin = std::min(rawMin, v);
                    rawMax = std::max(rawMax, v);
                    out.pixels[dstIdx + c] = v / 65535.0f;
                }
                out.pixels[dstIdx + 3] = (spp >= 4) ? (static_cast<float>(row16[srcIdx + 3]) / 65535.0f) : 1.0f;
            }
        }
        out.dataMin = rawMin;
        out.dataMax = rawMax;
    } else {
        // Fallback via libtiff RGBA reader (handles 8-bit RGB, palette, YCbCr, planar separate, etc.)
        out.channels = 4;
        out.nominalMax = 255.0f;
        std::vector<uint32_t> raster(static_cast<size_t>(origW) * origH);
        if (!TIFFReadRGBAImageOriented(handle.tif, origW, origH, raster.data(), ORIENTATION_TOPLEFT, 0)) {
            out.error = "Unsupported TIFF compression or encoding.";
            return out;
        }
        out.pixels.assign(static_cast<size_t>(outW) * outH * 4, 1.0f);
        float rawMin = 255.0f;
        float rawMax = 0.0f;

        for (uint32_t y = 0, oy = 0; y < origH && oy < outH; y += step, ++oy) {
            for (uint32_t x = 0, ox = 0; x < origW && ox < outW; x += step, ++ox) {
                uint32_t abgr = raster[static_cast<size_t>(y) * origW + x];
                float r = static_cast<float>(TIFFGetR(abgr));
                float g = static_cast<float>(TIFFGetG(abgr));
                float b = static_cast<float>(TIFFGetB(abgr));
                float a = static_cast<float>(TIFFGetA(abgr));
                rawMin = std::min({rawMin, r, g, b});
                rawMax = std::max({rawMax, r, g, b});
                size_t dstIdx = (static_cast<size_t>(oy) * outW + ox) * 4;
                out.pixels[dstIdx + 0] = r / 255.0f;
                out.pixels[dstIdx + 1] = g / 255.0f;
                out.pixels[dstIdx + 2] = b / 255.0f;
                out.pixels[dstIdx + 3] = a / 255.0f;
            }
        }
        out.dataMin = rawMin;
        out.dataMax = rawMax;
    }

    computeAutoPercentiles(out.pixels, out.channels, out.autoMin, out.autoMax);
    return out;
}

}  // namespace tifflab
