package br.com.borges.financeiro.domain

import br.com.borges.financeiro.data.AccountTx
import br.com.borges.financeiro.data.Budget
import br.com.borges.financeiro.data.CardTx
import br.com.borges.financeiro.data.Category
import br.com.borges.financeiro.data.Expense
import br.com.borges.financeiro.data.Invoice
import br.com.borges.financeiro.data.InvoiceStatus
import br.com.borges.financeiro.data.Revenue
import br.com.borges.financeiro.data.Rule
import java.text.Normalizer
import java.text.NumberFormat
import java.time.LocalDate
import java.time.YearMonth
import java.time.format.DateTimeFormatter
import java.time.format.TextStyle
import java.util.Locale

val PT_BR: Locale = Locale.forLanguageTag("pt-BR")

object Money {
    private val fmt = ThreadLocal.withInitial { NumberFormat.getCurrencyInstance(PT_BR) }
    fun fmt(v: Double): String = fmt.get()!!.format(v).replace(' ', ' ')

    /** "1.234,56", "1234.56", "R$ 12,5" → Double */
    fun parse(text: String): Double? {
        val s = text.replace("R$", "").replace(" ", "").trim()
        if (s.isEmpty()) return null
        val norm = when {
            s.contains(',') && s.contains('.') -> s.replace(".", "").replace(',', '.')
            s.contains(',') -> s.replace(',', '.')
            else -> s
        }
        return norm.toDoubleOrNull()
    }

    fun compact(v: Double): String = when {
        kotlin.math.abs(v) >= 1_000_000 -> "R$ ${"%.1f".format(PT_BR, v / 1_000_000)} mi"
        kotlin.math.abs(v) >= 1_000 -> "R$ ${"%.1f".format(PT_BR, v / 1_000)} mil"
        else -> "R$ ${"%.0f".format(PT_BR, v)}"
    }
}

object Dates {
    private val br = DateTimeFormatter.ofPattern("dd/MM/yyyy")
    private val short = DateTimeFormatter.ofPattern("dd/MM")
    fun br(d: LocalDate?): String = d?.format(br) ?: "—"
    fun short(d: LocalDate): String = d.format(short)
    fun monthName(ym: YearMonth): String =
        ym.month.getDisplayName(TextStyle.FULL, PT_BR).replaceFirstChar { it.titlecase(PT_BR) } + " de ${ym.year}"
    fun monthShort(ym: YearMonth): String =
        ym.month.getDisplayName(TextStyle.SHORT, PT_BR).trimEnd('.').replaceFirstChar { it.titlecase(PT_BR) } +
            "/${ym.year % 100}"
}

fun normalize(s: String): String =
    Normalizer.normalize(s, Normalizer.Form.NFD).replace(Regex("\\p{Mn}+"), "").lowercase(PT_BR).trim()

fun isFamily(name: String?) = name != null && normalize(name).startsWith("famil")

/** Sugere a categoria pelas palavras-chave cadastradas no sistema (category_rules). */
class CategoryGuesser(rules: List<Rule>) {
    private val sorted = rules.filter { it.keyword.isNotBlank() && it.categoryUuid != null }
        .map { normalize(it.keyword) to it.categoryUuid!! }
        .sortedByDescending { it.first.length }

    fun guess(establishment: String): String? {
        val e = normalize(establishment)
        if (e.length < 3) return null
        return sorted.firstOrNull { e.contains(it.first) }?.second
    }
}

// ─────────────────────────────── Análise ───────────────────────────────────
data class Balance(
    val debtor: String, val salary: Double, val revenue: Double, val expense: Double, val invoiceAndCard: Double,
) { val finalBalance get() = salary + revenue - (expense + invoiceAndCard) }

data class CategoryTotal(val uuid: String?, val name: String, val color: String, val total: Double, val budget: Double?)

data class Analytics(
    val month: YearMonth,
    val paid: Double, val pending: Double, val upcoming: Double, val overdue: Double,
    val byDebtor: List<Pair<String, Double>>,
    val balances: List<Balance>,
    val categories: List<CategoryTotal>,
    val cardsTotal: Double,
    val revenuesTotal: Double,
) {
    val grandTotal get() = paid + pending + upcoming + overdue
    val paidRatio get() = if (grandTotal > 0) paid / grandTotal else 0.0
}

data class Ledger(
    val invoices: List<Invoice>, val cards: List<CardTx>, val account: List<AccountTx>,
    val revenues: List<Revenue>, val expenses: List<Expense>, val categories: List<Category>, val budgets: List<Budget>,
)

/**
 * Mesmo cálculo de get_analytics_data (includes/api.php):
 *  - faturas do mês + conta corrente do mês + despesas do mês
 *  - cartões: fatura FECHADA no mês anterior (paga no mês analisado)
 *  - "Família" dividida igualmente entre os demais responsáveis quando a opção estiver ativa
 */
