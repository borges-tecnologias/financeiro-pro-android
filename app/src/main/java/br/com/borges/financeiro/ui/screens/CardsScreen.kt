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
import androidx.compose.foundation.lazy.LazyRow
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Add
import androidx.compose.material.icons.filled.CreditCard
import androidx.compose.material.icons.filled.Edit
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import br.com.borges.financeiro.data.T
import br.com.borges.financeiro.domain.Dates
import br.com.borges.financeiro.domain.Money
import br.com.borges.financeiro.ui.AppCard
import br.com.borges.financeiro.ui.AppViewModel
import br.com.borges.financeiro.export.Reports
import br.com.borges.financeiro.ui.EditSheet
import br.com.borges.financeiro.ui.EmptyState
import br.com.borges.financeiro.ui.Field
import br.com.borges.financeiro.ui.MonthSelector
import br.com.borges.financeiro.ui.Palette
import br.com.borges.financeiro.ui.RankBar
import br.com.borges.financeiro.ui.SearchField
import br.com.borges.financeiro.ui.SectionTitle
import br.com.borges.financeiro.ui.parseColor
import java.time.LocalDate

@Composable
fun CardsScreen(vm: AppViewModel, contentPadding: PaddingValues, newRequest: Int) {
    val data by vm.data.collectAsStateWithLifecycle()
    val month by vm.month.collectAsStateWithLifecycle()
    val s by vm.session.collectAsStateWithLifecycle()
    var cardSel by rememberSaveable { mutableStateOf<String?>(null) } // null = todos
    var q by rememberSaveable { mutableStateOf("") }
    var editing by remember { mutableStateOf<Editing?>(null) }
    var editingCard by remember { mutableStateOf<Editing?>(null) }
    var installments by remember { mutableIntStateOf(1) }
    var lastNew by rememberSaveable { mutableStateOf(newRequest) }
    if (newRequest != lastNew) { lastNew = newRequest; installments = 1; editing = Editing(null) }

    val statement = remember(data, month) {
        data.ledger.cards.filter { it.statementYear == month.year && it.statementMonth == month.monthValue }
    }
    val shown = remember(statement, cardSel, q) {
        statement.filter { cardSel == null || it.cardUuid == cardSel }
            .filter { matches(q, it.establishment, it.description, it.devedor, it.details) }
            .sortedByDescending { it.date }
    }

    ListScreen(contentPadding, header = {
        Row(verticalAlignment = Alignment.CenterVertically) {
            Text("Fatura de", style = MaterialTheme.typography.labelLarge, color = MaterialTheme.colorScheme.onSurfaceVariant)
            Spacer(Modifier.width(8.dp))
            MonthSelector(month, { vm.month.value = it })
            Spacer(Modifier.weight(1f))
            ExportButton {
                if (shown.isEmpty()) null else Reports.cards(month,
                    cardSel?.let { data.cardsByUuid[it]?.label } ?: "Todos os Cartões", shown,
                    { u -> u?.let { data.cardsByUuid[it]?.label } ?: "Diversos" },
                    { u -> u?.let { data.categoriesByUuid[it]?.name } ?: "Sem Categoria" })
            }
        }
        LazyRow(horizontalArrangement = Arrangement.spacedBy(10.dp)) {
            item { CardChip("Todos os cartões", statement.sumOf { it.amount }, cardSel == null, 0) { cardSel = null } }
            items(data.cards.size) { i ->
                val c = data.cards[i]
                CardChip(c.label, statement.filter { it.cardUuid == c.uuid }.sumOf { it.amount }, cardSel == c.uuid, i + 1,
                    onEdit = { editingCard = Editing(c.uuid) }) { cardSel = c.uuid }
            }
            item {
                Surface(onClick = { editingCard = Editing(null) }, shape = MaterialTheme.shapes.large,
                    color = MaterialTheme.colorScheme.surfaceContainerHigh, modifier = Modifier.size(120.dp, 110.dp)) {
                    Column(Modifier.padding(12.dp), verticalArrangement = Arrangement.Center, horizontalAlignment = Alignment.CenterHorizontally) {
                        Icon(Icons.Default.Add, null); Text("Novo cartão", style = MaterialTheme.typography.labelMedium)
                    }
                }
            }
        }
        if (shown.isNotEmpty()) {
            val byDebtor = shown.groupBy { it.devedor ?: "Sem responsável" }.mapValues { e -> e.value.sumOf { it.amount } }.toList().sortedByDescending { it.second }
            val byCat = shown.groupBy { it.categoryUuid }.mapValues { e -> e.value.sumOf { it.amount } }.toList().sortedByDescending { it.second }
            AppCard {
                SectionTitle("Resumo da fatura")
                byDebtor.forEachIndexed { i, (d, v) -> RankBar(d, v, byDebtor.first().second, Palette.Series[i % Palette.Series.size]) }
                if (byCat.size > 1) {
                    HorizontalDivider(Modifier.padding(vertical = 8.dp))
                    byCat.take(6).forEach { (u, v) ->
                        val c = u?.let { data.categoriesByUuid[it] }
                        RankBar(c?.name ?: "Sem categoria", v, byCat.first().second, parseColor(c?.color, Palette.Neutral))
                    }
                }
            }
        }
        SearchField(q, { q = it }, "Buscar compra")
    }) {
        if (shown.isEmpty()) item {
            EmptyState("Nenhuma compra na fatura de ${Dates.monthName(month)}")
            val latest = data.ledger.cards.filter { cardSel == null || it.cardUuid == cardSel }
                .maxOfOrNull { java.time.YearMonth.of(it.statementYear, it.statementMonth.coerceIn(1, 12)) }
            if (latest != null && latest != month) Box(Modifier.fillMaxWidth(), contentAlignment = Alignment.Center) {
                TextButton(onClick = { vm.month.value = latest }) { Text("Ir para a última fatura com compras (${Dates.monthName(latest)})") }
            }
        }
        items(shown, key = { it.uuid }) { t ->
            val cat = t.categoryUuid?.let { data.categoriesByUuid[it] }
            EntryRow(
                title = t.establishment,
                subtitle = listOfNotNull(Dates.br(t.date), t.devedor, cat?.name, t.details,
                    if (cardSel == null) t.cardUuid?.let { data.cardsByUuid[it]?.bankName } else null).joinToString(" · "),
                amount = t.amount, status = null, pending = t.pending,
                amountColor = if (t.amount < 0) Palette.Paid else Color.Unspecified,
                onClick = { editing = Editing(t.uuid) },
                leading = { Box(Modifier.size(10.dp).clip(CircleShape).background(parseColor(cat?.color, Palette.Neutral))) },
            )
        }
    }

    editing?.let { ed ->
        val t = ed.uuid?.let { u -> data.ledger.cards.firstOrNull { it.uuid == u } }
        val isNew = t == null
        EditSheet(
            title = if (isNew) "Nova compra no cartão" else "Editar compra",
            fields = listOf(
                Field.Choice("card_uuid", "Cartão", data.cards.map { it.uuid to it.label }, required = true),
                Field.Text("establishment", "Estabelecimento", required = true),
                Field.MoneyF("amount", if (isNew) "Valor total" else "Valor"),
                Field.DateF("transaction_date", "Data da compra"),
                Field.IntF("statement_month", "Mês da fatura", required = true, range = 1..12),
                Field.IntF("statement_year", "Ano da fatura", required = true),
                Field.Choice("devedor", "Responsável", debtorOptions(s)),
                Field.Choice("category_uuid", "Categoria", categoryOptions(data)),
                Field.Text("description", "Descrição"),
            ) + if (isNew) emptyList() else listOf(Field.Text("details", "Detalhes")),
            initial = if (t == null) mapOf("card_uuid" to (cardSel ?: data.cards.firstOrNull()?.uuid), "transaction_date" to LocalDate.now(),
                "statement_month" to month.monthValue, "statement_year" to month.year)
            else mapOf("card_uuid" to t.cardUuid, "establishment" to t.establishment, "amount" to t.amount, "transaction_date" to t.date,
                "statement_month" to t.statementMonth, "statement_year" to t.statementYear, "devedor" to t.devedor,
                "category_uuid" to t.categoryUuid, "description" to t.description, "details" to t.details),
            isNew = isNew,
            onDismiss = { editing = null },
            onSave = { v ->
                val m = (v["statement_month"] as? Int)?.coerceIn(1, 12)
                val out = if (m != null) v + ("statement_month" to m) else v
                if (isNew) vm.saveCardPurchase(out, installments) else vm.save(T.CARD_TX, t!!.uuid, out)
            },
            onDelete = t?.let { { vm.delete(T.CARD_TX, it.uuid) } },
            onChange = categorySuggester(data),
            extra = if (isNew) { _ ->
                Text("Parcelas", style = MaterialTheme.typography.titleSmall, fontWeight = FontWeight.SemiBold)
                Row(verticalAlignment = Alignment.CenterVertically) {
                    TextButton(onClick = { if (installments > 1) installments-- }) { Text("−", style = MaterialTheme.typography.titleLarge) }
                    Text(if (installments == 1) "À vista" else "${installments}x", fontWeight = FontWeight.Bold,
                        modifier = Modifier.width(72.dp), textAlign = androidx.compose.ui.text.style.TextAlign.Center)
                    TextButton(onClick = { if (installments < 48) installments++ }) { Text("+", style = MaterialTheme.typography.titleLarge) }
                    Spacer(Modifier.weight(1f))
                    if (installments > 1) Text("uma por fatura, a partir do mês informado", style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant, modifier = Modifier.width(150.dp))
                }
            } else null,
        )
    }

    editingCard?.let { ed ->
        val c = ed.uuid?.let { u -> data.cards.firstOrNull { it.uuid == u } }
        EditSheet(
            title = if (c == null) "Novo cartão" else "Editar cartão",
            fields = listOf(Field.Text("bank_name", "Banco / emissor", required = true), Field.Text("card_brand", "Bandeira / apelido")),
            initial = c?.let { mapOf("bank_name" to it.bankName, "card_brand" to it.brand) } ?: emptyMap(),
            isNew = c == null,
            onDismiss = { editingCard = null },
            onSave = { vm.save(T.CARDS, c?.uuid, it) },
            onDelete = c?.let { { vm.delete(T.CARDS, it.uuid); if (cardSel == it.uuid) cardSel = null } },
        )
    }
}

