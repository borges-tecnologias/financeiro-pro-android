package br.com.borges.financeiro.data

import kotlinx.serialization.json.JsonElement
import kotlinx.serialization.json.JsonNull
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.JsonPrimitive
import kotlinx.serialization.json.contentOrNull
import java.time.LocalDate

/** Nomes das tabelas sincronizadas (iguais às do servidor). */
object T {
    const val CATEGORIES = "categories"
    const val CARDS = "credit_cards"
    const val INVOICES = "invoices"
    const val CARD_TX = "card_transactions"
    const val ACCOUNT = "account_transactions"
    const val REVENUES = "revenues"
    const val EXPENSES = "expenses"
    const val LOANS = "loans"
    const val SALARIES = "salaries"
    const val BUDGETS = "category_budgets"
    const val RULES = "category_rules"
    val ALL = listOf(CATEGORIES, CARDS, INVOICES, CARD_TX, ACCOUNT, REVENUES, EXPENSES, LOANS, SALARIES, BUDGETS, RULES)
}

/** Campos controlados pelo servidor/sincronização que nunca são enviados no push. */
val LOCAL_ONLY_KEYS = setOf("uuid", "id", "updated_at", "file_path", "receipt_path", "boleto_path", "upload_date", "purchase_id")

// ── Leitura tolerante de JsonObject ─────────────────────────────────────────
fun JsonObject.str(k: String): String? = (this[k] as? JsonPrimitive)?.contentOrNull?.takeIf { it.isNotEmpty() }
fun JsonObject.dbl(k: String): Double = str(k)?.toDoubleOrNull() ?: 0.0
fun JsonObject.int(k: String): Int? = str(k)?.toDoubleOrNull()?.toInt()
fun JsonObject.bool(k: String): Boolean = str(k).let { it == "true" || it == "1" }
fun JsonObject.date(k: String): LocalDate? = str(k)?.let { runCatching { LocalDate.parse(it.take(10)) }.getOrNull() }

fun Any?.toJson(): JsonElement = when (this) {
    null -> JsonNull
    is JsonElement -> this
    is Boolean -> JsonPrimitive(this)
    is Number -> JsonPrimitive(this)
    is LocalDate -> JsonPrimitive(this.toString())
    else -> JsonPrimitive(this.toString())
}

/** Registro genérico (qualquer tabela) já desserializado. */
data class Rec(val tbl: String, val uuid: String, val o: JsonObject, val synced: Boolean, val pending: Boolean)

// ── Modelos tipados por módulo ──────────────────────────────────────────────
data class Category(val uuid: String, val name: String, val color: String)
data class CreditCard(val uuid: String, val bankName: String, val brand: String) {
    val label get() = listOf(bankName, brand).filter { it.isNotBlank() }.joinToString(" · ")
}

enum class InvoiceStatus(val key: String, val label: String) {
    PAGO("pago", "Pago"), PENDENTE("pendente", "Pendente"), A_VENCER("a-vencer", "Vencendo"), VENCIDO("vencido", "Vencido");
    companion object { fun of(k: String?) = entries.firstOrNull { it.key == k } ?: PENDENTE }
}

data class Invoice(
    val uuid: String, val vendor: String, val date: LocalDate, val rawStatus: InvoiceStatus,
    val amount: Double, val devedor: String?, val paymentDate: LocalDate?, val statusManual: Boolean,
    val filePath: String?, val receiptPath: String?, val boletoPath: String?, val pending: Boolean,
) {
    /**
     * Mesma regra do servidor (get_invoices): situação automática pela data quando não manual.
     * "Pago" e "Vencido" nunca são rebaixados automaticamente.
     */
    fun status(today: LocalDate = LocalDate.now()): InvoiceStatus {
        if (statusManual || rawStatus == InvoiceStatus.PAGO || rawStatus == InvoiceStatus.VENCIDO) return rawStatus
        return when {
            date.isBefore(today) -> InvoiceStatus.VENCIDO
            !date.isAfter(today.plusDays(3)) -> InvoiceStatus.A_VENCER
            else -> InvoiceStatus.PENDENTE
        }
    }
    val ignored get() = devedor == "Ignorar"
}

data class CardTx(
    val uuid: String, val cardUuid: String?, val date: LocalDate, val establishment: String,
    val description: String?, val devedor: String?, val details: String?, val amount: Double,
    val statementMonth: Int, val statementYear: Int, val categoryUuid: String?, val pending: Boolean,
)

