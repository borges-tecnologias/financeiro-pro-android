package br.com.borges.financeiro.ui

import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.tween
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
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
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.KeyboardArrowLeft
import androidx.compose.material.icons.automirrored.filled.KeyboardArrowRight
import androidx.compose.material.icons.filled.CloudOff
import androidx.compose.material.icons.filled.CloudUpload
import androidx.compose.material.icons.filled.Inbox
import androidx.compose.material.icons.filled.Search
import androidx.compose.material.icons.filled.Close
import androidx.compose.material3.Card
import androidx.compose.material3.CardDefaults
import androidx.compose.material3.FilterChip
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.geometry.CornerRadius
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import br.com.borges.financeiro.domain.Dates
import br.com.borges.financeiro.domain.Money
import java.time.YearMonth

@Composable
fun SectionTitle(text: String, modifier: Modifier = Modifier, action: (@Composable () -> Unit)? = null) {
    Row(modifier.fillMaxWidth().padding(top = 8.dp, bottom = 4.dp), verticalAlignment = Alignment.CenterVertically) {
        Text(text, style = MaterialTheme.typography.titleMedium, fontWeight = FontWeight.SemiBold, modifier = Modifier.weight(1f))
        action?.invoke()
    }
}

@Composable
fun AppCard(modifier: Modifier = Modifier, onClick: (() -> Unit)? = null, content: @Composable () -> Unit) {
    val colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surface)
    val border = CardDefaults.outlinedCardBorder().copy(width = 1.dp)
    if (onClick != null) Card(onClick = onClick, modifier = modifier.fillMaxWidth(), colors = colors, border = border) {
        Column(Modifier.padding(16.dp)) { content() }
    } else Card(modifier = modifier.fillMaxWidth(), colors = colors, border = border) {
        Column(Modifier.padding(16.dp)) { content() }
    }
}

/** Seletor de mês global (← Dezembro de 2026 →). */
@Composable
fun MonthSelector(month: YearMonth, onChange: (YearMonth) -> Unit, modifier: Modifier = Modifier) {
    Surface(shape = RoundedCornerShape(50), color = MaterialTheme.colorScheme.surfaceContainerHigh, modifier = modifier) {
        Row(verticalAlignment = Alignment.CenterVertically) {
            IconButton(onClick = { onChange(month.minusMonths(1)) }) {
                Icon(Icons.AutoMirrored.Filled.KeyboardArrowLeft, "Mês anterior")
            }
            Text(Dates.monthName(month), style = MaterialTheme.typography.titleSmall, fontWeight = FontWeight.SemiBold,
                modifier = Modifier.clickable { onChange(YearMonth.now()) }.padding(horizontal = 4.dp))
            IconButton(onClick = { onChange(month.plusMonths(1)) }) {
                Icon(Icons.AutoMirrored.Filled.KeyboardArrowRight, "Próximo mês")
            }
        }
    }
}

@Composable
fun StatusPill(label: String, color: Color) {
    Surface(color = color.copy(alpha = 0.13f), shape = RoundedCornerShape(50)) {
        Row(Modifier.padding(horizontal = 9.dp, vertical = 3.dp), verticalAlignment = Alignment.CenterVertically) {
            Box(Modifier.size(6.dp).clip(CircleShape).background(color))
            Spacer(Modifier.width(5.dp))
            Text(label, color = color, fontSize = 11.sp, fontWeight = FontWeight.SemiBold)
        }
    }
}

/** Ícone discreto quando o registro ainda não foi enviado ao servidor. */
@Composable
fun PendingBadge(pending: Boolean) {
    if (pending) Icon(Icons.Default.CloudUpload, "Aguardando sincronização",
        tint = Palette.Pending, modifier = Modifier.size(15.dp))
}

@Composable
fun KpiTile(label: String, value: Double, color: Color, modifier: Modifier = Modifier, hint: String? = null, onClick: (() -> Unit)? = null) {
    Surface(onClick = { onClick?.invoke() }, enabled = onClick != null, modifier = modifier, shape = MaterialTheme.shapes.medium, color = color.copy(alpha = 0.09f)) {
        Column(Modifier.padding(14.dp)) {
            Row(verticalAlignment = Alignment.CenterVertically) {
                Box(Modifier.size(8.dp).clip(CircleShape).background(color))
                Spacer(Modifier.width(6.dp))
                Text(label, style = MaterialTheme.typography.labelMedium, color = MaterialTheme.colorScheme.onSurfaceVariant)
            }
            Spacer(Modifier.height(6.dp))
            Text(Money.fmt(value), style = MaterialTheme.typography.titleMedium, fontWeight = FontWeight.Bold,
                maxLines = 1, overflow = TextOverflow.Ellipsis)
            hint?.let { Text(it, style = MaterialTheme.typography.labelSmall, color = MaterialTheme.colorScheme.onSurfaceVariant) }
        }
    }
}

