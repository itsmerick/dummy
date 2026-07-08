#include <jni.h>
#include <string>
#include <vector>
#include <mutex>
#include <chrono>
#include <cmath>
#include <iomanip>
#include <sstream>
#include <android/log.h>
#include <algorithm>
#include <cstring>

#define LOG_TAG "TeleDriveUploaderNative"
#define LOGI(...) __android_log_print(ANDROID_LOG_INFO, LOG_TAG, __VA_ARGS__)
#define LOGE(...) __android_log_print(ANDROID_LOG_ERROR, LOG_TAG, __VA_ARGS__)

constexpr size_t MAX_SEGMENTS = 512;
constexpr size_t MAX_SESSIONS = 8;

class UploaderSession {
public:
    bool inUse = false;
    long long fileSize = 0;
    char fileName[256] = {0};
    int maxConnections = 3;
    int minSplitSize = 5242880;
    
    // Contiguous Flat Structure of Arrays (SoA) for Segment state to optimize cache locality and memory footprint
    size_t segmentCount = 0;
    int ids[MAX_SEGMENTS] = {0};
    long long offsets[MAX_SEGMENTS] = {0};
    long long lengths[MAX_SEGMENTS] = {0};
    long long uploadedBytes[MAX_SEGMENTS] = {0};
    uint8_t active[MAX_SEGMENTS] = {0};
    uint8_t completed[MAX_SEGMENTS] = {0};
    uint8_t failed[MAX_SEGMENTS] = {0};
    char telegramFileIds[MAX_SEGMENTS][128] = {{0}}; // Pre-allocated fixed-size buffer to prevent std::string fragmentation

    std::mutex mtx;

    // EWMA Speed calculation metrics
    std::chrono::steady_clock::time_point startTime;
    std::chrono::steady_clock::time_point lastSpeedCalcTime;
    long long totalUploadedAtLastInterval = 0;
    double currentEWMASpeed = 0.0; // Bytes per second

    void initialize(long long size, const std::string& name, int conns, int splitSize) {
        std::lock_guard<std::mutex> lock(this->mtx);
        this->inUse = true;
        this->fileSize = size;
        
        size_t nameLen = std::min(name.size(), sizeof(this->fileName) - 1);
        memcpy(this->fileName, name.c_str(), nameLen);
        this->fileName[nameLen] = '\0';

        this->maxConnections = conns;
        this->minSplitSize = splitSize;
        
        startTime = std::chrono::steady_clock::now();
        lastSpeedCalcTime = startTime;
        totalUploadedAtLastInterval = 0;
        currentEWMASpeed = 0.0;

        // Standard chunk size: 5MB
        long long segmentSize = 5LL * 1024LL * 1024LL;
        if (size < segmentSize) {
            segmentSize = size > 0 ? size : 1;
        }

        long long currentOffset = 0;
        size_t count = 0;
        while (currentOffset < size && count < MAX_SEGMENTS) {
            long long remaining = size - currentOffset;
            long long len = std::min(segmentSize, remaining);
            ids[count] = static_cast<int>(count);
            offsets[count] = currentOffset;
            lengths[count] = len;
            uploadedBytes[count] = 0;
            active[count] = 0;
            completed[count] = 0;
            failed[count] = 0;
            telegramFileIds[count][0] = '\0';

            currentOffset += len;
            count++;
        }
        segmentCount = count;
        LOGI("Initialized uploader session from pool with %zu segments for file size %lld", segmentCount, size);
    }

    void updateSpeed() {
        auto now = std::chrono::steady_clock::now();
        auto elapsedMs = std::chrono::duration_cast<std::chrono::milliseconds>(now - lastSpeedCalcTime).count();
        if (elapsedMs >= 300) { // Recalculate speed every 300ms
            long long currentTotalUploaded = 0;
            // Unrolled vector-friendly accumulation loop
            for (size_t i = 0; i < segmentCount; ++i) {
                currentTotalUploaded += uploadedBytes[i];
            }

            long long deltaBytes = currentTotalUploaded - totalUploadedAtLastInterval;
            double instantSpeed = (elapsedMs > 0) ? (double)deltaBytes / (elapsedMs / 1000.0) : 0.0;

            // EWMA alpha smoothing coefficient
            double alpha = 0.3; 
            currentEWMASpeed = (alpha * instantSpeed) + ((1.0 - alpha) * currentEWMASpeed);

            totalUploadedAtLastInterval = currentTotalUploaded;
            lastSpeedCalcTime = now;
        }
    }

