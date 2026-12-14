#include "oxorany.h"
#include "BoxCore.h"
#include "Log.h"
#include "IO.h"

#include <jni.h>

#include <JniHook/JniHook.h>
#include <Hook/VMClassLoaderHook.h>
#include <Hook/UnixFileSystemHook.h>
#include <Hook/BinderHook.h>
#include <Hook/DexFileHook.h>
#include <Hook/RuntimeHook.h>

#include "Utils/HexDump.h"
#include "SandHook/obfuscate.h"
#include "hidden_api.h"

#include <signal.h>
#include <stddef.h>
#include <stdint.h>
#include <string.h>

#include <errno.h>
#include <limits.h>
#include <sys/prctl.h>
#include <sys/syscall.h>
#include <sys/types.h>
#include <linux/filter.h>
#include <linux/seccomp.h>
#include <ucontext.h>
#define LOG_TAG "BthreadMain"
#define LOGE(...) __android_log_print(ANDROID_LOG_ERROR, LOG_TAG, __VA_ARGS__)

#define SECMAGIC 0xdeadbeef

struct {

    JavaVM *vm;

    jclass NativeCoreClass;

    jmethodID getCallingUidId;

    jmethodID redirectPathString;

    jmethodID redirectPathFile;

    jmethodID loadEmptyDex;

    jmethodID loadEmptyDexL;

    int api_level;

} VMEnv;


/*
 * ============================================================
 * JNI HELPERS
 * ============================================================
 */
JNIEnv *getEnv() {

    if (VMEnv.vm == nullptr) {
        return nullptr;
    }

    JNIEnv *env = nullptr;

    jint result =
            VMEnv.vm->GetEnv(
                    reinterpret_cast<void **>(&env),
                    JNI_VERSION_1_6
            );

    if (result != JNI_OK) {
        return nullptr;
    }

    return env;
}


JNIEnv *ensureEnvCreated() {

    JNIEnv *env =
            getEnv();


    if (env == nullptr) {

#if defined(__ANDROID__)

        if (VMEnv.vm == nullptr) {
            return nullptr;
        }

        if (VMEnv.vm->AttachCurrentThread(
                &env,
                nullptr
        ) != JNI_OK) {

            return nullptr;
        }

#endif
    }


    return env;
}


/*
 * ============================================================
 * EXISTING SDK METHODS
 * ============================================================
 */

jstring MundoSdk(
        JNIEnv *env,
        jclass clazz
) {

    return env->NewStringUTF(
            OBFUSCATE(
                    "https://carbonpanel.xyz/connect"
            )
    );
}


int BoxCore::getCallingUid(
        JNIEnv *env,
        int orig
) {

    env =
            ensureEnvCreated();

    if (env == nullptr
            || VMEnv.NativeCoreClass == nullptr) {
        return orig;
    }


    return env->CallStaticIntMethod(
            VMEnv.NativeCoreClass,
            VMEnv.getCallingUidId,
            orig
    );
}


jstring BoxCore::redirectPathString(
        JNIEnv *env,
        jstring path
) {

    env =
            ensureEnvCreated();

    if (env == nullptr
            || VMEnv.NativeCoreClass == nullptr) {
        return path;
    }


    return (jstring)
            env->CallStaticObjectMethod(
                    VMEnv.NativeCoreClass,
                    VMEnv.redirectPathString,
                    path
            );
}


jobject BoxCore::redirectPathFile(
        JNIEnv *env,
        jobject path
) {

    env =
            ensureEnvCreated();

    if (env == nullptr
            || VMEnv.NativeCoreClass == nullptr) {
        return path;
    }


    return env->CallStaticObjectMethod(
            VMEnv.NativeCoreClass,
            VMEnv.redirectPathFile,
            path
    );
}


jlongArray BoxCore::loadEmptyDex(
        JNIEnv *env
) {

    env =
            ensureEnvCreated();

    if (env == nullptr
            || VMEnv.NativeCoreClass == nullptr) {
        return nullptr;
    }


    return (jlongArray)
            env->CallStaticObjectMethod(
                    VMEnv.NativeCoreClass,
                    VMEnv.loadEmptyDex
            );
}


