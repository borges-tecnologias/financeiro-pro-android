package br.com.borges.financeiro

import android.app.Application
import androidx.lifecycle.DefaultLifecycleObserver
import androidx.lifecycle.LifecycleOwner
import androidx.lifecycle.ProcessLifecycleOwner
import androidx.work.Configuration
import br.com.borges.financeiro.data.AppDatabase
import br.com.borges.financeiro.data.Repository
import br.com.borges.financeiro.data.SessionStore
import br.com.borges.financeiro.sync.Api
import br.com.borges.financeiro.sync.SyncEngine
import br.com.borges.financeiro.sync.SyncWorker
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.stateIn
import kotlinx.coroutines.launch
import kotlinx.coroutines.runBlocking

/** Container de dependências do app (injeção manual, sem frameworks). */
class FinanceiroApp : Application(), Configuration.Provider {
    val appScope = CoroutineScope(SupervisorJob() + Dispatchers.Default)

    lateinit var session: SessionStore; private set
    lateinit var db: AppDatabase; private set
    lateinit var api: Api; private set
    lateinit var repo: Repository; private set
    lateinit var sync: SyncEngine; private set
    lateinit var files: br.com.borges.financeiro.data.AttachmentStore; private set
    lateinit var sessionState: StateFlow<br.com.borges.financeiro.data.SessionState>; private set

    override val workManagerConfiguration: Configuration
        get() = Configuration.Builder().setMinimumLoggingLevel(android.util.Log.WARN).build()

    override fun onCreate() {
        super.onCreate()
        session = SessionStore(this)
        db = AppDatabase.create(this)
        val initial = runBlocking { session.current() }
        sessionState = session.state.stateIn(appScope, SharingStarted.Eagerly, initial)
        api = Api(baseUrl = { sessionState.value.server }, token = { sessionState.value.token })
        repo = Repository(this, db, session) { SyncWorker.scheduleSoon(this) }
        files = br.com.borges.financeiro.data.AttachmentStore(filesDir)
        sync = SyncEngine(db, session, api, files) { tbl, uuid -> repo.cascadeDelete(tbl, uuid) }

        SyncWorker.schedulePeriodic(this)
        // Sincroniza sempre que o app volta ao primeiro plano
        ProcessLifecycleOwner.get().lifecycle.addObserver(object : DefaultLifecycleObserver {
            override fun onStart(owner: LifecycleOwner) {
                if (sessionState.value.loggedIn) appScope.launch { sync.sync() }
            }
        })
    }
}
