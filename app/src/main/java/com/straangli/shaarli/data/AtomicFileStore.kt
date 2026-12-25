package com.straangli.shaarli.data

import java.io.File
import java.io.IOException
import java.nio.file.AtomicMoveNotSupportedException
import java.nio.file.Files
import java.nio.file.StandardCopyOption

/** Écrit un fichier texte via un temporaire puis un renommage atomique. */
object AtomicFileStore {
    fun writeTextAtomic(file: File, content: String) {
        val parent = file.parentFile
            ?: throw IOException("Le fichier doit avoir un dossier parent : $file")
        if (!parent.isDirectory && !parent.mkdirs() && !parent.isDirectory) {
            throw IOException("Impossible de créer le dossier parent : $parent")
        }

        val temporary = File.createTempFile(file.name, ".tmp", parent)
        try {
            temporary.outputStream().use { output ->
                output.write(content.toByteArray(Charsets.UTF_8))
                output.flush()
                output.fd.sync()
            }
            try {
                Files.move(
                    temporary.toPath(),
                    file.toPath(),
                    StandardCopyOption.ATOMIC_MOVE,
                    StandardCopyOption.REPLACE_EXISTING
                )
            } catch (_: AtomicMoveNotSupportedException) {
                Files.move(
                    temporary.toPath(),
                    file.toPath(),
                    StandardCopyOption.REPLACE_EXISTING
                )
            }
        } finally {
            if (temporary.exists()) {
                temporary.delete()
            }
        }
    }
}