int BoxCore::getApiLevel() {
    return VMEnv.api_level;
}


JavaVM *BoxCore::getJavaVM() {
    return VMEnv.vm;
}


/*
 * ============================================================
 * NATIVE HOOK INITIALIZATION
 * ============================================================
 */
void nativeHook(
        JNIEnv *env
) {

    BaseHook::init(env);

    UnixFileSystemHook::init(env);

    VMClassLoaderHook::init(env);

    /*
     * RuntimeHook remains disabled, as in your original code.
     */
    // RuntimeHook::init(env);

    BinderHook::init(env);

    DexFileHook::init(env);
}


/*
 * ============================================================
 * XPOSED HIDING
 * ============================================================
 */
void hideXposed(
        JNIEnv *env,
        jclass clazz
) {

    ALOGD(
            "set hideXposed"
    );

    VMClassLoaderHook::hideXposed();
}


/*
 * ============================================================
 * NATIVE INITIALIZATION
 * ============================================================
 */
void init(
        JNIEnv *env,
        jobject clazz,
        jint api_level
) {

    ALOGD(
            "NativeCore init."
    );


    VMEnv.api_level =
            api_level;


    jclass localClass =
            env->FindClass(
                    VMCORE_CLASS
            );


    if (localClass == nullptr) {
        return;
    }


    VMEnv.NativeCoreClass =
            (jclass)
            env->NewGlobalRef(
                    localClass
            );


    VMEnv.getCallingUidId =
            env->GetStaticMethodID(
                    VMEnv.NativeCoreClass,
                    "getCallingUid",
                    "(I)I"
            );


    VMEnv.redirectPathString =
            env->GetStaticMethodID(
                    VMEnv.NativeCoreClass,
                    "redirectPath",
                    "(Ljava/lang/String;)"
                    "Ljava/lang/String;"
            );


    VMEnv.redirectPathFile =
            env->GetStaticMethodID(
                    VMEnv.NativeCoreClass,
                    "redirectPath",
                    "(Ljava/io/File;)"
                    "Ljava/io/File;"
            );


    JniHook::InitJniHook(
            env,
            api_level
    );
}


/*
 * ============================================================
 * ADD NATIVE IO RULE
 * ============================================================
 */
void addIORule(
        JNIEnv *env,
        jclass clazz,
        jstring target_path,
        jstring relocate_path
) {

    if (env == nullptr
            || target_path == nullptr
            || relocate_path == nullptr) {
        return;
    }


    const char *targetChars =
            env->GetStringUTFChars(
                    target_path,
                    JNI_FALSE
            );

    const char *relocateChars =
            env->GetStringUTFChars(
                    relocate_path,
                    JNI_FALSE
            );


    if (targetChars != nullptr
            && relocateChars != nullptr) {

        IO::addRule(
                targetChars,
                relocateChars
        );
    }


    /*
     * IMPORTANT:
     *
     * Release the JNI string buffers.
     */
    if (targetChars != nullptr) {

        env->ReleaseStringUTFChars(
                target_path,
                targetChars
        );
    }


    if (relocateChars != nullptr) {

        env->ReleaseStringUTFChars(
                relocate_path,
                relocateChars
        );
    }
}


/*
 * ============================================================
 * ENABLE NORMAL JAVA/NATIVE IO
 * ============================================================
 */
void enableIO(
        JNIEnv *env,
        jclass clazz
) {

    ALOGD(
            "set enableIO"
    );


    IO::init(env);

    nativeHook(env);
}


/*
 * ============================================================
 * HIDDEN API
 * ============================================================
 */
bool disableHiddenApi(
        JNIEnv *env,
        jclass clazz
) {

    ALOGD(
            "set disableHiddenApi"
    );


    if (!disable_hidden_api(env)) {

        ALOGD(
                "set disableHiddenApi Fail!!!"
        );

        return false;
    }


    return true;
}


/*
 * ============================================================
 * DIRECT SYSCALL
 * ============================================================
 *
 * Used by the seccomp SIGSYS handler.
 */
#if defined(__aarch64__)