    std::string getFormattedSpeed(int activeCount) {
        updateSpeed();
        double speed = currentEWMASpeed;
        std::string unit = "B/s";
        if (speed >= 1024.0 * 1024.0) {
            speed /= (1024.0 * 1024.0);
            unit = "MB/s";
        } else if (speed >= 1024.0) {
            speed /= 1024.0;
            unit = "KB/s";
        }

        std::stringstream ss;
        ss << std::fixed << std::setprecision(1) << speed << " " << unit;
        ss << " (" << activeCount << "/" << maxConnections << " parallel split)";
        return ss.str();
    }
};

// Static Global Fixed-Size Memory Pool Allocator
UploaderSession g_sessionPool[MAX_SESSIONS];
std::mutex g_poolMutex;

extern "C" {

JNIEXPORT jlong JNICALL
Java_com_example_data_telegram_NativeUploaderEngine_initSession(
        JNIEnv* env, jobject thiz, jlong fileSize, jstring fileNameStr, jint maxConnections, jint minSplitSize) {
    const char* nativeFileName = env->GetStringUTFChars(fileNameStr, nullptr);
    std::string name(nativeFileName);
    env->ReleaseStringUTFChars(fileNameStr, nativeFileName);

    UploaderSession* session = nullptr;
    {
        std::lock_guard<std::mutex> lock(g_poolMutex);
        for (size_t i = 0; i < MAX_SESSIONS; ++i) {
            if (!g_sessionPool[i].inUse) {
                session = &g_sessionPool[i];
                session->initialize(fileSize, name, maxConnections, minSplitSize);
                break;
            }
        }
    }

    if (!session) {
        LOGE("Global uploader session pool exhausted! Cannot allocate session.");
        return 0;
    }

    return reinterpret_cast<jlong>(session);
}

JNIEXPORT jobject JNICALL
Java_com_example_data_telegram_NativeUploaderEngine_getSegmentToUpload(
        JNIEnv* env, jobject thiz, jlong sessionId) {
    UploaderSession* session = reinterpret_cast<UploaderSession*>(sessionId);
    if (!session) return nullptr;

    std::lock_guard<std::mutex> lock(session->mtx);

    for (size_t i = 0; i < session->segmentCount; ++i) {
        // Query status tanpa cabang (branchless): aktif, selesai, dan gagal bernilai 0
        if ((session->active[i] | session->completed[i] | session->failed[i]) == 0) {
            session->active[i] = 1;

            jclass jobClass = env->FindClass("com/example/data/telegram/SegmentJob");
            if (!jobClass) return nullptr;

            jmethodID initMethod = env->GetMethodID(jobClass, "<init>", "(IJJII)V");
            if (!initMethod) return nullptr;

            int totalParts = static_cast<int>(session->segmentCount);
            return env->NewObject(jobClass, initMethod, session->ids[i], session->offsets[i], session->lengths[i], session->ids[i] + 1, totalParts);
        }
    }

    return nullptr;
}

JNIEXPORT jboolean JNICALL
Java_com_example_data_telegram_NativeUploaderEngine_getSegmentToUploadBuffer(
        JNIEnv* env, jobject thiz, jlong sessionId, jobject buffer) {
    UploaderSession* session = reinterpret_cast<UploaderSession*>(sessionId);
    if (!session) return JNI_FALSE;

    void* bufAddr = env->GetDirectBufferAddress(buffer);
    if (!bufAddr) return JNI_FALSE;

    std::lock_guard<std::mutex> lock(session->mtx);

    for (size_t i = 0; i < session->segmentCount; ++i) {
        if ((session->active[i] | session->completed[i] | session->failed[i]) == 0) {
            session->active[i] = 1;

            jlong* ptr = static_cast<jlong*>(bufAddr);
            ptr[0] = session->ids[i];
            ptr[1] = session->offsets[i];
            ptr[2] = session->lengths[i];
            ptr[3] = session->ids[i] + 1;
            ptr[4] = static_cast<jlong>(session->segmentCount);

            return JNI_TRUE;
        }
    }

    return JNI_FALSE;
}

JNIEXPORT void JNICALL
Java_com_example_data_telegram_NativeUploaderEngine_updateSegmentProgress(
        JNIEnv* env, jobject thiz, jlong sessionId, jint segmentId, jlong uploadedBytes) {
    UploaderSession* session = reinterpret_cast<UploaderSession*>(sessionId);
    if (!session) return;

    std::lock_guard<std::mutex> lock(session->mtx);
    if (segmentId >= 0 && segmentId < static_cast<int>(session->segmentCount)) {
        session->uploadedBytes[segmentId] = uploadedBytes;
    }
}

JNIEXPORT void JNICALL
Java_com_example_data_telegram_NativeUploaderEngine_finishSegment(
        JNIEnv* env, jobject thiz, jlong sessionId, jint segmentId, jboolean success, jstring telegramFileIdStr) {
    UploaderSession* session = reinterpret_cast<UploaderSession*>(sessionId);
    if (!session) return;

    std::lock_guard<std::mutex> lock(session->mtx);
    if (segmentId >= 0 && segmentId < static_cast<int>(session->segmentCount)) {
        session->active[segmentId] = 0;
        
        session->completed[segmentId] = static_cast<uint8_t>(success);
        session->failed[segmentId] = static_cast<uint8_t>(!success);
        session->uploadedBytes[segmentId] = success ? session->lengths[segmentId] : 0;

        if (success && telegramFileIdStr) {
            const char* fileIdChars = env->GetStringUTFChars(telegramFileIdStr, nullptr);
            size_t idLen = std::min(strlen(fileIdChars), sizeof(session->telegramFileIds[segmentId]) - 1);
            memcpy(session->telegramFileIds[segmentId], fileIdChars, idLen);
            session->telegramFileIds[segmentId][idLen] = '\0';
            env->ReleaseStringUTFChars(telegramFileIdStr, fileIdChars);
        }
    }
}

JNIEXPORT jobject JNICALL
Java_com_example_data_telegram_NativeUploaderEngine_getSessionStatus(
        JNIEnv* env, jobject thiz, jlong sessionId) {
    UploaderSession* session = reinterpret_cast<UploaderSession*>(sessionId);
    if (!session) return nullptr;

    std::lock_guard<std::mutex> lock(session->mtx);

    long long totalUploaded = 0;
    int activeCount = 0;
    int completedCount = 0;
    int failedCount = 0;

    for (size_t i = 0; i < session->segmentCount; ++i) {
        totalUploaded += session->uploadedBytes[i];
        activeCount += session->active[i];
        completedCount += session->completed[i];
        failedCount += session->failed[i];
    }

    std::string telegramFileIdsCombined = "";
    for (size_t i = 0; i < session->segmentCount; ++i) {
        if (session->completed[i] && session->telegramFileIds[i][0] != '\0') {
            if (!telegramFileIdsCombined.empty()) {
                telegramFileIdsCombined += ",";
            }
            telegramFileIdsCombined += session->telegramFileIds[i];
        }
    }

    float progress = 0.0f;
    if (session->fileSize > 0) {
        progress = static_cast<float>(totalUploaded) / static_cast<float>(session->fileSize);
    }
    progress = std::min(progress, 1.0f);

    std::string speedStr = session->getFormattedSpeed(activeCount);
    std::string statusStr = "MENGUNGGAH";

    if (completedCount == static_cast<int>(session->segmentCount)) {
        statusStr = "SELESAI";
    } else if (failedCount > 0 && activeCount == 0) {
        statusStr = "GAGAL";
    }

    jclass statusClass = env->FindClass("com/example/data/telegram/UploaderStatus");
    if (!statusClass) return nullptr;

    jmethodID initMethod = env->GetMethodID(statusClass, "<init>", "(Ljava/lang/String;FLjava/lang/String;Ljava/lang/String;)V");
    if (!initMethod) return nullptr;

    jstring jStatus = env->NewStringUTF(statusStr.c_str());
    jstring jSpeed = env->NewStringUTF(speedStr.c_str());
    jstring jFileIds = env->NewStringUTF(telegramFileIdsCombined.c_str());

    jobject outObj = env->NewObject(statusClass, initMethod, jStatus, progress, jSpeed, jFileIds);

    env->DeleteLocalRef(jStatus);
    env->DeleteLocalRef(jSpeed);
    env->DeleteLocalRef(jFileIds);

    return outObj;
}

JNIEXPORT jint JNICALL
Java_com_example_data_telegram_NativeUploaderEngine_getSessionStatusBuffer(
        JNIEnv* env, jobject thiz, jlong sessionId, jobject floatBuffer, jobjectArray outStrings) {
    UploaderSession* session = reinterpret_cast<UploaderSession*>(sessionId);
    if (!session) return -1;

    void* bufAddr = env->GetDirectBufferAddress(floatBuffer);
    if (!bufAddr) return -1;

    std::lock_guard<std::mutex> lock(session->mtx);

    long long totalUploaded = 0;
    int activeCount = 0;
    int completedCount = 0;
    int failedCount = 0;

    for (size_t i = 0; i < session->segmentCount; ++i) {
        totalUploaded += session->uploadedBytes[i];
        activeCount += session->active[i];
        completedCount += session->completed[i];
        failedCount += session->failed[i];
    }

    std::string telegramFileIdsCombined = "";
    for (size_t i = 0; i < session->segmentCount; ++i) {
        if (session->completed[i] && session->telegramFileIds[i][0] != '\0') {
            if (!telegramFileIdsCombined.empty()) {
                telegramFileIdsCombined += ",";
            }
            telegramFileIdsCombined += session->telegramFileIds[i];
        }
    }

    float progress = 0.0f;
    if (session->fileSize > 0) {
        progress = static_cast<float>(totalUploaded) / static_cast<float>(session->fileSize);
    }
    progress = std::min(progress, 1.0f);

    std::string speedStr = session->getFormattedSpeed(activeCount);
    std::string statusStr = "MENGUNGGAH";

    if (completedCount == static_cast<int>(session->segmentCount)) {
        statusStr = "SELESAI";
    } else if (failedCount > 0 && activeCount == 0) {
        statusStr = "GAGAL";
    }

    jfloat* ptr = static_cast<jfloat*>(bufAddr);
    ptr[0] = progress;

    jstring jStatus = env->NewStringUTF(statusStr.c_str());
    jstring jSpeed = env->NewStringUTF(speedStr.c_str());
    jstring jFileIds = env->NewStringUTF(telegramFileIdsCombined.c_str());

    env->SetObjectArrayElement(outStrings, 0, jStatus);
    env->SetObjectArrayElement(outStrings, 1, jSpeed);
    env->SetObjectArrayElement(outStrings, 2, jFileIds);

    env->DeleteLocalRef(jStatus);
    env->DeleteLocalRef(jSpeed);
    env->DeleteLocalRef(jFileIds);

    return 0;
}

JNIEXPORT void JNICALL
Java_com_example_data_telegram_NativeUploaderEngine_freeSession(
        JNIEnv* env, jobject thiz, jlong sessionId) {
    UploaderSession* session = reinterpret_cast<UploaderSession*>(sessionId);
    if (session) {
        std::lock_guard<std::mutex> lock(g_poolMutex);
        session->inUse = false;
        LOGI("Released session slot in memory pool");
    }
}

}
