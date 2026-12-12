package br.com.borges.financeiro.ui

import android.app.Application
import android.net.Uri
import android.os.Build
import androidx.lifecycle.AndroidViewModel
import androidx.lifecycle.viewModelScope
import br.com.borges.financeiro.FinanceiroApp
import br.com.borges.financeiro.data.CardTx
import br.com.borges.financeiro.data.Category
import br.com.borges.financeiro.data.CreditCard
import br.com.borges.financeiro.data.Loan
import br.com.borges.financeiro.data.Rule
import br.com.borges.financeiro.data.Salary
import br.com.borges.financeiro.data.T
import br.com.borges.financeiro.data.toAccount
import br.com.borges.financeiro.data.toBudget
import br.com.borges.financeiro.data.toCard
import br.com.borges.financeiro.data.toCardTx
import br.com.borges.financeiro.data.toCategory
import br.com.borges.financeiro.data.toExpense
import br.com.borges.financeiro.data.toInvoice
import br.com.borges.financeiro.data.toLoan
import br.com.borges.financeiro.data.toRevenue
import br.com.borges.financeiro.data.toRule
import br.com.borges.financeiro.data.toSalary
import br.com.borges.financeiro.domain.CategoryGuesser
import br.com.borges.financeiro.domain.Ledger
import br.com.borges.financeiro.sync.ApiException
import br.com.borges.financeiro.sync.SyncStatus
import br.com.borges.financeiro.sync.SyncWorker
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.flow.MutableSharedFlow
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.flow.stateIn
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import kotlinx.serialization.json.buildJsonObject
import kotlinx.serialization.json.put
import kotlinx.serialization.json.jsonObject
import java.io.File
import java.io.IOException
import java.time.YearMonth

/** Tudo o que as telas precisam, já tipado e reativo. */
data class AppData(
    val ledger: Ledger,
    val cards: List<CreditCard>,
    val loans: List<Loan>,
    val salaries: List<Salary>,
    val rules: List<Rule>,
    val loaded: Boolean,
) {
    val categoriesByUuid: Map<String, Category> = ledger.categories.associateBy { it.uuid }
    val cardsByUuid: Map<String, CreditCard> = cards.associateBy { it.uuid }
    val guesser = CategoryGuesser(rules)

    companion object {
        val EMPTY = AppData(Ledger(emptyList(), emptyList(), emptyList(), emptyList(), emptyList(), emptyList(), emptyList()),
            emptyList(), emptyList(), emptyList(), emptyList(), loaded = false)
    }
}

class AppViewModel(app: Application) : AndroidViewModel(app) {
    private val fa = app as FinanceiroApp
    val repo = fa.repo
    val session = fa.sessionState
    val syncStatus: StateFlow<SyncStatus> = fa.sync.status
    val pendingCount = repo.pendingCount.stateIn(viewModelScope, SharingStarted.Eagerly, 0)
    val pendingAttachments = repo.pendingAttachments.stateIn(viewModelScope, SharingStarted.Eagerly, emptyList())
    val syncErrors = repo.syncErrors.stateIn(viewModelScope, SharingStarted.Eagerly, emptyList())

    val month = MutableStateFlow(YearMonth.now())
    /** Filtro de situação da tela Faturas (também acionado pelos cartões do Início). */
    val invoiceFilter = MutableStateFlow("todas")
    val messages = MutableSharedFlow<String>(extraBufferCapacity = 8)

    private val ledgerFlow = combine(
        repo.recs(T.INVOICES).map { l -> l.map { it.toInvoice() } },
        repo.recs(T.CARD_TX).map { l -> l.map { it.toCardTx() } },
        repo.recs(T.ACCOUNT).map { l -> l.map { it.toAccount() } },
        repo.recs(T.REVENUES).map { l -> l.map { it.toRevenue() } },
        repo.recs(T.EXPENSES).map { l -> l.map { it.toExpense() } },
    ) { inv, cards, acc, rev, exp -> listOf(inv, cards, acc, rev, exp) }