fun computeAnalytics(ym: YearMonth, l: Ledger, debtors: List<String>, splitFamily: Boolean, today: LocalDate = LocalDate.now()): Analytics {
    fun ignored(d: String?) = d == "Ignorar"
    val inv = l.invoices.filter { YearMonth.from(it.date) == ym && !ignored(it.devedor) }
    val prev = ym.minusMonths(1)
    val cards = l.cards.filter { it.statementYear == prev.year && it.statementMonth == prev.monthValue && !ignored(it.devedor) }
    val acc = l.account.filter { it.year == ym.year && it.month == ym.monthValue && !ignored(it.devedor) }
    val exps = l.expenses.filter { it.year == ym.year && it.month == ym.monthValue && !ignored(it.debtor) }
    val revs = l.revenues.filter { it.year == ym.year && it.month == ym.monthValue && it.debtor != null }

    var paid = 0.0; var pending = 0.0; var upcoming = 0.0; var overdue = 0.0
    inv.forEach {
        when (it.status(today)) {
            InvoiceStatus.PAGO -> paid += it.amount
            InvoiceStatus.PENDENTE -> pending += it.amount
            InvoiceStatus.A_VENCER -> upcoming += it.amount
            InvoiceStatus.VENCIDO -> overdue += it.amount
        }
    }
    acc.forEach { if (it.status == "pago") paid += it.amount else if (it.status == "pendente") pending += it.amount }
    exps.forEach {
        when (it.status) {
            "pendente" -> pending += it.amount; "vencido" -> overdue += it.amount
            "a-vencer" -> upcoming += it.amount; else -> paid += it.amount
        }
    }

    val people = debtors.ifEmpty { listOf("Familia") }
    val faturas = HashMap<String, Double>()
    inv.forEach { d -> d.devedor?.let { faturas.merge(it, d.amount, Double::plus) } }
    cards.forEach { d -> d.devedor?.let { faturas.merge(it, d.amount, Double::plus) } }
    acc.filter { it.status == "pago" || it.status == "pendente" }.forEach { d -> d.devedor?.let { faturas.merge(it, d.amount, Double::plus) } }
    val despesas = HashMap<String, Double>()
    exps.forEach { d -> d.debtor?.let { despesas.merge(it, d.amount, Double::plus) } }

    val family = people.firstOrNull { isFamily(it) }
    val individuals = people.filter { !isFamily(it) }
    if (splitFamily && family != null && individuals.isNotEmpty()) {
        val fF = faturas.remove(family) ?: 0.0
        val fD = despesas.remove(family) ?: 0.0
        individuals.forEach {
            faturas.merge(it, fF / individuals.size, Double::plus)
            despesas.merge(it, fD / individuals.size, Double::plus)
        }
    }

    val salaryBy = HashMap<String, Double>(); val otherBy = HashMap<String, Double>()
    revs.forEach { r -> if (r.isSalary) salaryBy.merge(r.debtor!!, r.amount, Double::plus) else otherBy.merge(r.debtor!!, r.amount, Double::plus) }
    val balances = salaryBy.filter { it.value > 0 }.keys.sorted().map { d ->
        Balance(d, salaryBy[d] ?: 0.0, otherBy[d] ?: 0.0, despesas[d] ?: 0.0, faturas[d] ?: 0.0)
    }

    val byDebtor = people.filter { !splitFamily || !isFamily(it) }
        .map { it to (faturas[it] ?: 0.0) + (despesas[it] ?: 0.0) }

    val catMap = l.categories.associateBy { it.uuid }
    val budgetMap = l.budgets.filter { it.categoryUuid != null && it.amount > 0 }.associate { it.categoryUuid!! to it.amount }
    val catTotals = HashMap<String, Double>()
    cards.forEach { c -> c.categoryUuid?.let { catTotals.merge(it, c.amount, Double::plus) } }
    acc.filter { it.status == "pago" || it.status == "pendente" }.forEach { c -> c.categoryUuid?.let { catTotals.merge(it, c.amount, Double::plus) } }
    exps.forEach { c -> c.categoryUuid?.let { catTotals.merge(it, c.amount, Double::plus) } }
    val categories = catTotals.mapNotNull { (u, total) ->
        catMap[u]?.let { CategoryTotal(u, it.name, it.color, total, budgetMap[u]) }
    }.sortedByDescending { it.total }

    return Analytics(ym, paid, pending, upcoming, overdue, byDebtor, balances, categories,
        cardsTotal = cards.sumOf { it.amount }, revenuesTotal = revs.sumOf { it.amount })
}

/** Gasto total dos últimos [n] meses (para o gráfico de tendência). */
fun trend(end: YearMonth, l: Ledger, debtors: List<String>, split: Boolean, n: Int = 6): List<Pair<YearMonth, Double>> =
    (n - 1 downTo 0).map { k -> val ym = end.minusMonths(k.toLong()); ym to computeAnalytics(ym, l, debtors, split).grandTotal }
