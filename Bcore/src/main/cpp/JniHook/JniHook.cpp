
//
// Created by Milk on 3/8/21.
// Updated for OEM / Android 12+ ART compatibility.
//

#include <jni.h>
#include <cstdint>
#include <cstddef>

#include "JniHook.h"
#include "Log.h"
#include "ArtMethod.h"

static struct {
    int api_level;

    unsigned int art_field_size;
    int art_field_flags_offset;

    unsigned int art_method_size;
    int art_method_flags_offset;
    int art_method_native_offset;

    int class_flags_offset;

    jclass method_utils_class;
    jmethodID get_method_desc_id;
    jmethodID get_method_declaring_class_id;
    jmethodID get_method_name_id;

} HookEnv = {};

static const char *GetMethodDesc(JNIEnv *env, jobject javaMethod) {
    auto desc = reinterpret_cast<jstring>(
            env->CallStaticObjectMethod(
                    HookEnv.method_utils_class,
                    HookEnv.get_method_desc_id,
                    javaMethod
            )
    );

    if (env->ExceptionCheck() || desc == nullptr) {
        return nullptr;
    }

    return env->GetStringUTFChars(desc, nullptr);
}

static const char *GetMethodDeclaringClass(JNIEnv *env, jobject javaMethod) {
    auto desc = reinterpret_cast<jstring>(
            env->CallStaticObjectMethod(
                    HookEnv.method_utils_class,
                    HookEnv.get_method_declaring_class_id,
                    javaMethod
            )
    );

    if (env->ExceptionCheck() || desc == nullptr) {
        return nullptr;
    }

    return env->GetStringUTFChars(desc, nullptr);
}

static const char *GetMethodName(JNIEnv *env, jobject javaMethod) {
    auto desc = reinterpret_cast<jstring>(
            env->CallStaticObjectMethod(
                    HookEnv.method_utils_class,
                    HookEnv.get_method_name_id,
                    javaMethod
            )
    );

    if (env->ExceptionCheck() || desc == nullptr) {
        return nullptr;
    }

    return env->GetStringUTFChars(desc, nullptr);
}

inline static uint32_t GetAccessFlags(const char *art_method) {
    return *reinterpret_cast<const uint32_t *>(
            art_method + HookEnv.art_method_flags_offset
    );
}

inline static bool SetAccessFlags(char *art_method, uint32_t flags) {
    *reinterpret_cast<uint32_t *>(
            art_method + HookEnv.art_method_flags_offset
    ) = flags;

    return true;
}

inline static bool AddAccessFlag(char *art_method, uint32_t flag) {
    uint32_t old_flag = GetAccessFlags(art_method);
    uint32_t new_flag = old_flag | flag;

    return new_flag != old_flag &&
           SetAccessFlags(art_method, new_flag);
}

inline static bool ClearAccessFlag(char *art_method, uint32_t flag) {
    uint32_t old_flag = GetAccessFlags(art_method);
    uint32_t new_flag = old_flag & ~flag;

    return new_flag != old_flag &&
           SetAccessFlags(art_method, new_flag);
}

inline static bool HasAccessFlag(char *art_method, uint32_t flag) {
    uint32_t flags = GetAccessFlags(art_method);

    ALOGD("AccessFlag: flags = 0x%x, flag = 0x%x", flags, flag);

    return (flags & flag) == flag;
}

inline static bool ClearFastNativeFlag(char *art_method) {
    return HookEnv.api_level < __ANDROID_API_P__ &&
           ClearAccessFlag(art_method, kAccFastNative);
}


// ---------------------------------------------------------
// Get ART method pointer
// ---------------------------------------------------------

static void *GetArtMethod(
        JNIEnv *env,
        jclass clazz,
        jmethodID methodId,
        bool is_static
) {
    if (env == nullptr || clazz == nullptr || methodId == nullptr) {
        return nullptr;
    }

    if (HookEnv.api_level >= __ANDROID_API_Q__) {

        jclass executable =
                env->FindClass("java/lang/reflect/Executable");

        if (executable == nullptr || env->ExceptionCheck()) {
            return nullptr;
        }

        jfieldID artId =
                env->GetFieldID(executable, "artMethod", "J");

        if (artId == nullptr || env->ExceptionCheck()) {
            env->DeleteLocalRef(executable);
            return nullptr;
        }

        jobject method = env->ToReflectedMethod(
                clazz,
                methodId,
                is_static ? JNI_TRUE : JNI_FALSE
        );

        if (method == nullptr || env->ExceptionCheck()) {
            env->DeleteLocalRef(executable);
            return nullptr;
        }

        jlong artMethod = env->GetLongField(method, artId);

        env->DeleteLocalRef(method);
        env->DeleteLocalRef(executable);

        if (env->ExceptionCheck()) {
            return nullptr;
        }

        return reinterpret_cast<void *>(artMethod);
    }

    return methodId;
}


