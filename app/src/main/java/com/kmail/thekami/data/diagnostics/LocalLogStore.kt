package com.kmail.thekami.data.diagnostics

import java.io.File
import java.io.FileOutputStream
import java.io.RandomAccessFile
import java.nio.file.Files
import java.nio.file.StandardCopyOption

internal enum class LogLevel { INFO, WARN, ERROR }

internal object DiagnosticText {
    private val email = Regex(
        """(?:"(?:[^"\\\r\n]|\\.)+"|[\p{L}\p{M}\p{N}.!#${'$'}%&'*+/=?^_`{|}~-]+)@(?:\[[^\]\r\n]+]|[\p{L}\p{M}\p{N}][\p{L}\p{M}\p{N}.\-]*[\p{L}\p{M}\p{N}]|[\p{L}\p{M}\p{N}])""",
    )

    fun maskEmails(text: String): String = email.replace(text, "[email hidden]")

    fun crashSummary(error: Throwable): String {
        // Never serialize the throwable, message, causes' messages, file names or thread names.
        val root = generateSequence(error) { it.cause }.take(5).last()
        return buildString {
            append(error.javaClass.name)
            if (root !== error) append(" -> ").append(root.javaClass.name)
            root.stackTrace.asSequence().filter { it.className.startsWith("com.kmail.thekami.") }
                .take(8).forEach {
                    append(" | ").append(it.className).append('.').append(it.methodName)
                        .append(':').append(it.lineNumber)
                }
        }
    }
}

/** One app-private UTF-8 file, oldest entries evicted at complete line boundaries. */
internal class LocalLogStore(private val file: File, private val capBytes: Int = 1024 * 1024) {
    init { require(capBytes >= 128) }

    @Synchronized
    fun append(time: Long, level: LogLevel, event: String, sync: Boolean = false) {
        val content = DiagnosticText.maskEmails(event).replace('\r', ' ').replace('\n', ' ').replace('\t', ' ')
        val prefix = "$time\t${level.name}\t"
        val allowance = (capBytes / 2 - prefix.length - 4).coerceIn(0, 4096)
        val entry = (prefix + content.take(allowance / 4) + '\n').toByteArray(Charsets.UTF_8)
        if (file.length() + entry.size > capBytes) compact()
        FileOutputStream(file, true).use { stream ->
            stream.write(entry)
            if (sync) stream.fd.sync()
        }
    }

    private fun compact() {
        val temp = File(file.parentFile, "${file.name}.tmp")
        try {
            RandomAccessFile(file, "r").use { old ->
                old.seek((old.length() - capBytes / 2).coerceAtLeast(0))
                if (old.filePointer > 0) {
                    old.seek(old.filePointer - 1)
                    while (true) {
                        val byte = old.read()
                        if (byte == -1 || byte == '\n'.code) break
                    }
                }
                FileOutputStream(temp).use { out ->
                    val bytes = ByteArray(capBytes / 2)
                    val count = (old.length() - old.filePointer).toInt()
                    old.readFully(bytes, 0, count)
                    out.write(bytes, 0, count)
                }
            }
            Files.move(temp.toPath(), file.toPath(), StandardCopyOption.ATOMIC_MOVE, StandardCopyOption.REPLACE_EXISTING)
        } finally {
            temp.delete()
        }
    }

    @Synchronized
    fun read(): List<DiagnosticEntry> = if (!file.exists()) emptyList() else file.useLines { lines ->
        lines.mapNotNull { line ->
            val fields = line.split('\t', limit = 3)
            if (fields.size != 3) return@mapNotNull null
            val timestamp = fields[0].toLongOrNull() ?: return@mapNotNull null
            val level = LogLevel.entries.firstOrNull { it.name == fields[1] } ?: return@mapNotNull null
            DiagnosticEntry(timestamp, level, fields[2])
        }.toList().asReversed()
    }

    @Synchronized
    fun clear() {
        File(file.parentFile, "${file.name}.tmp").delete()
        if (file.exists()) FileOutputStream(file).close()
    }
}

internal data class DiagnosticEntry(val time: Long, val level: LogLevel, val text: String)
