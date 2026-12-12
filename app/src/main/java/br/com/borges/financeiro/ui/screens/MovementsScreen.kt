package br.com.borges.financeiro.ui.screens

import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.lazy.items
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.PrimaryScrollableTabRow
import androidx.compose.material3.Tab
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.unit.dp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import br.com.borges.financeiro.data.T
import br.com.borges.financeiro.domain.Dates
import br.com.borges.financeiro.ui.AppViewModel
import br.com.borges.financeiro.ui.EditSheet
import br.com.borges.financeiro.ui.EmptyState
import br.com.borges.financeiro.ui.Field
import br.com.borges.financeiro.ui.MonthSelector
import br.com.borges.financeiro.ui.Palette
import br.com.borges.financeiro.ui.SearchField
import java.time.LocalDate

val MOVEMENT_TABS = listOf("Conta", "Receitas", "Despesas", "Empréstimos")

private fun accColor(s: String) = when (s) { "pago" -> Palette.Paid; "pendente" -> Palette.Pending; else -> Palette.Overdue }
private fun expColor(s: String) = when (s) { "pago" -> Palette.Paid; "pendente" -> Palette.Pending; else -> Palette.Overdue }
private fun revColor(s: String) = if (s == "recebido") Palette.Paid else Palette.Upcoming
private fun loanColor(s: String) = when (s) { "pago" -> Palette.Paid; "ativo" -> Palette.Upcoming; else -> Palette.Overdue }
private fun cap(s: String) = s.replaceFirstChar { it.uppercase() }

