package br.com.borges.financeiro.ui.screens

import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.remember
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import br.com.borges.financeiro.data.InvoiceStatus
import br.com.borges.financeiro.domain.Dates
import br.com.borges.financeiro.export.Reports
import br.com.borges.financeiro.domain.Money
import br.com.borges.financeiro.domain.computeAnalytics
import br.com.borges.financeiro.domain.trend
import br.com.borges.financeiro.ui.AppCard
import br.com.borges.financeiro.ui.AppViewModel
import br.com.borges.financeiro.ui.Donut
import br.com.borges.financeiro.ui.KpiTile
import br.com.borges.financeiro.ui.MonthSelector
import br.com.borges.financeiro.ui.Palette
import br.com.borges.financeiro.ui.RankBar
import br.com.borges.financeiro.ui.SectionTitle
import br.com.borges.financeiro.ui.SegmentedBar
import br.com.borges.financeiro.ui.StatusPill
import br.com.borges.financeiro.ui.TrendBars
import br.com.borges.financeiro.ui.parseColor
import java.time.LocalDate
import kotlin.math.abs

@Composable
fun DashboardScreen(vm: AppViewModel, contentPadding: PaddingValues, openInvoices: (String) -> Unit) {
    val data by vm.data.collectAsStateWithLifecycle()
    val month by vm.month.collectAsStateWithLifecycle()
    val s by vm.session.collectAsStateWithLifecycle()

    val a = remember(data, month, s.settings) { computeAnalytics(month, data.ledger, s.debtors, s.splitFamily) }
    val tr = remember(data, month, s.settings) { trend(month, data.ledger, s.debtors, s.splitFamily) }
    val prevTotal = tr.getOrNull(tr.size - 2)?.second ?: 0.0
    val today = LocalDate.now()
    val upcoming = remember(data) {
        data.ledger.invoices.filter { !it.ignored && it.status(today) in setOf(InvoiceStatus.VENCIDO, InvoiceStatus.A_VENCER) }
            .sortedBy { it.date }
    }

    LazyColumn(contentPadding = PaddingValues(16.dp, contentPadding.calculateTopPadding() + 8.dp, 16.dp,
        contentPadding.calculateBottomPadding() + 24.dp), verticalArrangement = Arrangement.spacedBy(14.dp)) {
        item {
            Row(verticalAlignment = Alignment.CenterVertically) {
                Column(Modifier.weight(1f)) {
                    Text("Olá, ${s.userName?.substringBefore(' ') ?: ""}", style = MaterialTheme.typography.headlineSmall, fontWeight = FontWeight.Bold)
                    Text("Seu panorama financeiro", color = MaterialTheme.colorScheme.onSurfaceVariant, style = MaterialTheme.typography.bodyMedium)
                }
                ExportButton { if (a.grandTotal == 0.0 && a.balances.isEmpty()) null else Reports.dashboard(a, tr, s.splitFamily) }
            }
            Spacer(Modifier.height(10.dp))
            MonthSelector(month, { vm.month.value = it })
        }

        // Herói: total do mês
        item {
            Surface(shape = MaterialTheme.shapes.large, color = Color.Transparent) {
                Box(Modifier.fillMaxWidth().background(Brush.linearGradient(listOf(Palette.Indigo, Palette.Violet))).padding(20.dp)) {
                    Column {
                        Text("Total do mês", color = Color.White.copy(alpha = 0.8f), style = MaterialTheme.typography.labelLarge)
                        Text(Money.fmt(a.grandTotal), color = Color.White, style = MaterialTheme.typography.headlineMedium, fontWeight = FontWeight.Bold)
                        if (prevTotal > 0) {
                            val delta = (a.grandTotal - prevTotal) / prevTotal * 100
                            Text((if (delta >= 0) "▲ " else "▼ ") + "%.1f%% vs. mês anterior".format(abs(delta)),
                                color = Color.White.copy(alpha = 0.85f), style = MaterialTheme.typography.bodySmall)
                        }
                        Spacer(Modifier.height(14.dp))
                        Text("${"%.0f".format(a.paidRatio * 100)}% quitado", color = Color.White, style = MaterialTheme.typography.labelMedium)
                        Spacer(Modifier.height(6.dp))
                        SegmentedBar(listOf(a.paid to Color(0xFF6EE7B7), a.upcoming to Color(0xFF93C5FD),
                            a.pending to Color(0xFFFCD34D), a.overdue to Color(0xFFFCA5A5)))
                    }
                }
            }
        }

        item {
            Column(verticalArrangement = Arrangement.spacedBy(10.dp)) {
                Row(horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                    KpiTile("Pago", a.paid, Palette.Paid, Modifier.weight(1f)) { openInvoices("pago") }
                    KpiTile("Pendente", a.pending, Palette.Pending, Modifier.weight(1f)) { openInvoices("pendente") }
                }
                Row(horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                    KpiTile("Vencendo", a.upcoming, Palette.Upcoming, Modifier.weight(1f)) { openInvoices("a-vencer") }
                    KpiTile("Vencido", a.overdue, Palette.Overdue, Modifier.weight(1f)) { openInvoices("vencido") }
                }
            }
        }

        if (upcoming.isNotEmpty()) item {
            AppCard(onClick = { openInvoices("todas") }) {
                SectionTitle("Atenção", action = { TextButton(onClick = { openInvoices("todas") }) { Text("Ver faturas") } })
                upcoming.take(5).forEach { inv ->
                    Row(Modifier.fillMaxWidth().padding(vertical = 6.dp), verticalAlignment = Alignment.CenterVertically) {
                        Column(Modifier.weight(1f)) {
                            Text(inv.vendor, maxLines = 1, overflow = TextOverflow.Ellipsis, fontWeight = FontWeight.Medium)
                            Text(Dates.br(inv.date), style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
                        }
                        Column(horizontalAlignment = Alignment.End) {
                            Text(Money.fmt(inv.amount), fontWeight = FontWeight.SemiBold)
                            val st = inv.status(today)
                            StatusPill(st.label, if (st == InvoiceStatus.VENCIDO) Palette.Overdue else Palette.Upcoming)
                        }
                    }
                }
            }
        }

        if (a.balances.isNotEmpty()) item {
            AppCard {
                SectionTitle("Saldo por pessoa")
                a.balances.forEachIndexed { i, b ->
                    if (i > 0) HorizontalDivider(Modifier.padding(vertical = 8.dp), color = MaterialTheme.colorScheme.outlineVariant)
                    Row(verticalAlignment = Alignment.CenterVertically) {
                        Box(Modifier.size(36.dp).clip(CircleShape).background(Palette.Series[i % Palette.Series.size].copy(alpha = 0.15f)),
                            contentAlignment = Alignment.Center) {
                            Text(b.debtor.take(1), fontWeight = FontWeight.Bold, color = Palette.Series[i % Palette.Series.size])
                        }
                        Spacer(Modifier.width(12.dp))
                        Column(Modifier.weight(1f)) {
                            Text(b.debtor, fontWeight = FontWeight.SemiBold)
                            Text("Entradas ${Money.fmt(b.salary + b.revenue)} · Saídas ${Money.fmt(b.expense + b.invoiceAndCard)}",
                                style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
                        }
                        Text(Money.fmt(b.finalBalance), fontWeight = FontWeight.Bold,
                            color = if (b.finalBalance >= 0) Palette.Paid else Palette.Overdue)
                    }
                }
            }
        }

        item {
            AppCard {
                SectionTitle("Tendência — 6 meses")
                TrendBars(tr, month)
            }
        }

        if (a.byDebtor.any { it.second > 0 }) item {
            AppCard {
                SectionTitle("Por responsável")
                val total = a.byDebtor.sumOf { it.second }
                Row(verticalAlignment = Alignment.CenterVertically) {
                    Donut(a.byDebtor.mapIndexed { i, p -> p.second to Palette.Series[i % Palette.Series.size] },
                        Money.compact(total), "no mês")
                    Spacer(Modifier.width(16.dp))
                    Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                        a.byDebtor.forEachIndexed { i, (name, v) ->
                            Row(verticalAlignment = Alignment.CenterVertically) {
                                Box(Modifier.size(10.dp).clip(CircleShape).background(Palette.Series[i % Palette.Series.size]))
                                Spacer(Modifier.width(8.dp))
                                Column {
                                    Text(name, style = MaterialTheme.typography.bodyMedium, fontWeight = FontWeight.Medium)
                                    Text("${Money.fmt(v)} · ${if (total > 0) "%.0f".format(v / total * 100) else 0}%",
                                        style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
                                }
                            }
                        }
                    }
                }
            }
        }

        if (a.categories.isNotEmpty()) item {
            AppCard {
                SectionTitle("Categorias")
                Text("Cartão (fatura de ${Dates.monthShort(month.minusMonths(1))}) + conta + despesas",
                    style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
                Spacer(Modifier.height(6.dp))
                val max = a.categories.maxOf { maxOf(it.total, it.budget ?: 0.0) }
                a.categories.take(10).forEach { c -> RankBar(c.name, c.total, max, parseColor(c.color), c.budget) }
            }
        }

        item {
            AppCard {
                SectionTitle("Resumo")
                SummaryLine("Faturas de cartão do mês", a.cardsTotal)
                SummaryLine("Receitas do mês", a.revenuesTotal)
                SummaryLine("Total de compromissos", a.grandTotal)
            }
        }
    }
}

@Composable
private fun SummaryLine(label: String, v: Double) {
    Row(Modifier.fillMaxWidth().padding(vertical = 5.dp)) {
        Text(label, modifier = Modifier.weight(1f), color = MaterialTheme.colorScheme.onSurfaceVariant)
        Text(Money.fmt(v), fontWeight = FontWeight.SemiBold)
    }
}

