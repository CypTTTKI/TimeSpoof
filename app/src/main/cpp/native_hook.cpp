#include <jni.h>
#include <time.h>
#include <sys/time.h>
#include <atomic>
#include <cstdint>
#include <shadowhook.h>

static std::atomic<int64_t> g_offset_ms{0};
static std::atomic<bool> g_hooked{false};

typedef int (*clock_gettime_t)(clockid_t, struct timespec *);
typedef int (*gettimeofday_t)(struct timeval *, struct timezone *);

static clock_gettime_t orig_clock_gettime = nullptr;
static gettimeofday_t orig_gettimeofday = nullptr;

static void shift_timespec(struct timespec *tp, int64_t offset_ms) {
    int64_t total_ns = static_cast<int64_t>(tp->tv_sec) * 1000000000LL
                     + static_cast<int64_t>(tp->tv_nsec)
                     + offset_ms * 1000000LL;
    if (total_ns < 0) total_ns = 0;
    tp->tv_sec = static_cast<time_t>(total_ns / 1000000000LL);
    tp->tv_nsec = static_cast<long>(total_ns % 1000000000LL);
}

static void shift_timeval(struct timeval *tv, int64_t offset_ms) {
    int64_t total_us = static_cast<int64_t>(tv->tv_sec) * 1000000LL
                     + static_cast<int64_t>(tv->tv_usec)
                     + offset_ms * 1000LL;
    if (total_us < 0) total_us = 0;
    tv->tv_sec = static_cast<time_t>(total_us / 1000000LL);
    tv->tv_usec = static_cast<suseconds_t>(total_us % 1000000LL);
}

static int hooked_clock_gettime(clockid_t clk_id, struct timespec *tp) {
    int res = orig_clock_gettime(clk_id, tp);
    if (res == 0 && tp != nullptr) {
        int64_t offset = g_offset_ms.load(std::memory_order_relaxed);
        if (offset != 0 &&
            (clk_id == CLOCK_REALTIME ||
             clk_id == CLOCK_REALTIME_COARSE ||
             clk_id == CLOCK_BOOTTIME)) {
            shift_timespec(tp, offset);
        }
    }
    return res;
}

static int hooked_gettimeofday(struct timeval *tv, struct timezone *tz) {
    int res = orig_gettimeofday(tv, tz);
    if (res == 0 && tv != nullptr) {
        int64_t offset = g_offset_ms.load(std::memory_order_relaxed);
        if (offset != 0) {
            shift_timeval(tv, offset);
        }
    }
    return res;
}

extern "C" JNIEXPORT jboolean JNICALL
Java_com_custom_timespoof12h_TimeHook_nativeInit(JNIEnv *, jobject, jlong offset_ms) {
    g_offset_ms.store(static_cast<int64_t>(offset_ms), std::memory_order_relaxed);
    if (g_hooked.load(std::memory_order_acquire)) {
        return JNI_TRUE;
    }

    int init_res = shadowhook_init(SHADOWHOOK_MODE_UNIQUE, false);
    if (init_res != 0) {
        return JNI_FALSE;
    }

    void *stub1 = shadowhook_hook_sym_name(
            "libc.so",
            "clock_gettime",
            reinterpret_cast<void *>(hooked_clock_gettime),
            reinterpret_cast<void **>(&orig_clock_gettime)
    );
    void *stub2 = shadowhook_hook_sym_name(
            "libc.so",
            "gettimeofday",
            reinterpret_cast<void *>(hooked_gettimeofday),
            reinterpret_cast<void **>(&orig_gettimeofday)
    );

    if (stub1 != nullptr || stub2 != nullptr) {
        g_hooked.store(true, std::memory_order_release);
        return JNI_TRUE;
    }
    return JNI_FALSE;
}

extern "C" JNIEXPORT void JNICALL
Java_com_custom_timespoof12h_TimeHook_nativeSetOffset(JNIEnv *, jobject, jlong offset_ms) {
    g_offset_ms.store(static_cast<int64_t>(offset_ms), std::memory_order_relaxed);
}