/** Barra segmentada (composição dos status) com animação. */
@Composable
fun SegmentedBar(parts: List<Pair<Double, Color>>, modifier: Modifier = Modifier) {
    val total = parts.sumOf { it.first }.takeIf { it > 0 } ?: 1.0
    val progress by animateFloatAsState(1f, tween(700), label = "seg")
    val track = MaterialTheme.colorScheme.surfaceVariant
    Canvas(modifier.fillMaxWidth().height(12.dp).clip(RoundedCornerShape(50))) {
        drawRect(track)
        var x = 0f
        parts.forEach { (v, c) ->
            val w = (v / total).toFloat() * size.width * progress
            if (w > 0) { drawRect(c, topLeft = Offset(x, 0f), size = Size(w, size.height)); x += w + 2f }
        }
    }
}

/** Barra horizontal de ranking com orçamento opcional (marcador). */
@Composable
fun RankBar(label: String, value: Double, max: Double, color: Color, budget: Double? = null, trailing: String? = null) {
    val frac by animateFloatAsState((value / max.coerceAtLeast(1.0)).toFloat().coerceIn(0f, 1f), tween(600), label = "rank")
    val track = MaterialTheme.colorScheme.surfaceVariant
    val budget = budget?.takeIf { it > 0 }
    val over = budget != null && value > budget
    Column(Modifier.fillMaxWidth().padding(vertical = 5.dp)) {
        Row(verticalAlignment = Alignment.CenterVertically) {
            Text(label, style = MaterialTheme.typography.bodyMedium, modifier = Modifier.weight(1f), maxLines = 1, overflow = TextOverflow.Ellipsis)
            Text(trailing ?: Money.fmt(value), style = MaterialTheme.typography.bodyMedium, fontWeight = FontWeight.SemiBold,
                color = if (over) Palette.Overdue else Color.Unspecified)
        }
        Spacer(Modifier.height(4.dp))
        Canvas(Modifier.fillMaxWidth().height(8.dp)) {
            drawRoundRect(track, cornerRadius = CornerRadius(8f, 8f))
            drawRoundRect(color, size = Size(size.width * frac, size.height), cornerRadius = CornerRadius(8f, 8f))
            if (budget != null && budget > 0) {
                val bx = (budget / max.coerceAtLeast(1.0)).toFloat().coerceIn(0f, 1f) * size.width
                drawLine(Color(0xFF0F172A).copy(alpha = 0.55f), Offset(bx, -3f), Offset(bx, size.height + 3f), strokeWidth = 3f)
            }
        }
        if (budget != null && budget > 0) {
            Text("Orçamento ${Money.fmt(budget)}" + if (over) " · excedido em ${Money.fmt(value - budget)}" else "",
                style = MaterialTheme.typography.labelSmall,
                color = if (over) Palette.Overdue else MaterialTheme.colorScheme.onSurfaceVariant)
        }
    }
}

