package br.com.borges.financeiro.ui.screens

import android.content.ActivityNotFoundException
import android.content.Context
import android.content.Intent
import android.net.Uri
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.LazyListScope
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.AttachFile
import androidx.compose.material.icons.filled.CameraAlt
import androidx.compose.material.icons.filled.CloudUpload
import androidx.compose.material.icons.filled.Description
import androidx.compose.material.icons.filled.Image
import androidx.compose.material3.AssistChip
import androidx.compose.material3.AssistChipDefaults
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.core.content.FileProvider
import br.com.borges.financeiro.data.SessionState
import br.com.borges.financeiro.domain.Dates
import br.com.borges.financeiro.domain.Money
import br.com.borges.financeiro.domain.normalize
import br.com.borges.financeiro.ui.AppData
import br.com.borges.financeiro.ui.AppViewModel
import br.com.borges.financeiro.ui.PendingBadge
import br.com.borges.financeiro.ui.StatusPill
import java.io.File
import java.time.LocalDate
import kotlinx.coroutines.launch
import androidx.compose.material.icons.filled.Download
import androidx.compose.material.icons.filled.PictureAsPdf
import androidx.compose.material.icons.filled.TableChart

fun debtorOptions(s: SessionState, allowNone: Boolean = true): List<Pair<String?, String>> =
    (if (allowNone) listOf<Pair<String?, String>>(null to "—") else emptyList()) +
        s.debtors.map { it to it } + ("Ignorar" to "Ignorar (fora da análise)")

fun categoryOptions(d: AppData): List<Pair<String?, String>> =
    listOf<Pair<String?, String>>(null to "Sem categoria") + d.ledger.categories.map { it.uuid to it.name }

fun matches(q: String, vararg fields: String?): Boolean {
    if (q.isBlank()) return true
    val n = normalize(q)
    return fields.any { it != null && normalize(it).contains(n) }
}

/** Sugere categoria quando o estabelecimento muda e o usuário ainda não escolheu. */
fun categorySuggester(d: AppData, establishmentKey: String = "establishment") =
    { key: String, v: Map<String, Any?> ->
        if (key == establishmentKey && v["category_uuid"] == null) {
            val g = d.guesser.guess(v[establishmentKey] as? String ?: "")
            if (g != null) mapOf("category_uuid" to g, "_hint" to "Categoria sugerida: ${d.categoriesByUuid[g]?.name}") else emptyMap()
        } else emptyMap()
    }

/** Linha padrão de lista: título, subtítulo, valor e status. */
@Composable
fun EntryRow(
    title: String, subtitle: String, amount: Double, status: Pair<String, Color>?, pending: Boolean,
    onClick: () -> Unit, amountColor: Color = Color.Unspecified, leading: (@Composable () -> Unit)? = null,
    trailingExtra: (@Composable () -> Unit)? = null,
) {
    Surface(onClick = onClick, color = MaterialTheme.colorScheme.surface, shape = MaterialTheme.shapes.medium,
        modifier = Modifier.fillMaxWidth()) {
        Row(Modifier.padding(horizontal = 14.dp, vertical = 12.dp), verticalAlignment = Alignment.CenterVertically) {
            leading?.let { it(); Spacer(Modifier.width(12.dp)) }
            Column(Modifier.weight(1f)) {
                Row(verticalAlignment = Alignment.CenterVertically) {
                    Text(title, fontWeight = FontWeight.SemiBold, maxLines = 1, overflow = TextOverflow.Ellipsis,
                        modifier = Modifier.weight(1f, fill = false))
                    Spacer(Modifier.width(6.dp)); PendingBadge(pending)
                }
                Text(subtitle, style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant,
                    maxLines = 1, overflow = TextOverflow.Ellipsis)
            }
            Spacer(Modifier.width(8.dp))
            Column(horizontalAlignment = Alignment.End) {
                Text(Money.fmt(amount), fontWeight = FontWeight.Bold, color = amountColor)
                status?.let { Spacer(Modifier.height(3.dp)); StatusPill(it.first, it.second) }
                trailingExtra?.invoke()
            }
        }
    }
}

