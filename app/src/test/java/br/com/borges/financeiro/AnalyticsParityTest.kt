package br.com.borges.financeiro

import br.com.borges.financeiro.data.Rec
import br.com.borges.financeiro.data.T
import br.com.borges.financeiro.data.toAccount
import br.com.borges.financeiro.data.toBudget
import br.com.borges.financeiro.data.toCardTx
import br.com.borges.financeiro.data.toCategory
import br.com.borges.financeiro.data.toExpense
import br.com.borges.financeiro.data.toInvoice
import br.com.borges.financeiro.data.toRevenue
import br.com.borges.financeiro.domain.Ledger
import br.com.borges.financeiro.domain.computeAnalytics
import kotlinx.serialization.json.Json
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.doubleOrNull
import kotlinx.serialization.json.jsonArray
import kotlinx.serialization.json.jsonObject
import kotlinx.serialization.json.jsonPrimitive
import org.junit.Assert.assertEquals
import org.junit.Assume.assumeTrue
import org.junit.Test
import java.io.File
import java.time.YearMonth

/**
 * Confere se a Análise calculada offline no app é idêntica à do servidor (get_analytics_data).
 * Requer dados reais exportados fora do projeto:
 *   FIN_FIXTURE=<pull completo em JSON>  FIN_SERVER=<resposta de get_analytics_data>  FIN_MONTH=2026-12
 * Sem essas variáveis o teste é ignorado (nenhum dado financeiro fica no repositório).
 */
class AnalyticsParityTest {
    @Test
    fun analyticsMatchesServer() {
        val fx = System.getenv("FIN_FIXTURE")?.let(::File)
        val sv = System.getenv("FIN_SERVER")?.let(::File)
        assumeTrue(fx?.exists() == true && sv?.exists() == true)
        val json = Json { ignoreUnknownKeys = true }
        val tables = json.parseToJsonElement(fx!!.readText()).jsonObject["tables"]!!.jsonObject
        fun recs(t: String) = tables[t]?.jsonArray.orEmpty().map {
            val o = it.jsonObject; Rec(t, o["uuid"]!!.jsonPrimitive.content, o, synced = true, pending = false)
        }
        val ledger = Ledger(
            recs(T.INVOICES).map { it.toInvoice() }, recs(T.CARD_TX).map { it.toCardTx() }, recs(T.ACCOUNT).map { it.toAccount() },
            recs(T.REVENUES).map { it.toRevenue() }, recs(T.EXPENSES).map { it.toExpense() },
            recs(T.CATEGORIES).map { it.toCategory() }, recs(T.BUDGETS).map { it.toBudget() },
        )
        val debtors = (System.getenv("FIN_DEBTORS") ?: "Familia").split(',').map { it.trim() }.filter { it.isNotEmpty() }
        val month = YearMonth.parse(System.getenv("FIN_MONTH") ?: YearMonth.now().toString())
        val a = computeAnalytics(month, ledger, debtors, splitFamily = false)
        val s = json.parseToJsonElement(sv!!.readText()).jsonObject["data"]!!.jsonObject
        fun d(k: String) = s[k]!!.jsonPrimitive.doubleOrNull ?: s[k]!!.jsonPrimitive.content.toDouble()

        val eps = 0.005
        assertEquals("pago", d("total_paid"), a.paid, eps)
        assertEquals("pendente", d("total_pending"), a.pending, eps)
        assertEquals("vencido", d("total_overdue"), a.overdue, eps)
        assertEquals("a vencer", d("total_upcoming"), a.upcoming, eps)
        assertEquals("total", d("grand_total"), a.grandTotal, eps)
        val by = a.byDebtor.toMap()
        debtors.forEach { p -> s["total_" + p.lowercase()]?.let { assertEquals(p, d("total_" + p.lowercase()), by[p] ?: 0.0, eps) } }

        val serverCats = s["categories_chart"]!!.jsonArray.associate {
            val o = it.jsonObject as JsonObject
            o["name"]!!.jsonPrimitive.content to o["total"]!!.jsonPrimitive.content.toDouble()
        }
        val appCats = a.categories.associate { it.name to it.total }
        assertEquals("categorias", serverCats.keys, appCats.keys)
        serverCats.forEach { (k, v) -> assertEquals("categoria $k", v, appCats[k]!!, eps) }
        println("OK: ${month} total=${a.grandTotal} categorias=${appCats.size}")
    }
}