/** Rosca com valor central. */
@Composable
fun Donut(parts: List<Pair<Double, Color>>, center: String, sub: String, modifier: Modifier = Modifier) {
    val total = parts.sumOf { it.first }
    val sweep by animateFloatAsState(1f, tween(800), label = "donut")
    val track = MaterialTheme.colorScheme.surfaceVariant
    Box(modifier.size(150.dp), contentAlignment = Alignment.Center) {
        Canvas(Modifier.size(150.dp)) {
            val stroke = 20.dp.toPx()
            val inset = stroke / 2
            val arcSize = Size(size.width - stroke, size.height - stroke)
            drawArc(track, 0f, 360f, false, Offset(inset, inset), arcSize, style = Stroke(stroke))
            if (total > 0) {
                var start = -90f
                parts.forEach { (v, c) ->
                    val s = (v / total * 360f).toFloat() * sweep
                    if (s > 0.5f) drawArc(c, start, (s - 1.5f).coerceAtLeast(0.5f), false, Offset(inset, inset), arcSize,
                        style = Stroke(stroke, cap = StrokeCap.Butt))
                    start += s
                }
            }
        }
        Column(horizontalAlignment = Alignment.CenterHorizontally) {
            Text(center, style = MaterialTheme.typography.titleSmall, fontWeight = FontWeight.Bold, maxLines = 1)
            Text(sub, style = MaterialTheme.typography.labelSmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
        }
    }
}

/** Colunas de tendência (últimos meses) com rótulos. */
@Composable
fun TrendBars(points: List<Pair<YearMonth, Double>>, highlight: YearMonth, modifier: Modifier = Modifier) {
    val max = points.maxOfOrNull { it.second }?.takeIf { it > 0 } ?: 1.0
    val grow by animateFloatAsState(1f, tween(700), label = "trend")
    val primary = MaterialTheme.colorScheme.primary
    val muted = MaterialTheme.colorScheme.primary.copy(alpha = 0.28f)
    Column(modifier.fillMaxWidth()) {
        Row(Modifier.fillMaxWidth().height(120.dp), horizontalArrangement = Arrangement.spacedBy(8.dp), verticalAlignment = Alignment.Bottom) {
            points.forEach { (ym, v) ->
                Column(Modifier.weight(1f), horizontalAlignment = Alignment.CenterHorizontally) {
                    Text(Money.compact(v).removePrefix("R$ "), fontSize = 9.sp, color = MaterialTheme.colorScheme.onSurfaceVariant, maxLines = 1)
                    Spacer(Modifier.height(2.dp))
                    Canvas(Modifier.fillMaxWidth().height((84 * (v / max) * grow).coerceAtLeast(2.0).dp)) {
                        drawRoundRect(if (ym == highlight) primary else muted, cornerRadius = CornerRadius(10f, 10f))
                    }
                }
            }
        }
        Row(Modifier.fillMaxWidth().padding(top = 4.dp), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
            points.forEach { (ym, _) ->
                Text(Dates.monthShort(ym), fontSize = 10.sp, modifier = Modifier.weight(1f), maxLines = 1,
                    color = if (ym == highlight) primary else MaterialTheme.colorScheme.onSurfaceVariant,
                    fontWeight = if (ym == highlight) FontWeight.Bold else FontWeight.Normal,
                    textAlign = androidx.compose.ui.text.style.TextAlign.Center)
            }
        }
    }
}

/** Mini linha (sparkline). */
@Composable
fun Sparkline(values: List<Double>, color: Color, modifier: Modifier = Modifier) {
    if (values.size < 2) return
    val max = values.max(); val min = values.min(); val span = (max - min).takeIf { it > 0 } ?: 1.0
    Canvas(modifier.height(36.dp).fillMaxWidth()) {
        val step = size.width / (values.size - 1)
        val path = Path()
        values.forEachIndexed { i, v ->
            val y = size.height - ((v - min) / span).toFloat() * size.height
            if (i == 0) path.moveTo(0f, y) else path.lineTo(i * step, y)
        }
        drawPath(path, color, style = Stroke(2.5.dp.toPx(), cap = StrokeCap.Round))
        val fill = Path().apply { addPath(path); lineTo(size.width, size.height); lineTo(0f, size.height); close() }
        drawPath(fill, Brush.verticalGradient(listOf(color.copy(alpha = 0.25f), Color.Transparent)))
    }
}

@Composable
fun EmptyState(text: String, modifier: Modifier = Modifier) {
    Column(modifier.fillMaxWidth().padding(vertical = 48.dp), horizontalAlignment = Alignment.CenterHorizontally) {
        Icon(Icons.Default.Inbox, null, tint = MaterialTheme.colorScheme.outline, modifier = Modifier.size(44.dp))
        Spacer(Modifier.height(8.dp))
        Text(text, color = MaterialTheme.colorScheme.onSurfaceVariant, style = MaterialTheme.typography.bodyMedium)
    }
}

@Composable
fun OfflineBanner(text: String) {
    Surface(color = Palette.Pending.copy(alpha = 0.12f), shape = MaterialTheme.shapes.small, modifier = Modifier.fillMaxWidth()) {
        Row(Modifier.padding(10.dp), verticalAlignment = Alignment.CenterVertically) {
            Icon(Icons.Default.CloudOff, null, tint = Palette.Pending, modifier = Modifier.size(18.dp))
            Spacer(Modifier.width(8.dp))
            Text(text, style = MaterialTheme.typography.bodySmall)
        }
    }
}

@Composable
fun SearchField(value: String, onChange: (String) -> Unit, placeholder: String = "Buscar…", modifier: Modifier = Modifier) {
    OutlinedTextField(
        value = value, onValueChange = onChange, singleLine = true,
        leadingIcon = { Icon(Icons.Default.Search, null) },
        trailingIcon = { if (value.isNotEmpty()) IconButton(onClick = { onChange("") }) { Icon(Icons.Default.Close, "Limpar") } },
        placeholder = { Text(placeholder) }, shape = RoundedCornerShape(50),
        modifier = modifier.fillMaxWidth(),
    )
}

@Composable
fun <T> ChipRow(options: List<T>, selected: T, label: (T) -> String, onSelect: (T) -> Unit) {
    LazyRow(horizontalArrangement = Arrangement.spacedBy(8.dp), contentPadding = PaddingValues(vertical = 4.dp)) {
        items(options) { o -> FilterChip(selected = o == selected, onClick = { onSelect(o) }, label = { Text(label(o)) }) }
    }
}
