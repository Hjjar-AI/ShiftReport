package com.hos.rushdpatients.pdf

import android.content.Context
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.launch
import java.io.File
import java.security.MessageDigest

/** Private temporary files only; explicit user exports are never removed here. */
internal object ClinicalPdfCache {
    private val scope = CoroutineScope(SupervisorJob() + Dispatchers.IO)

    fun clear(context: Context) = scope.launch {
        listOf("pdf_previews", "shared_reports").forEach { name ->
            runCatching {
                File(context.cacheDir, name).listFiles()?.filter { it.isFile }?.forEach { it.delete() }
            }
        }
    }

    fun delete(files: List<File>) {
        if (files.isNotEmpty()) scope.launch { files.forEach { file -> runCatching { file.delete() } } }
    }

    fun digest(file: File): String {
        val digest = MessageDigest.getInstance("SHA-256")
        file.inputStream().use { stream ->
            val buffer = ByteArray(8192)
            while (true) {
                val count = stream.read(buffer)
                if (count < 0) break
                digest.update(buffer, 0, count)
            }
        }
        return digest.digest().joinToString("") { "%02x".format(it.toInt() and 255) }
    }
}
