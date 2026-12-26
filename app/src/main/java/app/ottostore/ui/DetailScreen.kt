package app.ottostore.ui

import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.statusBarsPadding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import app.ottostore.AppRow
import app.ottostore.Op
import app.ottostore.Remote
import app.ottostore.ui.theme.Literata
import app.ottostore.ui.theme.LocalColors

@Composable
fun DetailScreen(
    row: AppRow,
    canOpen: Boolean,
    onBack: () -> Unit,
    onAction: (Action) -> Unit,
    onCancelConfirm: () -> Unit,
    onUninstall: () -> Unit,
) {
    val c = LocalColors.current
    val release = row.release
    Column(
        Modifier.fillMaxSize().verticalScroll(rememberScrollState()).statusBarsPadding().navigationBarsPadding()
            .padding(horizontal = 20.dp),
    ) {
        Spacer(Modifier.height(8.dp))
        IconButtonPlain(Ic.Back, "Back", onBack)
        Spacer(Modifier.height(16.dp))
        Row(verticalAlignment = Alignment.CenterVertically, modifier = Modifier.padding(horizontal = 4.dp)) {
            AppIcon(row, 72.dp)
            Spacer(Modifier.width(18.dp))
            Column(Modifier.weight(1f)) {
                Text(row.app.name, fontFamily = Literata, fontWeight = FontWeight.Medium, fontSize = 28.sp, color = c.ink)
                Spacer(Modifier.height(4.dp))
                Text(row.app.description, color = c.muted, fontSize = 14.sp, lineHeight = 20.sp)
            }
        }
        Spacer(Modifier.height(24.dp))

        val p = primaryFor(row, canOpen)
        if (p != null) {
            Pill(p.label, { onAction(p.action) }, Modifier.fillMaxWidth(), filled = p.filled, enabled = p.enabled)
        }
        when (val op = row.op) {
            is Op.Downloading -> {
                Spacer(Modifier.height(16.dp))
                ProgressLine(if (op.total > 0) op.read.toFloat() / op.total else null)
                Spacer(Modifier.height(8.dp))
                Text(statusLine(row), color = c.muted, fontSize = 13.sp)
            }
            is Op.Installing, is Op.Queued -> {
                Spacer(Modifier.height(12.dp))
                Text(statusLine(row), color = c.muted, fontSize = 13.sp)
            }
            is Op.NeedsConfirm -> {
                Spacer(Modifier.height(12.dp))
                Text("Android is waiting for you to confirm the install.", color = c.muted, fontSize = 13.sp)
                Text(
                    "Cancel",
                    color = c.muted,
                    fontSize = 13.sp,
                    fontWeight = FontWeight.Medium,
                    modifier = Modifier.padding(top = 4.dp).clip(RoundedCornerShape(8.dp)).clickable(onClick = onCancelConfirm)
                        .padding(vertical = 8.dp),
                )
            }
            is Op.Failed -> {
                Spacer(Modifier.height(14.dp))
                Text(op.message, color = c.warn, fontSize = 14.sp, lineHeight = 20.sp)
            }
            Op.Idle -> {}
        }
        val remote = row.remote
        if (remote is Remote.Failed) {
            Spacer(Modifier.height(12.dp))
            Text(remote.message, color = c.faint, fontSize = 13.sp, lineHeight = 18.sp)
        }

        Spacer(Modifier.height(32.dp))
        if (release != null) {
            SectionLabel("What\u2019s new", Modifier.padding(start = 4.dp))
            Spacer(Modifier.height(10.dp))
            val lines = release.notes.lines().map { it.trim() }.filter { it.isNotEmpty() }
            if (lines.isEmpty()) {
                Text("No notes for this version.", color = c.muted, fontSize = 14.sp, modifier = Modifier.padding(start = 4.dp))
            } else {
                Column(Modifier.padding(start = 4.dp)) {
                    lines.forEach { line ->
                        val bullet = line.startsWith("- ") || line.startsWith("* ")
                        Row(Modifier.padding(vertical = 4.dp)) {
                            if (bullet) Text("\u2022", color = c.faint, fontSize = 14.sp, modifier = Modifier.width(16.dp))
                            Text(if (bullet) line.drop(2) else line, color = c.ink, fontSize = 14.sp, lineHeight = 20.sp)
                        }
                    }
                }
            }
            Spacer(Modifier.height(32.dp))
        } else if (remote is Remote.NotPublished) {
            Text(
                "Not published yet. When the first release is out, it will show up here.",
                color = c.muted, fontSize = 14.sp, lineHeight = 20.sp, modifier = Modifier.padding(start = 4.dp),
            )
            Spacer(Modifier.height(32.dp))
        }

        SectionLabel("Details", Modifier.padding(start = 4.dp))
        Spacer(Modifier.height(6.dp))
        Column(Modifier.padding(horizontal = 4.dp)) {
            if (release != null) InfoRow("Newest version", release.versionName)
            InfoRow("Installed", row.installed?.versionName?.ifEmpty { "Yes" } ?: "Not installed")
            if (release != null) {
                InfoRow("Download size", mb(release.apkSize))
                releaseDate(release.publishedAt).takeIf { it.isNotEmpty() }?.let { InfoRow("Released", it) }
                InfoRow("Needs", "Android ${androidName(release.minSdk)} or newer")
            }
            InfoRow("Source", "github.com/${row.app.repo}")
            InfoRow("Package", row.app.packageName, last = true)
        }

        if (row.installed != null && !row.isSelf) {
            Spacer(Modifier.height(28.dp))
            Text(
                "Uninstall",
                color = c.warn,
                fontSize = 15.sp,
                fontWeight = FontWeight.Medium,
                textAlign = TextAlign.Center,
                modifier = Modifier.fillMaxWidth().clip(RoundedCornerShape(12.dp)).clickable(onClick = onUninstall)
                    .padding(vertical = 14.dp),
            )
        }
        Spacer(Modifier.height(32.dp))
    }
}

@Composable
private fun InfoRow(label: String, value: String, last: Boolean = false) {
    val c = LocalColors.current
    Row(Modifier.fillMaxWidth().padding(vertical = 13.dp), verticalAlignment = Alignment.Top) {
        Text(label, color = c.muted, fontSize = 14.sp, modifier = Modifier.width(132.dp))
        Text(value, color = c.ink, fontSize = 14.sp, modifier = Modifier.weight(1f), textAlign = TextAlign.End)
    }
    if (!last) Hairline()
}

private fun androidName(sdk: Int): String = when (sdk) {
    21, 22 -> "5"
    23 -> "6"
    24, 25 -> "7"
    26, 27 -> "8"
    28 -> "9"
    29 -> "10"
    30 -> "11"
    31, 32 -> "12"
    33 -> "13"
    34 -> "14"
    35 -> "15"
    36 -> "16"
    else -> "(API $sdk)"
}
