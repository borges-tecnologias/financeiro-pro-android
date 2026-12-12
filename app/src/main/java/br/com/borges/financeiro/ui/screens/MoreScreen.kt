package br.com.borges.financeiro.ui.screens

import androidx.activity.compose.BackHandler
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.ArrowBack
import androidx.compose.material.icons.automirrored.filled.KeyboardArrowRight
import androidx.compose.material.icons.automirrored.filled.Logout
import androidx.compose.material.icons.filled.AccountBalanceWallet
import androidx.compose.material.icons.filled.AutoAwesome
import androidx.compose.material.icons.filled.Category
import androidx.compose.material.icons.filled.CloudSync
import androidx.compose.material.icons.filled.ErrorOutline
import androidx.compose.material.icons.filled.Fingerprint
import androidx.compose.material.icons.filled.Palette
import androidx.compose.material.icons.filled.Sync
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Button
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.LinearProgressIndicator
import androidx.compose.material3.ListItem
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.Surface
import androidx.compose.material3.Switch
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import br.com.borges.financeiro.BuildConfig
import br.com.borges.financeiro.data.T
import br.com.borges.financeiro.domain.Dates
import br.com.borges.financeiro.sync.SyncStatus
import br.com.borges.financeiro.ui.AppCard
import br.com.borges.financeiro.ui.AppViewModel
import br.com.borges.financeiro.ui.ChoiceField
import br.com.borges.financeiro.ui.EditSheet
import br.com.borges.financeiro.ui.EmptyState
import br.com.borges.financeiro.ui.Field
import br.com.borges.financeiro.ui.MonthSelector
import br.com.borges.financeiro.ui.Palette
import br.com.borges.financeiro.ui.SearchField
import br.com.borges.financeiro.ui.SectionTitle
import br.com.borges.financeiro.ui.parseColor
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale

@Composable
fun MoreScreen(vm: AppViewModel, contentPadding: PaddingValues, page: String?, onPage: (String?) -> Unit, newRequest: Int) {
    BackHandler(enabled = page != null) { onPage(null) }
    when (page) {
        "categories" -> SubPage("Categorias e orçamentos", contentPadding, onPage) { CategoriesPage(vm, it, newRequest) }
        "salaries" -> SubPage("Salários", contentPadding, onPage) { SalariesPage(vm, it, newRequest) }
        "rules" -> SubPage("Regras de categorização", contentPadding, onPage) { RulesPage(vm, it, newRequest) }
        else -> MoreHome(vm, contentPadding, onPage)
    }
}

@Composable
private fun SubPage(title: String, contentPadding: PaddingValues, onPage: (String?) -> Unit, content: @Composable (PaddingValues) -> Unit) {
    Column(Modifier.padding(top = contentPadding.calculateTopPadding())) {
        Row(verticalAlignment = Alignment.CenterVertically, modifier = Modifier.padding(horizontal = 4.dp)) {
            IconButton(onClick = { onPage(null) }) { Icon(Icons.AutoMirrored.Filled.ArrowBack, "Voltar") }
            Text(title, style = MaterialTheme.typography.titleLarge, fontWeight = FontWeight.Bold)
        }
        content(PaddingValues(bottom = contentPadding.calculateBottomPadding()))
    }
}

