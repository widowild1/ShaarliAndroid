package com.straangli.shaarli.data

import java.io.File
import java.io.IOException
import java.nio.file.AtomicMoveNotSupportedException
import java.nio.file.Files
import java.nio.file.StandardCopyOption
import java.util.UUID

/** Écrit des fichiers via un temporaire puis un renommage atomique. */
object AtomicFileStore {
    fun writeTextAtomic(file: File, content: String) {
        writeBytesAtomic(file, content.toByteArray(Charsets.UTF_8))
    }

    fun writeBytesAtomic(file: File, content: ByteArray) {
        val parent = file.parentFile
            ?: throw IOException("Le fichier doit avoir un dossier parent : $file")
        if (!parent.isDirectory && !parent.mkdirs() && !parent.isDirectory) {
            throw IOException("Impossible de créer le dossier parent : $parent")
        }

        // File.createTempFile exige un préfixe d'au moins trois caractères.
        val temporary = File.createTempFile(file.name.padEnd(3, '_'), ".tmp", parent)
        try {
            temporary.outputStream().use { output ->
                output.write(content)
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

    /**
     * Conserve un fichier illisible sous un nom explicite au lieu de le supprimer.
     * L'appelant peut ainsi diagnose la corruption et récupérer manuellement le fichier.
     */
    fun moveToCorrupt(file: File): File {
        val parent = file.parentFile
            ?: throw IOException("Le fichier doit avoir un dossier parent : $file")
        val recovered = File(
            parent,
            "${file.name}.corrupt-${System.currentTimeMillis()}-${UUID.randomUUID()}"
        )
        try {
            Files.move(file.toPath(), recovered.toPath(), StandardCopyOption.ATOMIC_MOVE)
        } catch (_: AtomicMoveNotSupportedException) {
            Files.move(file.toPath(), recovered.toPath())
        }
        return recovered
    }
}
