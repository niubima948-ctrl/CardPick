/*
 * CardPick Thin JNI Bridge over ChaN FatFs R0.16 (BSD-1-Clause).
 *
 * Portable pure ANSI C99 + POSIX pthread + JNI: compiles identically under Android NDK
 * (arm64-v8a) and Linux host GCC (Docker fs-write-gate verification suite).
 *
 * Safety invariants:
 * - Single-volume exclusive pthread_mutex_t guards all FatFs operations.
 * - JNIEnv* is NEVER cached across JNI calls; it is bound to the active thread on entry
 *   and cleared on exit.
 * - Any Kotlin exception thrown inside disk_read/disk_write/sync (e.g. IndexOutOfBoundsException
 *   from PartitionWindowBlockDevice or UsbWriteProtectedException) is safely captured, cleared
 *   before returning RES_ERROR/RES_WRPRT so FatFs unwinds cleanly without JNI crashes, and then
 *   rethrown to Kotlin on native function exit.
 */

#include <jni.h>
#include <pthread.h>
#include <stdint.h>
#include <stdlib.h>
#include <string.h>
#include <stdio.h>
#include <time.h>

#include "ff.h"
#include "diskio.h"

static pthread_mutex_t g_mutex = PTHREAD_MUTEX_INITIALIZER;
static FATFS g_fs;
static int g_mounted = 0;

static JNIEnv *g_env = NULL;
static jobject g_callbacks = NULL;
static jmethodID g_mid_get_sector_size = NULL;
static jmethodID g_mid_get_sector_count = NULL;
static jmethodID g_mid_is_wp = NULL;
static jmethodID g_mid_read = NULL;
static jmethodID g_mid_write = NULL;
static jmethodID g_mid_sync = NULL;

static uint32_t g_sector_size = 512;
static uint64_t g_sector_count = 0;
static int g_write_protected = 0;
static jthrowable g_pending_exception = NULL;
static jbyteArray g_sector_buf = NULL;
static jsize g_sector_buf_cap = 0;

/* Dynamic LFN heap allocator required by FF_USE_LFN == 3 */
void *ff_memalloc(UINT msize) {
    return malloc((size_t)msize);
}

void ff_memfree(void *mblock) {
    free(mblock);
}

/* Local wall-clock timestamp for FAT32 / exFAT directory entries (FF_FS_NORTC == 0) */
DWORD get_fattime(void) {
    time_t now = time(NULL);
    struct tm tmbuf;
    if (localtime_r(&now, &tmbuf) == NULL) {
        return ((DWORD)(2026 - 1980) << 25) | ((DWORD)1 << 21) | ((DWORD)1 << 16);
    }
    int year = tmbuf.tm_year + 1900;
    if (year < 1980) year = 1980;
    if (year > 2107) year = 2107;
    return ((DWORD)(year - 1980) << 25)
         | ((DWORD)(tmbuf.tm_mon + 1) << 21)
         | ((DWORD)tmbuf.tm_mday << 16)
         | ((DWORD)tmbuf.tm_hour << 11)
         | ((DWORD)tmbuf.tm_min << 5)
         | ((DWORD)(tmbuf.tm_sec >> 1));
}

static void capture_pending_exception(JNIEnv *env) {
    if ((*env)->ExceptionCheck(env)) {
        jthrowable ex = (*env)->ExceptionOccurred(env);
        (*env)->ExceptionClear(env);
        if (g_pending_exception == NULL && ex != NULL) {
            g_pending_exception = (jthrowable)(*env)->NewGlobalRef(env, ex);
        }
        if (ex != NULL) {
            (*env)->DeleteLocalRef(env, ex);
        }
    }
}

static void rethrow_pending_if_any(JNIEnv *env) {
    if (g_pending_exception != NULL) {
        jthrowable local_ex = (jthrowable)(*env)->NewLocalRef(env, g_pending_exception);
        (*env)->DeleteGlobalRef(env, g_pending_exception);
        g_pending_exception = NULL;
        if (local_ex != NULL) {
            (*env)->Throw(env, local_ex);
            (*env)->DeleteLocalRef(env, local_ex);
        }
    }
}

static void clear_pending_exception(JNIEnv *env) {
    if (g_pending_exception != NULL) {
        (*env)->DeleteGlobalRef(env, g_pending_exception);
        g_pending_exception = NULL;
    }
}

static jbyteArray acquire_sector_buf_locked(JNIEnv *env, jsize needed) {
    if (g_sector_buf != NULL && g_sector_buf_cap >= needed) {
        return g_sector_buf;
    }
    jbyteArray local_buf = (*env)->NewByteArray(env, needed);
    if (local_buf == NULL || (*env)->ExceptionCheck(env)) {
        capture_pending_exception(env);
        if (local_buf != NULL) (*env)->DeleteLocalRef(env, local_buf);
        return NULL;
    }
    jbyteArray global_buf = (jbyteArray)(*env)->NewGlobalRef(env, local_buf);
    (*env)->DeleteLocalRef(env, local_buf);
    if (global_buf == NULL || (*env)->ExceptionCheck(env)) {
        capture_pending_exception(env);
        return NULL;
    }
    if (g_sector_buf != NULL) {
        (*env)->DeleteGlobalRef(env, g_sector_buf);
    }
    g_sector_buf = global_buf;
    g_sector_buf_cap = needed;
    return g_sector_buf;
}

/*
 * Copies a standard UTF-8 jbyteArray path into a NUL-terminated C buffer.
 * Rejects empty paths, oversized paths, and embedded NUL bytes to avoid
 * Android ART Modified-UTF-8 / CESU-8 issues with 4-byte UTF-8 (Emoji / Ext-B).
 */
static char *copy_utf8_path(JNIEnv *env, jbyteArray jpath, FRESULT *out_err) {
    if (jpath == NULL) {
        *out_err = FR_INVALID_PARAMETER;
        return NULL;
    }
    jsize len = (*env)->GetArrayLength(env, jpath);
    if (len <= 0 || len > 4096) {
        *out_err = FR_INVALID_NAME;
        return NULL;
    }
    char *buf = (char *)malloc((size_t)len + 1U);
    if (buf == NULL) {
        *out_err = FR_NOT_ENOUGH_CORE;
        return NULL;
    }
    (*env)->GetByteArrayRegion(env, jpath, 0, len, (jbyte *)buf);
    if ((*env)->ExceptionCheck(env)) {
        capture_pending_exception(env);
        free(buf);
        *out_err = FR_INT_ERR;
        return NULL;
    }
    for (jsize i = 0; i < len; i++) {
        if (buf[i] == '\0') {
            free(buf);
            *out_err = FR_INVALID_NAME;
            return NULL;
        }
    }
    buf[len] = '\0';
    *out_err = FR_OK;
    return buf;
}