    private val auxFlow = combine(
        repo.recs(T.CATEGORIES).map { l -> l.map { it.toCategory() }.sortedBy { it.name.lowercase() } },
        repo.recs(T.BUDGETS).map { l -> l.map { it.toBudget() } },
        repo.recs(T.CARDS).map { l -> l.map { it.toCard() }.sortedBy { it.label.lowercase() } },
        repo.recs(T.LOANS).map { l -> l.map { it.toLoan() } },
        combine(repo.recs(T.SALARIES).map { l -> l.map { it.toSalary() } }, repo.recs(T.RULES).map { l -> l.map { it.toRule() } }) { a, b -> a to b },
    ) { cats, budgets, cards, loans, sr -> listOf(cats, budgets, cards, loans, sr) }

    @Suppress("UNCHECKED_CAST")
    val data: StateFlow<AppData> = combine(ledgerFlow, auxFlow) { l, a ->
        val sr = a[4] as Pair<List<Salary>, List<Rule>>
        AppData(
            Ledger(l[0] as List<br.com.borges.financeiro.data.Invoice>, l[1] as List<CardTx>,
                l[2] as List<br.com.borges.financeiro.data.AccountTx>, l[3] as List<br.com.borges.financeiro.data.Revenue>,
                l[4] as List<br.com.borges.financeiro.data.Expense>, a[0] as List<Category>,
                a[1] as List<br.com.borges.financeiro.data.Budget>),
            a[2] as List<CreditCard>, a[3] as List<Loan>, sr.first, sr.second, loaded = true,
        )
    }.stateIn(viewModelScope, SharingStarted.Eagerly, AppData.EMPTY)

    fun toast(msg: String) { messages.tryEmit(msg) }

    // ── Ações ───────────────────────────────────────────────────────────────
    fun save(tbl: String, uuid: String?, changes: Map<String, Any?>, done: String? = "Salvo") = viewModelScope.launch {
        runCatching { repo.save(tbl, uuid, changes) }
            .onSuccess { done?.let(::toast) }
            .onFailure { toast("Erro ao salvar: ${it.message}") }
    }

    fun delete(tbl: String, uuid: String) = viewModelScope.launch {
        repo.delete(tbl, uuid); toast("Excluído")
    }

    /** Receita marcada como salário também atualiza a tabela de salários (igual ao web). */
    fun saveRevenue(uuid: String?, changes: Map<String, Any?>) = viewModelScope.launch {
        repo.save(T.REVENUES, uuid, changes)
        val isSalary = changes["is_salary"] == true
        val debtor = changes["debtor"] as? String
        val date = changes["transaction_date"] as? java.time.LocalDate
        if (isSalary && !debtor.isNullOrBlank() && date != null) {
            val existing = data.value.salaries.firstOrNull {
                it.debtor == debtor && it.month == date.monthValue && it.year == date.year
            }
            repo.save(T.SALARIES, existing?.uuid, mapOf("debtor_name" to debtor, "salary_amount" to changes["amount"],
                "salary_month" to date.monthValue, "salary_year" to date.year))
        }
        toast("Salvo")
    }

    /** Compra parcelada: cria N lançamentos, um por fatura. */
    fun saveCardPurchase(changes: Map<String, Any?>, installments: Int) = viewModelScope.launch {
        val total = (changes["amount"] as? Double) ?: 0.0
        val startM = (changes["statement_month"] as? Int) ?: YearMonth.now().monthValue
        val startY = (changes["statement_year"] as? Int) ?: YearMonth.now().year
        if (installments <= 1) { repo.save(T.CARD_TX, null, changes); toast("Compra registrada"); return@launch }
        val each = Math.round(total / installments * 100) / 100.0
        val base = (changes["description"] as? String)?.takeIf { it.isNotBlank() }
        var ym = YearMonth.of(startY, startM)
        for (i in 1..installments) {
            val amount = if (i == installments) Math.round((total - each * (installments - 1)) * 100) / 100.0 else each
            repo.save(T.CARD_TX, null, changes + mapOf(
                "amount" to amount, "statement_month" to ym.monthValue, "statement_year" to ym.year,
                "details" to "Parcela $i/$installments",
                "description" to listOfNotNull(base, "$i/$installments").joinToString(" "),
            ))
            ym = ym.plusMonths(1)
        }
        toast("$installments parcelas registradas")
    }

