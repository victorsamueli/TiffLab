# TiffLab

A clean, dark-mode Android viewer built specifically for **gel documentation (Western blots, DNA/protein gels)** and **microscopy TIFF images**.

Unlike standard Android gallery or fax-TIFF apps that flatten files to 8-bit sRGB, **TiffLab** decodes **8-bit, 16-bit, and 32-bit float TIFFs** (including multi-page stacks) directly into floating-point intensity buffers via native `libtiff` and renders them at 60 fps with **OpenGL ES 3.0**.

## Download & Install (Android)

1. Open the [**Releases**](https://github.com/victorsamueli/TiffLab/releases) page on your Android device.
2. Download the `.apk` asset from the latest release.
3. Tap the downloaded APK and allow **"Install unknown apps"** when prompted by Android.

## Key Features

- **Scientific TIFF Support**: 8-bit, 16-bit (`uint16`/`int16`), and 32-bit float grayscale & RGB/RGBA TIFFs (Uncompressed, LZW, Deflate/ZIP, PackBits), multi-page TIFF stacks with a page slider, plus PNG/JPEG.
- **Non-Destructive 2D Controls**:
  - **Brightness & Contrast** + **Window Min / Max** range sliders + one-tap **Auto-Level**
  - **Color Saturation** (for RGB/fluorescence & LUT images)
  - **Overexposure / Pixel Saturation Highlight** (marks clipped max-intensity pixels in red)
  - **Invert** (dark-on-white ↔ white-on-dark)
  - **LUT Colormaps**: Grayscale, Fire (thermal), and Viridis
- **Interactive 3D Signal View**:
  - Touch-rotatable OpenGL ES 3.0 3D surface plot over the **full image** or a **draggable ROI crop**
  - **Auto Peak-Direction** (dark bands on light backgrounds and bright bands on dark backgrounds both rise upward as peaks)
  - **Z-Height** slider, **3×3 Gaussian smoothing** toggle, LUT coloring, and red clipping peak caps
- **Mobile-First Lab Workflow**:
  - Open `.tif`/`.tiff` files directly from Files, Google Drive, Slack, WhatsApp, or Gmail via Android **"Open with"** / **"Share"**
  - Recent files list with persisted permissions
  - Export/share adjusted 2D views and 3D snapshots as **PNG** without modifying the raw TIFF
  - Built-in **Sample 16-bit Blot** generator for instant testing

## Tech Stack

- **UI**: Kotlin + Jetpack Compose (Material 3 Dark Theme)
- **Native Decoder**: C++20 + JNI + `libtiff` v4.7.0 (built via CMake `FetchContent`) + NDK `zlib`
- **GPU Rendering**: OpenGL ES 3.0 (`GL_R32F` / `GL_RGBA32F` shaders with exact 4-tap bilinear sampling + 3D surface mesh)

## Building from Source

### Prerequisites
- Android Studio / Android SDK (`compileSdk 35`)
- Android NDK `27.2.12479018` and CMake `3.22.1`
- JDK 17 or 21

### Build & Test
```bash
./gradlew testDebugUnitTest assembleDebug
```
The debug APK is generated at `app/build/outputs/apk/debug/app-debug.apk`.

## License

MIT License — see [LICENSE](LICENSE).