/* ==================== FatFs diskio implementation ==================== */

DSTATUS disk_status(BYTE pdrv) {
    if (pdrv != 0 || g_callbacks == NULL) {
        return STA_NOINIT;
    }
    return g_write_protected ? STA_PROTECT : 0;
}

DSTATUS disk_initialize(BYTE pdrv) {
    return disk_status(pdrv);
}

DRESULT disk_read(BYTE pdrv, BYTE *buff, LBA_t sector, UINT count) {
    if (pdrv != 0 || buff == NULL || count == 0 || g_env == NULL || g_callbacks == NULL) {
        return RES_PARERR;
    }
    if (g_pending_exception != NULL) {
        return RES_ERROR;
    }

    JNIEnv *env = g_env;
    uint64_t total_bytes = (uint64_t)count * (uint64_t)g_sector_size;
    if (total_bytes == 0 || total_bytes > 0x7FFFFFFFULL) {
        return RES_PARERR;
    }

    jbyteArray jbuf = acquire_sector_buf_locked(env, (jsize)total_bytes);
    if (jbuf == NULL) {
        return RES_ERROR;
    }

    jboolean ok = (*env)->CallBooleanMethod(
        env, g_callbacks, g_mid_read, (jlong)sector, (jint)count, jbuf
    );
    if ((*env)->ExceptionCheck(env)) {
        capture_pending_exception(env);
        return RES_ERROR;
    }

    if (ok == JNI_TRUE) {
        (*env)->GetByteArrayRegion(env, jbuf, 0, (jsize)total_bytes, (jbyte *)buff);
        if ((*env)->ExceptionCheck(env)) {
            capture_pending_exception(env);
            return RES_ERROR;
        }
    }

    return (ok == JNI_TRUE) ? RES_OK : RES_ERROR;
}

DRESULT disk_write(BYTE pdrv, const BYTE *buff, LBA_t sector, UINT count) {
    if (pdrv != 0 || buff == NULL || count == 0 || g_env == NULL || g_callbacks == NULL) {
        return RES_PARERR;
    }
    if (g_write_protected) {
        return RES_WRPRT;
    }
    if (g_pending_exception != NULL) {
        return RES_ERROR;
    }

    JNIEnv *env = g_env;
    uint64_t total_bytes = (uint64_t)count * (uint64_t)g_sector_size;
    if (total_bytes == 0 || total_bytes > 0x7FFFFFFFULL) {
        return RES_PARERR;
    }

    jbyteArray jbuf = acquire_sector_buf_locked(env, (jsize)total_bytes);
    if (jbuf == NULL) {
        return RES_ERROR;
    }

    (*env)->SetByteArrayRegion(env, jbuf, 0, (jsize)total_bytes, (const jbyte *)buff);
    if ((*env)->ExceptionCheck(env)) {
        capture_pending_exception(env);
        return RES_ERROR;
    }

    jboolean ok = (*env)->CallBooleanMethod(
        env, g_callbacks, g_mid_write, (jlong)sector, (jint)count, jbuf
    );
    if ((*env)->ExceptionCheck(env)) {
        capture_pending_exception(env);
        return RES_ERROR;
    }

    return (ok == JNI_TRUE) ? RES_OK : RES_ERROR;
}

DRESULT disk_ioctl(BYTE pdrv, BYTE cmd, void *buff) {
    if (pdrv != 0 || g_callbacks == NULL) {
        return RES_PARERR;
    }
    switch (cmd) {
        case CTRL_SYNC: {
            if (g_env == NULL) return RES_ERROR;
            if (g_pending_exception != NULL) return RES_ERROR;
            jboolean ok = (*g_env)->CallBooleanMethod(g_env, g_callbacks, g_mid_sync);
            if ((*g_env)->ExceptionCheck(g_env)) {
                capture_pending_exception(g_env);
                return RES_ERROR;
            }
            return (ok == JNI_TRUE) ? RES_OK : RES_ERROR;
        }
        case GET_SECTOR_COUNT:
            if (buff == NULL) return RES_PARERR;
            *(LBA_t *)buff = (LBA_t)g_sector_count;
            return RES_OK;
        case GET_SECTOR_SIZE:
            if (buff == NULL) return RES_PARERR;
            *(WORD *)buff = (WORD)g_sector_size;
            return RES_OK;
        case GET_BLOCK_SIZE:
            if (buff == NULL) return RES_PARERR;
            *(DWORD *)buff = 1;
            return RES_OK;
        default:
            return RES_PARERR;
    }
}

/* ==================== JNI entry points ==================== */

static void cleanup_callbacks_locked(JNIEnv *env) {
    if (g_sector_buf != NULL) {
        (*env)->DeleteGlobalRef(env, g_sector_buf);
        g_sector_buf = NULL;
        g_sector_buf_cap = 0;
    }
    if (g_callbacks != NULL) {
        (*env)->DeleteGlobalRef(env, g_callbacks);
        g_callbacks = NULL;
    }
    g_mid_get_sector_size = NULL;
    g_mid_get_sector_count = NULL;
    g_mid_is_wp = NULL;
    g_mid_read = NULL;
    g_mid_write = NULL;
    g_mid_sync = NULL;
    g_sector_size = 512;
    g_sector_count = 0;
    g_write_protected = 0;
    g_mounted = 0;
}