    fun attach(tbl: String, uuid: String, kind: String, uri: Uri) = viewModelScope.launch {
        runCatching { repo.attach(tbl, uuid, kind, uri) }
            .onSuccess { toast("Anexo será enviado na próxima sincronização") }
            .onFailure { toast(it.message ?: "Falha ao anexar") }
    }

    /** Abre um anexo: usa a cópia local (baixada na sincronização) ou baixa na hora. */
    fun openAttachment(path: String, open: (File) -> Unit) = viewModelScope.launch {
        val dest = fa.files.fileFor(path)
        if (!fa.files.has(path)) {
            toast("Baixando anexo…")
            try { fa.api.download(path, dest) } catch (e: IOException) {
                toast(if (e is ApiException) e.message ?: "Arquivo indisponível no servidor"
                      else "Sem conexão — este anexo ainda não foi baixado para o aparelho"); return@launch
            }
        }
        open(dest)
    }

    fun syncNow(full: Boolean = false) = viewModelScope.launch {
        when (val r = fa.sync.sync(full)) {
            is SyncStatus.Done -> toast(if (full) "Ressincronização concluída" else "Sincronizado")
            is SyncStatus.Offline -> { toast(r.message); SyncWorker.scheduleSoon(getApplication(), 30) }
            is SyncStatus.Failed -> toast(r.message)
            else -> Unit
        }
    }

    /** "123 arquivos · 45,2 MB" */
    fun offlineFilesSummary(): String {
        val list = fa.files.dir.listFiles()?.filter { !it.name.endsWith(".part") }.orEmpty()
        val mb = list.sumOf { it.length() } / 1_048_576.0
        return "${list.size} arquivo(s) · ${"%.1f".format(br.com.borges.financeiro.domain.PT_BR, mb)} MB"
    }

    fun clearErrors() = viewModelScope.launch { repo.clearErrors() }

    // ── Sessão ──────────────────────────────────────────────────────────────
    sealed interface LoginResult { data object Ok : LoginResult; data object NeedOtp : LoginResult; data class Error(val msg: String) : LoginResult }

    suspend fun login(server: String, user: String, pass: String, otp: String): LoginResult = withContext(Dispatchers.IO) {
        val url = server.trim().trimEnd('/').let { if (it.startsWith("http")) it else "https://$it" }
        try {
            val res = fa.api.login(url, buildJsonObject {
                put("username", user.trim()); put("password", pass); put("otp", otp)
                put("device", "${Build.MANUFACTURER} ${Build.MODEL}".trim())
            })
            val ok = res["success"]?.toString() == "true"
            if (!ok) {
                val msg = res["message"]?.toString()?.trim('"') ?: "Falha no login"
                return@withContext if (res["need_otp"]?.toString() == "true" && otp.isBlank()) LoginResult.NeedOtp else LoginResult.Error(msg)
            }
            val token = res["token"]!!.toString().trim('"')
            val name = res["user"]?.jsonObject?.get("name")?.toString()?.trim('"') ?: user
            val previous = fa.session.current()
            // Trocou de servidor/usuário: começa do zero
            if (previous.server != url || (previous.userName != null && previous.userName != name)) {
                repo.wipe(); fa.session.resetCursors()
            }
            fa.session.login(url, token, name)
            fa.sync.sync()
            LoginResult.Ok
        } catch (e: ApiException) {
            LoginResult.Error(e.message ?: "Erro no servidor")
        } catch (e: IOException) {
            LoginResult.Error("Não foi possível conectar ao servidor. Verifique a internet e o endereço.")
        }
    }

    fun logout() = viewModelScope.launch {
        runCatching { fa.api.post("logout", buildJsonObject { }) }
        repo.wipe()
        fa.session.logout()
    }

    fun setBiometric(v: Boolean) = viewModelScope.launch { fa.session.setBiometric(v) }
    fun setTheme(v: String) = viewModelScope.launch { fa.session.setTheme(v) }
}
