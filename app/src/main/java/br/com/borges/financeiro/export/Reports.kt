package br.com.borges.financeiro.export

import br.com.borges.financeiro.data.CardTx
import br.com.borges.financeiro.data.Invoice
import br.com.borges.financeiro.data.InvoiceStatus
import br.com.borges.financeiro.domain.Analytics
import br.com.borges.financeiro.domain.Dates
import br.com.borges.financeiro.domain.isFamily
import kotlinx.serialization.json.JsonArray
import kotlinx.serialization.json.JsonElement
import kotlinx.serialization.json.JsonNull
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.JsonPrimitive
import java.text.DecimalFormat
import java.text.DecimalFormatSymbols
import java.time.LocalDate
import java.time.YearMonth
import java.util.Locale

/**
 * Configurações de relatório no mesmo formato que js/module-exports.js monta no site
 * (Faturas, Cartões e Análise), entregues ao motor ExportPro.
 */
object Reports {

    // ── mini-DSL JSON ───────────────────────────────────────────────────────
    private fun j(v: Any?): JsonElement = when (v) {
        null -> JsonNull
        is JsonElement -> v
        is String -> JsonPrimitive(v)
        is Number -> JsonPrimitive(v)
        is Boolean -> JsonPrimitive(v)
        is Map<*, *> -> JsonObject(v.entries.associate { it.key.toString() to j(it.value) })
        is Iterable<*> -> JsonArray(v.map { j(it) })
        else -> JsonPrimitive(v.toString())
    }
    private fun obj(vararg p: Pair<String, Any?>) = j(mapOf(*p)) as JsonObject

    private val brlFmt = DecimalFormat("#,##0.00", DecimalFormatSymbols(Locale.forLanguageTag("pt-BR")))
    fun brl(v: Double) = (if (v < 0) "-R$ " else "R$ ") + brlFmt.format(kotlin.math.abs(v))
    private fun iso(d: LocalDate?) = d?.toString()
    private fun br(d: LocalDate?) = d?.let { Dates.br(it) } ?: "-"
    private fun stamp(m: YearMonth) = "%d_%02d".format(m.year, m.monthValue)

    /** Igual a ExportPro.buildGroupSummary: agrupa, soma e ordena por valor. */
    private fun <T> group(items: List<T>, key: (T) -> String, amount: (T) -> Double) =
        items.groupBy(key).map { (k, v) -> obj("label" to k, "count" to v.size, "amount" to v.sumOf(amount)) }
            .sortedByDescending { (it["amount"] as JsonPrimitive).content.toDouble() }

    private val accents = listOf("green", "pink", "blue", "purple", "amber")
    private fun accentFor(name: String, i: Int) = when {
        isFamily(name) -> "blue"
        else -> accents[i % accents.size]
    }