JNIEXPORT jint JNICALL
Java_com_cardpick_app_data_FatFsNativeBridge_nativeMount(
    JNIEnv *env, jobject thiz, jobject callbacks
) {
    (void)thiz;
    if (callbacks == NULL) {
        return (jint)FR_INVALID_PARAMETER;
    }

    pthread_mutex_lock(&g_mutex);
    g_env = env;
    clear_pending_exception(env);

    if (g_mounted) {
        f_mount(NULL, "", 0);
        cleanup_callbacks_locked(env);
    }

    jclass cls = (*env)->GetObjectClass(env, callbacks);
    if (cls == NULL || (*env)->ExceptionCheck(env)) {
        capture_pending_exception(env);
        g_env = NULL;
        rethrow_pending_if_any(env);
        pthread_mutex_unlock(&g_mutex);
        return (jint)FR_INT_ERR;
    }

    g_mid_get_sector_size = (*env)->GetMethodID(env, cls, "getSectorSize", "()I");
    if (g_mid_get_sector_size == NULL || (*env)->ExceptionCheck(env)) goto mount_method_fail;
    g_mid_get_sector_count = (*env)->GetMethodID(env, cls, "getSectorCount", "()J");
    if (g_mid_get_sector_count == NULL || (*env)->ExceptionCheck(env)) goto mount_method_fail;
    g_mid_is_wp = (*env)->GetMethodID(env, cls, "isWriteProtected", "()Z");
    if (g_mid_is_wp == NULL || (*env)->ExceptionCheck(env)) goto mount_method_fail;
    g_mid_read = (*env)->GetMethodID(env, cls, "readSectors", "(JI[B)Z");
    if (g_mid_read == NULL || (*env)->ExceptionCheck(env)) goto mount_method_fail;
    g_mid_write = (*env)->GetMethodID(env, cls, "writeSectors", "(JI[B)Z");
    if (g_mid_write == NULL || (*env)->ExceptionCheck(env)) goto mount_method_fail;
    g_mid_sync = (*env)->GetMethodID(env, cls, "sync", "()Z");
    if (g_mid_sync == NULL || (*env)->ExceptionCheck(env)) goto mount_method_fail;
    (*env)->DeleteLocalRef(env, cls);
    cls = NULL;

    g_callbacks = (*env)->NewGlobalRef(env, callbacks);
    if (g_callbacks == NULL || (*env)->ExceptionCheck(env)) {
        capture_pending_exception(env);
        cleanup_callbacks_locked(env);
        g_env = NULL;
        rethrow_pending_if_any(env);
        pthread_mutex_unlock(&g_mutex);
        return (jint)FR_NOT_ENOUGH_CORE;
    }

    jint sec_size = (*env)->CallIntMethod(env, g_callbacks, g_mid_get_sector_size);
    if ((*env)->ExceptionCheck(env)) goto mount_callback_fail;
    jlong sec_count = (*env)->CallLongMethod(env, g_callbacks, g_mid_get_sector_count);
    if ((*env)->ExceptionCheck(env)) goto mount_callback_fail;
    jboolean is_wp = (*env)->CallBooleanMethod(env, g_callbacks, g_mid_is_wp);
    if ((*env)->ExceptionCheck(env)) goto mount_callback_fail;

    goto mount_continue;

mount_method_fail:
    capture_pending_exception(env);
    if (cls != NULL) {
        (*env)->DeleteLocalRef(env, cls);
    }
    cleanup_callbacks_locked(env);
    g_env = NULL;
    rethrow_pending_if_any(env);
    pthread_mutex_unlock(&g_mutex);
    return (jint)FR_INT_ERR;

mount_callback_fail:
    capture_pending_exception(env);
    cleanup_callbacks_locked(env);
    g_env = NULL;
    rethrow_pending_if_any(env);
    pthread_mutex_unlock(&g_mutex);
    return (jint)FR_DISK_ERR;

mount_continue:

    if ((sec_size != 512 && sec_size != 1024 && sec_size != 2048 && sec_size != 4096) ||
        sec_count <= 0 ||
        sec_count > (jlong)0xFFFFFFFFLL) {
        cleanup_callbacks_locked(env);
        g_env = NULL;
        pthread_mutex_unlock(&g_mutex);
        return (jint)FR_INVALID_PARAMETER;
    }

    g_sector_size = (uint32_t)sec_size;
    g_sector_count = (uint64_t)sec_count;
    g_write_protected = (is_wp == JNI_TRUE) ? 1 : 0;

    memset(&g_fs, 0, sizeof(g_fs));
    FRESULT fr = f_mount(&g_fs, "", 1);
    if (fr == FR_OK) {
        g_mounted = 1;
    } else {
        f_mount(NULL, "", 0);
        cleanup_callbacks_locked(env);
    }

    g_env = NULL;
    rethrow_pending_if_any(env);
    pthread_mutex_unlock(&g_mutex);
    return (jint)fr;
}

JNIEXPORT jint JNICALL
Java_com_cardpick_app_data_FatFsNativeBridge_nativeUnmount(
    JNIEnv *env, jobject thiz
) {
    (void)thiz;
    pthread_mutex_lock(&g_mutex);
    g_env = env;
    clear_pending_exception(env);

    FRESULT fr = FR_OK;
    if (g_mounted) {
        /* Flush any buffered sector / FSInfo updates before unmounting and surface sync errors */
        DRESULT dr = disk_ioctl(0, CTRL_SYNC, NULL);
        FRESULT um_fr = f_mount(NULL, "", 0);
        fr = (dr != RES_OK) ? FR_DISK_ERR : um_fr;
    }
    cleanup_callbacks_locked(env);

    g_env = NULL;
    rethrow_pending_if_any(env);
    pthread_mutex_unlock(&g_mutex);
    return (jint)fr;
}

JNIEXPORT jint JNICALL
Java_com_cardpick_app_data_FatFsNativeBridge_nativeStat(
    JNIEnv *env, jobject thiz, jbyteArray jpath, jlongArray outMeta
) {
    (void)thiz;
    if (jpath == NULL || outMeta == NULL || (*env)->GetArrayLength(env, outMeta) < 4) {
        return (jint)FR_INVALID_PARAMETER;
    }

    pthread_mutex_lock(&g_mutex);
    if (!g_mounted) {
        pthread_mutex_unlock(&g_mutex);
        return (jint)FR_NOT_READY;
    }
    g_env = env;
    clear_pending_exception(env);

    FRESULT path_fr = FR_OK;
    char *path = copy_utf8_path(env, jpath, &path_fr);
    if (path == NULL) {
        g_env = NULL;
        rethrow_pending_if_any(env);
        pthread_mutex_unlock(&g_mutex);
        return (jint)path_fr;
    }

    FILINFO fno;
    memset(&fno, 0, sizeof(fno));
    FRESULT fr = f_stat(path, &fno);
    free(path);

    if (fr == FR_OK) {
        jlong meta[4];
        meta[0] = (jlong)fno.fsize;
        meta[1] = (fno.fattrib & AM_DIR) ? 1 : 0;
        meta[2] = (((jlong)fno.fdate) << 16) | ((jlong)fno.ftime);
        meta[3] = (jlong)(fno.fattrib & 0xFF);
        (*env)->SetLongArrayRegion(env, outMeta, 0, 4, meta);
    }

    g_env = NULL;
    rethrow_pending_if_any(env);
    pthread_mutex_unlock(&g_mutex);
    return (jint)fr;
}

typedef struct {
    uint8_t is_dir;
    uint8_t is_rdo;
    uint64_t size;
    size_t name_len;
    char *name;
} DirEntryItem;