uint64_t OriSyscall(
        uint64_t num,
        uint64_t SYSARG_1,
        uint64_t SYSARG_2,
        uint64_t SYSARG_3,
        uint64_t SYSARG_4,
        uint64_t SYSARG_5,
        uint64_t SYSARG_6
) {

    uint64_t x0;


    __asm__ volatile(
            "mov x8, %1\n\t"
            "mov x0, %2\n\t"
            "mov x1, %3\n\t"
            "mov x2, %4\n\t"
            "mov x3, %5\n\t"
            "mov x4, %6\n\t"
            "mov x5, %7\n\t"
            "svc #0\n\t"
            "mov %0, x0\n\t"

            : "=r"(x0)

            : "r"(num),
              "r"(SYSARG_1),
              "r"(SYSARG_2),
              "r"(SYSARG_3),
              "r"(SYSARG_4),
              "r"(SYSARG_5),
              "r"(SYSARG_6)

            : "x8",
              "x0",
              "x1",
              "x2",
              "x3",
              "x4",
              "x5"
    );


    return x0;
}

#elif defined(__arm__)

uint32_t OriSyscall(
        uint32_t num,
        uint32_t SYSARG_1,
        uint32_t SYSARG_2,
        uint32_t SYSARG_3,
        uint32_t SYSARG_4,
        uint32_t SYSARG_5,
        uint32_t SYSARG_6
) {

    uint32_t x0;


    __asm__ volatile(
            "mov r7, %1\n\t"
            "mov r0, %2\n\t"
            "mov r1, %3\n\t"
            "mov r2, %4\n\t"
            "mov r3, %5\n\t"
            "mov r4, %6\n\t"
            "mov r5, %7\n\t"
            "svc #0\n\t"
            "mov %0, r0\n\t"

            : "=r"(x0)

            : "r"(num),
              "r"(SYSARG_1),
              "r"(SYSARG_2),
              "r"(SYSARG_3),
              "r"(SYSARG_4),
              "r"(SYSARG_5),
              "r"(SYSARG_6)

            : "r7",
              "r0",
              "r1",
              "r2",
              "r3",
              "r4",
              "r5"
    );


    return x0;
}

#else

#error "Unsupported architecture"

#endif


/*
 * ============================================================
 * SIGSYS HANDLER
 * ============================================================
 *
 * Handles the syscalls that are trapped by our seccomp filter.
 *
 * IMPORTANT:
 *
 * No JNI.
 * No malloc.
 * No mutex.
 * No std::string.
 * No logging.
 *
 * The actual pathname redirection is performed by:
 *
 *     IO::redirectPathForSyscall()
 */
