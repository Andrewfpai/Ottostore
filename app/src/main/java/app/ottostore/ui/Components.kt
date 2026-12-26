package app.ottostore.ui

import androidx.compose.foundation.Canvas
import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.produceState
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.ImageBitmap
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.StrokeJoin
import androidx.compose.ui.graphics.asImageBitmap
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.core.graphics.drawable.toBitmap
import app.ottostore.AppRow
import app.ottostore.Op
import app.ottostore.Remote
import app.ottostore.ui.theme.CoverInk
import app.ottostore.ui.theme.Literata
import app.ottostore.ui.theme.LocalColors
import app.ottostore.ui.theme.Tones
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import java.time.Instant
import java.time.ZoneId
import java.time.format.DateTimeFormatter
import java.util.Locale
import kotlin.math.abs

// ---------- icons: thin lines on a 24-unit grid, like Shiori ----------

enum class Ic { Gear, Back }

@Composable
fun LineIcon(ic: Ic, tint: Color, modifier: Modifier = Modifier, size: Dp = 22.dp) {
    Canvas(modifier.size(size)) {
        val u = this.size.minDimension / 24f
        val st = Stroke(width = 1.6f * u, cap = StrokeCap.Round, join = StrokeJoin.Round)
        fun pt(x: Float, y: Float) = Offset(x * u, y * u)
        when (ic) {
            Ic.Gear -> {
                drawCircle(tint, 3f * u, pt(12f, 12f), style = st)
                drawCircle(tint, 6.6f * u, pt(12f, 12f), style = st)
                for (k in 0 until 8) {
                    val a = Math.toRadians(k * 45.0)
                    val dx = kotlin.math.cos(a).toFloat(); val dy = kotlin.math.sin(a).toFloat()
                    drawLine(tint, pt(12f + 6.6f * dx, 12f + 6.6f * dy), pt(12f + 9.2f * dx, 12f + 9.2f * dy), 2.6f * u, StrokeCap.Round)
                }
            }
            Ic.Back -> {
                val p = Path().apply { moveTo(14.5f * u, 5.5f * u); lineTo(8f * u, 12f * u); lineTo(14.5f * u, 18.5f * u) }
                drawPath(p, tint, style = st)
            }
        }
    }
}

@Composable
fun IconButtonPlain(ic: Ic, description: String, onClick: () -> Unit) {
    val c = LocalColors.current
    Box(
        Modifier.size(44.dp).clip(RoundedCornerShape(22.dp)).clickable(onClickLabel = description, onClick = onClick),
        contentAlignment = Alignment.Center,
    ) { LineIcon(ic, c.ink) }
}

// ---------- app icon or monogram ----------

@Composable
fun AppIcon(row: AppRow, size: Dp) {
    val ctx = LocalContext.current
    val pkg = row.app.packageName
    val icon by produceState<ImageBitmap?>(null, pkg, row.installed?.versionCode) {
        value = if (row.installed == null) null else withContext(Dispatchers.IO) {
            runCatching {
                val px = (size.value * ctx.resources.displayMetrics.density).toInt().coerceAtLeast(48)
                ctx.packageManager.getApplicationIcon(pkg).toBitmap(px, px).asImageBitmap()
            }.getOrNull()
        }
    }
    val bmp = icon
    if (bmp != null) {
        Image(bmp, contentDescription = null, modifier = Modifier.size(size))
    } else {
        Monogram(row.app.name, size)
    }
}

@Composable
fun Monogram(name: String, size: Dp) {
    val tone = Tones[abs(name.hashCode()) % Tones.size]
    Box(
        Modifier.size(size).clip(RoundedCornerShape(size * 0.28f)).background(tone),
        contentAlignment = Alignment.Center,
    ) {
        Text(
            name.take(1).uppercase(),
            color = CoverInk,
            fontFamily = Literata,
            fontWeight = FontWeight.Medium,
            fontSize = (size.value * 0.46f).sp,
        )
    }
}

// ---------- buttons ----------

@Composable
fun Pill(
    text: String,
    onClick: () -> Unit,
    modifier: Modifier = Modifier,
    filled: Boolean = true,
    enabled: Boolean = true,
) {
    val c = LocalColors.current
    val shape = RoundedCornerShape(50)
    val base = modifier
        .heightIn(min = 38.dp)
        .widthIn(min = 84.dp)
        .clip(shape)
    val styled = if (filled) base.background(if (enabled) c.pill else c.track) else base.border(1.dp, c.hairline, shape)
    Box(
        styled.clickable(enabled = enabled, onClick = onClick).padding(horizontal = 18.dp, vertical = 9.dp),
        contentAlignment = Alignment.Center,
    ) {
        Text(
            text,
            color = when {
                !enabled -> c.faint
                filled -> c.onPill
                else -> c.ink
            },
            fontSize = 14.sp,
            fontWeight = FontWeight.Medium,
        )
    }
}

@Composable
fun ProgressLine(fraction: Float?, modifier: Modifier = Modifier) {
    val c = LocalColors.current
    Canvas(modifier.fillMaxWidth().height(3.dp)) {
        val y = size.height / 2
        drawLine(c.track, Offset(0f, y), Offset(size.width, y), size.height, StrokeCap.Round)
        val f = (fraction ?: 0.08f).coerceIn(0.02f, 1f)
        drawLine(c.ink, Offset(0f, y), Offset(size.width * f, y), size.height, StrokeCap.Round)
    }
}

