//
// Created by Milk on 4/10/21.
//

#ifndef VIRTUALM_IO_H
#define VIRTUALM_IO_H

#include <jni.h>
#include <signal.h>
#include <stddef.h>
#include "BoxCore.h"

class IO {
public:

    static void init(JNIEnv *env);

    /*
     * Maximum number of native redirect rules.
     *
     * Your current framework has far fewer than this.
     */
    static constexpr int MAX_RULES = 256;

    /*
     * Maximum filesystem path length supported by the native
     * signal-safe redirector.
     */
    static constexpr size_t MAX_PATH_LEN = 4096;


    struct RelocateInfo {
        char targetPath[MAX_PATH_LEN];
        char relocatePath[MAX_PATH_LEN];
    };


    /*
     * Add a native redirect rule.
     *
     * The strings are COPIED internally.
     */
    static void addRule(
            const char *targetPath,
            const char *relocatePath
    );


    /*
     * Java String redirect.
     */
    static jstring redirectPath(
            JNIEnv *env,
            jstring path
    );


    /*
     * Java File redirect.
     */
    static jobject redirectPath(
            JNIEnv *env,
            jobject path
    );


    /*
     * Normal native redirect.
     *
     * This is NOT used from a signal handler.
     */
    static const char *redirectPath(
            const char *__path
    );

     static bool isVirtualPathForSyscall(
        const char *path
);

    /*
     * SIGNAL-SAFE native redirect.
     *
     * This function:
     *
     * - does NOT allocate memory
     * - does NOT use mutexes
     * - does NOT use Java/JNI
     * - does NOT log
     *
     * It is specifically for the SIGSYS seccomp handler.
     *
     * Returns true when "out" contains a redirected path.
     */
    static bool redirectPathForSyscall(
            const char *path,
            char *out,
            size_t outSize
    );


    /*
     * Return number of installed native rules.
     */
    static int getRuleCount();
};

#endif // VIRTUALM_IO_H