void sig_callback(
        int signo,
        siginfo_t *info,
        void *data
) {

    if (info == nullptr
            || data == nullptr) {
        return;
    }


#if defined(__aarch64__)

    ucontext_t *context =
            reinterpret_cast<ucontext_t *>(
                    data
            );


    unsigned long syscall_number =
            context->uc_mcontext.regs[8];


    unsigned long arg1 =
            context->uc_mcontext.regs[0];

    unsigned long arg2 =
            context->uc_mcontext.regs[1];

    unsigned long arg3 =
            context->uc_mcontext.regs[2];

    unsigned long arg4 =
            context->uc_mcontext.regs[3];

#elif defined(__arm__)

    ucontext_t *context =
            reinterpret_cast<ucontext_t *>(
                    data
            );


    unsigned long syscall_number =
            context->uc_mcontext.arm_r7;


    unsigned long arg1 =
            context->uc_mcontext.arm_r0;

    unsigned long arg2 =
            context->uc_mcontext.arm_r1;

    unsigned long arg3 =
            context->uc_mcontext.arm_r2;

    unsigned long arg4 =
            context->uc_mcontext.arm_r3;

#else

    return;

#endif


    /*
     * ========================================================
     * openat
     * ========================================================
     */
    if (syscall_number == __NR_openat) {

        int dirfd =
                static_cast<int>(
                        arg1
                );


        const char *pathname =
                reinterpret_cast<const char *>(
                        arg2
                );


        int flags =
                static_cast<int>(
                        arg3
                );


        int mode =
                static_cast<int>(
                        arg4
                );


        /*
         * Fixed stack buffer.
         *
         * No dynamic allocation.
         */
        char redirectedPath[
                IO::MAX_PATH_LEN
        ];


        const char *finalPath =
                pathname;


        /*
         * Redirect only if the pathname actually matches a native
         * rule.
         */
        if (IO::redirectPathForSyscall(
                pathname,
                redirectedPath,
                sizeof(redirectedPath)
        )) {

            finalPath =
                    redirectedPath;
        }


#if defined(__aarch64__)

        context->uc_mcontext.regs[0] =
                OriSyscall(
                        __NR_openat,
                        static_cast<uint64_t>(
                                dirfd
                        ),
                        reinterpret_cast<uint64_t>(
                                finalPath
                        ),
                        static_cast<uint64_t>(
                                flags
                        ),
                        static_cast<uint64_t>(
                                mode
                        ),
                        static_cast<uint64_t>(
                                SECMAGIC
                        ),
                        static_cast<uint64_t>(
                                SECMAGIC
                        )
                );

#elif defined(__arm__)

        context->uc_mcontext.arm_r0 =
                OriSyscall(
                        __NR_openat,
                        static_cast<uint32_t>(
                                dirfd
                        ),
                        reinterpret_cast<uint32_t>(
                                finalPath
                        ),
                        static_cast<uint32_t>(
                                flags
                        ),
                        static_cast<uint32_t>(
                                mode
                        ),
                        static_cast<uint32_t>(
                                SECMAGIC
                        ),
                        static_cast<uint32_t>(
                                SECMAGIC
                        )
                );

#endif


        return;
    }


    /*
     * ========================================================
     * mkdirat
     * ========================================================
     *
     * Native directory creation can otherwise bypass the
     * Java UnixFileSystem hook.
     */
    if (syscall_number == __NR_mkdirat) {

        int dirfd =
                static_cast<int>(
                        arg1
                );


        const char *pathname =
                reinterpret_cast<const char *>(
                        arg2
                );


        int mode =
                static_cast<int>(
                        arg3
                );


        char redirectedPath[
                IO::MAX_PATH_LEN
        ];


        const char *finalPath =
                pathname;


        if (IO::redirectPathForSyscall(
                pathname,
                redirectedPath,
                sizeof(redirectedPath)
        )) {

            finalPath =
                    redirectedPath;
        }


#if defined(__aarch64__)

        context->uc_mcontext.regs[0] =
                OriSyscall(
                        __NR_mkdirat,
                        static_cast<uint64_t>(
                                dirfd
                        ),
                        reinterpret_cast<uint64_t>(
                                finalPath
                        ),
                        static_cast<uint64_t>(
                                mode
                        ),
                        0,
                        static_cast<uint64_t>(
                                SECMAGIC
                        ),
                        static_cast<uint64_t>(
                                SECMAGIC
                        )
                );

#elif defined(__arm__)

        context->uc_mcontext.arm_r0 =
                OriSyscall(
                        __NR_mkdirat,
                        static_cast<uint32_t>(
                                dirfd
                        ),
                        reinterpret_cast<uint32_t>(
                                finalPath
                        ),
                        static_cast<uint32_t>(
                                mode
                        ),
                        0,
                        static_cast<uint32_t>(
                                SECMAGIC
                        ),
                        static_cast<uint32_t>(
                                SECMAGIC
                        )
                );

#endif


        return;
    }


    /*
     * We should never reach here because our seccomp filter only
     * traps openat/mkdirat.
     */
}


/*
 * ============================================================
 * SECCOMP
 * ============================================================
 */