    // ── 1. FATURAS ──────────────────────────────────────────────────────────
    fun invoices(month: YearMonth, list: List<Invoice>, filterLabel: String?): JsonObject {
        val today = LocalDate.now()
        val valid = list.filter { !it.ignored }
        val st = { i: Invoice -> i.status(today) }
        val total = valid.sumOf { it.amount }
        val paid = valid.filter { st(it) == InvoiceStatus.PAGO }.sumOf { it.amount }
        val overdue = valid.filter { st(it) == InvoiceStatus.VENCIDO }.sumOf { it.amount }
        val open = total - paid - overdue
        val kpis = listOf(
            obj("label" to "Total Filtrado", "value" to brl(total), "sub" to "${list.size} faturas", "accent" to "indigo"),
            obj("label" to "Total Pago", "value" to brl(paid), "sub" to "Quitado", "accent" to "green"),
            obj("label" to "Pendente / Vencendo", "value" to brl(open), "sub" to "Em aberto", "accent" to "amber"),
            obj("label" to "Total Vencido", "value" to brl(overdue), "sub" to "Em atraso", "accent" to "red"),
        )
        val sorted = list.sortedBy { it.date }
        return obj(
            "orientation" to "l",
            "title" to "Relatório Executivo de Faturas",
            "subtitle" to "Demonstrativo detalhado de contas, vencimentos, responsáveis e situação de pagamento",
            "sheetName" to "📋 Faturas",
            "month" to month.monthValue, "year" to month.year,
            "filterSummary" to filterLabel,
            "kpis" to kpis,
            "overrideTotal" to total,
            // PDF
            "tables" to listOf(obj(
                "sectionTitle" to "Relação de Faturas do Período",
                "sectionRight" to "${list.size} lançamentos",
                "head" to listOf("FORNECEDOR", "DEVEDOR", "VENCIMENTO", "PAGAMENTO", "STATUS", "VALOR"),
                "body" to sorted.map { listOf(it.vendor.ifBlank { "-" }, it.devedor ?: "Definir", br(it.date),
                    br(it.paymentDate), st(it).label, brl(it.amount)) },
                "debtorCol" to 1, "statusCol" to 4, "amountCols" to listOf(5),
                "columnStyles" to mapOf(
                    "0" to mapOf("cellWidth" to "auto"),
                    "1" to mapOf("cellWidth" to 30, "halign" to "center"),
                    "2" to mapOf("cellWidth" to 28, "halign" to "center"),
                    "3" to mapOf("cellWidth" to 28, "halign" to "center"),
                    "4" to mapOf("cellWidth" to 28, "halign" to "center"),
                    "5" to mapOf("cellWidth" to 36, "halign" to "right")),
                "totalRow" to listOf("${list.size} faturas listadas", "", "", "", "TOTAL GERAL (VÁLIDO)", brl(total)),
            )),
            // Excel
            "columns" to listOf(
                obj("header" to "Fornecedor", "key" to "vendor", "width" to 44, "bold" to true),
                obj("header" to "Devedor", "key" to "devedor", "width" to 18, "type" to "debtor"),
                obj("header" to "Vencimento", "key" to "invoice_date", "width" to 16, "type" to "date"),
                obj("header" to "Pagamento", "key" to "payment_date", "width" to 16, "type" to "date"),
                obj("header" to "Status", "key" to "status", "width" to 18, "type" to "status"),
                obj("header" to "Valor (R$)", "key" to "amount", "width" to 20, "type" to "currency"),
            ),
            "rows" to sorted.map { obj("vendor" to it.vendor, "devedor" to (it.devedor ?: "Definir"),
                "invoice_date" to iso(it.date), "payment_date" to iso(it.paymentDate),
                "status" to st(it).key, "amount" to it.amount) },
            "summaryTables" to listOf(
                obj("title" to "Resumo por Status de Pagamento", "labelHeader" to "Status",
                    "items" to group(valid, { st(it).label }, { it.amount })),
                obj("title" to "Resumo por Devedor / Responsável", "labelHeader" to "Devedor",
                    "items" to group(valid, { it.devedor ?: "Sem Devedor" }, { it.amount })),
            ),
        ).withName("Faturas_${stamp(month)}")
    }

