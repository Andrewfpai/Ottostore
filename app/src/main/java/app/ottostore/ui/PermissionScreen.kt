package app.ottostore.ui

import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.statusBarsPadding
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.Text
import androidx.compose.foundation.Image
import androidx.compose.runtime.Composable
import androidx.compose.runtime.remember
import androidx.compose.ui.graphics.asImageBitmap
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.unit.Dp
import androidx.core.graphics.drawable.toBitmap
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import app.ottostore.ui.theme.Literata
import app.ottostore.ui.theme.LocalColors

/** Explains, once, why Android asks to allow Ottostore to install apps. */
@Composable
fun PermissionScreen(onAllow: () -> Unit, onLater: () -> Unit) {
    val c = LocalColors.current
    Column(Modifier.fillMaxSize().statusBarsPadding().navigationBarsPadding().padding(horizontal = 28.dp)) {
        Spacer(Modifier.weight(1f))
        OwnIcon(64.dp)
        Spacer(Modifier.height(28.dp))
        Text(
            "One step before Ottostore can install your apps",
            fontFamily = Literata, fontWeight = FontWeight.Medium, fontSize = 26.sp, lineHeight = 33.sp, color = c.ink,
        )
        Spacer(Modifier.height(16.dp))
        Text(
            "Android asks you to allow each app that installs other apps. On the next screen, turn on " +
                "\u201cAllow from this source\u201d for Ottostore, then come back.",
            color = c.muted, fontSize = 15.sp, lineHeight = 23.sp,
        )
        Spacer(Modifier.height(12.dp))
        Text(
            "You only do this once. After that, updates to apps Ottostore installed can go in without asking each time.",
            color = c.muted, fontSize = 15.sp, lineHeight = 23.sp,
        )
        Spacer(Modifier.weight(1.4f))
        Pill("Open settings", onAllow, Modifier.fillMaxWidth())
        Spacer(Modifier.height(8.dp))
        Text(
            "Not now",
            color = c.muted,
            fontSize = 15.sp,
            textAlign = TextAlign.Center,
            modifier = Modifier.fillMaxWidth().clip(RoundedCornerShape(12.dp)).clickable(onClick = onLater)
                .padding(vertical = 14.dp),
        )
        Spacer(Modifier.height(20.dp))
    }
}

@Composable
private fun OwnIcon(size: Dp) {
    val ctx = LocalContext.current
    val bmp = remember {
        runCatching {
            val px = (size.value * ctx.resources.displayMetrics.density).toInt()
            ctx.packageManager.getApplicationIcon(ctx.packageName).toBitmap(px, px).asImageBitmap()
        }.getOrNull()
    }
    if (bmp != null) Image(bmp, null, Modifier.size(size)) else Monogram("Ottostore", size)
}
