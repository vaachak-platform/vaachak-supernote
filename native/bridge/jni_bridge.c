#include <jni.h>
#include <stdlib.h>
#include "vaachak_ffi.h"

_Static_assert(sizeof(jint) == sizeof(int32_t), "JNI integer size");

JNIEXPORT jint JNICALL
Java_org_vaachak_supernote_nativebridge_NativeBridge_contractVersion(JNIEnv *env, jclass type) {
    (void)env;
    (void)type;
    return vaachak_contract_version();
}

JNIEXPORT jint JNICALL
Java_org_vaachak_supernote_nativebridge_NativeBridge_pageBytes(JNIEnv *env, jclass type, jint width, jint height) {
    (void)env;
    (void)type;
    return vaachak_page_bytes(width, height);
}

JNIEXPORT jint JNICALL
Java_org_vaachak_supernote_nativebridge_NativeBridge_validateStroke(JNIEnv *env, jclass type, jintArray input) {
    (void)type;
    if (input == NULL) return -1;
    jsize length = (*env)->GetArrayLength(env, input);
    if (length <= 0 || length > VAACHAK_MAX_STROKE_INTS || length % 3 != 0) return -1;
    jint *copy = malloc((size_t)length * sizeof(*copy));
    if (copy == NULL) return -1;
    (*env)->GetIntArrayRegion(env, input, 0, length, copy);
    jint result = -1;
    if (!(*env)->ExceptionCheck(env)) {
        result = vaachak_validate_stroke(copy, (size_t)length);
    }
    free(copy);
    return result;
}
