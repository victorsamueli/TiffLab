#pragma once

#include <cstdint>
#include <string>
#include <vector>

namespace tifflab {

struct TiffMetadata {
    int32_t width = 0;
    int32_t height = 0;
    int32_t channels = 1;       // 1 = grayscale, 4 = RGBA
    int32_t bitDepth = 8;       // 8, 16, or 32
    int32_t sampleFormat = 1;   // 1=uint, 2=int, 3=float
    int32_t pageCount = 1;
    int32_t currentPage = 0;
    bool isMinIsWhite = false;
    std::string error;
};

struct DecodedTiffPage {
    int32_t width = 0;
    int32_t height = 0;
    int32_t originalWidth = 0;
    int32_t originalHeight = 0;
    int32_t channels = 1;       // 1 = grayscale (GL_R32F), 4 = RGBA (GL_RGBA32F)
    int32_t bitDepth = 8;
    int32_t sampleFormat = 1;
    int32_t pageCount = 1;
    int32_t currentPage = 0;
    float dataMin = 0.0f;       // Actual raw minimum in source units
    float dataMax = 1.0f;       // Actual raw maximum in source units
    float nominalMax = 255.0f;  // 255, 65535, or dataMax for float
    float autoMin = 0.0f;       // Normalized [0,1] 0.5th percentile
    float autoMax = 1.0f;       // Normalized [0,1] 99.8th percentile
    bool isMinIsWhite = false;
    std::vector<float> pixels;  // Normalized [0,1] float32 buffer
    std::string error;
};

TiffMetadata inspectTiffFd(int fd, int32_t pageIndex);
DecodedTiffPage decodeTiffFd(int fd, int32_t pageIndex);

}  // namespace tifflab
