package br.com.borges.financeiro.data

import java.io.File
import java.security.MessageDigest

/**
 * Cópias locais dos anexos (faturas, boletos, comprovantes) para abrir sem internet.
 * Cada caminho do servidor vira um arquivo com nome estável (hash do caminho).
 */
class AttachmentStore(filesDir: File) {
    val dir = File(filesDir, "attachments/files")

    /** Colunas de anexo por tabela. */
    val columns = mapOf(
        T.INVOICES to listOf("file_path", "boleto_path", "receipt_path"),
        T.REVENUES to listOf("receipt_path"),
        T.EXPENSES to listOf("receipt_path"),
    )

    fun fileFor(serverPath: String): File {
        val ext = serverPath.substringAfterLast('.', "bin").lowercase().filter { it.isLetterOrDigit() }.take(5)
        val hash = MessageDigest.getInstance("SHA-1").digest(serverPath.toByteArray())
            .joinToString("") { "%02x".format(it) }
        return File(dir, "$hash.$ext")
    }

    fun has(serverPath: String) = fileFor(serverPath).let { it.exists() && it.length() > 0 }

    /** Guarda um arquivo enviado pelo próprio aparelho sob o caminho que o servidor atribuiu. */
    fun adopt(local: File, serverPath: String) {
        val dest = fileFor(serverPath)
        dir.mkdirs()
        if (!local.renameTo(dest)) { local.copyTo(dest, overwrite = true); local.delete() }
    }

    /** Remove cópias que nenhum registro referencia mais. */
    fun prune(referenced: Set<String>) {
        val keep = referenced.map { fileFor(it).name }.toHashSet()
        dir.listFiles()?.forEach { if (it.name !in keep && !it.name.endsWith(".part")) it.delete() }
    }
}