// ---------- what the main button says ----------

enum class Action { Install, Update, Open, Continue, Retry, None }

data class Primary(val label: String, val action: Action, val filled: Boolean = true, val enabled: Boolean = true)

fun primaryFor(row: AppRow, canOpen: Boolean): Primary? = when (val op = row.op) {
    is Op.Queued -> Primary("Waiting", Action.None, filled = false, enabled = false)
    is Op.Downloading -> Primary(percent(op), Action.None, filled = false, enabled = false)
    is Op.Installing -> Primary("Installing\u2026", Action.None, filled = false, enabled = false)
    is Op.NeedsConfirm -> Primary("Continue", Action.Continue)
    is Op.Failed -> when {
        row.hasUpdate -> Primary("Try again", Action.Update)
        row.canInstall -> Primary("Try again", Action.Install)
        canOpen && !row.isSelf -> Primary("Open", Action.Open, filled = false)
        else -> null
    }
    Op.Idle -> when {
        row.hasUpdate -> Primary("Update", Action.Update)
        row.canInstall -> Primary("Install", Action.Install)
        row.installed != null && canOpen && !row.isSelf -> Primary("Open", Action.Open, filled = false)
        else -> null
    }
}

private fun percent(op: Op.Downloading): String =
    if (op.total > 0) "${(op.read * 100 / op.total).coerceIn(0, 100)}%" else "\u2026"

/** The quiet status line under an app's name. */
fun statusLine(row: AppRow): String {
    val installed = row.installed
    val r = row.release
    return when {
        row.op is Op.Downloading -> {
            val op = row.op
            if (op.total > 0) "Downloading ${mb(op.read)} of ${mb(op.total)}" else "Downloading ${mb(op.read)}"
        }
        row.op is Op.Installing -> "Installing ${r?.versionName ?: ""}".trim()
        row.op is Op.NeedsConfirm -> "Waiting for you to confirm"
        row.op is Op.Queued -> "Waiting for the app before it"
        r != null && r.minSdk > android.os.Build.VERSION.SDK_INT ->
            "Version ${r.versionName} needs a newer Android"
        installed != null && r != null && row.hasUpdate -> "${installed.versionName} \u2192 ${r.versionName}"
        installed != null && r != null -> "Version ${installed.versionName} \u00b7 up to date"
        installed != null && row.remote is Remote.NotPublished -> "Version ${installed.versionName} \u00b7 not published yet"
        installed != null && row.remote is Remote.Checking -> "Version ${installed.versionName}"
        installed != null -> "Version ${installed.versionName}"
        r != null -> "Version ${r.versionName} \u00b7 ${mb(r.apkSize)}"
        row.remote is Remote.NotPublished -> "Not published yet"
        row.remote is Remote.Checking -> "Checking\u2026"
        else -> "Not installed"
    }
}

fun mb(bytes: Long): String = when {
    bytes <= 0 -> "0 MB"
    bytes < 1024 * 1024 -> "${(bytes / 1024).coerceAtLeast(1)} KB"
    else -> String.format(Locale.US, "%.1f MB", bytes / 1048576.0)
}

fun releaseDate(iso: String): String = try {
    DateTimeFormatter.ofPattern("d MMM yyyy", Locale.getDefault())
        .format(Instant.parse(iso).atZone(ZoneId.systemDefault()))
} catch (e: Exception) {
    ""
}

fun checkedAgo(millis: Long, now: Long = System.currentTimeMillis()): String {
    if (millis <= 0) return ""
    val mins = (now - millis) / 60_000
    return when {
        mins < 1 -> "Checked just now"
        mins < 60 -> "Checked $mins min ago"
        mins < 24 * 60 -> "Checked ${mins / 60} h ago"
        else -> "Checked " + DateTimeFormatter.ofPattern("d MMM", Locale.getDefault())
            .format(Instant.ofEpochMilli(millis).atZone(ZoneId.systemDefault()))
    }
}

@Composable
fun SectionLabel(text: String, modifier: Modifier = Modifier) {
    val c = LocalColors.current
    Text(
        text.uppercase(),
        modifier = modifier,
        color = c.faint,
        fontSize = 11.sp,
        letterSpacing = 1.4.sp,
        fontWeight = FontWeight.Medium,
    )
}

@Composable
fun Hairline(modifier: Modifier = Modifier) {
    val c = LocalColors.current
    Spacer(modifier.fillMaxWidth().height(1.dp).background(c.hairline))
}

@Composable
fun Card(modifier: Modifier = Modifier, onClick: (() -> Unit)? = null, content: @Composable () -> Unit) {
    val c = LocalColors.current
    val shape = RoundedCornerShape(20.dp)
    var m = modifier.fillMaxWidth().clip(shape).background(c.card)
    if (c.isDark.not()) m = m.border(1.dp, c.hairline, shape)
    if (onClick != null) m = m.clickable(onClick = onClick)
    Column(m) { content() }
}