// ---------------------------------------------------------
// Get ART field pointer
// ---------------------------------------------------------

static void *GetFieldMethod(JNIEnv *env, jobject field) {
    if (env == nullptr || field == nullptr) {
        return nullptr;
    }

    if (HookEnv.api_level >= __ANDROID_API_Q__) {

        jclass fieldClass =
                env->FindClass("java/lang/reflect/Field");

        if (fieldClass == nullptr || env->ExceptionCheck()) {
            return nullptr;
        }

        jmethodID getArtField =
                env->GetMethodID(fieldClass, "getArtField", "()J");

        if (getArtField == nullptr || env->ExceptionCheck()) {
            env->DeleteLocalRef(fieldClass);
            return nullptr;
        }

        jlong artField =
                env->CallLongMethod(field, getArtField);

        env->DeleteLocalRef(fieldClass);

        if (env->ExceptionCheck()) {
            return nullptr;
        }

        return reinterpret_cast<void *>(artField);
    }

    return env->FromReflectedField(field);
}


// ---------------------------------------------------------
// Determine whether a reflected method is static
// ---------------------------------------------------------

static bool IsReflectedMethodStatic(JNIEnv *env, jobject method) {
    if (env == nullptr || method == nullptr) {
        return false;
    }

    jclass methodClass =
            env->FindClass("java/lang/reflect/Method");

    if (methodClass == nullptr || env->ExceptionCheck()) {
        return false;
    }

    jmethodID getModifiers =
            env->GetMethodID(methodClass, "getModifiers", "()I");

    if (getModifiers == nullptr || env->ExceptionCheck()) {
        env->DeleteLocalRef(methodClass);
        return false;
    }

    jint modifiers = env->CallIntMethod(method, getModifiers);

    env->DeleteLocalRef(methodClass);

    if (env->ExceptionCheck()) {
        return false;
    }

    // java.lang.reflect.Modifier.STATIC = 0x0008
    return (modifiers & 0x0008) != 0;
}


// ---------------------------------------------------------
// Check ART method flags
// ---------------------------------------------------------

bool CheckFlags(void *artMethod) {
    if (artMethod == nullptr) {
        ALOGE("CheckFlags: ART method pointer is null");
        return false;
    }

    char *method = static_cast<char *>(artMethod);

    if (!HasAccessFlag(method, kAccNative)) {
        ALOGE("not native method");
        return false;
    }

    ClearFastNativeFlag(method);

    return true;
}


// ---------------------------------------------------------
// Hook using reflected Java Method
// ---------------------------------------------------------

void JniHook::HookJniFun(
        JNIEnv *env,
        jobject java_method,
        void *new_fun,
        void **orig_fun,
        bool is_static
) {
    const char *class_name =
            GetMethodDeclaringClass(env, java_method);

    const char *method_name =
            GetMethodName(env, java_method);

    const char *sign =
            GetMethodDesc(env, java_method);

    if (class_name == nullptr ||
        method_name == nullptr ||
        sign == nullptr) {
        ALOGE("Failed to get reflected method information");
        return;
    }

    HookJniFun(
            env,
            class_name,
            method_name,
            sign,
            new_fun,
            orig_fun,
            is_static
    );
}


// ---------------------------------------------------------
// Main JNI hook
// ---------------------------------------------------------