void init_seccomp(
        JNIEnv *env,
        jclass clazz
) {
ALOGE("### INIT_SECCOMP CALLED ###");


struct sock_filter filter[] = {

    BPF_STMT(
            BPF_LD | BPF_W | BPF_ABS,
            offsetof(
                    struct seccomp_data,
                    nr
            )
    ),

    /*
     * ========================================================
     * openat
     * ========================================================
     */
    BPF_JUMP(
            BPF_JMP | BPF_JEQ | BPF_K,
            __NR_openat,
            2,
            0
    ),

    /*
     * ========================================================
     * mkdirat
     * ========================================================
     */
    BPF_JUMP(
            BPF_JMP | BPF_JEQ | BPF_K,
            __NR_mkdirat,
            1,
            0
    ),

    /*
     * Everything else is allowed.
     */
    BPF_STMT(
            BPF_RET | BPF_K,
            SECCOMP_RET_ALLOW
    ),

    /*
     * ========================================================
     * Check SECMAGIC
     * ========================================================
     */
    BPF_STMT(
            BPF_LD | BPF_W | BPF_ABS,
            offsetof(
                    struct seccomp_data,
                    args[4]
            )
    ),

    BPF_JUMP(
            BPF_JMP | BPF_JEQ | BPF_K,
            SECMAGIC,
            1,
            0
    ),

    /*
     * Normal openat/mkdirat:
     * send to SIGSYS handler.
     */
    BPF_STMT(
            BPF_RET | BPF_K,
            SECCOMP_RET_TRAP
    ),

    /*
     * OriSyscall() reissued syscall:
     * allow it directly.
     */
    BPF_STMT(
            BPF_RET | BPF_K,
            SECCOMP_RET_ALLOW
    )
};



// struct sock_filter filter[] = {

    // BPF_STMT(
            // BPF_LD | BPF_W | BPF_ABS,
            // offsetof(
                    // struct seccomp_data,
                    // nr
            // )
    // ),

    // /*
     // * ========================================================
     // * openat only
     // * ========================================================
     // */
    // BPF_JUMP(
            // BPF_JMP | BPF_JEQ | BPF_K,
            // __NR_openat,
            // 1,
            // 0
    // ),

    // /*
     // * Everything except openat.
     // *
     // * mkdirat is intentionally allowed for this test.
     // */
    // BPF_STMT(
            // BPF_RET | BPF_K,
            // SECCOMP_RET_ALLOW
    // ),

    // /*
     // * ========================================================
     // * Check SECMAGIC
     // * ========================================================
     // *
     // * If this is the syscall reissued by OriSyscall(),
     // * allow it to reach the kernel directly.
     // */
    // BPF_STMT(
            // BPF_LD | BPF_W | BPF_ABS,
            // offsetof(
                    // struct seccomp_data,
                    // args[4]
            // )
    // ),

    // BPF_JUMP(
            // BPF_JMP | BPF_JEQ | BPF_K,
            // SECMAGIC,
            // 1,
            // 0
    // ),

    // /*
     // * Normal openat:
     // * send to SIGSYS handler.
     // */
    // BPF_STMT(
            // BPF_RET | BPF_K,
            // SECCOMP_RET_TRAP
    // ),

    // /*
     // * OriSyscall(openat, ..., SECMAGIC, ...)
     // * is allowed.
     // */
    // BPF_STMT(
            // BPF_RET | BPF_K,
            // SECCOMP_RET_ALLOW
    // )
// };

// struct sock_filter filter[] = {

    // BPF_STMT(
            // BPF_LD | BPF_W | BPF_ABS,
            // offsetof(
                    // struct seccomp_data,
                    // nr
            // )
    // ),

    // /*
     // * openat
     // */
    // BPF_JUMP(
            // BPF_JMP | BPF_JEQ | BPF_K,
            // __NR_openat,
            // 2,
            // 0
    // ),

    // /*
     // * mkdirat
     // */
    // BPF_JUMP(
            // BPF_JMP | BPF_JEQ | BPF_K,
            // __NR_mkdirat,
            // 1,
            // 0
    // ),

    // /*
     // * Everything else is allowed.
     // */
    // BPF_STMT(
            // BPF_RET | BPF_K,
            // SECCOMP_RET_ALLOW
    // ),

    // /*
     // * Check SECMAGIC.
     // */
    // BPF_STMT(
            // BPF_LD | BPF_W | BPF_ABS,
            // offsetof(
                    // struct seccomp_data,
                    // args[4]
            // )
    // ),

    // BPF_JUMP(
            // BPF_JMP | BPF_JEQ | BPF_K,
            // SECMAGIC,
            // 1,
            // 0
    // ),

    // /*
     // * Original openat/mkdirat.
     // */
    // BPF_STMT(
            // BPF_RET | BPF_K,
            // SECCOMP_RET_TRAP
    // ),

    // /*
     // * Reissued syscall from OriSyscall().
     // */
    // BPF_STMT(
            // BPF_RET | BPF_K,
            // SECCOMP_RET_ALLOW
    // )
// };

    struct sock_fprog prog;

    prog.filter =
            filter;

    prog.len =
            static_cast<unsigned short>(
                    sizeof(filter)
                    /
                    sizeof(filter[0])
            );


    /*
     * Install SIGSYS handler.
     */
    struct sigaction sa;

    memset(
            &sa,
            0,
            sizeof(sa)
    );


    sigset_t sigset;

    sigfillset(
            &sigset
    );


    sa.sa_sigaction =
            sig_callback;

    sa.sa_mask =
            sigset;

    sa.sa_flags =
            SA_SIGINFO;


    if (sigaction(
            SIGSYS,
            &sa,
            nullptr
    ) == -1) {

        ALOGE(
                "sigaction(SIGSYS) failed: %d",
                errno
        );

        return;
    }


     /*
     * Required for seccomp.
     */
    if (prctl(
            PR_SET_NO_NEW_PRIVS,
            1,
            0,
            0,
            0
    ) == -1) {

        ALOGE(
                "PR_SET_NO_NEW_PRIVS failed: %d",
                errno
        );

        return;
    }


    /*
     * Install the filter on the entire thread group.
     *
     * TSYNC synchronizes the filter with all existing threads
     * in this process. Threads created afterward inherit it.
     */
    int seccompResult = static_cast<int>(
            syscall(
                    __NR_seccomp,
                    SECCOMP_SET_MODE_FILTER,
                    SECCOMP_FILTER_FLAG_TSYNC,
                    &prog
            )
    );

    if (seccompResult != 0) {

        ALOGE(
                "seccomp(TSYNC) failed: errno=%d",
                errno
        );

        return;
    }


    ALOGD(
            "InitCvmSeccomp Success: TSYNC enabled"
    );
}