/** Estrutura de lista com cabeçalho fixo (filtros/totais) e itens. */
@Composable
fun ListScreen(contentPadding: PaddingValues, header: @Composable () -> Unit, body: LazyListScope.() -> Unit) {
    LazyColumn(
        Modifier.fillMaxSize(),
        contentPadding = PaddingValues(16.dp, contentPadding.calculateTopPadding() + 8.dp, 16.dp, contentPadding.calculateBottomPadding() + 96.dp),
        verticalArrangement = Arrangement.spacedBy(8.dp),
    ) {
        item { Column(verticalArrangement = Arrangement.spacedBy(10.dp)) { header() } }
        body()
    }
}

@Composable
fun TotalsStrip(vararg items: Triple<String, Double, Color>) {
    Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
        items.forEach { (label, v, c) ->
            Surface(color = c.copy(alpha = 0.09f), shape = MaterialTheme.shapes.small, modifier = Modifier.weight(1f)) {
                Column(Modifier.padding(10.dp)) {
                    Text(label, style = MaterialTheme.typography.labelSmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
                    Text(Money.fmt(v), style = MaterialTheme.typography.bodyMedium, fontWeight = FontWeight.Bold, maxLines = 1)
                }
            }
        }
    }
}

fun LazyListScope.dateHeader(d: LocalDate) {
    item(key = "h-$d") {
        Text(Dates.br(d), style = MaterialTheme.typography.labelMedium, color = MaterialTheme.colorScheme.onSurfaceVariant,
            modifier = Modifier.padding(top = 8.dp, start = 4.dp))
    }
}

// ── Anexos ──────────────────────────────────────────────────────────────────
fun openFile(ctx: Context, f: File) {
    val uri = FileProvider.getUriForFile(ctx, "${ctx.packageName}.files", f)
    val mime = when (f.extension.lowercase()) { "pdf" -> "application/pdf"; "png" -> "image/png"; "webp" -> "image/webp"; else -> "image/jpeg" }
    try {
        ctx.startActivity(Intent(Intent.ACTION_VIEW).setDataAndType(uri, mime).addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION))
    } catch (_: ActivityNotFoundException) {
        android.widget.Toast.makeText(ctx, "Nenhum app para abrir este arquivo", android.widget.Toast.LENGTH_SHORT).show()
    }
}

/**
 * Bloco de anexos de um registro: abre os existentes e permite anexar (câmera, galeria ou PDF).
 * [slots]: kind → (rótulo, caminho no servidor)
 */
@Composable
fun AttachmentBlock(vm: AppViewModel, tbl: String, uuid: String?, slots: List<Triple<String, String, String?>>) {
    val ctx = LocalContext.current
    var targetKind by rememberSaveable { mutableStateOf("receipt") }
    var cameraFile by remember { mutableStateOf<File?>(null) }
    val pick = rememberLauncherForActivityResult(ActivityResultContracts.OpenDocument()) { uri: Uri? ->
        if (uri != null && uuid != null) vm.attach(tbl, uuid, targetKind, uri)
    }
    val camera = rememberLauncherForActivityResult(ActivityResultContracts.TakePicture()) { ok ->
        val f = cameraFile
        if (ok && f != null && uuid != null) vm.attach(tbl, uuid, targetKind, Uri.fromFile(f))
    }
    val allPending by vm.pendingAttachments.collectAsState()
    val pending = allPending.filter { it.tbl == tbl && it.uuid == uuid }

    Column(verticalArrangement = Arrangement.spacedBy(6.dp)) {
        Text("Anexos", style = MaterialTheme.typography.titleSmall, fontWeight = FontWeight.SemiBold)
        if (uuid == null) {
            Text("Salve o registro para poder anexar arquivos.", style = MaterialTheme.typography.bodySmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant)
            return@Column
        }
        slots.forEach { (kind, label, path) ->
            Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                Text(label, modifier = Modifier.weight(1f), style = MaterialTheme.typography.bodyMedium)
                // Anexo feito no celular e ainda não enviado: abre a cópia local
                val local = pending.lastOrNull { it.kind == kind }?.let { File(it.localPath) }?.takeIf { it.exists() }
                if (local != null) AssistChip(onClick = { openFile(ctx, local) }, label = { Text("Abrir") },
                    leadingIcon = { Icon(Icons.Default.CloudUpload, null, Modifier.size(16.dp)) })
                else if (path != null) AssistChip(onClick = { vm.openAttachment(path) { openFile(ctx, it) } },
                    label = { Text("Abrir") },
                    leadingIcon = { Icon(if (path.endsWith(".pdf")) Icons.Default.Description else Icons.Default.Image, null, Modifier.size(16.dp)) })
                AssistChip(onClick = {
                    targetKind = kind
                    val dir = File(ctx.cacheDir, "camera").apply { mkdirs() }
                    val f = File(dir, "foto-${System.currentTimeMillis()}.jpg"); cameraFile = f
                    camera.launch(FileProvider.getUriForFile(ctx, "${ctx.packageName}.files", f))
                }, label = { Text("Foto") }, leadingIcon = { Icon(Icons.Default.CameraAlt, null, Modifier.size(16.dp)) })
                AssistChip(onClick = { targetKind = kind; pick.launch(arrayOf("application/pdf", "image/*")) },
                    label = { Text("Arquivo") }, leadingIcon = { Icon(Icons.Default.AttachFile, null, Modifier.size(16.dp)) },
                    colors = AssistChipDefaults.assistChipColors())
            }
        }
        if (pending.isNotEmpty()) Text("${pending.size} anexo(s) aguardando envio", style = MaterialTheme.typography.bodySmall,
            color = br.com.borges.financeiro.ui.Palette.Pending)
    }
}

