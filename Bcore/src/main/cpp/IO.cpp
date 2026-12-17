//
// Created by Milk on 4/10/21.
//

#include "IO.h"
#include "Log.h"
#include "BoxCore.h"

#include <cstring>
#include <cstdlib>

/*
 * java.io.File#getAbsolutePath()
 */
static jmethodID getAbsolutePathMethodId = nullptr;


/*
 * Fixed-size native rule table.
 *
 * IMPORTANT:
 *
 * This avoids std::list/std::string/malloc inside the SIGSYS handler.
 */
static IO::RelocateInfo relocate_rule[
        IO::MAX_RULES
];


/*
 * Number of valid rules.
 *
 * Rules are installed during initialization before the seccomp
 * filter is enabled.
 */
static volatile sig_atomic_t relocate_rule_count = 0;


/*
 * ------------------------------------------------------------
 * Internal helpers
 * ------------------------------------------------------------
 */


/*
 * Return true only when "prefix" is:
 *
 *     exact path
 *
 * OR:
 *
 *     an actual parent path
 *
 * Example:
 *
 * VALID:
 *
 * /data/user/0/com.google.ztrace
 * /data/user/0/com.google.ztrace/files
 *
 * INVALID:
 *
 * /data/user/0/com.google.ztrace_backup
 * /data/user/0/com.google.ztrace2
 */
static bool isPathPrefix(
        const char *path,
        const char *prefix
) {

    if (path == nullptr
            || prefix == nullptr) {
        return false;
    }


    size_t prefixLen =
            strlen(prefix);


    if (prefixLen == 0) {
        return false;
    }


    if (strncmp(
            path,
            prefix,
            prefixLen
    ) != 0) {
        return false;
    }


    /*
     * Exact path.
     */
    if (path[prefixLen] == '\0') {
        return true;
    }


    /*
     * Child path.
     */
    return path[prefixLen] == '/';
}


/*
 * Copy a redirected path into a fixed buffer.
 *
 * No malloc.
 * No free.
 */
static bool replacePrefixToBuffer(
        const char *path,
        const char *src,
        const char *dst,
        char *out,
        size_t outSize
) {

    if (path == nullptr
            || src == nullptr
            || dst == nullptr
            || out == nullptr
            || outSize == 0) {
        return false;
    }


    size_t srcLen =
            strlen(src);

    size_t dstLen =
            strlen(dst);

    size_t pathLen =
            strlen(path);


    if (pathLen < srcLen) {
        return false;
    }


    /*
     * Remaining suffix after source prefix.
     */
    const char *suffix =
            path + srcLen;


    size_t suffixLen =
            strlen(suffix);


    /*
     * Need space for:
     *
     * destination
     * suffix
     * '\0'
     */
    if (dstLen + suffixLen + 1 > outSize) {
        return false;
    }


    memcpy(
            out,
            dst,
            dstLen
    );


    memcpy(
            out + dstLen,
            suffix,
            suffixLen
    );


    out[dstLen + suffixLen] =
            '\0';


    return true;
}


/*
 * ------------------------------------------------------------
 * Normal native redirect
 * ------------------------------------------------------------
 *
 * This function isn't used by the SIGSYS handler.
 *
 * A thread-local buffer is used so that callers don't receive
 * a malloc'ed pointer that must be manually freed.
 */
const char *IO::redirectPath(
        const char *__path
) {

    if (__path == nullptr) {
        return __path;
    }
    
    if (isVirtualPathForSyscall(__path)) {
        return __path;
    }


    static thread_local char result[
            IO::MAX_PATH_LEN
    ];


    int count =
            getRuleCount();


    for (int i = 0;
         i < count;
         ++i) {

        const RelocateInfo &info =
                relocate_rule[i];


        if (!isPathPrefix(
                __path,
                info.targetPath
        )) {
            continue;
        }


        if (replacePrefixToBuffer(
                __path,
                info.targetPath,
                info.relocatePath,
                result,
                sizeof(result)
        )) {

            return result;
        }


        /*
         * If redirected path would exceed our fixed buffer,
         * leave the original path unchanged.
         */
        return __path;
    }


    return __path;
}


/*
 * ------------------------------------------------------------
 * SIGNAL-SAFE redirect
 * ------------------------------------------------------------
 */
bool IO::redirectPathForSyscall(
        const char *path,
        char *out,
        size_t outSize
) {

    if (path == nullptr
            || out == nullptr
            || outSize == 0) {
        return false;
    }

       /*
     * Already inside the virtual data root.
     * Do not rewrite it.
     */
    if (isVirtualPathForSyscall(path)) {
        return false;
    }

    if (path[0] != '/') {
        return false;
    }


    int count =
            getRuleCount();


    for (int i = 0;
         i < count;
         ++i) {

        const RelocateInfo &info =
                relocate_rule[i];


        if (!isPathPrefix(
                path,
                info.targetPath
        )) {
            continue;
        }


        return replacePrefixToBuffer(
                path,
                info.targetPath,
                info.relocatePath,
                out,
                outSize
        );
    }


    return false;
}


/*
 * ------------------------------------------------------------
 * Java String
 * ------------------------------------------------------------
 */
jstring IO::redirectPath(
        JNIEnv *env,
        jstring path
) {

    if (env == nullptr
            || path == nullptr) {
        return path;
    }


    /*
     * Continue using the Java IOCore implementation for Java
     * String paths.
     */
    return BoxCore::redirectPathString(
            env,
            path
    );
}


