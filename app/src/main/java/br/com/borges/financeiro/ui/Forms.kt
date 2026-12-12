package br.com.borges.financeiro.ui

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.imePadding
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.AutoAwesome
import androidx.compose.material.icons.filled.CalendarMonth
import androidx.compose.material.icons.filled.Delete
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Button
import androidx.compose.material3.DatePicker
import androidx.compose.material3.DatePickerDialog
import androidx.compose.material3.DropdownMenuItem
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.ExposedDropdownMenuBox
import androidx.compose.material3.ExposedDropdownMenuDefaults
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.MenuAnchorType
import androidx.compose.material3.ModalBottomSheet
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Switch
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.material3.rememberDatePickerState
import androidx.compose.material3.rememberModalBottomSheetState
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateMapOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.unit.dp
import br.com.borges.financeiro.domain.Dates
import br.com.borges.financeiro.domain.Money
import java.time.Instant
import java.time.LocalDate
import java.time.ZoneOffset

/** Descrição declarativa de um campo de formulário. */
sealed class Field(val key: String, val label: String, val required: Boolean) {
    class Text(key: String, label: String, required: Boolean = false, val multiline: Boolean = false) : Field(key, label, required)
    class MoneyF(key: String, label: String, required: Boolean = true) : Field(key, label, required)
    class DateF(key: String, label: String, required: Boolean = true) : Field(key, label, required)
    class IntF(key: String, label: String, required: Boolean = false, val range: IntRange = 1..9999) : Field(key, label, required)
    class Bool(key: String, label: String) : Field(key, label, false)
    /** options: valor → rótulo */
    class Choice(key: String, label: String, val options: List<Pair<String?, String>>, required: Boolean = false) : Field(key, label, required)
}

/** Valores do formulário: String para texto, Double, LocalDate, Int, Boolean ou null. */
typealias FormValues = Map<String, Any?>

/**
 * Formulário em folha inferior. Devolve em [onSave] somente os campos alterados
 * (ou todos, em um novo registro), já com os tipos certos para a sincronização.
 */
