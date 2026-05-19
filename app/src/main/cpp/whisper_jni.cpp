#include <jni.h>
#include <android/log.h>

#include "whisper.h"

#define TAG "EgoridzeWhisper"
#define LOGI(...) __android_log_print(ANDROID_LOG_INFO, TAG, __VA_ARGS__)

extern "C"
JNIEXPORT jlong JNICALL
Java_com_example_egoridze_agent_audio_WhisperLib_initContext(
        JNIEnv *env,
        jobject thiz,
        jstring model_path_str
) {
    (void) thiz;
    const char *model_path_chars = env->GetStringUTFChars(model_path_str, nullptr);
    struct whisper_context *context = whisper_init_from_file_with_params(
            model_path_chars,
            whisper_context_default_params()
    );
    env->ReleaseStringUTFChars(model_path_str, model_path_chars);
    return reinterpret_cast<jlong>(context);
}

extern "C"
JNIEXPORT void JNICALL
Java_com_example_egoridze_agent_audio_WhisperLib_freeContext(
        JNIEnv *env,
        jobject thiz,
        jlong context_ptr
) {
    (void) env;
    (void) thiz;
    whisper_free(reinterpret_cast<struct whisper_context *>(context_ptr));
}

extern "C"
JNIEXPORT void JNICALL
Java_com_example_egoridze_agent_audio_WhisperLib_fullTranscribe(
        JNIEnv *env,
        jobject thiz,
        jlong context_ptr,
        jint num_threads,
        jfloatArray audio_data
) {
    (void) thiz;
    struct whisper_context *context = reinterpret_cast<struct whisper_context *>(context_ptr);
    jfloat *audio_data_arr = env->GetFloatArrayElements(audio_data, nullptr);
    const jsize audio_data_length = env->GetArrayLength(audio_data);

    struct whisper_full_params params = whisper_full_default_params(WHISPER_SAMPLING_GREEDY);
    params.print_realtime = false;
    params.print_progress = false;
    params.print_timestamps = false;
    params.print_special = false;
    params.translate = false;
    params.language = "auto";
    params.n_threads = num_threads;
    params.offset_ms = 0;
    params.no_context = true;
    params.single_segment = false;

    whisper_reset_timings(context);
    if (whisper_full(context, params, audio_data_arr, audio_data_length) != 0) {
        LOGI("Failed to run whisper_full");
    } else {
        whisper_print_timings(context);
    }

    env->ReleaseFloatArrayElements(audio_data, audio_data_arr, JNI_ABORT);
}

extern "C"
JNIEXPORT jint JNICALL
Java_com_example_egoridze_agent_audio_WhisperLib_getTextSegmentCount(
        JNIEnv *env,
        jobject thiz,
        jlong context_ptr
) {
    (void) env;
    (void) thiz;
    struct whisper_context *context = reinterpret_cast<struct whisper_context *>(context_ptr);
    return whisper_full_n_segments(context);
}

extern "C"
JNIEXPORT jstring JNICALL
Java_com_example_egoridze_agent_audio_WhisperLib_getTextSegment(
        JNIEnv *env,
        jobject thiz,
        jlong context_ptr,
        jint index
) {
    (void) thiz;
    struct whisper_context *context = reinterpret_cast<struct whisper_context *>(context_ptr);
    const char *text = whisper_full_get_segment_text(context, index);
    return env->NewStringUTF(text);
}

extern "C"
JNIEXPORT jstring JNICALL
Java_com_example_egoridze_agent_audio_WhisperLib_getSystemInfo(
        JNIEnv *env,
        jobject thiz
) {
    (void) thiz;
    return env->NewStringUTF(whisper_print_system_info());
}
