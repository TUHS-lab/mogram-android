// Mogram: мост Java и tinyasr. Одна запись за вызов, в фоновом потоке.
#include <jni.h>
#include <stdlib.h>
#include <string.h>
#include "include/tinyasr.h"

JNIEXPORT jlong JNICALL Java_org_telegram_messenger_mogram_LocalAsr_nativeLoad(JNIEnv *env, jclass cls, jbyteArray asr, jbyteArray vad, jint threads) {
    jbyte *a = (*env)->GetByteArrayElements(env, asr, NULL);
    jbyte *v = (*env)->GetByteArrayElements(env, vad, NULL);
    tinyasr_models *models = NULL;
    char error[256] = {0};
    if (a && v) {
        models = tinyasr_load((const uint8_t *) a, (size_t) (*env)->GetArrayLength(env, asr),
                              (const uint8_t *) v, (size_t) (*env)->GetArrayLength(env, vad), error, sizeof(error));
    }
    if (a) (*env)->ReleaseByteArrayElements(env, asr, a, JNI_ABORT);
    if (v) (*env)->ReleaseByteArrayElements(env, vad, v, JNI_ABORT);
    tinyasr_set_threads(models, (uint32_t) threads);
    return (jlong) (intptr_t) models;
}

// Куски результата: каждый это JSON-массив слов в UTF-8.
JNIEXPORT jobjectArray JNICALL Java_org_telegram_messenger_mogram_LocalAsr_nativeRecognize(JNIEnv *env, jclass cls, jlong handle, jfloatArray pcm) {
    jfloat *samples = (*env)->GetFloatArrayElements(env, pcm, NULL);
    if (!samples) return NULL;
    tinyasr_file *file = tinyasr_file_new((const tinyasr_models *) (intptr_t) handle, samples,
                                          (size_t) (*env)->GetArrayLength(env, pcm), NULL, 4);
    (*env)->ReleaseFloatArrayElements(env, pcm, samples, JNI_ABORT);
    if (!file) return NULL;
    char **pieces = NULL;
    size_t count = 0;
    const char *piece;
    while ((piece = tinyasr_file_next(file)) != NULL) {
        char **grown = realloc(pieces, (count + 1) * sizeof(char *));
        if (!grown) break;
        pieces = grown;
        pieces[count] = strdup(piece);
        if (!pieces[count]) break;
        count++;
    }
    tinyasr_file_free(file);
    jobjectArray result = (*env)->NewObjectArray(env, (jsize) count, (*env)->FindClass(env, "[B"), NULL);
    for (size_t i = 0; i < count; i++) {
        jsize length = (jsize) strlen(pieces[i]);
        if (result) {
            jbyteArray bytes = (*env)->NewByteArray(env, length);
            if (bytes) {
                (*env)->SetByteArrayRegion(env, bytes, 0, length, (const jbyte *) pieces[i]);
                (*env)->SetObjectArrayElement(env, result, (jsize) i, bytes);
                (*env)->DeleteLocalRef(env, bytes);
            }
        }
        free(pieces[i]);
    }
    free(pieces);
    return result;
}
