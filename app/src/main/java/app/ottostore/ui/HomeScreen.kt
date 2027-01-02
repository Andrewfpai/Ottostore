package app.ottostore.ui

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.statusBarsPadding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.Text
import androidx.compose.material3.pulltorefresh.PullToRefreshBox
import androidx.compose.material3.pulltorefresh.PullToRefreshDefaults
import androidx.compose.material3.pulltorefresh.rememberPullToRefreshState
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import app.ottostore.AppRow
import app.ottostore.Op
import app.ottostore.Remote
import app.ottostore.ui.theme.Literata
import app.ottostore.ui.theme.LocalColors

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun HomeScreen(
    rows: List<AppRow>,
    refreshing: Boolean,
    lastChecked: Long,
    problem: String?,
    canOpen: (String) -> Boolean,
    onRefresh: () -> Unit,
    onOpenDetail: (String) -> Unit,
    onAction: (AppRow, Action) -> Unit,
    onUpdateAll: () -> Unit,
    onSettings: () -> Unit,
) {
    val c = LocalColors.current
    val updates = rows.count { it.hasUpdate && !it.busy }
    val state = rememberPullToRefreshState()
    PullToRefreshBox(
        isRefreshing = refreshing,
        onRefresh = onRefresh,
        state = state,
        modifier = Modifier.fillMaxSize(),
        indicator = {
            PullToRefreshDefaults.Indicator(
                state = state,
                isRefreshing = refreshing,
                modifier = Modifier.align(Alignment.TopCenter).statusBarsPadding(),
                containerColor = c.card,
                color = c.ink,
            )
        },
    ) {
        LazyColumn(
            Modifier.fillMaxSize(),
            contentPadding = PaddingValues(start = 20.dp, end = 20.dp, bottom = 32.dp),
            verticalArrangement = Arrangement.spacedBy(12.dp),
        ) {
            item {
                Column(Modifier.statusBarsPadding().padding(top = 20.dp, bottom = 16.dp)) {
                    Row(verticalAlignment = Alignment.CenterVertically) {
                        Text(
                            "Ottostore",
                            fontFamily = Literata,
                            fontWeight = FontWeight.Medium,
                            fontSize = 34.sp,
                            color = c.ink,
                            modifier = Modifier.weight(1f).padding(start = 4.dp),
                        )
                        IconButtonPlain(Ic.Gear, "Settings", onSettings)
                    }
                    Spacer(Modifier.height(4.dp))
                    Text(
                        "Your apps, kept up to date.",
                        color = c.muted,
                        fontSize = 15.sp,
                        modifier = Modifier.padding(start = 4.dp),
                    )
                }
            }
            if (updates >= 2) {
                item {
                    Row(
                        Modifier.fillMaxWidth().padding(start = 4.dp, bottom = 4.dp),
                        verticalAlignment = Alignment.CenterVertically,
                    ) {
                        Text(
                            "$updates updates available",
                            color = c.ink,
                            fontSize = 15.sp,
                            fontWeight = FontWeight.Medium,
                            modifier = Modifier.weight(1f),
                        )
                        Pill("Update all", onUpdateAll)
                    }
                }
            }
            items(rows, key = { it.app.packageName }) { row ->
                AppCard(
                    row, canOpen(row.app.packageName),
                    onClick = { onOpenDetail(row.app.packageName) },
                    onAction = { onAction(row, it) },
                )
            }
            item {
                val text = when {
                    refreshing -> "Checking for updates\u2026"
                    problem != null -> "Couldn't check just now: $problem" +
                        checkedAgo(lastChecked).takeIf { it.isNotEmpty() }?.let { "\nLast good check: ${it.removePrefix("Checked ")}" }.orEmpty()
                    else -> checkedAgo(lastChecked)
                }
                Text(
                    text,
                    color = c.faint,
                    fontSize = 12.sp,
                    textAlign = TextAlign.Center,
                    modifier = Modifier.fillMaxWidth().padding(top = 12.dp).navigationBarsPadding(),
                )
            }
        }
    }
}

@Composable
private fun AppCard(row: AppRow, canOpen: Boolean, onClick: () -> Unit, onAction: (Action) -> Unit) {
    val c = LocalColors.current
    Card(onClick = onClick) {
        Column(Modifier.padding(18.dp)) {
            Row(verticalAlignment = Alignment.CenterVertically) {
                AppIcon(row, 52.dp)
                Spacer(Modifier.width(16.dp))
                Column(Modifier.weight(1f)) {
                    Text(row.app.name, color = c.ink, fontSize = 17.sp, fontWeight = FontWeight.Medium)
                    Spacer(Modifier.height(2.dp))
                    Text(
                        row.app.description,
                        color = c.muted,
                        fontSize = 13.sp,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis,
                    )
                    Spacer(Modifier.height(4.dp))
                    Text(
                        statusLine(row),
                        color = if (row.hasUpdate && row.op == Op.Idle) c.accent else c.faint,
                        fontSize = 12.sp,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis,
                    )
                }
                val p = primaryFor(row, canOpen)
                if (p != null) {
                    Spacer(Modifier.width(12.dp))
                    Pill(p.label, { onAction(p.action) }, filled = p.filled, enabled = p.enabled)
                }
            }
            when (val op = row.op) {
                is Op.Downloading -> {
                    Spacer(Modifier.height(14.dp))
                    ProgressLine(if (op.total > 0) op.read.toFloat() / op.total else null)
                }
                is Op.Installing -> {
                    Spacer(Modifier.height(14.dp))
                    ProgressLine(1f)
                }
                is Op.Failed -> {
                    Spacer(Modifier.height(12.dp))
                    Text(op.message, color = c.warn, fontSize = 13.sp, lineHeight = 18.sp)
                }
                else -> {}
            }
            val remote = row.remote
            if (remote is Remote.Failed && row.op !is Op.Failed) {
                Spacer(Modifier.height(10.dp))
                Text(remote.message, color = c.faint, fontSize = 12.sp, lineHeight = 17.sp)
            }
        }
    }
}