    // ── 2. CARTÕES ──────────────────────────────────────────────────────────
    fun cards(month: YearMonth, cardName: String, list: List<CardTx>, cardLabel: (String?) -> String,
              categoryName: (String?) -> String): JsonObject {
        val valid = list.filter { it.devedor != "Ignorar" }
        val total = valid.sumOf { it.amount }
        val byDebtor = valid.groupBy { it.devedor ?: "Definir" }.mapValues { e -> e.value.sumOf { it.amount } }
            .toList().sortedByDescending { it.second }.take(3)
        val kpis = byDebtor.mapIndexed { i, (d, v) -> obj("label" to d, "value" to brl(v), "accent" to accentFor(d, i)) } +
            obj("label" to "Total Fatura", "value" to brl(total), "sub" to "${list.size} compras", "accent" to "indigo")
        val rows = list.sortedBy { it.date }.map {
            mapOf("card" to cardLabel(it.cardUuid), "date" to it.date, "establishment" to it.establishment.ifBlank { "-" },
                "category" to categoryName(it.categoryUuid), "description" to (it.description?.ifBlank { null } ?: "-"),
                "devedor" to (it.devedor ?: "Definir"), "details" to (it.details?.ifBlank { null } ?: "À vista"),
                "amount" to it.amount)
        }
        val validRows = rows.filter { it["devedor"] != "Ignorar" }
        val safe = cardName.replace(Regex("[^\\w]+"), "_")
        return obj(
            "orientation" to "l",
            "title" to "Fatura de Cartão — $cardName",
            "subtitle" to "Demonstrativo detalhado de transações, categorias, parcelas e responsáveis",
            "sheetName" to "💳 Transações",
            "month" to month.monthValue, "year" to month.year,
            "kpis" to kpis,
            "overrideTotal" to total,
            "tables" to listOf(obj(
                "sectionTitle" to "Lançamentos da Fatura",
                "sectionRight" to "${rows.size} transações",
                "head" to listOf("CARTÃO", "DATA", "ESTABELECIMENTO", "CATEGORIA", "DESCRIÇÃO", "DEVEDOR", "PARCELA", "VALOR"),
                "body" to rows.map { r -> listOf(r["card"], br(r["date"] as LocalDate), r["establishment"], r["category"],
                    r["description"], r["devedor"], r["details"], brl(r["amount"] as Double)) },
                "debtorCol" to 5, "amountCols" to listOf(7), "fontSize" to 7.8,
                "columnStyles" to mapOf(
                    "0" to mapOf("cellWidth" to 34),
                    "1" to mapOf("cellWidth" to 20, "halign" to "center"),
                    "2" to mapOf("cellWidth" to "auto"),
                    "3" to mapOf("cellWidth" to 28),
                    "4" to mapOf("cellWidth" to 36),
                    "5" to mapOf("cellWidth" to 22, "halign" to "center"),
                    "6" to mapOf("cellWidth" to 18, "halign" to "center"),
                    "7" to mapOf("cellWidth" to 28, "halign" to "right")),
                "totalRow" to listOf("${rows.size} compras", "", "", "", "", "", "TOTAL DA FATURA", brl(total)),
            )),
            "columns" to listOf(
                obj("header" to "Cartão", "key" to "card", "width" to 26),
                obj("header" to "Data", "key" to "date", "width" to 14, "type" to "date"),
                obj("header" to "Estabelecimento", "key" to "establishment", "width" to 42, "bold" to true),
                obj("header" to "Categoria", "key" to "category", "width" to 22),
                obj("header" to "Descrição", "key" to "description", "width" to 28),
                obj("header" to "Devedor", "key" to "devedor", "width" to 16, "type" to "debtor"),
                obj("header" to "Parcela", "key" to "details", "width" to 13, "type" to "center"),
                obj("header" to "Valor (R$)", "key" to "amount", "width" to 18, "type" to "currency"),
            ),
            "rows" to rows.map { r -> r.mapValues { (_, v) -> if (v is LocalDate) iso(v) else v } },
            "summaryTables" to listOf(
                obj("title" to "Resumo por Devedor", "labelHeader" to "Devedor",
                    "items" to group(validRows, { it["devedor"] as String }, { it["amount"] as Double })),
                obj("title" to "Resumo por Categoria", "labelHeader" to "Categoria",
                    "items" to group(validRows, { it["category"] as String }, { it["amount"] as Double })),
                obj("title" to "Resumo por Cartão", "labelHeader" to "Cartão",
                    "items" to group(validRows, { it["card"] as String }, { it["amount"] as Double })),
            ),
        ).withName("Cartao_${safe}_${stamp(month)}")
    }

