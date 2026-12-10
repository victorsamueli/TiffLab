#include <jni.h>
#include <cstring>
#include "tiff_decoder.h"

extern "C" {

JNIEXPORT jobject JNICALL
Java_com_tifflab_viewer_nativebridge_NativeTiffDecoder_nativeInspectTiff(
        JNIEnv* env,
        jobject /* thiz */,
        jint fd,
        jint pageIndex) {
    tifflab::TiffMetadata meta = tifflab::inspectTiffFd(fd, pageIndex);

    jclass cls = env->FindClass("com/tifflab/viewer/nativebridge/TiffMetadataResult");
    jmethodID ctor = env->GetMethodID(cls, "<init>", "(IIIIIIZLjava/lang/String;)V");
    jstring errStr = meta.error.empty() ? nullptr : env->NewStringUTF(meta.error.c_str());

    return env->NewObject(
        cls,
        ctor,
        meta.width,
        meta.height,
        meta.channels,
        meta.bitDepth,
        meta.sampleFormat,
        meta.pageCount,
        static_cast<jboolean>(meta.isMinIsWhite),
        errStr
    );
}

JNIEXPORT jobject JNICALL
Java_com_tifflab_viewer_nativebridge_NativeTiffDecoder_nativeDecodeTiffPage(
        JNIEnv* env,
        jobject /* thiz */,
        jint fd,
        jint pageIndex) {
    tifflab::DecodedTiffPage decoded = tifflab::decodeTiffFd(fd, pageIndex);

    jclass cls = env->FindClass("com/tifflab/viewer/nativebridge/NativeDecodedImage");
    jmethodID ctor = env->GetMethodID(cls, "<init>", "(IIIIIIIIIFFFFFZ[FLjava/lang/String;)V");

    jfloatArray pixelArray = nullptr;
    if (decoded.error.empty() && !decoded.pixels.empty()) {
        pixelArray = env->NewFloatArray(static_cast<jsize>(decoded.pixels.size()));
        if (pixelArray) {
            env->SetFloatArrayRegion(
                pixelArray,
                0,
                static_cast<jsize>(decoded.pixels.size()),
                decoded.pixels.data()
            );
        }
    }

    jstring errStr = decoded.error.empty() ? nullptr : env->NewStringUTF(decoded.error.c_str());

    return env->NewObject(
        cls,
        ctor,
        decoded.width,
        decoded.height,
        decoded.originalWidth,
        decoded.originalHeight,
        decoded.channels,
        decoded.bitDepth,
        decoded.sampleFormat,
        decoded.pageCount,
        decoded.currentPage,
        decoded.dataMin,
        decoded.dataMax,
        decoded.nominalMax,
        decoded.autoMin,
        decoded.autoMax,
        static_cast<jboolean>(decoded.isMinIsWhite),
        pixelArray,
        errStr
    );
}

}  // extern "C"