/*
 * ------------------------------------------------------------
 * Java File
 * ------------------------------------------------------------
 */
jobject IO::redirectPath(
        JNIEnv *env,
        jobject path
) {

    if (env == nullptr
            || path == nullptr) {
        return path;
    }


    return BoxCore::redirectPathFile(
            env,
            path
    );
}


/*
 * ------------------------------------------------------------
 * Add native rule
 * ------------------------------------------------------------
 *
 * Strings are COPIED here.
 *
 * The old implementation stored the raw pointers returned from
 * GetStringUTFChars(), which was unsafe and leaked those JNI
 * string buffers.
 */
void IO::addRule(
        const char *targetPath,
        const char *relocatePath
) {

    if (targetPath == nullptr
            || relocatePath == nullptr) {
        return;
    }


    if (targetPath[0] == '\0'
            || relocatePath[0] == '\0') {
        return;
    }


    /*
     * Do not exceed the fixed path buffer.
     */
    size_t targetLen =
            strlen(targetPath);

    size_t relocateLen =
            strlen(relocatePath);


    if (targetLen >= MAX_PATH_LEN
            || relocateLen >= MAX_PATH_LEN) {

        ALOGE(
                "IO rule too long: %s -> %s",
                targetPath,
                relocatePath
        );

        return;
    }


    int count =
            getRuleCount();


    /*
     * Prevent duplicate rules.
     */
    for (int i = 0;
         i < count;
         ++i) {

        if (strcmp(
                relocate_rule[i].targetPath,
                targetPath
        ) == 0
                &&
            strcmp(
                    relocate_rule[i].relocatePath,
                    relocatePath
            ) == 0) {

            return;
        }
    }


    if (count >= MAX_RULES) {

        ALOGE(
                "Native IO rule table full"
        );

        return;
    }


    /*
     * Copy target.
     */
    memcpy(
            relocate_rule[count].targetPath,
            targetPath,
            targetLen + 1
    );


    /*
     * Copy destination.
     */
    memcpy(
            relocate_rule[count].relocatePath,
            relocatePath,
            relocateLen + 1
    );


    /*
     * Publish rule only after the complete rule has been written.
     *
     * The framework installs its rules before enabling seccomp.
     */
    relocate_rule_count =
            count + 1;


    ALOGD(
            "Native rule added: %s -> %s",
            targetPath,
            relocatePath
    );
}


/*
 * ------------------------------------------------------------
 * Number of rules
 * ------------------------------------------------------------
 */
int IO::getRuleCount() {

    return static_cast<int>(
            relocate_rule_count
    );
}

static char kVirtualRootMarker[
        IO::MAX_PATH_LEN
] = {0};

static char kVirtualDataMarker[
        IO::MAX_PATH_LEN
] = {0};

static bool matchesMarker(
        const char *path,
        const char *marker
) {

    if (path == nullptr || marker == nullptr) {
        return false;
    }

    size_t len =
            strlen(marker);

    if (len == 0) {
        return false;
    }

    if (strncmp(
            path,
            marker,
            len
    ) != 0) {
        return false;
    }

    return path[len] == '\0'
            || path[len] == '/';
}

bool IO::isVirtualPathForSyscall(
        const char *path
) {

    return matchesMarker(
            path,
            kVirtualRootMarker
    )
    ||
    matchesMarker(
            path,
            kVirtualDataMarker
    );
}
/*
 * ------------------------------------------------------------
 * Native IO initialization
 * ------------------------------------------------------------
 */
void IO::init(
        JNIEnv *env
) {

    if (env == nullptr) {
        return;
    }

    jclass tmpFile =
            env->FindClass(
                    "java/io/File"
            );

    if (tmpFile == nullptr) {
        return;
    }

    getAbsolutePathMethodId =
            env->GetMethodID(
                    tmpFile,
                    "getAbsolutePath",
                    "()Ljava/lang/String;"
            );

    /*
     * Resolve the virtual data root at runtime instead of
     * hardcoding the host package and user 0.
     */
    jclass envCls =
            env->FindClass(
                    "com/ztcore/core/env/BEnvironment"
            );

    if (envCls == nullptr) {
        return;
    }

    struct {
        const char *getter;
        char *buffer;
    } targets[] = {
            {"getVirtualRoot",     kVirtualRootMarker},
            {"getVirtualDataRoot", kVirtualDataMarker}
    };

    for (auto &t : targets) {

        jmethodID getter =
                env->GetStaticMethodID(
                        envCls,
                        t.getter,
                        "()Ljava/io/File;"
                );

        if (getter == nullptr) {
            continue;
        }

        jobject rootFile =
                env->CallStaticObjectMethod(
                        envCls,
                        getter
                );

        if (rootFile == nullptr) {
            continue;
        }

        jstring rootPath =
                (jstring)
                        env->CallObjectMethod(
                                rootFile,
                                getAbsolutePathMethodId
                        );

        if (rootPath == nullptr) {
            continue;
        }

        const char *chars =
                env->GetStringUTFChars(
                        rootPath,
                        nullptr
                );

        if (chars != nullptr) {

            size_t n = strlen(chars);

            if (n > 0 && n < IO::MAX_PATH_LEN) {
                memcpy(t.buffer, chars, n + 1);
                ALOGD("%s: %s", t.getter, t.buffer);
            }

            env->ReleaseStringUTFChars(
                    rootPath,
                    chars
            );
        }
    }
}