    // ── 3. INÍCIO (Análise do mês) ──────────────────────────────────────────
    fun dashboard(a: Analytics, trend: List<Pair<YearMonth, Double>>, splitFamily: Boolean): JsonObject {
        val month = a.month
        val paidPct = if (a.grandTotal > 0) Math.round(a.paid / a.grandTotal * 100) else 0
        val kpis = listOf(
            obj("label" to "Total Estimado Mês", "value" to brl(a.grandTotal), "sub" to "$paidPct% quitado", "accent" to "indigo"),
            obj("label" to "Total Pago", "value" to brl(a.paid), "accent" to "green"),
            obj("label" to "Pendente / Vencendo", "value" to brl(a.pending + a.upcoming), "accent" to "amber"),
            obj("label" to "Total Vencido", "value" to brl(a.overdue), "accent" to "red"),
        )
        val people = a.balances.filter { !isFamily(it.debtor) }
        val saldoConjunto = people.sumOf { it.finalBalance }
        val cats = a.categories.sortedByDescending { it.total }
        val sumCats = cats.sumOf { it.total }
        val debtorSum = a.byDebtor.sumOf { it.second }

        val charts = buildList {
            add(obj("kind" to "status", "title" to "Situação dos Pagamentos do Mês", "items" to listOf(
                obj("label" to "Pago", "amount" to a.paid), obj("label" to "Pendente", "amount" to a.pending),
                obj("label" to "Vencendo", "amount" to a.upcoming), obj("label" to "Vencido", "amount" to a.overdue))))
            add(obj("kind" to "ranking", "title" to "Gastos por Responsável",
                "items" to a.byDebtor.map { obj("label" to it.first, "amount" to it.second) }))
            if (cats.isNotEmpty()) add(obj("kind" to "ranking", "title" to "Ranking de Gastos por Categoria", "limit" to 10,
                "items" to cats.map { obj("label" to it.name, "amount" to it.total) }))
            if (trend.size >= 2) add(obj("kind" to "timeline", "title" to "Tendência de Gastos (Últimos 6 Meses)",
                "points" to trend.map { (ym, v) -> obj("label" to "%02d/%02d".format(ym.monthValue, ym.year % 100), "value" to v) }))
        }
        val splitNote = if (splitFamily) "Com 50% Família" else "Individual"

        val pdfTables = buildList {
            if (people.isNotEmpty()) add(obj(
                "sectionTitle" to "Previsão de Saldo Final por Pessoa" + if (splitFamily) " (Com Rateio 50% Família)" else "",
                "sectionRight" to "Saldo Conjunto: ${brl(saldoConjunto)}",
                "accent" to "purple",
                "head" to listOf("PESSOA", "+ SALÁRIO", "+ OUTRAS RECEITAS", "- DESPESAS GERAIS",
                    if (splitFamily) "- FATURAS + 50% FAM." else "- FATURAS E CARTÕES", "SALDO FINAL"),
                "body" to people.map { listOf(it.debtor, brl(it.salary), brl(it.revenue), brl(it.expense), brl(it.invoiceAndCard), brl(it.finalBalance)) },
                "debtorCol" to 0, "amountCols" to listOf(1, 2, 3, 4, 5),
                "totalRow" to listOf("", "", "", "", "SALDO FINAL CONJUNTO", brl(saldoConjunto)),
            ))
            add(obj(
                "sectionTitle" to "Distribuição por Responsável e Situação",
                "accent" to "indigo",
                "head" to listOf("INDICADOR / RESPONSÁVEL", "TIPO", "SITUAÇÃO", "VALOR CONSOLIDADO"),
                "body" to a.byDebtor.map { listOf("Gastos — ${it.first}", "Responsável", if (isFamily(it.first)) "Compartilhado" else splitNote, brl(it.second)) } +
                    listOf(listOf("Total Pago", "Liquidação", "Pago", brl(a.paid)),
                        listOf("Total Pendente", "Liquidação", "Pendente", brl(a.pending)),
                        listOf("Total Vencendo", "Liquidação", "Vencendo", brl(a.upcoming)),
                        listOf("Total Vencido", "Liquidação", "Vencido", brl(a.overdue))),
                "statusCol" to 2, "amountCols" to listOf(3),
                "totalRow" to listOf("", "", "TOTAL ESTIMADO DO MÊS", brl(a.grandTotal)),
            ))
            if (cats.isNotEmpty()) add(obj(
                "sectionTitle" to "Ranking de Gastos por Categoria",
                "sectionRight" to "${cats.size} categorias",
                "accent" to "emerald",
                "head" to listOf("#", "CATEGORIA", "% PARTICIPAÇÃO", "TOTAL GASTO"),
                "body" to cats.mapIndexed { i, c ->
                    listOf("${i + 1}º", c.name, if (sumCats > 0) "%.1f%%".format(Locale.US, c.total / sumCats * 100) else "0.0%", brl(c.total))
                },
                "amountCols" to listOf(3),
                "columnStyles" to mapOf("0" to mapOf("cellWidth" to 16, "halign" to "center"), "1" to mapOf("cellWidth" to "auto"),
                    "2" to mapOf("cellWidth" to 35, "halign" to "right"), "3" to mapOf("cellWidth" to 42, "halign" to "right")),
                "totalRow" to listOf("", "", "TOTAL CATEGORIZADO", brl(sumCats)),
            ))
        }

        val xlRows = buildList {
            if (people.isNotEmpty()) {
                add(obj("__section" to true, "title" to "Previsão de Saldo Líquido Individual", "subtotal" to saldoConjunto, "accent" to "purple"))
                people.forEach { b ->
                    val g = "Saldo ${b.debtor}"
                    add(obj("group" to g, "item" to "+ Salário (${b.debtor})", "status" to "Recebido", "amount" to b.salary))
                    add(obj("group" to g, "item" to "+ Outras Receitas (${b.debtor})", "status" to "Recebido", "amount" to b.revenue))
                    add(obj("group" to g, "item" to "- Despesas Gerais (${b.debtor})", "status" to "Pago", "amount" to -kotlin.math.abs(b.expense)))
                    add(obj("group" to g, "item" to "- Faturas/Cartões${if (splitFamily) " + 50% Família" else ""} (${b.debtor})",
                        "status" to "Pendente", "amount" to -kotlin.math.abs(b.invoiceAndCard)))
                    add(obj("group" to g, "item" to "= SALDO FINAL LÍQUIDO (${b.debtor.uppercase()})",
                        "status" to if (b.finalBalance >= 0) "Ativo" else "Vencido", "amount" to b.finalBalance))
                }
            }
            add(obj("__section" to true, "title" to "Gastos Consolidados por Responsável", "subtotal" to debtorSum, "accent" to "blue"))
            a.byDebtor.forEach { add(obj("group" to "Devedores", "item" to "Gastos — ${it.first}", "status" to "Ativo", "amount" to it.second)) }
            add(obj("__section" to true, "title" to "Composição por Status de Pagamento", "subtotal" to a.grandTotal, "accent" to "indigo"))
            add(obj("group" to "Status", "item" to "Total Pago", "status" to "Pago", "amount" to a.paid))
            add(obj("group" to "Status", "item" to "Total Pendente", "status" to "Pendente", "amount" to a.pending))
            add(obj("group" to "Status", "item" to "Total Vencendo", "status" to "Vencendo", "amount" to a.upcoming))
            add(obj("group" to "Status", "item" to "Total Vencido", "status" to "Vencido", "amount" to a.overdue))
        }

        return obj(
            "orientation" to "l",
            "title" to "Relatório Executivo de Análise Financeira",
            "subtitle" to "Balanço mensal de receitas, despesas, faturas, categorias e projeção de saldo líquido",
            "sheetName" to "📊 Visão Geral",
            "month" to month.monthValue, "year" to month.year,
            "kpis" to kpis,
            "chartSpecs" to charts,
            "tables" to pdfTables,
            "overrideTotal" to a.grandTotal,
            "totalLabel" to "TOTAL ESTIMADO DO MÊS",
            "columns" to listOf(
                obj("header" to "Bloco", "key" to "group", "width" to 22),
                obj("header" to "Indicador / Descrição", "key" to "item", "width" to 48, "bold" to true),
                obj("header" to "Situação", "key" to "status", "width" to 18, "type" to "status"),
                obj("header" to "Valor (R$)", "key" to "amount", "width" to 22, "type" to "currency"),
            ),
            "rows" to xlRows,
            "summaryTables" to if (cats.isEmpty()) emptyList() else listOf(obj(
                "title" to "Ranking de Gastos por Categoria", "labelHeader" to "Categoria",
                "items" to cats.map { obj("label" to it.name, "count" to "-", "amount" to it.total) })),
        ).withName("Analise_Financeira_${stamp(month)}")
    }

    /** O motor usa cfg.fileName com extensão; o formato só é conhecido na hora de exportar. */
    private fun JsonObject.withName(base: String) = JsonObject(this + ("fileBase" to JsonPrimitive(base)))

    fun forFormat(cfg: JsonObject, f: ExportFormat): JsonObject {
        val base = (cfg["fileBase"] as? JsonPrimitive)?.content ?: "Relatorio"
        return JsonObject(cfg + ("fileName" to JsonPrimitive(base + if (f == ExportFormat.PDF) ".pdf" else ".xlsx")))
    }
}