JNIEXPORT jobjectArray JNICALL
Java_com_cardpick_app_data_FatFsNativeBridge_nativeListDir(
    JNIEnv *env, jobject thiz, jbyteArray jpath, jintArray outResult
) {
    (void)thiz;
    jint res_code = (jint)FR_INVALID_PARAMETER;
    if (jpath == NULL || outResult == NULL || (*env)->GetArrayLength(env, outResult) < 1) {
        return NULL;
    }

    pthread_mutex_lock(&g_mutex);
    if (!g_mounted) {
        res_code = (jint)FR_NOT_READY;
        (*env)->SetIntArrayRegion(env, outResult, 0, 1, &res_code);
        pthread_mutex_unlock(&g_mutex);
        return NULL;
    }
    g_env = env;
    clear_pending_exception(env);

    FRESULT path_fr = FR_OK;
    char *path = copy_utf8_path(env, jpath, &path_fr);
    if (path == NULL) {
        res_code = (jint)path_fr;
        (*env)->SetIntArrayRegion(env, outResult, 0, 1, &res_code);
        g_env = NULL;
        rethrow_pending_if_any(env);
        pthread_mutex_unlock(&g_mutex);
        return NULL;
    }

    DIR dir;
    FRESULT fr = f_opendir(&dir, path);
    free(path);

    if (fr != FR_OK) {
        res_code = (jint)fr;
        (*env)->SetIntArrayRegion(env, outResult, 0, 1, &res_code);
        g_env = NULL;
        rethrow_pending_if_any(env);
        pthread_mutex_unlock(&g_mutex);
        return NULL;
    }

    size_t cap = 64;
    size_t len = 0;
    DirEntryItem *items = (DirEntryItem *)malloc(cap * sizeof(DirEntryItem));
    if (items == NULL) {
        f_closedir(&dir);
        res_code = (jint)FR_NOT_ENOUGH_CORE;
        (*env)->SetIntArrayRegion(env, outResult, 0, 1, &res_code);
        g_env = NULL;
        pthread_mutex_unlock(&g_mutex);
        return NULL;
    }

    FILINFO fno;
    for (;;) {
        fr = f_readdir(&dir, &fno);
        if (fr != FR_OK || fno.fname[0] == '\0') break;
        if (strcmp(fno.fname, ".") == 0 || strcmp(fno.fname, "..") == 0) continue;

        if (len >= cap) {
            size_t new_cap = cap * 2;
            DirEntryItem *next = (DirEntryItem *)realloc(items, new_cap * sizeof(DirEntryItem));
            if (next == NULL) {
                fr = FR_NOT_ENOUGH_CORE;
                break;
            }
            items = next;
            cap = new_cap;
        }

        size_t name_len = strlen(fno.fname);
        char *name_copy = (char *)malloc(name_len + 1U);
        if (name_copy == NULL) {
            fr = FR_NOT_ENOUGH_CORE;
            break;
        }
        memcpy(name_copy, fno.fname, name_len + 1U);
        items[len].is_dir = (fno.fattrib & AM_DIR) ? 1 : 0;
        items[len].is_rdo = (fno.fattrib & AM_RDO) ? 1 : 0;
        items[len].size = (uint64_t)fno.fsize;
        items[len].name_len = name_len;
        items[len].name = name_copy;
        len++;
    }
    f_closedir(&dir);

    jobjectArray result_array = NULL;
    if (fr == FR_OK) {
        jclass byte_arr_cls = (*env)->FindClass(env, "[B");
        if (byte_arr_cls == NULL || (*env)->ExceptionCheck(env)) {
            capture_pending_exception(env);
            fr = FR_INT_ERR;
        } else {
            result_array = (*env)->NewObjectArray(env, (jsize)len, byte_arr_cls, NULL);
            (*env)->DeleteLocalRef(env, byte_arr_cls);
            if (result_array == NULL || (*env)->ExceptionCheck(env)) {
                capture_pending_exception(env);
                if (result_array != NULL) {
                    (*env)->DeleteLocalRef(env, result_array);
                    result_array = NULL;
                }
                fr = FR_NOT_ENOUGH_CORE;
            } else {
                for (size_t i = 0; i < len; i++) {
                    jsize total_len = (jsize)(10U + items[i].name_len);
                    jbyteArray jb = (*env)->NewByteArray(env, total_len);
                    if (jb == NULL || (*env)->ExceptionCheck(env)) {
                        capture_pending_exception(env);
                        if (jb != NULL) (*env)->DeleteLocalRef(env, jb);
                        (*env)->DeleteLocalRef(env, result_array);
                        result_array = NULL;
                        fr = FR_NOT_ENOUGH_CORE;
                        break;
                    }
                    uint8_t hdr[10];
                    hdr[0] = items[i].is_dir;
                    hdr[1] = items[i].is_rdo;
                    uint64_t sz = items[i].size;
                    for (int b = 0; b < 8; b++) {
                        hdr[2 + b] = (uint8_t)((sz >> (b * 8)) & 0xFFU);
                    }
                    (*env)->SetByteArrayRegion(env, jb, 0, 10, (const jbyte *)hdr);
                    if ((*env)->ExceptionCheck(env)) {
                        capture_pending_exception(env);
                        (*env)->DeleteLocalRef(env, jb);
                        (*env)->DeleteLocalRef(env, result_array);
                        result_array = NULL;
                        fr = FR_INT_ERR;
                        break;
                    }
                    if (items[i].name_len > 0) {
                        (*env)->SetByteArrayRegion(
                            env, jb, 10, (jsize)items[i].name_len, (const jbyte *)items[i].name
                        );
                        if ((*env)->ExceptionCheck(env)) {
                            capture_pending_exception(env);
                            (*env)->DeleteLocalRef(env, jb);
                            (*env)->DeleteLocalRef(env, result_array);
                            result_array = NULL;
                            fr = FR_INT_ERR;
                            break;
                        }
                    }
                    (*env)->SetObjectArrayElement(env, result_array, (jsize)i, jb);
                    (*env)->DeleteLocalRef(env, jb);
                    if ((*env)->ExceptionCheck(env)) {
                        capture_pending_exception(env);
                        (*env)->DeleteLocalRef(env, result_array);
                        result_array = NULL;
                        fr = FR_INT_ERR;
                        break;
                    }
                }
            }
        }
    }

    for (size_t i = 0; i < len; i++) {
        free(items[i].name);
    }
    free(items);

    res_code = (jint)fr;
    (*env)->SetIntArrayRegion(env, outResult, 0, 1, &res_code);
    g_env = NULL;
    rethrow_pending_if_any(env);
    pthread_mutex_unlock(&g_mutex);
    return result_array;
}