data class AccountTx(
    val uuid: String, val date: LocalDate, val establishment: String, val devedor: String?, val amount: Double,
    val month: Int, val year: Int, val status: String, val categoryUuid: String?, val pending: Boolean,
)

data class Revenue(
    val uuid: String, val date: LocalDate, val establishment: String, val debtor: String?, val amount: Double,
    val isSalary: Boolean, val status: String, val receiptPath: String?, val month: Int, val year: Int,
    val categoryUuid: String?, val pending: Boolean,
)

data class Expense(
    val uuid: String, val date: LocalDate, val establishment: String, val debtor: String?, val amount: Double,
    val status: String, val receiptPath: String?, val month: Int, val year: Int, val categoryUuid: String?,
    val pending: Boolean,
)

data class Loan(
    val uuid: String, val date: LocalDate, val description: String, val lender: String?, val borrower: String?,
    val amount: Double, val status: String, val dueDate: LocalDate?, val month: Int, val year: Int, val pending: Boolean,
)

data class Salary(val uuid: String, val debtor: String, val amount: Double, val month: Int, val year: Int, val pending: Boolean)
data class Budget(val uuid: String, val categoryUuid: String?, val amount: Double)
data class Rule(val uuid: String, val keyword: String, val categoryUuid: String?)

private val EPOCH: LocalDate = LocalDate.of(1970, 1, 1)

fun Rec.toCategory() = Category(uuid, o.str("name") ?: "Sem nome", o.str("color") ?: "#4F46E5")
fun Rec.toCard() = CreditCard(uuid, o.str("bank_name") ?: "Cartão", o.str("card_brand") ?: "")
fun Rec.toInvoice() = Invoice(
    uuid, o.str("vendor") ?: "", o.date("invoice_date") ?: EPOCH, InvoiceStatus.of(o.str("status")),
    o.dbl("amount"), o.str("devedor"), o.date("payment_date"), o.bool("status_manual"),
    o.str("file_path"), o.str("receipt_path"), o.str("boleto_path"), pending,
)
fun Rec.toCardTx(): CardTx {
    val d = o.date("transaction_date") ?: EPOCH
    return CardTx(
        uuid, o.str("card_uuid"), d, o.str("establishment") ?: "", o.str("description"), o.str("devedor"),
        o.str("details"), o.dbl("amount"), o.int("statement_month") ?: d.monthValue,
        o.int("statement_year") ?: d.year, o.str("category_uuid"), pending,
    )
}
fun Rec.toAccount(): AccountTx {
    val d = o.date("transaction_date") ?: EPOCH
    return AccountTx(uuid, d, o.str("establishment") ?: "", o.str("devedor"), o.dbl("amount"),
        o.int("transaction_month") ?: d.monthValue, o.int("transaction_year") ?: d.year,
        o.str("status") ?: "pago", o.str("category_uuid"), pending)
}
fun Rec.toRevenue(): Revenue {
    val d = o.date("transaction_date") ?: EPOCH
    return Revenue(uuid, d, o.str("establishment") ?: "", o.str("debtor"), o.dbl("amount"), o.bool("is_salary"),
        o.str("status") ?: "a receber", o.str("receipt_path"), o.int("transaction_month") ?: d.monthValue,
        o.int("transaction_year") ?: d.year, o.str("category_uuid"), pending)
}
fun Rec.toExpense(): Expense {
    val d = o.date("transaction_date") ?: EPOCH
    return Expense(uuid, d, o.str("establishment") ?: "", o.str("debtor"), o.dbl("amount"),
        o.str("status") ?: "pendente", o.str("receipt_path"), o.int("transaction_month") ?: d.monthValue,
        o.int("transaction_year") ?: d.year, o.str("category_uuid"), pending)
}
fun Rec.toLoan(): Loan {
    val d = o.date("loan_date") ?: EPOCH
    return Loan(uuid, d, o.str("description") ?: "", o.str("lender"), o.str("borrower"), o.dbl("amount"),
        o.str("status") ?: "ativo", o.date("due_date"), o.int("loan_month") ?: d.monthValue,
        o.int("loan_year") ?: d.year, pending)
}
fun Rec.toSalary() = Salary(uuid, o.str("debtor_name") ?: "", o.dbl("salary_amount"),
    o.int("salary_month") ?: 1, o.int("salary_year") ?: 1970, pending)
fun Rec.toBudget() = Budget(uuid, o.str("category_uuid"), o.dbl("amount"))
fun Rec.toRule() = Rule(uuid, o.str("keyword") ?: "", o.str("category_uuid"))