void JniHook::HookJniFun(
        JNIEnv *env,
        const char *class_name,
        const char *method_name,
        const char *sign,
        void *new_fun,
        void **orig_fun,
        bool is_static
) {
    if (HookEnv.art_method_native_offset == 0) {
        return;
    }

    if (env == nullptr ||
        class_name == nullptr ||
        method_name == nullptr ||
        sign == nullptr ||
        orig_fun == nullptr) {
        ALOGE("Invalid JNI hook arguments");
        return;
    }

    jclass clazz = env->FindClass(class_name);

    if (clazz == nullptr || env->ExceptionCheck()) {
        ALOGD("findClass fail: %s %s", class_name, method_name);
        env->ExceptionClear();
        return;
    }

    jmethodID method = nullptr;

    if (is_static) {
        method = env->GetStaticMethodID(clazz, method_name, sign);
    } else {
        method = env->GetMethodID(clazz, method_name, sign);
    }

    if (method == nullptr || env->ExceptionCheck()) {
        env->ExceptionClear();
        ALOGD("get method id fail: %s %s", class_name, method_name);
        env->DeleteLocalRef(clazz);
        return;
    }

    JNINativeMethod gMethods[] = {
            {
                    const_cast<char *>(method_name),
                    const_cast<char *>(sign),
                    new_fun
            }
    };

    auto artMethod = reinterpret_cast<uintptr_t *>(
            GetArtMethod(env, clazz, method, is_static)
    );

    if (artMethod == nullptr) {
        ALOGE("GetArtMethod failed: %s %s", class_name, method_name);
        env->DeleteLocalRef(clazz);
        return;
    }

    if (!CheckFlags(artMethod)) {
        ALOGE("check flags error. class: %s, method: %s",
              class_name, method_name);

        env->DeleteLocalRef(clazz);
        return;
    }

    *orig_fun = reinterpret_cast<void *>(
            artMethod[HookEnv.art_method_native_offset]
    );

    if (env->RegisterNatives(clazz, gMethods, 1) < 0 ||
        env->ExceptionCheck()) {

        ALOGE("jni hook error. class: %s, method: %s",
              class_name, method_name);

        env->ExceptionClear();
        env->DeleteLocalRef(clazz);
        return;
    }

    if (HookEnv.api_level == __ANDROID_API_O__ ||
        HookEnv.api_level == __ANDROID_API_O_MR1__) {
        AddAccessFlag(
                reinterpret_cast<char *>(artMethod),
                kAccFastNative
        );
    }

    ALOGD("register class: %s, method: %s success!",
          class_name, method_name);

    env->DeleteLocalRef(clazz);
}


// ---------------------------------------------------------
// Dummy native methods used to calculate ART offsets
// ---------------------------------------------------------

__attribute__((section(".mytext"))) JNICALL
void native_offset(JNIEnv *env, jclass obj) {
}

__attribute__((section(".mytext"))) JNICALL
void native_offset2(JNIEnv *env, jclass obj) {
}


// ---------------------------------------------------------
// Set reflected method accessible
// ---------------------------------------------------------

__attribute__((section(".mytext"))) JNICALL
void set_method_accessible(
        JNIEnv *env,
        jclass obj,
        jclass clazz,
        jobject method
) {
    if (env == nullptr || clazz == nullptr || method == nullptr) {
        return;
    }

    jmethodID methodId = env->FromReflectedMethod(method);

    if (methodId == nullptr || env->ExceptionCheck()) {
        return;
    }

    // Determine the real static/instance status of this method.
    bool is_static = IsReflectedMethodStatic(env, method);

    if (env->ExceptionCheck()) {
        env->ExceptionClear();
        return;
    }

    char *art_method = static_cast<char *>(
            GetArtMethod(env, clazz, methodId, is_static)
    );

    if (art_method == nullptr) {
        ALOGE("set_method_accessible: GetArtMethod failed");
        return;
    }

    AddAccessFlag(art_method, kAccPublic);

    if (HookEnv.api_level >= __ANDROID_API_Q__) {
        AddAccessFlag(art_method, kAccPublicApi);
    }
}


// ---------------------------------------------------------
// Set reflected field accessible
// ---------------------------------------------------------

__attribute__((section(".mytext"))) JNICALL
void set_field_accessible(
        JNIEnv *env,
        jclass obj,
        jclass clazz,
        jobject field
) {
    char *artField = static_cast<char *>(
            GetFieldMethod(env, field)
    );

    if (artField == nullptr) {
        return;
    }

    AddAccessFlag(artField, kAccPublic);

    if (HookEnv.api_level >= __ANDROID_API_Q__) {
        AddAccessFlag(artField, kAccPublicApi);
    }

    ClearAccessFlag(artField, kAccFinal);
}


// ---------------------------------------------------------
// Register JNI methods
// ---------------------------------------------------------

void registerNative(JNIEnv *env) {
    jclass clazz =
            env->FindClass("com/ztcore/jnihook/jni/JniHook");

    if (clazz == nullptr || env->ExceptionCheck()) {
        ALOGE("JniHook class not found");
        env->ExceptionClear();
        return;
    }

    JNINativeMethod gMethods[] = {
            {
                    "nativeOffset",
                    "()V",
                    (void *) native_offset
            },
            {
                    "nativeOffset2",
                    "()V",
                    (void *) native_offset2
            },
            {
                    "setAccessible",
                    "(Ljava/lang/Class;Ljava/lang/reflect/Method;)V",
                    (void *) set_method_accessible
            },
            {
                    "setAccessible",
                    "(Ljava/lang/Class;Ljava/lang/reflect/Field;)V",
                    (void *) set_field_accessible
            }
    };

    if (env->RegisterNatives(
            clazz,
            gMethods,
            sizeof(gMethods) / sizeof(gMethods[0])
    ) < 0 || env->ExceptionCheck()) {

        ALOGE("jni register error");
        env->ExceptionClear();
    }

    env->DeleteLocalRef(clazz);
}