JNIEXPORT jint JNICALL
Java_com_cardpick_app_data_FatFsNativeBridge_nativeMkdir(
    JNIEnv *env, jobject thiz, jbyteArray jpath
) {
    (void)thiz;
    if (jpath == NULL) return (jint)FR_INVALID_PARAMETER;

    pthread_mutex_lock(&g_mutex);
    if (!g_mounted) {
        pthread_mutex_unlock(&g_mutex);
        return (jint)FR_NOT_READY;
    }
    g_env = env;
    clear_pending_exception(env);

    FRESULT path_fr = FR_OK;
    char *path = copy_utf8_path(env, jpath, &path_fr);
    if (path == NULL) {
        g_env = NULL;
        rethrow_pending_if_any(env);
        pthread_mutex_unlock(&g_mutex);
        return (jint)path_fr;
    }

    FRESULT fr = f_mkdir(path);
    free(path);

    g_env = NULL;
    rethrow_pending_if_any(env);
    pthread_mutex_unlock(&g_mutex);
    return (jint)fr;
}

JNIEXPORT jbyteArray JNICALL
Java_com_cardpick_app_data_FatFsNativeBridge_nativeReadFile(
    JNIEnv *env, jobject thiz, jbyteArray jpath, jint maxBytes, jintArray outResult
) {
    (void)thiz;
    jint res_code = (jint)FR_INVALID_PARAMETER;
    if (jpath == NULL || outResult == NULL || maxBytes < 0 || (*env)->GetArrayLength(env, outResult) < 1) {
        return NULL;
    }

    pthread_mutex_lock(&g_mutex);
    if (!g_mounted) {
        res_code = (jint)FR_NOT_READY;
        (*env)->SetIntArrayRegion(env, outResult, 0, 1, &res_code);
        pthread_mutex_unlock(&g_mutex);
        return NULL;
    }
    g_env = env;
    clear_pending_exception(env);

    FRESULT path_fr = FR_OK;
    char *path = copy_utf8_path(env, jpath, &path_fr);
    if (path == NULL) {
        res_code = (jint)path_fr;
        (*env)->SetIntArrayRegion(env, outResult, 0, 1, &res_code);
        g_env = NULL;
        rethrow_pending_if_any(env);
        pthread_mutex_unlock(&g_mutex);
        return NULL;
    }

    FIL fil;
    FRESULT fr = f_open(&fil, path, FA_READ);
    free(path);

    if (fr != FR_OK) {
        res_code = (jint)fr;
        (*env)->SetIntArrayRegion(env, outResult, 0, 1, &res_code);
        g_env = NULL;
        rethrow_pending_if_any(env);
        pthread_mutex_unlock(&g_mutex);
        return NULL;
    }

    FSIZE_t fsize = f_size(&fil);
    if (fsize > (FSIZE_t)maxBytes) {
        f_close(&fil);
        res_code = (jint)FR_DENIED;
        (*env)->SetIntArrayRegion(env, outResult, 0, 1, &res_code);
        g_env = NULL;
        rethrow_pending_if_any(env);
        pthread_mutex_unlock(&g_mutex);
        return NULL;
    }

    size_t total = (size_t)fsize;
    uint8_t *buf = (total > 0) ? (uint8_t *)malloc(total) : NULL;
    if (total > 0 && buf == NULL) {
        f_close(&fil);
        res_code = (jint)FR_NOT_ENOUGH_CORE;
        (*env)->SetIntArrayRegion(env, outResult, 0, 1, &res_code);
        g_env = NULL;
        pthread_mutex_unlock(&g_mutex);
        return NULL;
    }

    size_t offset = 0;
    while (offset < total) {
        UINT chunk = (UINT)((total - offset) > 65536U ? 65536U : (total - offset));
        UINT br = 0;
        fr = f_read(&fil, buf + offset, chunk, &br);
        if (fr != FR_OK) break;
        if (br == 0) break;
        offset += br;
    }
    FRESULT close_fr = f_close(&fil);
    if (fr == FR_OK && close_fr != FR_OK) {
        fr = close_fr;
    }
    if (fr == FR_OK && offset != total) {
        /* Truncated read (e.g. broken FAT cluster chain) must never succeed silently */
        fr = FR_INT_ERR;
    }

    jbyteArray jout = NULL;
    if (fr == FR_OK) {
        jout = (*env)->NewByteArray(env, (jsize)offset);
        if (jout == NULL || (*env)->ExceptionCheck(env)) {
            capture_pending_exception(env);
            if (jout != NULL) {
                (*env)->DeleteLocalRef(env, jout);
                jout = NULL;
            }
            fr = FR_NOT_ENOUGH_CORE;
        } else if (offset > 0) {
            (*env)->SetByteArrayRegion(env, jout, 0, (jsize)offset, (const jbyte *)buf);
            if ((*env)->ExceptionCheck(env)) {
                capture_pending_exception(env);
                (*env)->DeleteLocalRef(env, jout);
                jout = NULL;
                fr = FR_INT_ERR;
            }
        }
    }
    if (buf != NULL) {
        free(buf);
    }

    res_code = (jint)fr;
    (*env)->SetIntArrayRegion(env, outResult, 0, 1, &res_code);
    g_env = NULL;
    rethrow_pending_if_any(env);
    pthread_mutex_unlock(&g_mutex);
    return jout;
}

JNIEXPORT jint JNICALL
Java_com_cardpick_app_data_FatFsNativeBridge_nativeWriteFile(
    JNIEnv *env, jobject thiz, jbyteArray jpath, jbyteArray jdata
) {
    (void)thiz;
    if (jpath == NULL || jdata == NULL) return (jint)FR_INVALID_PARAMETER;

    pthread_mutex_lock(&g_mutex);
    if (!g_mounted) {
        pthread_mutex_unlock(&g_mutex);
        return (jint)FR_NOT_READY;
    }
    g_env = env;
    clear_pending_exception(env);

    FRESULT path_fr = FR_OK;
    char *path = copy_utf8_path(env, jpath, &path_fr);
    if (path == NULL) {
        g_env = NULL;
        rethrow_pending_if_any(env);
        pthread_mutex_unlock(&g_mutex);
        return (jint)path_fr;
    }

    jsize data_len = (*env)->GetArrayLength(env, jdata);
    uint8_t *buf = NULL;
    if (data_len > 0) {
        buf = (uint8_t *)malloc((size_t)data_len);
        if (buf == NULL) {
            free(path);
            g_env = NULL;
            pthread_mutex_unlock(&g_mutex);
            return (jint)FR_NOT_ENOUGH_CORE;
        }
        (*env)->GetByteArrayRegion(env, jdata, 0, data_len, (jbyte *)buf);
        if ((*env)->ExceptionCheck(env)) {
            capture_pending_exception(env);
            free(buf);
            free(path);
            g_env = NULL;
            rethrow_pending_if_any(env);
            pthread_mutex_unlock(&g_mutex);
            return (jint)FR_INT_ERR;
        }
    }

    FIL fil;
    FRESULT fr = f_open(&fil, path, FA_CREATE_ALWAYS | FA_WRITE);
    free(path);

    if (fr == FR_OK) {
        size_t offset = 0;
        size_t total = (size_t)data_len;
        while (offset < total) {
            UINT chunk = (UINT)((total - offset) > 65536U ? 65536U : (total - offset));
            UINT bw = 0;
            fr = f_write(&fil, buf + offset, chunk, &bw);
            if (fr != FR_OK) break;
            if (bw != chunk) {
                /* Disk full (short write per ChaN FatFs specification) */
                fr = FR_DENIED;
                break;
            }
            offset += bw;
        }
        if (fr == FR_OK) {
            fr = f_sync(&fil);
        }
        FRESULT close_fr = f_close(&fil);
        if (fr == FR_OK && close_fr != FR_OK) {
            fr = close_fr;
        }
    }

    if (buf != NULL) {
        free(buf);
    }

    g_env = NULL;
    rethrow_pending_if_any(env);
    pthread_mutex_unlock(&g_mutex);
    return (jint)fr;
}

