package br.com.borges.financeiro.sync

import androidx.room.withTransaction
import br.com.borges.financeiro.data.AppDatabase
import br.com.borges.financeiro.data.OutboxEntity
import br.com.borges.financeiro.data.RecordEntity
import br.com.borges.financeiro.data.SessionStore
import br.com.borges.financeiro.data.SyncErrorEntity
import br.com.borges.financeiro.data.T
import br.com.borges.financeiro.data.str
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock
import kotlinx.serialization.json.Json
import kotlinx.serialization.json.JsonArray
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.JsonPrimitive
import kotlinx.serialization.json.booleanOrNull
import kotlinx.serialization.json.buildJsonObject
import kotlinx.serialization.json.contentOrNull
import kotlinx.serialization.json.jsonArray
import kotlinx.serialization.json.jsonObject
import kotlinx.serialization.json.jsonPrimitive
import kotlinx.serialization.json.longOrNull
import kotlinx.serialization.json.put
import java.io.File
import br.com.borges.financeiro.data.AttachmentStore
import kotlinx.coroutines.async
import kotlinx.coroutines.awaitAll
import kotlinx.coroutines.coroutineScope
import kotlinx.coroutines.sync.Semaphore
import kotlinx.coroutines.sync.withPermit
import java.io.IOException

sealed interface SyncStatus {
    data object Idle : SyncStatus
    data class Running(val step: String) : SyncStatus
    data class Done(val at: Long, val pushed: Int, val pulled: Int) : SyncStatus
    data class Offline(val message: String) : SyncStatus
    data class Failed(val message: String) : SyncStatus
    data object NeedsLogin : SyncStatus
}

/**
 * Sincronização bidirecional:
 *  1. PUSH — envia a fila local (servidor aplica "última escrita vence" pelo relógio do servidor)
 *  2. UPLOAD — envia anexos pendentes
 *  3. PULL — recebe alterações incrementais e exclusões desde o último cursor
 * Alterações locais ainda pendentes nunca são sobrescritas pelo pull.
 */