@Composable
private fun MoreHome(vm: AppViewModel, contentPadding: PaddingValues, onPage: (String?) -> Unit) {
    val s by vm.session.collectAsStateWithLifecycle()
    val status by vm.syncStatus.collectAsStateWithLifecycle()
    val pending by vm.pendingCount.collectAsStateWithLifecycle()
    val attachments by vm.pendingAttachments.collectAsStateWithLifecycle()
    val errors by vm.syncErrors.collectAsStateWithLifecycle()
    var confirmResync by remember { mutableStateOf(false) }
    var confirmLogout by remember { mutableStateOf(false) }
    val fmt = remember { SimpleDateFormat("dd/MM/yyyy 'às' HH:mm", Locale.forLanguageTag("pt-BR")) }

    ListScreen(contentPadding, header = {
        Text("Mais", style = MaterialTheme.typography.headlineSmall, fontWeight = FontWeight.Bold)
        AppCard {
            Row(verticalAlignment = Alignment.CenterVertically) {
                Icon(Icons.Default.CloudSync, null, tint = MaterialTheme.colorScheme.primary)
                Spacer(Modifier.width(10.dp))
                Column(Modifier.weight(1f)) {
                    Text("Sincronização", fontWeight = FontWeight.SemiBold)
                    Text(when (val st = status) {
                        is SyncStatus.Running -> st.step
                        is SyncStatus.Offline -> "Offline — alterações ficam guardadas no aparelho"
                        is SyncStatus.Failed -> "Falhou: ${st.message}"
                        else -> if (s.lastSync > 0) "Última: ${fmt.format(Date(s.lastSync))}" else "Ainda não sincronizado"
                    }, style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
                }
            }
            if (status is SyncStatus.Running) LinearProgressIndicator(Modifier.fillMaxWidth().padding(top = 10.dp))
            Spacer(Modifier.size(10.dp))
            Text("$pending alteração(ões) e ${attachments.size} anexo(s) aguardando envio",
                style = MaterialTheme.typography.bodySmall,
                color = if (pending + attachments.size > 0) Palette.Pending else MaterialTheme.colorScheme.onSurfaceVariant)
            Text("Servidor: ${s.server}", style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
            val offline = remember(status) { vm.offlineFilesSummary() }
            Text("Anexos disponíveis offline: $offline", style = MaterialTheme.typography.bodySmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant)
            Row(horizontalArrangement = Arrangement.spacedBy(10.dp), modifier = Modifier.padding(top = 12.dp)) {
                Button(onClick = { vm.syncNow() }, enabled = status !is SyncStatus.Running, modifier = Modifier.weight(1f)) {
                    Icon(Icons.Default.Sync, null, Modifier.size(18.dp)); Spacer(Modifier.width(6.dp)); Text("Sincronizar")
                }
                OutlinedButton(onClick = { confirmResync = true }, enabled = status !is SyncStatus.Running, modifier = Modifier.weight(1f)) {
                    Icon(Icons.Default.CloudSync, null, Modifier.size(18.dp)); Spacer(Modifier.width(6.dp)); Text("Forçar sync")
                }
            }
        }
        if (errors.isNotEmpty()) AppCard {
            SectionTitle("Avisos da sincronização", action = { TextButton(onClick = { vm.clearErrors() }) { Text("Limpar") } })
            errors.take(8).forEach { e ->
                Row(Modifier.padding(vertical = 4.dp)) {
                    Icon(Icons.Default.ErrorOutline, null, tint = Palette.Overdue, modifier = Modifier.size(18.dp))
                    Spacer(Modifier.width(8.dp))
                    Text("${tableLabel(e.tbl)}: ${e.message}", style = MaterialTheme.typography.bodySmall)
                }
            }
        }
        AppCard {
            NavRow(Icons.Default.Category, "Categorias e orçamentos", "Cores, limites mensais por categoria") { onPage("categories") }
            HorizontalDivider(color = MaterialTheme.colorScheme.outlineVariant)
            NavRow(Icons.Default.AccountBalanceWallet, "Salários", "Base do saldo por pessoa") { onPage("salaries") }
            HorizontalDivider(color = MaterialTheme.colorScheme.outlineVariant)
            NavRow(Icons.Default.AutoAwesome, "Regras de categorização", "Palavras-chave que sugerem a categoria") { onPage("rules") }
        }
        AppCard {
            SectionTitle("Preferências")
            Row(verticalAlignment = Alignment.CenterVertically) {
                Icon(Icons.Default.Fingerprint, null); Spacer(Modifier.width(12.dp))
                Column(Modifier.weight(1f)) {
                    Text("Bloqueio com biometria"); Text("Pede digital/rosto ao abrir o app", style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant)
                }
                Switch(s.biometricLock, { vm.setBiometric(it) })
            }
            Spacer(Modifier.size(12.dp))
            Row(verticalAlignment = Alignment.CenterVertically) {
                Icon(Icons.Default.Palette, null); Spacer(Modifier.width(12.dp))
                Box(Modifier.weight(1f)) {
                    ChoiceField("Tema", listOf("system" to "Automático", "light" to "Claro", "dark" to "Escuro", "dynamic" to "Cores do sistema (Android 12+)"),
                        s.theme) { it?.let(vm::setTheme) }
                }
            }
        }
        AppCard {
            ListItem(
                headlineContent = { Text(s.userName ?: "Conta") },
                supportingContent = { Text("Financeiro Pro ${BuildConfig.VERSION_NAME}") },
                trailingContent = { TextButton(onClick = { confirmLogout = true }) {
                    Icon(Icons.AutoMirrored.Filled.Logout, null, Modifier.size(18.dp)); Spacer(Modifier.width(6.dp)); Text("Sair") } },
            )
        }
    }) {}

    if (confirmResync) AlertDialog(
        onDismissRequest = { confirmResync = false },
        title = { Text("Forçar sincronização completa?") },
        text = { Text("Envia suas alterações pendentes e baixa novamente todos os dados do servidor. Use após restaurar um backup no sistema web.") },
        confirmButton = { TextButton(onClick = { confirmResync = false; vm.syncNow(full = true) }) { Text("Forçar sync") } },
        dismissButton = { TextButton(onClick = { confirmResync = false }) { Text("Cancelar") } },
    )
    if (confirmLogout) AlertDialog(
        onDismissRequest = { confirmLogout = false },
        title = { Text("Sair da conta?") },
        text = { Text(if (pending + attachments.size > 0)
            "Atenção: há ${pending + attachments.size} alteração(ões) ainda não enviadas que serão PERDIDAS. Sincronize antes de sair."
            else "Os dados deste aparelho serão apagados. Tudo continua no servidor.") },
        confirmButton = { TextButton(onClick = { confirmLogout = false; vm.logout() }) { Text("Sair", color = Palette.Overdue) } },
        dismissButton = { TextButton(onClick = { confirmLogout = false }) { Text("Cancelar") } },
    )
}

fun tableLabel(t: String) = when (t) {
    T.INVOICES -> "Fatura"; T.CARD_TX -> "Cartão"; T.ACCOUNT -> "Conta"; T.REVENUES -> "Receita"; T.EXPENSES -> "Despesa"
    T.LOANS -> "Empréstimo"; T.CATEGORIES -> "Categoria"; T.CARDS -> "Cartão"; T.SALARIES -> "Salário"
    T.BUDGETS -> "Orçamento"; T.RULES -> "Regra"; else -> t
}

@Composable
private fun NavRow(icon: androidx.compose.ui.graphics.vector.ImageVector, title: String, sub: String, onClick: () -> Unit) {
    Surface(onClick = onClick, color = MaterialTheme.colorScheme.surface) {
        Row(Modifier.fillMaxWidth().padding(vertical = 12.dp), verticalAlignment = Alignment.CenterVertically) {
            Icon(icon, null, tint = MaterialTheme.colorScheme.primary); Spacer(Modifier.width(14.dp))
            Column(Modifier.weight(1f)) {
                Text(title, fontWeight = FontWeight.Medium)
                Text(sub, style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
            }
            Icon(Icons.AutoMirrored.Filled.KeyboardArrowRight, null)
        }
    }
}

private val COLOR_CHOICES = listOf(
    "#4F46E5" to "Índigo", "#0891B2" to "Ciano", "#059669" to "Verde", "#D97706" to "Âmbar", "#DC2626" to "Vermelho",
    "#DB2777" to "Rosa", "#7C3AED" to "Violeta", "#65A30D" to "Lima", "#EA580C" to "Laranja", "#64748B" to "Cinza",
)

@Composable
private fun CategoriesPage(vm: AppViewModel, pad: PaddingValues, newRequest: Int) {
    val data by vm.data.collectAsStateWithLifecycle()
    var editing by remember { mutableStateOf<Editing?>(null) }
    var lastNew by rememberSaveable { mutableStateOf(newRequest) }
    if (newRequest != lastNew) { lastNew = newRequest; editing = Editing(null) }
    val budgets = remember(data) { data.ledger.budgets.filter { it.categoryUuid != null && it.amount > 0 }.associateBy { it.categoryUuid!! } }

    ListScreen(pad, header = {
        Text("Toque para editar nome, cor e orçamento mensal.", style = MaterialTheme.typography.bodySmall,
            color = MaterialTheme.colorScheme.onSurfaceVariant)
    }) {
        if (data.ledger.categories.isEmpty()) item { EmptyState("Nenhuma categoria") }
        items(data.ledger.categories, key = { it.uuid }) { c ->
            val b = budgets[c.uuid]
            EntryRow(c.name, if (b != null) "Orçamento mensal" else "Sem orçamento", b?.amount ?: 0.0, null, false,
                { editing = Editing(c.uuid) },
                leading = { Box(Modifier.size(14.dp).clip(CircleShape).background(parseColor(c.color))) })
        }
    }
    editing?.let { ed ->
        val c = ed.uuid?.let { u -> data.ledger.categories.firstOrNull { it.uuid == u } }
        val b = c?.let { budgets[it.uuid] }
        val colorOpts = COLOR_CHOICES.map { it.first as String? to it.second }.let { opts ->
            if (c != null && opts.none { it.first.equals(c.color, true) }) opts + (c.color to "Atual (${c.color})") else opts
        }
        EditSheet(
            if (c == null) "Nova categoria" else "Editar categoria",
            listOf(Field.Text("name", "Nome", true), Field.Choice("color", "Cor", colorOpts, true),
                Field.MoneyF("budget", "Orçamento mensal (opcional)", required = false)),
            mapOf("name" to c?.name, "color" to (c?.color ?: "#4F46E5"), "budget" to b?.amount),
            c == null, { editing = null },
            { v ->
                val cat = v.filterKeys { it != "budget" }
                if (c == null || cat.isNotEmpty()) vm.save(T.CATEGORIES, c?.uuid, cat, done = null)
                if ("budget" in v) {
                    val amount = v["budget"] as? Double
                    if (amount == null || amount <= 0) b?.let { vm.delete(T.BUDGETS, it.uuid) }
                    else if (c != null) vm.save(T.BUDGETS, b?.uuid, mapOf("category_uuid" to c.uuid, "amount" to amount))
                    else vm.toast("Salve a categoria e depois defina o orçamento")
                }
                vm.toast("Salvo")
            },
            c?.let { { vm.delete(T.CATEGORIES, it.uuid) } },
        )
    }
}

@Composable
private fun SalariesPage(vm: AppViewModel, pad: PaddingValues, newRequest: Int) {
    val data by vm.data.collectAsStateWithLifecycle()
    val month by vm.month.collectAsStateWithLifecycle()
    val s by vm.session.collectAsStateWithLifecycle()
    var editing by remember { mutableStateOf<Editing?>(null) }
    var lastNew by rememberSaveable { mutableStateOf(newRequest) }
    if (newRequest != lastNew) { lastNew = newRequest; editing = Editing(null) }
    val list = remember(data, month) { data.salaries.filter { it.year == month.year && it.month == month.monthValue }.sortedBy { it.debtor } }

    ListScreen(pad, header = { MonthSelector(month, { vm.month.value = it }) }) {
        if (list.isEmpty()) item { EmptyState("Nenhum salário em ${Dates.monthName(month)}") }
        items(list, key = { it.uuid }) { x ->
            EntryRow(x.debtor, Dates.monthName(month), x.amount, null, x.pending, { editing = Editing(x.uuid) }, amountColor = Palette.Paid)
        }
    }
    editing?.let { ed ->
        val x = ed.uuid?.let { u -> data.salaries.firstOrNull { it.uuid == u } }
        EditSheet(
            if (x == null) "Novo salário" else "Editar salário",
            listOf(Field.Choice("debtor_name", "Pessoa", s.debtors.map { it to it }, true), Field.MoneyF("salary_amount", "Valor"),
                Field.IntF("salary_month", "Mês", true, 1..12), Field.IntF("salary_year", "Ano", true)),
            mapOf("debtor_name" to x?.debtor, "salary_amount" to x?.amount, "salary_month" to (x?.month ?: month.monthValue),
                "salary_year" to (x?.year ?: month.year)),
            x == null, { editing = null }, { vm.save(T.SALARIES, x?.uuid, it) }, x?.let { { vm.delete(T.SALARIES, it.uuid) } },
        )
    }
}

@Composable
private fun RulesPage(vm: AppViewModel, pad: PaddingValues, newRequest: Int) {
    val data by vm.data.collectAsStateWithLifecycle()
    var q by rememberSaveable { mutableStateOf("") }
    var editing by remember { mutableStateOf<Editing?>(null) }
    var lastNew by rememberSaveable { mutableStateOf(newRequest) }
    if (newRequest != lastNew) { lastNew = newRequest; editing = Editing(null) }
    val list = remember(data, q) {
        data.rules.filter { matches(q, it.keyword, it.categoryUuid?.let { u -> data.categoriesByUuid[u]?.name }) }.sortedBy { it.keyword.lowercase() }
    }
    ListScreen(pad, header = {
        Text("Ao digitar um estabelecimento que contém a palavra-chave, a categoria é sugerida automaticamente.",
            style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
        SearchField(q, { q = it })
    }) {
        if (list.isEmpty()) item { EmptyState("Nenhuma regra") }
        items(list, key = { it.uuid }) { r ->
            val c = r.categoryUuid?.let { data.categoriesByUuid[it] }
            Surface(onClick = { editing = Editing(r.uuid) }, shape = MaterialTheme.shapes.medium, color = MaterialTheme.colorScheme.surface) {
                Row(Modifier.fillMaxWidth().padding(14.dp), verticalAlignment = Alignment.CenterVertically) {
                    Text("“${r.keyword}”", fontWeight = FontWeight.SemiBold, modifier = Modifier.weight(1f))
                    Box(Modifier.size(10.dp).clip(CircleShape).background(parseColor(c?.color, Palette.Neutral)))
                    Spacer(Modifier.width(6.dp))
                    Text(c?.name ?: "—", style = MaterialTheme.typography.bodyMedium)
                }
            }
        }
    }
    editing?.let { ed ->
        val r = ed.uuid?.let { u -> data.rules.firstOrNull { it.uuid == u } }
        EditSheet(
            if (r == null) "Nova regra" else "Editar regra",
            listOf(Field.Text("keyword", "Palavra-chave", true),
                Field.Choice("category_uuid", "Categoria", data.ledger.categories.map { it.uuid to it.name }, true)),
            mapOf("keyword" to r?.keyword, "category_uuid" to r?.categoryUuid),
            r == null, { editing = null }, { vm.save(T.RULES, r?.uuid, it) }, r?.let { { vm.delete(T.RULES, it.uuid) } },
        )
    }
}