@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun EditSheet(
    title: String,
    fields: List<Field>,
    initial: FormValues,
    isNew: Boolean,
    onDismiss: () -> Unit,
    onSave: (FormValues) -> Unit,
    onDelete: (() -> Unit)? = null,
    /** Reage a mudanças (ex.: sugerir categoria pelo estabelecimento). Retorna campos a atualizar. */
    onChange: ((key: String, values: FormValues) -> FormValues)? = null,
    extra: (@Composable (values: FormValues) -> Unit)? = null,
) {
    val sheet = rememberModalBottomSheetState(skipPartiallyExpanded = true)
    val values = remember { mutableStateMapOf<String, Any?>().apply { putAll(initial) } }
    val texts = remember {
        mutableStateMapOf<String, String>().apply {
            fields.forEach { f ->
                when (f) {
                    is Field.MoneyF -> put(f.key, (initial[f.key] as? Double)?.let { "%.2f".format(it).replace('.', ',') } ?: "")
                    is Field.IntF -> put(f.key, (initial[f.key] as? Int)?.toString() ?: "")
                    is Field.Text -> put(f.key, initial[f.key] as? String ?: "")
                    else -> Unit
                }
            }
        }
    }
    var error by remember { mutableStateOf<String?>(null) }
    var confirmDelete by remember { mutableStateOf(false) }
    var hint by remember { mutableStateOf<String?>(null) }

    fun changed(key: String) {
        val upd = onChange?.invoke(key, values.toMap()) ?: return
        upd.forEach { (k, v) ->
            if (k == "_hint") { hint = v as? String; return@forEach }
            values[k] = v
            if (texts.containsKey(k)) texts[k] = when (v) {
                is Double -> "%.2f".format(v).replace('.', ','); null -> ""; else -> v.toString()
            }
        }
    }

    ModalBottomSheet(onDismissRequest = onDismiss, sheetState = sheet) {
        Column(
            Modifier.fillMaxWidth().verticalScroll(rememberScrollState()).padding(horizontal = 20.dp)
                .navigationBarsPadding().imePadding(),
            verticalArrangement = Arrangement.spacedBy(10.dp),
        ) {
            Row(verticalAlignment = Alignment.CenterVertically) {
                Text(title, style = MaterialTheme.typography.titleLarge, fontWeight = FontWeight.Bold, modifier = Modifier.weight(1f))
                if (onDelete != null) IconButton(onClick = { confirmDelete = true }) {
                    Icon(Icons.Default.Delete, "Excluir", tint = Palette.Overdue)
                }
            }
            fields.forEach { f ->
                val lbl = f.label + if (f.required) " *" else ""
                when (f) {
                    is Field.Text -> OutlinedTextField(
                        texts[f.key] ?: "", { texts[f.key] = it; values[f.key] = it; changed(f.key) },
                        label = { Text(lbl) }, singleLine = !f.multiline, minLines = if (f.multiline) 2 else 1,
                        modifier = Modifier.fillMaxWidth(),
                    )
                    is Field.MoneyF -> OutlinedTextField(
                        texts[f.key] ?: "", { s ->
                            texts[f.key] = s.filter { it.isDigit() || it == ',' || it == '.' }
                            values[f.key] = Money.parse(texts[f.key]!!); changed(f.key)
                        },
                        label = { Text(lbl) }, prefix = { Text("R$ ") }, singleLine = true,
                        keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Decimal),
                        modifier = Modifier.fillMaxWidth(),
                    )
                    is Field.IntF -> OutlinedTextField(
                        texts[f.key] ?: "", { s ->
                            texts[f.key] = s.filter { it.isDigit() }.take(4)
                            values[f.key] = texts[f.key]!!.toIntOrNull(); changed(f.key)
                        },
                        label = { Text(lbl) }, singleLine = true,
                        keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Number),
                        modifier = Modifier.fillMaxWidth(),
                    )
                    is Field.DateF -> DateField(lbl, values[f.key] as? LocalDate) { values[f.key] = it; changed(f.key) }
                    is Field.Bool -> Row(verticalAlignment = Alignment.CenterVertically, modifier = Modifier.fillMaxWidth()) {
                        Text(f.label, modifier = Modifier.weight(1f))
                        Switch(values[f.key] == true, { values[f.key] = it; changed(f.key) })
                    }
                    is Field.Choice -> ChoiceField(lbl, f.options, values[f.key] as? String) { values[f.key] = it; changed(f.key) }
                }
            }
            hint?.let {
                Row(verticalAlignment = Alignment.CenterVertically) {
                    Icon(Icons.Default.AutoAwesome, null, tint = MaterialTheme.colorScheme.primary, modifier = Modifier.padding(end = 6.dp))
                    Text(it, style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.primary)
                }
            }
            extra?.invoke(values.toMap())
            error?.let { Text(it, color = MaterialTheme.colorScheme.error, style = MaterialTheme.typography.bodySmall) }
            Row(horizontalArrangement = Arrangement.spacedBy(12.dp), modifier = Modifier.padding(vertical = 12.dp)) {
                OutlinedButton(onClick = onDismiss, modifier = Modifier.weight(1f)) { Text("Cancelar") }
                Button(onClick = {
                    val missing = fields.firstOrNull { f -> f.required && (values[f.key] == null || (values[f.key] as? String)?.isBlank() == true) }
                    val badMoney = fields.filterIsInstance<Field.MoneyF>().firstOrNull { texts[it.key]!!.isNotBlank() && values[it.key] == null }
                    when {
                        missing != null -> error = "Preencha: ${missing.label}"
                        badMoney != null -> error = "Valor inválido em ${badMoney.label}"
                        else -> {
                            val out = fields.associate { f ->
                                val v = values[f.key].let { if (it is String) it.trim().ifEmpty { null } else it }
                                f.key to v
                            }.filter { (k, v) -> isNew || v != initial[k].let { if (it is String) it.ifEmpty { null } else it } }
                            onSave(out); onDismiss()
                        }
                    }
                }, modifier = Modifier.weight(1f)) { Text("Salvar") }
            }
            Spacer(Modifier.height(8.dp))
        }
    }

    if (confirmDelete) AlertDialog(
        onDismissRequest = { confirmDelete = false },
        title = { Text("Excluir registro?") },
        text = { Text("O registro vai para a lixeira do sistema web na próxima sincronização.") },
        confirmButton = { TextButton(onClick = { confirmDelete = false; onDelete?.invoke(); onDismiss() }) { Text("Excluir", color = Palette.Overdue) } },
        dismissButton = { TextButton(onClick = { confirmDelete = false }) { Text("Cancelar") } },
    )
}

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun DateField(label: String, value: LocalDate?, onPick: (LocalDate?) -> Unit) {
    var open by remember { mutableStateOf(false) }
    OutlinedTextField(
        value = value?.let { Dates.br(it) } ?: "", onValueChange = {}, readOnly = true, label = { Text(label) },
        trailingIcon = { IconButton(onClick = { open = true }) { Icon(Icons.Default.CalendarMonth, "Escolher data") } },
        modifier = Modifier.fillMaxWidth(),
        interactionSource = remember { androidx.compose.foundation.interaction.MutableInteractionSource() }.also { src ->
            androidx.compose.runtime.LaunchedEffect(src) {
                src.interactions.collect { if (it is androidx.compose.foundation.interaction.PressInteraction.Release) open = true }
            }
        },
    )
    if (open) {
        val st = rememberDatePickerState(initialSelectedDateMillis =
            (value ?: LocalDate.now()).atStartOfDay(ZoneOffset.UTC).toInstant().toEpochMilli())
        DatePickerDialog(
            onDismissRequest = { open = false },
            confirmButton = {
                TextButton(onClick = {
                    st.selectedDateMillis?.let { onPick(Instant.ofEpochMilli(it).atZone(ZoneOffset.UTC).toLocalDate()) }
                    open = false
                }) { Text("OK") }
            },
            dismissButton = { TextButton(onClick = { onPick(null); open = false }) { Text("Limpar") } },
        ) { DatePicker(st) }
    }
}

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun ChoiceField(label: String, options: List<Pair<String?, String>>, value: String?, onPick: (String?) -> Unit) {
    var expanded by remember { mutableStateOf(false) }
    ExposedDropdownMenuBox(expanded, { expanded = it }) {
        OutlinedTextField(
            value = options.firstOrNull { it.first == value }?.second ?: value ?: "",
            onValueChange = {}, readOnly = true, label = { Text(label) },
            trailingIcon = { ExposedDropdownMenuDefaults.TrailingIcon(expanded) },
            modifier = Modifier.fillMaxWidth().menuAnchor(MenuAnchorType.PrimaryNotEditable),
        )
        ExposedDropdownMenu(expanded, { expanded = false }) {
            options.forEach { (v, l) -> DropdownMenuItem(text = { Text(l) }, onClick = { onPick(v); expanded = false }) }
        }
    }
}
