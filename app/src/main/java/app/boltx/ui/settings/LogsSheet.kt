package app.boltx.ui.settings

import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.selection.SelectionContainer
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.ContentCopy
import androidx.compose.material.icons.rounded.DeleteSweep
import androidx.compose.material3.Icon
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.platform.LocalClipboardManager
import androidx.compose.ui.platform.LocalLayoutDirection
import androidx.compose.ui.text.AnnotatedString
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.LayoutDirection
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import app.boltx.ui.Lang
import app.boltx.ui.LocalLang
import app.boltx.ui.Platform
import app.boltx.ui.components.Glass
import app.boltx.ui.components.pressable
import app.boltx.ui.s
import app.boltx.ui.theme.BX
import app.boltx.ui.theme.T
import app.boltx.vpn.VpnBus

/** One log per core (Xray with its own error log, WARP, Lantern, app/VPN service), each copyable and clearable. */
@Composable
fun LogsSheet(platform: Platform, initial: VpnBus.Channel = VpnBus.Channel.XRAY, onClose: () -> Unit) {
    val version by VpnBus.logVersion.collectAsState()
    var channel by remember { mutableStateOf(initial) }
    var text by remember { mutableStateOf("") }
    LaunchedEffect(version, channel) {
        val own = VpnBus.logText(channel)
        val xray = if (channel == VpnBus.Channel.XRAY) platform.xrayLog().trim() else ""
        text = own + if (xray.isNotEmpty()) "\n\n— Xray error log —\n$xray" else ""
    }
    val clipboard = LocalClipboardManager.current
    Glass(
        Modifier.fillMaxWidth().fillMaxHeight(0.82f).navigationBarsPadding(),
        RoundedCornerShape(topStart = 28.dp, topEnd = 28.dp),
    ) {
        Column(Modifier.fillMaxSize().background(BX.Midnight2).padding(top = 10.dp)) {
            Box(Modifier.align(Alignment.CenterHorizontally).size(40.dp, 4.dp).clip(CircleShape).background(BX.Faint))
            Row(Modifier.fillMaxWidth().padding(start = 20.dp, end = 16.dp, top = 12.dp, bottom = 8.dp), verticalAlignment = Alignment.CenterVertically) {
                T(s("logs"), size = 18.sp, weight = FontWeight.Bold, modifier = Modifier.weight(1f))
                SmallButton(Icons.Rounded.ContentCopy) { clipboard.setText(AnnotatedString(text)) }
                Spacer(Modifier.width(8.dp))
                SmallButton(Icons.Rounded.DeleteSweep) {
                    if (channel == VpnBus.Channel.XRAY) platform.clearXrayLog()
                    VpnBus.clearLog(channel)
                }
            }
            Row(Modifier.fillMaxWidth().horizontalScroll(rememberScrollState()).padding(horizontal = 14.dp).padding(bottom = 8.dp)) {
                VpnBus.Channel.values().forEach { ch ->
                    val on = ch == channel
                    Box(
                        Modifier.padding(end = 8.dp).clip(CircleShape)
                            .background(if (on) BX.Turquoise.copy(alpha = 0.18f) else BX.Glass)
                            .border(1.dp, if (on) BX.Turquoise else BX.Stroke, CircleShape)
                            .pressable { channel = ch }.padding(horizontal = 14.dp, vertical = 7.dp),
                    ) {
                        T(channelName(ch), size = 12.sp, color = if (on) BX.TurquoiseSoft else BX.Muted, weight = FontWeight.Medium)
                    }
                }
            }
            CompositionLocalProvider(LocalLayoutDirection provides LayoutDirection.Ltr) {
                Box(
                    Modifier.padding(horizontal = 14.dp).padding(bottom = 14.dp).fillMaxSize()
                        .clip(RoundedCornerShape(16.dp)).background(BX.Midnight.copy(alpha = 0.7f))
                        .verticalScroll(rememberScrollState(), reverseScrolling = false)
                        .horizontalScroll(rememberScrollState())
                        .padding(12.dp),
                ) {
                    SelectionContainer {
                        Text(
                            text.ifBlank { "—" },
                            color = BX.Text.copy(alpha = 0.85f), fontSize = 11.sp, fontFamily = FontFamily.Monospace, lineHeight = 15.sp,
                        )
                    }
                }
            }
        }
    }
}

@Composable
private fun channelName(ch: VpnBus.Channel) = when (ch) {
    VpnBus.Channel.XRAY -> "Xray"
    VpnBus.Channel.WARP -> "WARP"
    VpnBus.Channel.LANTERN -> "Lantern"
    VpnBus.Channel.GEPH -> if (LocalLang.current == Lang.FA) "گپ" else "Geph"
    VpnBus.Channel.FOXX -> "Foxx"
    VpnBus.Channel.APP -> s("log_app")
}

@Composable
private fun SmallButton(icon: androidx.compose.ui.graphics.vector.ImageVector, onClick: () -> Unit) {
    Box(
        Modifier.size(36.dp).clip(CircleShape).background(BX.Glass).border(1.dp, BX.Stroke, CircleShape).pressable(onClick),
        contentAlignment = Alignment.Center,
    ) {
        Icon(icon, null, tint = BX.TurquoiseSoft, modifier = Modifier.size(18.dp))
    }
}
