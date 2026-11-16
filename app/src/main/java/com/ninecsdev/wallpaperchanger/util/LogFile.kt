package com.ninecsdev.wallpaperchanger.util

import android.content.Context
import android.os.Build
import android.os.Process
import com.ninecsdev.wallpaperchanger.BuildConfig
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.channels.BufferOverflow
import kotlinx.coroutines.channels.Channel
import kotlinx.coroutines.launch
import java.io.File
import java.io.FileOutputStream
import java.io.IOException
import java.io.OutputStream
import java.time.Instant
import java.time.ZoneId
import java.time.ZonedDateTime
import java.time.format.DateTimeFormatter

/**
 * The app's own log on disk. Logcat's buffer is shared with the whole device and keeps minutes;
 * this keeps days and survives a reboot. Two files of [MAX_BYTES], the older replaced on rotation.
 */
object LogFile {
    private const val MAX_BYTES = 512 * 1024L
    private const val FOLDER = "logs"
    private const val CURRENT = "current.log"
    private const val PREVIOUS = "previous.log"

    private class Entry(val at: Long, val level: Char, val tag: String, val message: String, val error: Throwable?)

    // Holds what is logged before start() and absorbs bursts, so a caller never waits on the disk
    private val entries = Channel<Entry>(capacity = 256, onBufferOverflow = BufferOverflow.DROP_OLDEST)
    private val lineTime = DateTimeFormatter.ofPattern("MM-dd HH:mm:ss.SSS")

    private val uri = Regex("""\b(content|file)://([^/\s]*)/[^\s"',)\]]*""")
    // Up to the errno or the end of the line, so a name with spaces in it goes whole
    private val sharedStoragePath = Regex("""/(?:storage|sdcard|mnt)/.*?(?=: |\s\(|$)""", RegexOption.MULTILINE)

    private val lock = Any()
    private var folder: File? = null
    private var stream: FileOutputStream? = null
    private var size = 0L

    /** Call once, first thing in the process: everything logged earlier is still queued. */
    fun start(context: Context) {
        synchronized(lock) {
            if (folder != null) return
            // Not the cache: neither CLEAR CACHE nor storage pressure may take the evidence
            folder = File(context.noBackupFilesDir, FOLDER)
        }
        append(
            'I', "LogFile",
            "---- NWall ${BuildConfig.VERSION_NAME} (${BuildConfig.VERSION_CODE}) started as pid ${Process.myPid()} at " +
                "${ZonedDateTime.now().format(DateTimeFormatter.ISO_OFFSET_DATE_TIME)}, Android ${Build.VERSION.RELEASE} ----",
            null
        )

        val platformHandler = Thread.getDefaultUncaughtExceptionHandler()
        Thread.setDefaultUncaughtExceptionHandler { thread, error ->
            // On the dying thread: the writer below would never get to it
            runCatching {
                synchronized(lock) {
                    drain()
                    write(Entry(System.currentTimeMillis(), 'E', "Crash", "Uncaught exception on ${thread.name}", error))
                }
            }
            platformHandler?.uncaughtException(thread, error)
        }

        CoroutineScope(Dispatchers.IO).launch {
            for (entry in entries) synchronized(lock) { write(entry) }
        }
    }

    fun append(level: Char, tag: String, message: String, error: Throwable?) {
        entries.trySend(Entry(System.currentTimeMillis(), level, tag, message, error))
    }

    /** Both files, oldest first, including what is still queued. */
    fun copyTo(out: OutputStream): Unit = synchronized(lock) {
        drain()
        val dir = folder ?: return
        for (name in listOf(PREVIOUS, CURRENT)) {
            val file = File(dir, name)
            if (file.exists()) file.inputStream().use { it.copyTo(out) }
        }
    }

    /**
     * Strips what names the user's files: a report is attached to a public issue. A content or file
     * uri keeps its authority and a hash of the rest, so one file is still followed across lines.
     */
    // TODO tests: see vault note tests/Log Redaction Tests.md
    fun redact(text: String): String =
        uri.replace(text) { "${it.groupValues[1]}://${it.groupValues[2]}/<${hashOf(it.value)}>" }
            .let { sharedStoragePath.replace(it) { path -> "/<${hashOf(path.value)}>" } }

    private fun hashOf(value: String) = "%08x".format(value.hashCode())

    private fun drain() {
        while (true) write(entries.tryReceive().getOrNull() ?: return)
    }

    private fun write(entry: Entry) {
        val dir = folder ?: return
        try {
            val bytes = redact(format(entry)).toByteArray()
            if (stream != null && size + bytes.size > MAX_BYTES) rotate(dir)
            val out = stream ?: open(dir)
            // Unbuffered: a line that reached the kernel survives the process being killed
            out.write(bytes)
            size += bytes.size
        } catch (_: IOException) {
            // Nowhere to report it; the next line reopens the file
            runCatching { stream?.close() }
            stream = null
        }
    }

    private fun open(dir: File): FileOutputStream {
        dir.mkdirs()
        val current = File(dir, CURRENT)
        size = current.length()
        return FileOutputStream(current, true).also { stream = it }
    }

    private fun rotate(dir: File) {
        stream?.close()
        stream = null
        val current = File(dir, CURRENT)
        if (!current.renameTo(File(dir, PREVIOUS))) current.delete()
    }

    private fun format(entry: Entry): String = buildString {
        append(lineTime.format(Instant.ofEpochMilli(entry.at).atZone(ZoneId.systemDefault())))
        append(' ').append(entry.level).append(' ').append(entry.tag).append(": ").appendLine(entry.message)
        entry.error?.let { appendLine(it.stackTraceToString().trimEnd()) }
    }
}
