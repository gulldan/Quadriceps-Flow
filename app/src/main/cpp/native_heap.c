#include <android/api-level.h>
#include <jni.h>
#include <malloc.h>

JNIEXPORT void JNICALL
Java_com_gigaflow_voice_asr_NativeHeap_releaseUnusedPages(JNIEnv *env, jobject receiver) {
    // Full purging is available from API 34. Older supported devices have M_PURGE.
    mallopt(android_get_device_api_level() >= 34 ? M_PURGE_ALL : M_PURGE, 0);
}
