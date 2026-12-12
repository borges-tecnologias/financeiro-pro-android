package br.com.borges.financeiro.data

import android.content.Context
import android.net.Uri
import androidx.room.withTransaction
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.flow.distinctUntilChanged
import kotlinx.coroutines.flow.flowOn
import kotlinx.coroutines.withContext
import kotlinx.serialization.json.Json
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.jsonObject
import java.io.File
import java.util.UUID

/**
 * Fonte única de dados do app: lê do banco local e grava localmente + fila de envio.
 * Nunca depende da rede — a sincronização acontece em segundo plano.
 */
class Repository(
    private val context: Context,
    private val db: AppDatabase,
    private val session: SessionStore,
    private val onLocalChange: () -> Unit,
) {
    private val json = Json { ignoreUnknownKeys = true }
    private val pendingKeys = db.outbox().pendingKeysFlow().distinctUntilChanged()

    fun recs(tbl: String): Flow<List<Rec>> =
        combine(db.records().observe(tbl), pendingKeys) { rows, pend ->
            val p = pend.toHashSet()
            rows.mapNotNull { r ->
                runCatching {
                    Rec(r.tbl, r.uuid, json.parseToJsonElement(r.json).jsonObject,
                        synced = r.serverUpdatedAt != null, pending = "${r.tbl}:${r.uuid}" in p)
                }.getOrNull()
            }
        }.flowOn(Dispatchers.Default)

    val pendingCount get() = db.outbox().countFlow()
    val pendingAttachments get() = db.attachments().observe()
    val syncErrors get() = db.errors().observe()

    /**
     * Cria (uuid = null) ou altera um registro. Retorna o uuid.
     * [changes]: apenas os campos alterados, com os nomes do servidor.
     */
    suspend fun save(tbl: String, uuid: String?, changes: Map<String, Any?>): String = withContext(Dispatchers.IO) {
        val id = uuid ?: UUID.randomUUID().toString()
        val now = System.currentTimeMillis() + session.serverOffset()
        val changeObj = JsonObject(changes.mapValues { it.value.toJson() })
        db.withTransaction {
            val existing = db.records().get(tbl, id)
            val base = existing?.let { json.parseToJsonElement(it.json).jsonObject } ?: JsonObject(emptyMap())
            val merged = JsonObject(base + changeObj + ("uuid" to id.toJson()))
            db.records().upsert(RecordEntity(tbl, id, merged.toString(), existing?.serverUpdatedAt))

            val pending = db.outbox().forRecord(tbl, id).firstOrNull { it.op == "upsert" }
            // Registro novo: envia todos os campos; existente: só o que mudou
            val payload = if (existing?.serverUpdatedAt == null) merged else changeObj
            val clean = JsonObject(payload.filterKeys { it !in LOCAL_ONLY_KEYS })
            if (pending != null) {
                val prev = json.parseToJsonElement(pending.data).jsonObject
                db.outbox().insert(pending.copy(data = JsonObject(prev + clean).toString(), modifiedAt = now))
            } else {
                db.outbox().insert(OutboxEntity(tbl = tbl, uuid = id, op = "upsert", data = clean.toString(),
                    base = existing?.serverUpdatedAt, modifiedAt = now))
            }
        }
        onLocalChange()
        id
    }

    suspend fun delete(tbl: String, uuid: String) = withContext(Dispatchers.IO) {
        val now = System.currentTimeMillis() + session.serverOffset()
        db.withTransaction {
            val rec = db.records().get(tbl, uuid)
            db.outbox().deleteForRecord(tbl, uuid)
            if (rec?.serverUpdatedAt != null) {
                db.outbox().insert(OutboxEntity(tbl = tbl, uuid = uuid, op = "delete", data = "{}",
                    base = rec.serverUpdatedAt, modifiedAt = now))
            }
            db.records().delete(tbl, uuid)
            cascadeDelete(tbl, uuid)
        }
        onLocalChange()
    }

    /**
     * O servidor remove dependentes por chave estrangeira (sem gerar tombstones):
     * cartão → compras; categoria → orçamentos e regras, e desvincula lançamentos.
     */
    suspend fun cascadeDelete(tbl: String, uuid: String) {
        when (tbl) {
            T.CARDS -> deleteWhere(T.CARD_TX, "card_uuid", uuid)
            T.CATEGORIES -> {
                deleteWhere(T.BUDGETS, "category_uuid", uuid)
                deleteWhere(T.RULES, "category_uuid", uuid)
                for (t in listOf(T.CARD_TX, T.ACCOUNT, T.REVENUES, T.EXPENSES)) {
                    db.records().all(t).forEach { r ->
                        val o = json.parseToJsonElement(r.json).jsonObject
                        if (o.str("category_uuid") == uuid) {
                            db.records().upsert(r.copy(json = JsonObject(o + ("category_uuid" to kotlinx.serialization.json.JsonNull)).toString()))
                        }
                    }
                }
            }
        }
    }

    private suspend fun deleteWhere(tbl: String, key: String, value: String) {
        db.records().all(tbl).forEach { r ->
            if (json.parseToJsonElement(r.json).jsonObject.str(key) == value) {
                db.records().delete(tbl, r.uuid)
                db.outbox().deleteForRecord(tbl, r.uuid)
            }
        }
    }

    /** Guarda uma cópia do anexo e enfileira o upload. */
    suspend fun attach(tbl: String, uuid: String, kind: String, source: Uri) = withContext(Dispatchers.IO) {
        val resolver = context.contentResolver
        val mime = resolver.getType(source) ?: "application/octet-stream"
        val ext = when {
            mime.contains("pdf") -> "pdf"; mime.contains("png") -> "png"; mime.contains("webp") -> "webp"; else -> "jpeg"
        }
        val dir = File(context.filesDir, "attachments/pending").apply { mkdirs() }
        val dest = File(dir, "${UUID.randomUUID()}.$ext")
        resolver.openInputStream(source)?.use { input -> dest.outputStream().use { input.copyTo(it) } }
            ?: error("Não foi possível ler o arquivo selecionado.")
        db.attachments().insert(PendingAttachmentEntity(tbl = tbl, uuid = uuid, kind = kind,
            localPath = dest.absolutePath, createdAt = System.currentTimeMillis()))
        onLocalChange()
    }

    /** Sai da conta: apaga todos os dados locais. */
    suspend fun wipe() = withContext(Dispatchers.IO) {
        db.withTransaction {
            db.records().clear(); db.outbox().clear(); db.attachments().clear(); db.errors().clear()
        }
        File(context.filesDir, "attachments").deleteRecursively()
    }

    suspend fun clearErrors() = db.errors().clear()
}
