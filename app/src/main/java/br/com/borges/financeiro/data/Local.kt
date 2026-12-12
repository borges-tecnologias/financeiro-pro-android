package br.com.borges.financeiro.data

import android.content.Context
import androidx.room.Dao
import androidx.room.Database
import androidx.room.Entity
import androidx.room.Index
import androidx.room.Insert
import androidx.room.OnConflictStrategy
import androidx.room.PrimaryKey
import androidx.room.Query
import androidx.room.Room
import androidx.room.RoomDatabase
import androidx.room.Upsert
import kotlinx.coroutines.flow.Flow

/**
 * Armazenamento offline-first.
 *
 * Cada linha de qualquer tabela do servidor vira um [RecordEntity] com o JSON completo.
 * O volume do sistema (alguns milhares de linhas) permite filtrar em memória com folga,
 * e o formato genérico deixa a sincronização idêntica para todas as tabelas.
 */
@Entity(tableName = "records", primaryKeys = ["tbl", "uuid"], indices = [Index("tbl")])
data class RecordEntity(
    val tbl: String,
    val uuid: String,
    val json: String,
    /** updated_at do servidor na última versão conhecida (null = nunca chegou ao servidor) */
    val serverUpdatedAt: String?,
)

/** Alteração local aguardando envio ao servidor. */
@Entity(tableName = "outbox", indices = [Index(value = ["tbl", "uuid"])])
data class OutboxEntity(
    @PrimaryKey(autoGenerate = true) val id: Long = 0,
    val tbl: String,
    val uuid: String,
    /** "upsert" | "delete" */
    val op: String,
    /** campos alterados (JSON) — acumulados enquanto não sincroniza */
    val data: String,
    val base: String?,
    val modifiedAt: Long,
)

/** Anexo (foto/PDF) aguardando upload. */
@Entity(tableName = "pending_attachments")
data class PendingAttachmentEntity(
    @PrimaryKey(autoGenerate = true) val id: Long = 0,
    val tbl: String,
    val uuid: String,
    /** receipt | file | boleto */
    val kind: String,
    val localPath: String,
    val createdAt: Long,
)

/** Erros de sincronização para exibir ao usuário. */
@Entity(tableName = "sync_errors")
data class SyncErrorEntity(
    @PrimaryKey(autoGenerate = true) val id: Long = 0,
    val tbl: String,
    val uuid: String,
    val message: String,
    val at: Long,
)

@Dao
interface RecordDao {
    @Query("SELECT * FROM records WHERE tbl = :tbl")
    fun observe(tbl: String): Flow<List<RecordEntity>>

    @Query("SELECT * FROM records WHERE tbl = :tbl")
    suspend fun all(tbl: String): List<RecordEntity>

    @Query("SELECT * FROM records WHERE tbl = :tbl AND uuid = :uuid")
    suspend fun get(tbl: String, uuid: String): RecordEntity?

    @Upsert
    suspend fun upsert(r: RecordEntity)

    @Upsert
    suspend fun upsertAll(r: List<RecordEntity>)

    @Query("DELETE FROM records WHERE tbl = :tbl AND uuid = :uuid")
    suspend fun delete(tbl: String, uuid: String)

    @Query("DELETE FROM records")
    suspend fun clear()

    @Query("SELECT COUNT(*) FROM records")
    fun countFlow(): Flow<Int>
}

@Dao
interface OutboxDao {
    @Query("SELECT * FROM outbox ORDER BY id")
    suspend fun all(): List<OutboxEntity>

    @Query("SELECT * FROM outbox WHERE tbl = :tbl AND uuid = :uuid ORDER BY id")
    suspend fun forRecord(tbl: String, uuid: String): List<OutboxEntity>

    @Query("SELECT COUNT(*) FROM outbox")
    fun countFlow(): Flow<Int>

    @Query("SELECT tbl || ':' || uuid FROM outbox")
    fun pendingKeysFlow(): Flow<List<String>>

    @Query("SELECT * FROM outbox WHERE id = :id")
    suspend fun byId(id: Long): OutboxEntity?

    @Insert(onConflict = OnConflictStrategy.REPLACE)
    suspend fun insert(o: OutboxEntity): Long

    @Query("DELETE FROM outbox WHERE id = :id")
    suspend fun delete(id: Long)

    @Query("DELETE FROM outbox WHERE tbl = :tbl AND uuid = :uuid")
    suspend fun deleteForRecord(tbl: String, uuid: String)

    @Query("SELECT uuid FROM outbox WHERE tbl = :tbl")
    suspend fun pendingUuids(tbl: String): List<String>

    @Query("DELETE FROM outbox")
    suspend fun clear()
}

@Dao
interface AttachmentDao {
    @Query("SELECT * FROM pending_attachments ORDER BY id")
    suspend fun all(): List<PendingAttachmentEntity>

    @Query("SELECT * FROM pending_attachments")
    fun observe(): Flow<List<PendingAttachmentEntity>>

    @Insert
    suspend fun insert(a: PendingAttachmentEntity): Long

    @Query("DELETE FROM pending_attachments WHERE id = :id")
    suspend fun delete(id: Long)

    @Query("DELETE FROM pending_attachments")
    suspend fun clear()
}

@Dao
interface SyncErrorDao {
    @Query("SELECT * FROM sync_errors ORDER BY at DESC LIMIT 50")
    fun observe(): Flow<List<SyncErrorEntity>>

    @Insert
    suspend fun insert(e: SyncErrorEntity)

    @Query("DELETE FROM sync_errors")
    suspend fun clear()
}

@Database(
    entities = [RecordEntity::class, OutboxEntity::class, PendingAttachmentEntity::class, SyncErrorEntity::class],
    version = 1,
    exportSchema = true,
)
abstract class AppDatabase : RoomDatabase() {
    abstract fun records(): RecordDao
    abstract fun outbox(): OutboxDao
    abstract fun attachments(): AttachmentDao
    abstract fun errors(): SyncErrorDao

    companion object {
        fun create(context: Context): AppDatabase =
            Room.databaseBuilder(context, AppDatabase::class.java, "financeiro.db")
                .fallbackToDestructiveMigration()
                .build()
    }
}