/*
 * ============================================================
 * JNI METHODS
 * ============================================================
 */
static JNINativeMethod gMethods[] = {

        {
                "disableHiddenApi",
                "()Z",
                (void *) disableHiddenApi
        },

        {
                "init_seccomp",
                "()V",
                (void *) init_seccomp
        },

        {
                "hideXposed",
                "()V",
                (void *) hideXposed
        },

        {
                "addIORule",
                "(Ljava/lang/String;Ljava/lang/String;)V",
                (void *) addIORule
        },

        {
                "enableIO",
                "()V",
                (void *) enableIO
        },

        {
                "init",
                "(I)V",
                (void *) init
        },

        {
                "MundoSdk",
                "()Ljava/lang/String;",
                (void *) MundoSdk
        }
};


/*
 * ============================================================
 * REGISTER NATIVE METHODS
 * ============================================================
 */
int registerNativeMethods(
        JNIEnv *env,
        const char *className,
        JNINativeMethod *methods,
        int numMethods
) {

    jclass clazz =
            env->FindClass(
                    className
            );


    if (clazz == nullptr) {
        return JNI_FALSE;
    }


    if (env->RegisterNatives(
            clazz,
            methods,
            numMethods
    ) < 0) {

        return JNI_FALSE;
    }


    return JNI_TRUE;
}


int registerNatives(
        JNIEnv *env
) {

    if (!registerNativeMethods(
            env,
            VMCORE_CLASS,
            gMethods,
            sizeof(gMethods)
                    /
                    sizeof(gMethods[0])
    )) {

        return JNI_FALSE;
    }


    return JNI_TRUE;
}


void registerMethod(
        JNIEnv *jenv
) {

    registerNatives(
            jenv
    );
}


/*
 * ============================================================
 * JNI LOAD
 * ============================================================
 */
JNIEXPORT jint JNI_OnLoad(
        JavaVM *vm,
        void *reserved
) {

    JNIEnv *env = nullptr;


    VMEnv.vm =
            vm;


    if (vm->GetEnv(
            reinterpret_cast<void **>(&env),
            JNI_VERSION_1_6
    ) != JNI_OK) {

        return JNI_EVERSION;
    }


    registerMethod(
            env
    );


    return JNI_VERSION_1_6;
}