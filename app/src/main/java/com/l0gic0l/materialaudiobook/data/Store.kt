package com.l0gic0l.materialaudiobook.data

import java.io.File
import java.nio.file.Files
import java.nio.file.StandardCopyOption
import kotlinx.serialization.KSerializer
import kotlinx.serialization.json.Json

val AppJson = Json { ignoreUnknownKeys = true; coerceInputValues = true; isLenient = true }

/** Files that are replaced in one step, so that a crash leaves the old one or the new one. */
class Store(private val dir: File) {
    /** A file that cannot be read counts as none, but is kept beside the new one. */
    fun <T> read(name: String, of: KSerializer<T>): T? {
        val file = File(dir, name)
        if (!file.exists()) return null
        return runCatching { AppJson.decodeFromString(of, file.readText()) }.onFailure { runCatching { file.copyTo(File(dir, "$name.broken"), overwrite = true) } }.getOrNull()
    }

    fun <T> write(name: String, of: KSerializer<T>, value: T) {
        dir.mkdirs()
        val draft = File(dir, "$name.new")
        draft.writeText(AppJson.encodeToString(of, value))
        Files.move(draft.toPath(), File(dir, name).toPath(), StandardCopyOption.REPLACE_EXISTING, StandardCopyOption.ATOMIC_MOVE)
    }
}
