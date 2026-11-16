package com.ninecsdev.wallpaperchanger.util

import android.util.Log as PlatformLog

/** The calls of [android.util.Log], so a file opts in by its import. Every line goes to logcat and to [LogFile]. */
object Log {
    fun d(tag: String, message: String, error: Throwable? = null) = write('D', PlatformLog.DEBUG, tag, message, error)
    fun i(tag: String, message: String, error: Throwable? = null) = write('I', PlatformLog.INFO, tag, message, error)
    fun w(tag: String, message: String, error: Throwable? = null) = write('W', PlatformLog.WARN, tag, message, error)
    fun e(tag: String, message: String, error: Throwable? = null) = write('E', PlatformLog.ERROR, tag, message, error)

    private fun write(level: Char, priority: Int, tag: String, message: String, error: Throwable?) {
        LogFile.append(level, tag, message, error)
        PlatformLog.println(priority, tag, if (error == null) message else "$message\n${PlatformLog.getStackTraceString(error)}")
    }
}