// ---------------------------------------------------------
// Initialize JNI hook
// ---------------------------------------------------------

void JniHook::InitJniHook(JNIEnv *env, int api_level) {
    if (env == nullptr) {
        return;
    }

    HookEnv.api_level = api_level;

    registerNative(env);

    jclass clazz =
            env->FindClass("com/ztcore/jnihook/jni/JniHook");

    if (clazz == nullptr || env->ExceptionCheck()) {
        ALOGE("InitJniHook: JniHook class not found");
        env->ExceptionClear();
        return;
    }

    jmethodID nativeOffsetId =
            env->GetStaticMethodID(clazz, "nativeOffset", "()V");

    jmethodID nativeOffset2Id =
            env->GetStaticMethodID(clazz, "nativeOffset2", "()V");

    jfieldID nativeOffsetFieldId =
            env->GetStaticFieldID(clazz, "NATIVE_OFFSET", "I");

    jfieldID nativeOffsetField2Id =
            env->GetStaticFieldID(clazz, "NATIVE_OFFSET_2", "I");

    if (nativeOffsetId == nullptr ||
        nativeOffset2Id == nullptr ||
        nativeOffsetFieldId == nullptr ||
        nativeOffsetField2Id == nullptr ||
        env->ExceptionCheck()) {

        ALOGE("InitJniHook: failed to find offset members");
        env->ExceptionClear();
        env->DeleteLocalRef(clazz);
        return;
    }

    jobject reflectedField1 =
            env->ToReflectedField(clazz, nativeOffsetFieldId, JNI_TRUE);

    jobject reflectedField2 =
            env->ToReflectedField(clazz, nativeOffsetField2Id, JNI_TRUE);

    if (reflectedField1 == nullptr ||
        reflectedField2 == nullptr ||
        env->ExceptionCheck()) {

        ALOGE("InitJniHook: failed to reflect offset fields");
        env->ExceptionClear();
        env->DeleteLocalRef(clazz);
        return;
    }

    void *nativeOffsetField =
            GetFieldMethod(env, reflectedField1);

    void *nativeOffsetField2 =
            GetFieldMethod(env, reflectedField2);

    env->DeleteLocalRef(reflectedField1);
    env->DeleteLocalRef(reflectedField2);

    if (nativeOffsetField == nullptr ||
        nativeOffsetField2 == nullptr) {

        ALOGE("InitJniHook: failed to get ART field pointers");
        env->DeleteLocalRef(clazz);
        return;
    }

    uintptr_t fieldAddress1 =
            reinterpret_cast<uintptr_t>(nativeOffsetField);

    uintptr_t fieldAddress2 =
            reinterpret_cast<uintptr_t>(nativeOffsetField2);

    if (fieldAddress2 <= fieldAddress1) {
        ALOGE("InitJniHook: invalid ART field layout");
        env->DeleteLocalRef(clazz);
        return;
    }

    HookEnv.art_field_size =
            static_cast<unsigned int>(fieldAddress2 - fieldAddress1);


    // Both dummy native methods are STATIC.
    void *nativeOffset =
            GetArtMethod(env, clazz, nativeOffsetId, true);

    void *nativeOffset2 =
            GetArtMethod(env, clazz, nativeOffset2Id, true);

    if (nativeOffset == nullptr || nativeOffset2 == nullptr) {
        ALOGE("InitJniHook: failed to get ART method pointers");
        env->DeleteLocalRef(clazz);
        return;
    }

    uintptr_t methodAddress1 =
            reinterpret_cast<uintptr_t>(nativeOffset);

    uintptr_t methodAddress2 =
            reinterpret_cast<uintptr_t>(nativeOffset2);

    if (methodAddress2 <= methodAddress1) {
        ALOGE("InitJniHook: invalid ART method layout");
        env->DeleteLocalRef(clazz);
        return;
    }

    HookEnv.art_method_size =
            static_cast<unsigned int>(methodAddress2 - methodAddress1);


    // -----------------------------------------------------
    // Calculate native function offset
    // -----------------------------------------------------

    auto artMethod =
            reinterpret_cast<uintptr_t *>(nativeOffset);

    const size_t methodWords =
            HookEnv.art_method_size / sizeof(uintptr_t);

    HookEnv.art_method_native_offset = 0;

    size_t i = 0;

    for (i = 0; i < methodWords; ++i) {
        if (reinterpret_cast<void *>(artMethod[i]) ==
            reinterpret_cast<void *>(native_offset)) {

            HookEnv.art_method_native_offset =
                    static_cast<int>(i);

            break;
        }
    }

    if (i == methodWords) {
        ALOGE("InitJniHook: art_method_native_offset not found");
        env->DeleteLocalRef(clazz);
        return;
    }


    // -----------------------------------------------------
    // Calculate ART method access_flags_ offset
    // -----------------------------------------------------

    uint32_t expected_method_flags =
            kAccPublic | kAccStatic | kAccNative | kAccFinal;

    char *start =
            reinterpret_cast<char *>(nativeOffset);

    const size_t methodFlagWords =
            HookEnv.art_method_size / sizeof(uint32_t);

    HookEnv.art_method_flags_offset = -1;

    for (i = 1; i < methodFlagWords; ++i) {
        uint32_t value = *reinterpret_cast<uint32_t *>(
                start + i * sizeof(uint32_t)
        );

        if ((value & expected_method_flags) ==
            expected_method_flags) {

            HookEnv.art_method_flags_offset =
                    static_cast<int>(i * sizeof(uint32_t));

            break;
        }
    }

    if (HookEnv.art_method_flags_offset < 0) {
        ALOGE("InitJniHook: art_method_flags_offset scan failed. "
              "Using fallback offset 4.");

        HookEnv.art_method_flags_offset = 4;
    }


    // -----------------------------------------------------
    // Calculate ART field access_flags_ offset
    // -----------------------------------------------------

    uint32_t expected_field_flags =
            kAccPublic | kAccStatic | kAccFinal;

    char *fieldStart =
            reinterpret_cast<char *>(nativeOffsetField);

    const size_t fieldFlagWords =
            HookEnv.art_field_size / sizeof(uint32_t);

    HookEnv.art_field_flags_offset = -1;

    for (i = 1; i < fieldFlagWords; ++i) {
        uint32_t value = *reinterpret_cast<uint32_t *>(
                fieldStart + i * sizeof(uint32_t)
        );

        if ((value & expected_field_flags) ==
            expected_field_flags) {

            HookEnv.art_field_flags_offset =
                    static_cast<int>(i * sizeof(uint32_t));

            break;
        }
    }

    if (HookEnv.art_field_flags_offset < 0) {
        ALOGE("InitJniHook: art_field_flags_offset not found");
        env->DeleteLocalRef(clazz);
        return;
    }


    // -----------------------------------------------------
    // Initialize MethodUtils
    // -----------------------------------------------------

    HookEnv.method_utils_class =
            env->FindClass("com/ztcore/jnihook/MethodUtils");

    if (HookEnv.method_utils_class == nullptr ||
        env->ExceptionCheck()) {

        ALOGE("InitJniHook: MethodUtils class not found");
        env->ExceptionClear();
        env->DeleteLocalRef(clazz);
        return;
    }

    HookEnv.get_method_desc_id =
            env->GetStaticMethodID(
                    HookEnv.method_utils_class,
                    "getDesc",
                    "(Ljava/lang/reflect/Method;)Ljava/lang/String;"
            );

    HookEnv.get_method_declaring_class_id =
            env->GetStaticMethodID(
                    HookEnv.method_utils_class,
                    "getDeclaringClass",
                    "(Ljava/lang/reflect/Method;)Ljava/lang/String;"
            );

    HookEnv.get_method_name_id =
            env->GetStaticMethodID(
                    HookEnv.method_utils_class,
                    "getMethodName",
                    "(Ljava/lang/reflect/Method;)Ljava/lang/String;"
            );

    if (HookEnv.get_method_desc_id == nullptr ||
        HookEnv.get_method_declaring_class_id == nullptr ||
        HookEnv.get_method_name_id == nullptr ||
        env->ExceptionCheck()) {

        ALOGE("InitJniHook: MethodUtils methods not found");
        env->ExceptionClear();
        env->DeleteLocalRef(clazz);
        return;
    }

    ALOGD("InitJniHook completed. API=%d, method_size=%u, field_size=%u, "
          "native_offset=%d, method_flags_offset=%d, field_flags_offset=%d",
          HookEnv.api_level,
          HookEnv.art_method_size,
          HookEnv.art_field_size,
          HookEnv.art_method_native_offset,
          HookEnv.art_method_flags_offset,
          HookEnv.art_field_flags_offset);

    env->DeleteLocalRef(clazz);
}
