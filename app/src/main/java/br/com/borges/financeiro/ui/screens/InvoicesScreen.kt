package br.com.borges.financeiro.ui.screens

import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import br.com.borges.financeiro.export.Reports
import androidx.compose.foundation.lazy.items
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.CheckCircle
import androidx.compose.material.icons.filled.Paid
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import br.com.borges.financeiro.data.Invoice
import br.com.borges.financeiro.data.InvoiceStatus
import br.com.borges.financeiro.data.T
import br.com.borges.financeiro.domain.Dates
import br.com.borges.financeiro.ui.AppViewModel
import br.com.borges.financeiro.ui.ChipRow
import br.com.borges.financeiro.ui.EditSheet
import br.com.borges.financeiro.ui.EmptyState
import br.com.borges.financeiro.ui.Field
import br.com.borges.financeiro.ui.MonthSelector
import br.com.borges.financeiro.ui.Palette
import br.com.borges.financeiro.ui.SearchField
import androidx.compose.ui.graphics.Color
import java.time.LocalDate
import java.time.YearMonth

fun statusColor(s: InvoiceStatus): Color = when (s) {
    InvoiceStatus.PAGO -> Palette.Paid; InvoiceStatus.PENDENTE -> Palette.Pending
    InvoiceStatus.A_VENCER -> Palette.Upcoming; InvoiceStatus.VENCIDO -> Palette.Overdue
}

/** Estado do editor: null = fechado; uuid null = novo. */
data class Editing(val uuid: String?)

@Composable
fun InvoicesScreen(vm: AppViewModel, contentPadding: PaddingValues, newRequest: Int) {
    val data by vm.data.collectAsStateWithLifecycle()
    val month by vm.month.collectAsStateWithLifecycle()
    val s by vm.session.collectAsStateWithLifecycle()
    var q by rememberSaveable { mutableStateOf("") }
    val filter by vm.invoiceFilter.collectAsStateWithLifecycle()
    var editing by remember { mutableStateOf<Editing?>(null) }
    var lastNew by rememberSaveable { mutableStateOf(newRequest) }
    if (newRequest != lastNew) { lastNew = newRequest; editing = Editing(null) }

    val today = LocalDate.now()
    val list = remember(data, month, q, filter) {
        data.ledger.invoices.filter { YearMonth.from(it.date) == month }
            .filter { matches(q, it.vendor, it.devedor) }
            .filter { filter == "todas" || it.status(today).key == filter }
            .sortedWith(compareBy<Invoice> { it.status(today) == InvoiceStatus.PAGO }.thenBy { it.date })
    }
    val monthAll = remember(data, month) { data.ledger.invoices.filter { YearMonth.from(it.date) == month && !it.ignored } }

    ListScreen(contentPadding, header = {
        Row(verticalAlignment = Alignment.CenterVertically) {
            Box(Modifier.weight(1f)) { MonthSelector(month, { vm.month.value = it }) }
            ExportButton {
                if (list.isEmpty()) null else Reports.invoices(month, list, buildList {
                    if (filter != "todas") add("Situação: ${InvoiceStatus.of(filter).label}")
                    if (q.isNotBlank()) add("Busca: \"$q\"")
                }.joinToString("   •   ").ifEmpty { null })
            }
        }
        TotalsStrip(
            Triple("Pago", monthAll.filter { it.status(today) == InvoiceStatus.PAGO }.sumOf { it.amount }, Palette.Paid),
            Triple("Em aberto", monthAll.filter { it.status(today) != InvoiceStatus.PAGO }.sumOf { it.amount }, Palette.Pending),
            Triple("Total", monthAll.sumOf { it.amount }, Palette.Indigo),
        )
        SearchField(q, { q = it }, "Buscar fornecedor ou responsável")
        ChipRow(listOf("todas", "pendente", "a-vencer", "vencido", "pago"), filter,
            { if (it == "todas") "Todas" else InvoiceStatus.of(it).label }) { vm.invoiceFilter.value = it }
    }) {
        if (list.isEmpty()) item { EmptyState(if (filter == "todas") "Nenhuma fatura em ${Dates.monthName(month)}" else "Nenhuma fatura \"${InvoiceStatus.of(filter).label}\" em ${Dates.monthName(month)}") }
        items(list, key = { it.uuid }) { inv ->
            val st = inv.status(today)
            EntryRow(
                title = inv.vendor,
                subtitle = "Vence ${Dates.br(inv.date)}" + (inv.devedor?.let { " · $it" } ?: "") +
                    (if (inv.receiptPath != null) " · comprovante ✓" else ""),
                amount = inv.amount, status = st.label to statusColor(st), pending = inv.pending,
                onClick = { editing = Editing(inv.uuid) },
                leading = {
                    if (st != InvoiceStatus.PAGO) IconButton(onClick = {
                        vm.save(T.INVOICES, inv.uuid, mapOf("status" to "pago", "status_manual" to true,
                            "payment_date" to LocalDate.now()), "Fatura marcada como paga")
                    }) { Icon(Icons.Default.Paid, "Marcar como paga", tint = Palette.Paid) }
                    else Icon(Icons.Default.CheckCircle, null, tint = Palette.Paid)
                },
            )
        }
    }

    editing?.let { ed ->
        val inv = ed.uuid?.let { u -> data.ledger.invoices.firstOrNull { it.uuid == u } }
        EditSheet(
            title = if (inv == null) "Nova fatura" else "Editar fatura",
            fields = listOf(
                Field.Text("vendor", "Fornecedor", required = true),
                Field.MoneyF("amount", "Valor"),
                Field.DateF("invoice_date", "Vencimento"),
                Field.Choice("status", "Situação", InvoiceStatus.entries.map { it.key to it.label }, required = true),
                Field.Bool("status_manual", "Situação fixa (não recalcular pela data)"),
                Field.DateF("payment_date", "Data de pagamento", required = false),
                Field.Choice("devedor", "Responsável", debtorOptions(s)),
            ),
            initial = if (inv == null) mapOf("status" to "pendente", "invoice_date" to month.atDay(minOf(10, month.lengthOfMonth())),
                "status_manual" to false)
            else mapOf("vendor" to inv.vendor, "amount" to inv.amount, "invoice_date" to inv.date, "status" to inv.rawStatus.key,
                "status_manual" to inv.statusManual, "payment_date" to inv.paymentDate, "devedor" to inv.devedor),
            isNew = inv == null,
            onDismiss = { editing = null },
            onSave = { v ->
                val out = v.toMutableMap()
                // Igual ao web: mudar a situação manualmente fixa o status
                if (inv != null && "status" in v) out["status_manual"] = true
                if (v["status"] == "pago" && (inv?.paymentDate == null) && v["payment_date"] == null) out["payment_date"] = LocalDate.now()
                vm.save(T.INVOICES, inv?.uuid, out)
            },
            onDelete = inv?.let { { vm.delete(T.INVOICES, it.uuid) } },
            extra = {
                HorizontalDivider()
                AttachmentBlock(vm, T.INVOICES, inv?.uuid, listOf(
                    Triple("file", "Fatura / nota", inv?.filePath),
                    Triple("boleto", "Boleto", inv?.boletoPath),
                    Triple("receipt", "Comprovante", inv?.receiptPath),
                ))
            },
        )
    }
}