@Composable
fun MovementsScreen(vm: AppViewModel, contentPadding: PaddingValues, tab: Int, onTab: (Int) -> Unit, newRequest: Int) {
    val data by vm.data.collectAsStateWithLifecycle()
    val month by vm.month.collectAsStateWithLifecycle()
    val s by vm.session.collectAsStateWithLifecycle()
    var q by rememberSaveable { mutableStateOf("") }
    var editing by remember { mutableStateOf<Editing?>(null) }
    var lastNew by rememberSaveable { mutableStateOf(newRequest) }
    if (newRequest != lastNew) { lastNew = newRequest; editing = Editing(null) }
    val inMonth = { y: Int, m: Int -> y == month.year && m == month.monthValue }

    Column(Modifier.padding(top = contentPadding.calculateTopPadding())) {
        PrimaryScrollableTabRow(selectedTabIndex = tab, edgePadding = 12.dp) {
            MOVEMENT_TABS.forEachIndexed { i, t -> Tab(selected = tab == i, onClick = { onTab(i); editing = null }, text = { Text(t) }) }
        }
        val pad = PaddingValues(bottom = contentPadding.calculateBottomPadding())
        val header: @Composable () -> Unit = {
            MonthSelector(month, { vm.month.value = it })
            SearchField(q, { q = it })
        }
        when (tab) {
            0 -> {
                val list = remember(data, month, q) {
                    data.ledger.account.filter { inMonth(it.year, it.month) && matches(q, it.establishment, it.devedor) }.sortedByDescending { it.date }
                }
                ListScreen(pad, header = {
                    header()
                    TotalsStrip(Triple("Pago", list.filter { it.status == "pago" }.sumOf { it.amount }, Palette.Paid),
                        Triple("Pendente", list.filter { it.status == "pendente" }.sumOf { it.amount }, Palette.Pending),
                        Triple("Não pago", list.filter { it.status == "não pago" }.sumOf { it.amount }, Palette.Overdue))
                }) {
                    if (list.isEmpty()) item { EmptyState("Nenhum lançamento em conta neste mês") }
                    items(list, key = { it.uuid }) { t ->
                        EntryRow(t.establishment, listOfNotNull(Dates.br(t.date), t.devedor, t.categoryUuid?.let { data.categoriesByUuid[it]?.name }).joinToString(" · "),
                            t.amount, cap(t.status) to accColor(t.status), t.pending, { editing = Editing(t.uuid) })
                    }
                }
            }
            1 -> {
                val list = remember(data, month, q) {
                    data.ledger.revenues.filter { inMonth(it.year, it.month) && matches(q, it.establishment, it.debtor) }.sortedByDescending { it.date }
                }
                ListScreen(pad, header = {
                    header()
                    TotalsStrip(Triple("Recebido", list.filter { it.status == "recebido" }.sumOf { it.amount }, Palette.Paid),
                        Triple("A receber", list.filter { it.status != "recebido" }.sumOf { it.amount }, Palette.Upcoming),
                        Triple("Salários", list.filter { it.isSalary }.sumOf { it.amount }, Palette.Indigo))
                }) {
                    if (list.isEmpty()) item { EmptyState("Nenhuma receita neste mês") }
                    items(list, key = { it.uuid }) { r ->
                        EntryRow(r.establishment, listOfNotNull(Dates.br(r.date), r.debtor, if (r.isSalary) "Salário" else null,
                            if (r.receiptPath != null) "comprovante ✓" else null).joinToString(" · "),
                            r.amount, cap(r.status) to revColor(r.status), r.pending, { editing = Editing(r.uuid) }, amountColor = Palette.Paid)
                    }
                }
            }
            2 -> {
                val list = remember(data, month, q) {
                    data.ledger.expenses.filter { inMonth(it.year, it.month) && matches(q, it.establishment, it.debtor) }.sortedByDescending { it.date }
                }
                ListScreen(pad, header = {
                    header()
                    TotalsStrip(Triple("Pago", list.filter { it.status == "pago" }.sumOf { it.amount }, Palette.Paid),
                        Triple("Pendente", list.filter { it.status == "pendente" }.sumOf { it.amount }, Palette.Pending),
                        Triple("Vencido", list.filter { it.status == "vencido" }.sumOf { it.amount }, Palette.Overdue))
                }) {
                    if (list.isEmpty()) item { EmptyState("Nenhuma despesa neste mês") }
                    items(list, key = { it.uuid }) { e ->
                        EntryRow(e.establishment, listOfNotNull(Dates.br(e.date), e.debtor, e.categoryUuid?.let { data.categoriesByUuid[it]?.name },
                            if (e.receiptPath != null) "comprovante ✓" else null).joinToString(" · "),
                            e.amount, cap(e.status) to expColor(e.status), e.pending, { editing = Editing(e.uuid) })
                    }
                }
            }
            else -> {
                // Empréstimos: lista completa (ativos primeiro), não só do mês
                val list = remember(data, q) {
                    data.loans.filter { matches(q, it.description, it.lender, it.borrower) }
                        .sortedWith(compareBy({ it.status == "pago" }, { it.dueDate ?: it.date }))
                }
                ListScreen(pad, header = {
                    SearchField(q, { q = it })
                    TotalsStrip(Triple("Ativos", list.filter { it.status == "ativo" }.sumOf { it.amount }, Palette.Upcoming),
                        Triple("Atrasados", list.filter { it.status == "atrasado" }.sumOf { it.amount }, Palette.Overdue),
                        Triple("Quitados", list.filter { it.status == "pago" }.sumOf { it.amount }, Palette.Paid))
                }) {
                    if (list.isEmpty()) item { EmptyState("Nenhum empréstimo cadastrado") }
                    items(list, key = { it.uuid }) { l ->
                        EntryRow(l.description, listOfNotNull(Dates.br(l.date), listOfNotNull(l.lender, l.borrower).joinToString(" → ").ifBlank { null },
                            l.dueDate?.let { "vence ${Dates.br(it)}" }).joinToString(" · "),
                            l.amount, cap(l.status) to loanColor(l.status), l.pending, { editing = Editing(l.uuid) })
                    }
                }
            }
        }
    }

    val ed = editing ?: return
    val people = debtorOptions(s)
    val cats = categoryOptions(data)
    val defDate = if (month == java.time.YearMonth.now()) LocalDate.now() else month.atDay(1)
    when (tab) {
        0 -> {
            val t = ed.uuid?.let { u -> data.ledger.account.firstOrNull { it.uuid == u } }
            EditSheet(
                if (t == null) "Novo lançamento em conta" else "Editar lançamento",
                listOf(Field.Text("establishment", "Descrição / estabelecimento", true), Field.MoneyF("amount", "Valor"),
                    Field.DateF("transaction_date", "Data"),
                    Field.Choice("status", "Situação", listOf("pago" to "Pago", "pendente" to "Pendente", "não pago" to "Não pago"), true),
                    Field.Choice("devedor", "Responsável", people), Field.Choice("category_uuid", "Categoria", cats)),
                t?.let { mapOf("establishment" to it.establishment, "amount" to it.amount, "transaction_date" to it.date, "status" to it.status,
                    "devedor" to it.devedor, "category_uuid" to it.categoryUuid) } ?: mapOf("transaction_date" to defDate, "status" to "pago"),
                t == null, { editing = null }, { vm.save(T.ACCOUNT, t?.uuid, it) },
                t?.let { { vm.delete(T.ACCOUNT, it.uuid) } }, onChange = categorySuggester(data),
            )
        }
        1 -> {
            val r = ed.uuid?.let { u -> data.ledger.revenues.firstOrNull { it.uuid == u } }
            EditSheet(
                if (r == null) "Nova receita" else "Editar receita",
                listOf(Field.Text("establishment", "Origem / descrição", true), Field.MoneyF("amount", "Valor"),
                    Field.DateF("transaction_date", "Data"),
                    Field.Choice("status", "Situação", listOf("recebido" to "Recebido", "a receber" to "A receber"), true),
                    Field.Choice("debtor", "Pessoa", people), Field.Bool("is_salary", "É salário"),
                    Field.Choice("category_uuid", "Categoria", cats)),
                r?.let { mapOf("establishment" to it.establishment, "amount" to it.amount, "transaction_date" to it.date, "status" to it.status,
                    "debtor" to it.debtor, "is_salary" to it.isSalary, "category_uuid" to it.categoryUuid) }
                    ?: mapOf("transaction_date" to defDate, "status" to "recebido", "is_salary" to false),
                r == null, { editing = null },
                { v ->
                    // salário depende do conjunto completo (pessoa, data, valor)
                    val full = (r?.let { mapOf("debtor" to it.debtor, "transaction_date" to it.date, "amount" to it.amount, "is_salary" to it.isSalary) }
                        ?: emptyMap()) + v
                    if (full["is_salary"] == true) vm.saveRevenue(r?.uuid, full) else vm.save(T.REVENUES, r?.uuid, v)
                },
                r?.let { { vm.delete(T.REVENUES, it.uuid) } },
                extra = { HorizontalDivider(); AttachmentBlock(vm, T.REVENUES, r?.uuid, listOf(Triple("receipt", "Comprovante", r?.receiptPath))) },
            )
        }
        2 -> {
            val e = ed.uuid?.let { u -> data.ledger.expenses.firstOrNull { it.uuid == u } }
            EditSheet(
                if (e == null) "Nova despesa" else "Editar despesa",
                listOf(Field.Text("establishment", "Descrição / estabelecimento", true), Field.MoneyF("amount", "Valor"),
                    Field.DateF("transaction_date", "Data"),
                    Field.Choice("status", "Situação", listOf("pago" to "Pago", "pendente" to "Pendente", "vencido" to "Vencido"), true),
                    Field.Choice("debtor", "Responsável", people), Field.Choice("category_uuid", "Categoria", cats)),
                e?.let { mapOf("establishment" to it.establishment, "amount" to it.amount, "transaction_date" to it.date, "status" to it.status,
                    "debtor" to it.debtor, "category_uuid" to it.categoryUuid) } ?: mapOf("transaction_date" to defDate, "status" to "pago"),
                e == null, { editing = null }, { vm.save(T.EXPENSES, e?.uuid, it) },
                e?.let { { vm.delete(T.EXPENSES, it.uuid) } }, onChange = categorySuggester(data),
                extra = { HorizontalDivider(); AttachmentBlock(vm, T.EXPENSES, e?.uuid, listOf(Triple("receipt", "Comprovante", e?.receiptPath))) },
            )
        }
        else -> {
            val l = ed.uuid?.let { u -> data.loans.firstOrNull { it.uuid == u } }
            EditSheet(
                if (l == null) "Novo empréstimo" else "Editar empréstimo",
                listOf(Field.Text("description", "Descrição", true), Field.MoneyF("amount", "Valor"), Field.DateF("loan_date", "Data"),
                    Field.Text("lender", "Quem emprestou"), Field.Text("borrower", "Quem recebeu"),
                    Field.DateF("due_date", "Vencimento", required = false),
                    Field.Choice("status", "Situação", listOf("ativo" to "Ativo", "atrasado" to "Atrasado", "pago" to "Pago"), true)),
                l?.let { mapOf("description" to it.description, "amount" to it.amount, "loan_date" to it.date, "lender" to it.lender,
                    "borrower" to it.borrower, "due_date" to it.dueDate, "status" to it.status) }
                    ?: mapOf("loan_date" to LocalDate.now(), "status" to "ativo"),
                l == null, { editing = null }, { vm.save(T.LOANS, l?.uuid, it) },
                l?.let { { vm.delete(T.LOANS, it.uuid) } },
            )
        }
    }
}