JNIEXPORT jint JNICALL
Java_com_cardpick_app_data_FatFsNativeBridge_nativeUnlink(
    JNIEnv *env, jobject thiz, jbyteArray jpath
) {
    (void)thiz;
    if (jpath == NULL) return (jint)FR_INVALID_PARAMETER;

    pthread_mutex_lock(&g_mutex);
    if (!g_mounted) {
        pthread_mutex_unlock(&g_mutex);
        return (jint)FR_NOT_READY;
    }
    g_env = env;
    clear_pending_exception(env);

    FRESULT path_fr = FR_OK;
    char *path = copy_utf8_path(env, jpath, &path_fr);
    if (path == NULL) {
        g_env = NULL;
        rethrow_pending_if_any(env);
        pthread_mutex_unlock(&g_mutex);
        return (jint)path_fr;
    }

    FRESULT fr = f_unlink(path);
    free(path);

    g_env = NULL;
    rethrow_pending_if_any(env);
    pthread_mutex_unlock(&g_mutex);
    return (jint)fr;
}

JNIEXPORT jint JNICALL
Java_com_cardpick_app_data_FatFsNativeBridge_nativeRename(
    JNIEnv *env, jobject thiz, jbyteArray joldPath, jbyteArray jnewPath
) {
    (void)thiz;
    if (joldPath == NULL || jnewPath == NULL) return (jint)FR_INVALID_PARAMETER;

    pthread_mutex_lock(&g_mutex);
    if (!g_mounted) {
        pthread_mutex_unlock(&g_mutex);
        return (jint)FR_NOT_READY;
    }
    g_env = env;
    clear_pending_exception(env);

    FRESULT old_fr = FR_OK;
    FRESULT new_fr = FR_OK;
    char *old_path = copy_utf8_path(env, joldPath, &old_fr);
    char *new_path = (old_path != NULL) ? copy_utf8_path(env, jnewPath, &new_fr) : NULL;
    if (old_path == NULL || new_path == NULL) {
        if (old_path) free(old_path);
        if (new_path) free(new_path);
        g_env = NULL;
        rethrow_pending_if_any(env);
        pthread_mutex_unlock(&g_mutex);
        return (jint)((old_path == NULL) ? old_fr : new_fr);
    }

    FRESULT fr = f_rename(old_path, new_path);
    free(old_path);
    free(new_path);

    g_env = NULL;
    rethrow_pending_if_any(env);
    pthread_mutex_unlock(&g_mutex);
    return (jint)fr;
}

JNIEXPORT jint JNICALL
Java_com_cardpick_app_data_FatFsNativeBridge_nativeChmod(
    JNIEnv *env, jobject thiz, jbyteArray jpath, jint attr, jint mask
) {
    (void)thiz;
    if (jpath == NULL) return (jint)FR_INVALID_PARAMETER;

    pthread_mutex_lock(&g_mutex);
    if (!g_mounted) {
        pthread_mutex_unlock(&g_mutex);
        return (jint)FR_NOT_READY;
    }
    g_env = env;
    clear_pending_exception(env);

    FRESULT path_fr = FR_OK;
    char *path = copy_utf8_path(env, jpath, &path_fr);
    if (path == NULL) {
        g_env = NULL;
        rethrow_pending_if_any(env);
        pthread_mutex_unlock(&g_mutex);
        return (jint)path_fr;
    }

    FRESULT fr = f_chmod(path, (BYTE)(attr & 0xFF), (BYTE)(mask & 0xFF));
    free(path);

    g_env = NULL;
    rethrow_pending_if_any(env);
    pthread_mutex_unlock(&g_mutex);
    return (jint)fr;
}

JNIEXPORT jint JNICALL
Java_com_cardpick_app_data_FatFsNativeBridge_nativeGetFreeBytes(
    JNIEnv *env, jobject thiz, jlongArray outBytes
) {
    (void)thiz;
    if (outBytes == NULL || (*env)->GetArrayLength(env, outBytes) < 1) return (jint)FR_INVALID_PARAMETER;

    pthread_mutex_lock(&g_mutex);
    if (!g_mounted) {
        pthread_mutex_unlock(&g_mutex);
        return (jint)FR_NOT_READY;
    }
    g_env = env;
    clear_pending_exception(env);

    DWORD free_clusters = 0;
    FATFS *fs_ptr = NULL;
    FRESULT fr = f_getfree("", &free_clusters, &fs_ptr);
    if (fr == FR_OK && fs_ptr != NULL) {
        uint64_t bytes = (uint64_t)free_clusters * (uint64_t)fs_ptr->csize * (uint64_t)g_sector_size;
        jlong out_val = (jlong)bytes;
        (*env)->SetLongArrayRegion(env, outBytes, 0, 1, &out_val);
    }

    g_env = NULL;
    rethrow_pending_if_any(env);
    pthread_mutex_unlock(&g_mutex);
    return (jint)fr;
}

JNIEXPORT jint JNICALL
Java_com_cardpick_app_data_FatFsNativeBridge_nativeSync(
    JNIEnv *env, jobject thiz
) {
    (void)thiz;
    pthread_mutex_lock(&g_mutex);
    if (!g_mounted) {
        pthread_mutex_unlock(&g_mutex);
        return (jint)FR_NOT_READY;
    }
    g_env = env;
    clear_pending_exception(env);

    DRESULT dr = disk_ioctl(0, CTRL_SYNC, NULL);
    FRESULT fr = (dr == RES_OK) ? FR_OK : FR_DISK_ERR;

    g_env = NULL;
    rethrow_pending_if_any(env);
    pthread_mutex_unlock(&g_mutex);
    return (jint)fr;
}