// ── Exportação PDF / Excel (mesmo motor do site) ────────────────────────────
/**
 * Botão "Exportar" com menu PDF/Excel. [build] monta a configuração do relatório com os dados
 * que estão na tela; null = nada para exportar.
 */
@Composable
fun ExportButton(build: () -> kotlinx.serialization.json.JsonObject?) {
    val ctx = LocalContext.current
    val scope = androidx.compose.runtime.rememberCoroutineScope()
    var menu by remember { mutableStateOf(false) }
    var busy by remember { mutableStateOf<br.com.borges.financeiro.export.ExportFormat?>(null) }
    fun run(f: br.com.borges.financeiro.export.ExportFormat) {
        menu = false
        val cfg = build() ?: run {
            android.widget.Toast.makeText(ctx, "Nada para exportar neste mês", android.widget.Toast.LENGTH_SHORT).show(); return
        }
        busy = f
        scope.launch {
            try {
                val file = br.com.borges.financeiro.export.ReportExporter.generate(ctx, f, cfg)
                br.com.borges.financeiro.export.ReportExporter.open(ctx, file)
            } catch (e: Exception) {
                android.widget.Toast.makeText(ctx, "Falha ao gerar ${f.label}: ${e.message}", android.widget.Toast.LENGTH_LONG).show()
            } finally { busy = null }
        }
    }
    androidx.compose.foundation.layout.Box {
        androidx.compose.material3.FilledTonalIconButton(onClick = { menu = true }, enabled = busy == null) {
            if (busy != null) androidx.compose.material3.CircularProgressIndicator(Modifier.size(20.dp), strokeWidth = 2.dp)
            else Icon(androidx.compose.material.icons.Icons.Default.Download, contentDescription = "Exportar")
        }
        androidx.compose.material3.DropdownMenu(expanded = menu, onDismissRequest = { menu = false }) {
            androidx.compose.material3.DropdownMenuItem(text = { Text("Exportar PDF") },
                leadingIcon = { Icon(androidx.compose.material.icons.Icons.Default.PictureAsPdf, null, tint = Color(0xFFDC2626)) },
                onClick = { run(br.com.borges.financeiro.export.ExportFormat.PDF) })
            androidx.compose.material3.DropdownMenuItem(text = { Text("Exportar Excel") },
                leadingIcon = { Icon(androidx.compose.material.icons.Icons.Default.TableChart, null, tint = Color(0xFF16A34A)) },
                onClick = { run(br.com.borges.financeiro.export.ExportFormat.EXCEL) })
        }
    }
    busy?.let { f ->
        androidx.compose.material3.AlertDialog(onDismissRequest = {}, confirmButton = {},
            title = { Text("Gerando ${f.label}…") },
            text = { androidx.compose.material3.LinearProgressIndicator(Modifier.fillMaxWidth()) })
    }
}