class SyncEngine(
    private val db: AppDatabase,
    private val session: SessionStore,
    private val api: Api,
    private val files: AttachmentStore,
    private val onDeleted: suspend (tbl: String, uuid: String) -> Unit,
) {
    private val mutex = Mutex()
    private val json = Json { ignoreUnknownKeys = true }
    private val _status = MutableStateFlow<SyncStatus>(SyncStatus.Idle)
    val status: StateFlow<SyncStatus> = _status

    suspend fun sync(full: Boolean = false): SyncStatus = mutex.withLock {
        if (!session.current().loggedIn) return SyncStatus.NeedsLogin.also { _status.value = it }
        val result = try {
            _status.value = SyncStatus.Running("Enviando alterações…")
            val pushed = push()
            _status.value = SyncStatus.Running("Enviando anexos…")
            uploadAttachments()
            _status.value = SyncStatus.Running(if (full) "Baixando tudo…" else "Recebendo novidades…")
            val pulled = pull(full)
            downloadAttachments()
            session.syncFinished(null)
            SyncStatus.Done(System.currentTimeMillis(), pushed, pulled)
        } catch (e: AuthException) {
            session.logout() // mantém os dados e a fila locais; só pede novo login
            SyncStatus.NeedsLogin
        } catch (e: ApiException) {
            session.syncFinished(e.message)
            SyncStatus.Failed(e.message ?: "Erro no servidor")
        } catch (e: IOException) {
            session.syncFinished("Sem conexão")
            SyncStatus.Offline("Sem conexão com o servidor — trabalhando offline.")
        }
        _status.value = result
        result
    }

    private suspend fun noteOffset(res: JsonObject) {
        res["server_time"]?.jsonPrimitive?.longOrNull?.let { session.setServerOffset(it - System.currentTimeMillis()) }
    }

    // ── PUSH ────────────────────────────────────────────────────────────────
    private suspend fun push(): Int {
        var sent = 0
        db.outbox().all().chunked(200).forEach { chunk ->
            val body = buildJsonObject {
                put("ops", JsonArray(chunk.map { op ->
                    buildJsonObject {
                        put("table", op.tbl); put("uuid", op.uuid); put("op", op.op)
                        put("data", json.parseToJsonElement(op.data))
                        op.base?.let { put("base", it) }
                        put("modified_at", op.modifiedAt)
                    }
                }))
            }
            val res = api.post("push", body)
            noteOffset(res)
            val results = res["results"]?.jsonArray.orEmpty().map { it.jsonObject }
                .associateBy { "${it.str("table")}:${it.str("uuid")}" }
            chunk.forEach { op -> handleResult(op, results["${op.tbl}:${op.uuid}"]) }
            sent += chunk.size
        }
        return sent
    }

    private suspend fun handleResult(op: OutboxEntity, r: JsonObject?) {
        if (r == null) return
        db.withTransaction {
            when (r.str("status")) {
                "ok" -> {
                    // Só remove se o usuário não editou de novo enquanto enviávamos
                    val cur = db.outbox().byId(op.id)
                    if (cur != null && cur.modifiedAt == op.modifiedAt) db.outbox().delete(op.id)
                    // Registra a versão do servidor como base das próximas edições/exclusões
                    r.str("updated_at")?.let { v ->
                        db.records().get(op.tbl, op.uuid)?.let { db.records().upsert(it.copy(serverUpdatedAt = v)) }
                        if (cur != null && cur.modifiedAt != op.modifiedAt) db.outbox().insert(cur.copy(base = v))
                    }
                }
                "stale" -> db.outbox().delete(op.id) // servidor tem versão mais nova: o pull traz
                "deleted" -> { db.outbox().delete(op.id); db.records().delete(op.tbl, op.uuid) }
                "merged" -> {
                    db.outbox().delete(op.id)
                    val serverUuid = r.str("server_uuid")
                    db.records().delete(op.tbl, op.uuid)
                    if (serverUuid != null && serverUuid != op.uuid) remapReferences(op.uuid, serverUuid)
                }
                else -> {
                    db.outbox().delete(op.id)
                    db.errors().insert(SyncErrorEntity(tbl = op.tbl, uuid = op.uuid,
                        message = r.str("message") ?: "Erro desconhecido", at = System.currentTimeMillis()))
                }
            }
        }
    }

    /** Registro criado offline foi unificado com um existente no servidor: corrige as referências. */
    private suspend fun remapReferences(old: String, new: String) {
        for (tbl in listOf(T.CARD_TX, T.ACCOUNT, T.REVENUES, T.EXPENSES, T.BUDGETS, T.RULES)) {
            db.records().all(tbl).filter { it.json.contains(old) }.forEach {
                db.records().upsert(it.copy(json = it.json.replace(old, new)))
            }
        }
        db.outbox().all().filter { it.data.contains(old) }.forEach {
            db.outbox().insert(it.copy(data = it.data.replace(old, new)))
        }
    }

    // ── UPLOAD DE ANEXOS ────────────────────────────────────────────────────
    private suspend fun uploadAttachments() {
        for (a in db.attachments().all()) {
            val rec = db.records().get(a.tbl, a.uuid)
            val file = File(a.localPath)
            if (rec == null || !file.exists()) { db.attachments().delete(a.id); file.delete(); continue }
            try {
                val res = api.upload(a.tbl, a.uuid, a.kind, file)
                val path = res.str("path") ?: continue
                val col = when (a.kind) { "file" -> "file_path"; "boleto" -> "boleto_path"; else -> "receipt_path" }
                val obj = json.parseToJsonElement(rec.json).jsonObject
                db.records().upsert(rec.copy(json = JsonObject(obj + (col to JsonPrimitive(path))).toString()))
                db.attachments().delete(a.id)
                files.adopt(file, path) // já fica disponível offline com o nome do servidor
            } catch (e: ApiException) {
                if (e.code == 409) continue // registro ainda não chegou ao servidor
                db.attachments().delete(a.id)
                db.errors().insert(SyncErrorEntity(tbl = a.tbl, uuid = a.uuid,
                    message = "Anexo: ${e.message}", at = System.currentTimeMillis()))
            }
        }
    }

    // ── DOWNLOAD DE ANEXOS ──────────────────────────────────────────────────
    /** Caminhos que falharam (ex.: arquivo removido do servidor) — não insiste até reabrir o app. */
    private val missing = java.util.concurrent.ConcurrentHashMap.newKeySet<String>()

    /** Baixa todo anexo referenciado que ainda não está no aparelho (4 em paralelo). */
    private suspend fun downloadAttachments() = coroutineScope {
        val referenced = HashSet<String>()
        for ((tbl, cols) in files.columns) {
            for (r in db.records().all(tbl)) {
                val o = runCatching { json.parseToJsonElement(r.json).jsonObject }.getOrNull() ?: continue
                cols.forEach { c -> o.str(c)?.let(referenced::add) }
            }
        }
        val todo = referenced.filter { !files.has(it) && it !in missing }
        val done = java.util.concurrent.atomic.AtomicInteger()
        val gate = Semaphore(4)
        todo.map { path ->
            async {
                gate.withPermit {
                    try {
                        api.download(path, files.fileFor(path))
                    } catch (e: ApiException) {
                        missing += path
                    }
                    _status.value = SyncStatus.Running("Baixando anexos ${done.incrementAndGet()}/${todo.size}…")
                }
            }
        }.awaitAll()
        files.prune(referenced)
    }

    // ── PULL ────────────────────────────────────────────────────────────────
    private suspend fun pull(full: Boolean): Int {
        if (full) session.resetCursors()
        val cursors = session.cursors()
        var tomb = session.tombCursor()
        val seen = HashMap<String, HashSet<String>>()
        var received = 0
        var more = true
        var pages = 0
        while (more && pages++ < 200) {
            val body = buildJsonObject {
                put("cursors", JsonObject(cursors.mapValues { JsonPrimitive(it.value) }))
                put("tomb", tomb)
            }
            val res = api.post("pull", body)
            noteOffset(res)
            val tables = res["tables"]?.jsonObject ?: JsonObject(emptyMap())
            db.withTransaction {
                val pending = db.outbox().all().map { "${it.tbl}:${it.uuid}" }.toHashSet()
                for ((tbl, el) in tables) {
                    val t = el.jsonObject
                    val rows = t["rows"]?.jsonArray.orEmpty().map { it.jsonObject }
                    val batch = ArrayList<RecordEntity>(rows.size)
                    for (row in rows) {
                        val uuid = row.str("uuid") ?: continue
                        seen.getOrPut(tbl) { HashSet() }.add(uuid)
                        if ("$tbl:$uuid" in pending) continue
                        batch += RecordEntity(tbl, uuid, row.toString(), row.str("updated_at"))
                    }
                    db.records().upsertAll(batch)
                    received += batch.size
                    t.str("cursor")?.let { cursors[tbl] = it }
                }
                for (d in res["tombstones"]?.jsonArray.orEmpty()) {
                    val o = d.jsonObject
                    val tbl = o.str("table") ?: continue
                    val uuid = o.str("uuid") ?: continue
                    if ("$tbl:$uuid" in pending) continue
                    db.records().delete(tbl, uuid)
                    onDeleted(tbl, uuid)
                }
            }
            res["tomb_cursor"]?.jsonPrimitive?.longOrNull?.let { tomb = it }
            session.saveCursors(cursors, tomb)
            res["settings"]?.jsonObject?.let { s ->
                session.saveSettings(s.mapValues { (it.value as? JsonPrimitive)?.contentOrNull ?: "" })
            }
            more = res["more"]?.jsonPrimitive?.booleanOrNull == true
        }
        if (full) removeVanished(seen)
        return received
    }

    /** Na ressincronização completa, remove localmente o que não existe mais no servidor. */
    private suspend fun removeVanished(seen: Map<String, Set<String>>) = db.withTransaction {
        val pending = db.outbox().all().map { "${it.tbl}:${it.uuid}" }.toHashSet()
        for (tbl in T.ALL) {
            val alive = seen[tbl].orEmpty()
            db.records().all(tbl).forEach {
                if (it.serverUpdatedAt != null && it.uuid !in alive && "$tbl:${it.uuid}" !in pending) {
                    db.records().delete(tbl, it.uuid)
                }
            }
        }
    }
}
