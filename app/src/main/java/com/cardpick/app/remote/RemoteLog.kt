package com.cardpick.app.remote

import android.util.Log

/**
 * Lightweight Android Logcat wrapper for Mode 2 USB Remote Transfer diagnostics.
 * Guards framework calls so pure JVM unit tests never throw `Method not mocked`.
 */
internal object RemoteLog {
    const val TAG: String = "CardPickRemote"

    fun d(message: String) {
        try {
            Log.i(TAG, message)
        } catch (_: Throwable) {
            // Safe no-op in pure JVM unit tests.
        }
    }

    fun w(message: String, cause: Throwable? = null) {
        try {
            if (cause != null) {
                Log.w(TAG, message, cause)
            } else {
                Log.w(TAG, message)
            }
        } catch (_: Throwable) {
            // Safe no-op in pure JVM unit tests.
        }
    }
}
