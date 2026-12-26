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
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.Switch
import androidx.compose.material3.SwitchDefaults
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import app.ottostore.ui.theme.Literata
import app.ottostore.ui.theme.LocalColors

@Composable
fun SettingsScreen(
    autoUpdate: Boolean,
    wifiOnly: Boolean,
    canInstall: Boolean,
    notificationsOff: Boolean,
    version: String,
    onBack: () -> Unit,
    onAutoUpdate: (Boolean) -> Unit,
    onWifiOnly: (Boolean) -> Unit,
    onAllowInstall: () -> Unit,
    onAllowNotifications: () -> Unit,
    onCheckNow: () -> Unit,
) {
    val c = LocalColors.current
    Column(
        Modifier.fillMaxSize().verticalScroll(rememberScrollState()).statusBarsPadding().navigationBarsPadding()
            .padding(horizontal = 20.dp),
    ) {
        Spacer(Modifier.height(8.dp))
        IconButtonPlain(Ic.Back, "Back", onBack)
        Spacer(Modifier.height(12.dp))
        Text(
            "Settings", fontFamily = Literata, fontWeight = FontWeight.Medium, fontSize = 30.sp, color = c.ink,
            modifier = Modifier.padding(start = 4.dp),
        )
        Spacer(Modifier.height(28.dp))

        SectionLabel("Updates", Modifier.padding(start = 4.dp))
        Spacer(Modifier.height(8.dp))
        Card {
            ToggleRow(
                "Update apps automatically",
                "Ottostore checks twice a day and installs new versions quietly where Android allows it. Otherwise it lets you know.",
                autoUpdate, true, onAutoUpdate,
            )
            Hairline(Modifier.padding(horizontal = 18.dp))
            ToggleRow("Only on Wi-Fi", "Download updates only on Wi-Fi or other unmetered networks.", wifiOnly, autoUpdate, onWifiOnly)
            Hairline(Modifier.padding(horizontal = 18.dp))
            LinkRow("Check now", null, onCheckNow)
        }

        Spacer(Modifier.height(28.dp))
        SectionLabel("Permissions", Modifier.padding(start = 4.dp))
        Spacer(Modifier.height(8.dp))
        Card {
            if (canInstall) {
                InfoLine("Install apps", "Allowed")
            } else {
                LinkRow("Install apps", "Not allowed yet. Tap to let Ottostore install your apps.", onAllowInstall)
            }
            if (notificationsOff) {
                Hairline(Modifier.padding(horizontal = 18.dp))
                LinkRow("Notifications", "Off. Tap to let Ottostore tell you when updates are ready.", onAllowNotifications)
            }
        }

        Spacer(Modifier.height(28.dp))
        SectionLabel("About", Modifier.padding(start = 4.dp))
        Spacer(Modifier.height(8.dp))
        Card {
            InfoLine("Version", version)
            Hairline(Modifier.padding(horizontal = 18.dp))
            Column(Modifier.padding(18.dp)) {
                Text(
                    "Ottostore installs and updates your own apps from their GitHub releases. " +
                        "Every download is checked against its published checksum before it is installed.",
                    color = c.muted, fontSize = 13.sp, lineHeight = 19.sp,
                )
                Spacer(Modifier.height(10.dp))
                Text(
                    "Set in Literata and Zen Kaku Gothic New, under the SIL Open Font License.",
                    color = c.faint, fontSize = 12.sp, lineHeight = 17.sp,
                )
            }
        }
        Spacer(Modifier.height(32.dp))
    }
}

@Composable
private fun ToggleRow(title: String, sub: String, checked: Boolean, enabled: Boolean, onChange: (Boolean) -> Unit) {
    val c = LocalColors.current
    Row(
        Modifier.fillMaxWidth().clickable(enabled = enabled) { onChange(!checked) }.padding(18.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Column(Modifier.weight(1f)) {
            Text(title, color = if (enabled) c.ink else c.faint, fontSize = 15.sp, fontWeight = FontWeight.Medium)
            Spacer(Modifier.height(4.dp))
            Text(sub, color = if (enabled) c.muted else c.faint, fontSize = 13.sp, lineHeight = 18.sp)
        }
        Spacer(Modifier.width(16.dp))
        Switch(
            checked = checked,
            onCheckedChange = onChange,
            enabled = enabled,
            colors = SwitchDefaults.colors(
                checkedThumbColor = c.onPill, checkedTrackColor = c.pill, checkedBorderColor = c.pill,
                uncheckedThumbColor = c.faint, uncheckedTrackColor = c.card, uncheckedBorderColor = c.hairline,
            ),
        )
    }
}

@Composable
private fun LinkRow(title: String, sub: String?, onClick: () -> Unit) {
    val c = LocalColors.current
    Column(Modifier.fillMaxWidth().clickable(onClick = onClick).padding(18.dp)) {
        Text(title, color = c.ink, fontSize = 15.sp, fontWeight = FontWeight.Medium)
        if (sub != null) {
            Spacer(Modifier.height(4.dp))
            Text(sub, color = c.muted, fontSize = 13.sp, lineHeight = 18.sp)
        }
    }
}

@Composable
private fun InfoLine(title: String, value: String) {
    val c = LocalColors.current
    Row(Modifier.fillMaxWidth().padding(18.dp), verticalAlignment = Alignment.CenterVertically) {
        Text(title, color = c.ink, fontSize = 15.sp, fontWeight = FontWeight.Medium, modifier = Modifier.weight(1f))
        Text(value, color = c.muted, fontSize = 14.sp)
    }
}