#define CP_STREAM_BUF_SIZE 65536U
#define CP_EOI_TAIL_SCAN_BYTES 4096U
#define CP_PROGRESS_THROTTLE_BYTES (512U * 1024U)

#define CP_FR_CANCELLED 100
#define CP_FR_CORRUPT_JPEG 101
#define CP_FR_SIZE_MISMATCH 102
#define CP_FR_DISK_FULL 103

static int stream_cb_is_cancelled(JNIEnv *env, jobject cb, jmethodID mid_is_cancelled) {
    if (cb == NULL || mid_is_cancelled == NULL) return 0;
    jboolean cancelled = (*env)->CallBooleanMethod(env, cb, mid_is_cancelled);
    if ((*env)->ExceptionCheck(env)) {
        capture_pending_exception(env);
        return 1;
    }
    return (cancelled == JNI_TRUE) ? 1 : 0;
}

static void stream_cb_on_progress(
    JNIEnv *env, jobject cb, jmethodID mid_on_progress, uint64_t copied, uint64_t total
) {
    if (cb == NULL || mid_on_progress == NULL) return;
    (*env)->CallVoidMethod(env, cb, mid_on_progress, (jlong)copied, (jlong)total);
    if ((*env)->ExceptionCheck(env)) {
        capture_pending_exception(env);
    }
}

static int has_jpeg_eoi_tail(const uint8_t *tail, size_t len) {
    if (len < 2U) return 0;
    for (size_t i = len - 2U; ; i--) {
        if (tail[i] == 0xFFU && tail[i + 1U] == 0xD9U) {
            return 1;
        }
        if (i == 0U) break;
    }
    return 0;
}

/*
 * Native 64 KiB dual-handle same-card streaming copy inside an already-mounted FatFs session.
 * - Uses fixed 64 KiB heap buffer (never allocates whole-file buffer, supports >64 MB RAW files).
 * - Checks callback.isCancelled() at every 64 KiB chunk boundary; immediately closes handles and
 *   unlinks dstTmpPath on cancel, short write (disk full), I/O error, or JPEG validation failure.
 * - For JPEG files (verifyJpeg == JNI_TRUE), validates SOI (FF D8) on first bytes and EOI (FF D9)
 *   within a 4096-byte trailing sliding window without any full-file read-back.
 * - Calls f_sync(dst), closes both handles, then commits atomically via f_rename(tmp -> final).
 */