private val cardGradients = listOf(
    listOf(Color(0xFF334155), Color(0xFF0F172A)), listOf(Color(0xFF4F46E5), Color(0xFF7C3AED)),
    listOf(Color(0xFF0891B2), Color(0xFF0E7490)), listOf(Color(0xFFDB2777), Color(0xFF9D174D)),
    listOf(Color(0xFF059669), Color(0xFF065F46)), listOf(Color(0xFFEA580C), Color(0xFF9A3412)),
)

@Composable
private fun CardChip(label: String, total: Double, selected: Boolean, idx: Int, onEdit: (() -> Unit)? = null, onClick: () -> Unit) {
    Surface(onClick = onClick, shape = MaterialTheme.shapes.large, color = Color.Transparent,
        modifier = Modifier.size(190.dp, 110.dp)) {
        Box(Modifier.background(Brush.linearGradient(cardGradients[idx % cardGradients.size]))
            .then(if (selected) Modifier else Modifier.background(Color.Black.copy(alpha = 0.25f))).padding(14.dp)) {
            Column {
                Row(verticalAlignment = Alignment.CenterVertically) {
                    Icon(Icons.Default.CreditCard, null, tint = Color.White.copy(alpha = 0.9f), modifier = Modifier.size(18.dp))
                    Spacer(Modifier.weight(1f))
                    if (onEdit != null) IconButton(onClick = onEdit, modifier = Modifier.size(24.dp)) {
                        Icon(Icons.Default.Edit, "Editar cartão", tint = Color.White.copy(alpha = 0.8f), modifier = Modifier.size(16.dp))
                    }
                }
                Spacer(Modifier.weight(1f))
                Text(label, color = Color.White.copy(alpha = 0.85f), style = MaterialTheme.typography.labelMedium, maxLines = 1)
                Text(Money.fmt(total), color = Color.White, style = MaterialTheme.typography.titleMedium, fontWeight = FontWeight.Bold)
            }
        }
    }
}