JNIEXPORT jint JNICALL
Java_com_cardpick_app_data_FatFsNativeBridge_nativeCopyFileStream(
    JNIEnv *env,
    jobject thiz,
    jbyteArray jSrcPath,
    jbyteArray jDstTmpPath,
    jbyteArray jDstFinalPath,
    jboolean verifyJpeg,
    jobject callback,
    jlongArray outBytesCopied
) {
    (void)thiz;
    if (jSrcPath == NULL || jDstTmpPath == NULL || jDstFinalPath == NULL ||
        outBytesCopied == NULL || (*env)->GetArrayLength(env, outBytesCopied) < 1) {
        return (jint)FR_INVALID_PARAMETER;
    }

    pthread_mutex_lock(&g_mutex);
    if (!g_mounted) {
        pthread_mutex_unlock(&g_mutex);
        return (jint)FR_NOT_READY;
    }
    g_env = env;
    clear_pending_exception(env);

    char *src_path = NULL;
    char *tmp_path = NULL;
    char *final_path = NULL;
    uint8_t *buf = NULL;
    uint8_t *tail_ring = NULL;
    FIL *src_fil = NULL;
    FIL *dst_fil = NULL;
    int src_open = 0;
    int dst_open = 0;
    int tmp_created = 0;
    int result_code = (int)FR_OK;
    uint64_t total_copied = 0ULL;
    jmethodID mid_is_cancelled = NULL;
    jmethodID mid_on_progress = NULL;

    FRESULT path_fr = FR_OK;
    src_path = copy_utf8_path(env, jSrcPath, &path_fr);
    if (src_path == NULL) {
        result_code = (int)path_fr;
        goto cleanup;
    }
    tmp_path = copy_utf8_path(env, jDstTmpPath, &path_fr);
    if (tmp_path == NULL) {
        result_code = (int)path_fr;
        goto cleanup;
    }
    final_path = copy_utf8_path(env, jDstFinalPath, &path_fr);
    if (final_path == NULL) {
        result_code = (int)path_fr;
        goto cleanup;
    }
    if (strcmp(src_path, tmp_path) == 0 || strcmp(src_path, final_path) == 0) {
        result_code = (int)FR_INVALID_PARAMETER;
        goto cleanup;
    }

    if (callback != NULL) {
        jclass cb_cls = (*env)->GetObjectClass(env, callback);
        if (cb_cls == NULL || (*env)->ExceptionCheck(env)) {
            capture_pending_exception(env);
            result_code = (int)FR_INT_ERR;
            goto cleanup;
        }
        mid_is_cancelled = (*env)->GetMethodID(env, cb_cls, "isCancelled", "()Z");
        if (mid_is_cancelled == NULL || (*env)->ExceptionCheck(env)) {
            capture_pending_exception(env);
            (*env)->DeleteLocalRef(env, cb_cls);
            result_code = (int)FR_INT_ERR;
            goto cleanup;
        }
        mid_on_progress = (*env)->GetMethodID(env, cb_cls, "onProgress", "(JJ)V");
        if (mid_on_progress == NULL || (*env)->ExceptionCheck(env)) {
            capture_pending_exception(env);
            (*env)->DeleteLocalRef(env, cb_cls);
            result_code = (int)FR_INT_ERR;
            goto cleanup;
        }
        (*env)->DeleteLocalRef(env, cb_cls);
    }

    if (stream_cb_is_cancelled(env, callback, mid_is_cancelled)) {
        result_code = (g_pending_exception != NULL) ? (int)FR_INT_ERR : CP_FR_CANCELLED;
        goto cleanup;
    }

    buf = (uint8_t *)malloc(CP_STREAM_BUF_SIZE);
    src_fil = (FIL *)calloc(1U, sizeof(FIL));
    dst_fil = (FIL *)calloc(1U, sizeof(FIL));
    if (verifyJpeg == JNI_TRUE) {
        tail_ring = (uint8_t *)malloc(CP_EOI_TAIL_SCAN_BYTES);
    }
    if (buf == NULL || src_fil == NULL || dst_fil == NULL ||
        (verifyJpeg == JNI_TRUE && tail_ring == NULL)) {
        result_code = (int)FR_NOT_ENOUGH_CORE;
        goto cleanup;
    }

    FRESULT fr = f_open(src_fil, src_path, FA_READ);
    if (fr != FR_OK) {
        result_code = (int)fr;
        goto cleanup;
    }
    src_open = 1;

    uint64_t expected_size = (uint64_t)f_size(src_fil);
    if (verifyJpeg == JNI_TRUE && expected_size < 4ULL) {
        result_code = CP_FR_CORRUPT_JPEG;
        goto cleanup;
    }

    /* Best-effort cleanup of any stale temp artifact before opening */
    (void)f_chmod(tmp_path, 0, AM_RDO);
    if (g_pending_exception != NULL) {
        result_code = (int)FR_DISK_ERR;
        goto cleanup;
    }
    (void)f_unlink(tmp_path);
    if (g_pending_exception != NULL) {
        result_code = (int)FR_DISK_ERR;
        goto cleanup;
    }

    fr = f_open(dst_fil, tmp_path, FA_CREATE_ALWAYS | FA_WRITE);
    if (fr != FR_OK) {
        result_code = (int)fr;
        goto cleanup;
    }
    dst_open = 1;
    tmp_created = 1;

    uint8_t head[2] = {0, 0};
    size_t head_filled = 0U;
    size_t tail_valid_len = 0U;
    uint64_t last_reported = 0ULL;

    while (total_copied < expected_size) {
        if (stream_cb_is_cancelled(env, callback, mid_is_cancelled)) {
            result_code = (g_pending_exception != NULL) ? (int)FR_INT_ERR : CP_FR_CANCELLED;
            break;
        }

        uint64_t remaining = expected_size - total_copied;
        UINT to_read = (UINT)(remaining > (uint64_t)CP_STREAM_BUF_SIZE
            ? CP_STREAM_BUF_SIZE
            : (UINT)remaining);
        UINT br = 0;
        FRESULT rfr = f_read(src_fil, buf, to_read, &br);
        if (rfr != FR_OK) {
            result_code = (int)rfr;
            break;
        }
        if (br == 0) {
            result_code = CP_FR_SIZE_MISMATCH;
            break;
        }

        UINT bw = 0;
        FRESULT wfr = f_write(dst_fil, buf, br, &bw);
        if (wfr != FR_OK) {
            result_code = (int)wfr;
            break;
        }
        if (bw != br) {
            /* ChaN FatFs reports disk full via short write (bw < br) */
            result_code = CP_FR_DISK_FULL;
            break;
        }

        if (verifyJpeg == JNI_TRUE) {
            if (head_filled < 2U) {
                size_t take = 2U - head_filled;
                if (take > (size_t)bw) take = (size_t)bw;
                memcpy(head + head_filled, buf, take);
                head_filled += take;
            }
            if ((size_t)bw >= CP_EOI_TAIL_SCAN_BYTES) {
                memcpy(tail_ring, buf + ((size_t)bw - CP_EOI_TAIL_SCAN_BYTES), CP_EOI_TAIL_SCAN_BYTES);
                tail_valid_len = CP_EOI_TAIL_SCAN_BYTES;
            } else if (tail_valid_len + (size_t)bw <= CP_EOI_TAIL_SCAN_BYTES) {
                memcpy(tail_ring + tail_valid_len, buf, (size_t)bw);
                tail_valid_len += (size_t)bw;
            } else {
                size_t keep = CP_EOI_TAIL_SCAN_BYTES - (size_t)bw;
                memmove(tail_ring, tail_ring + (tail_valid_len - keep), keep);
                memcpy(tail_ring + keep, buf, (size_t)bw);
                tail_valid_len = CP_EOI_TAIL_SCAN_BYTES;
            }
        }

        total_copied += (uint64_t)bw;

        if (total_copied == expected_size ||
            (total_copied - last_reported) >= (uint64_t)CP_PROGRESS_THROTTLE_BYTES) {
            last_reported = total_copied;
            stream_cb_on_progress(env, callback, mid_on_progress, total_copied, expected_size);
            if (g_pending_exception != NULL) {
                result_code = (int)FR_INT_ERR;
                break;
            }
        }
    }

    if (result_code == (int)FR_OK) {
        if (total_copied != expected_size) {
            result_code = CP_FR_SIZE_MISMATCH;
        } else if (verifyJpeg == JNI_TRUE) {
            if (head_filled < 2U || head[0] != 0xFFU || head[1] != 0xD8U ||
                !has_jpeg_eoi_tail(tail_ring, tail_valid_len)) {
                result_code = CP_FR_CORRUPT_JPEG;
            }
        }
    }

    if (result_code == (int)FR_OK && stream_cb_is_cancelled(env, callback, mid_is_cancelled)) {
        result_code = (g_pending_exception != NULL) ? (int)FR_INT_ERR : CP_FR_CANCELLED;
    }

    if (result_code == (int)FR_OK) {
        FRESULT sync_fr = f_sync(dst_fil);
        if (sync_fr != FR_OK) {
            result_code = (int)sync_fr;
        }
    }

    if (dst_open) {
        FRESULT close_dst_fr = f_close(dst_fil);
        dst_open = 0;
        if (result_code == (int)FR_OK && close_dst_fr != FR_OK) {
            result_code = (int)close_dst_fr;
        }
    }
    if (src_open) {
        (void)f_close(src_fil);
        src_open = 0;
    }

    if (result_code == (int)FR_OK) {
        FRESULT rename_fr = f_rename(tmp_path, final_path);
        if (rename_fr != FR_OK) {
            result_code = (int)rename_fr;
        } else {
            tmp_created = 0;
        }
    }

cleanup:
    if (dst_open && dst_fil != NULL) {
        (void)f_close(dst_fil);
    }
    if (src_open && src_fil != NULL) {
        (void)f_close(src_fil);
    }
    if (tmp_created && tmp_path != NULL && g_pending_exception == NULL) {
        (void)f_unlink(tmp_path);
    }

    if (!(*env)->ExceptionCheck(env)) {
        jlong copied_val = (jlong)total_copied;
        (*env)->SetLongArrayRegion(env, outBytesCopied, 0, 1, &copied_val);
        if ((*env)->ExceptionCheck(env)) {
            capture_pending_exception(env);
        }
    }

    if (buf != NULL) free(buf);
    if (tail_ring != NULL) free(tail_ring);
    if (src_fil != NULL) free(src_fil);
    if (dst_fil != NULL) free(dst_fil);
    if (src_path != NULL) free(src_path);
    if (tmp_path != NULL) free(tmp_path);
    if (final_path != NULL) free(final_path);

    g_env = NULL;
    rethrow_pending_if_any(env);
    pthread_mutex_unlock(&g_mutex);
    return (jint)result_code;
}
