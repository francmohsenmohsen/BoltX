package app.boltx.ui.settings

import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.expandVertically
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.shrinkVertically
import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.Apps
import androidx.compose.material.icons.rounded.AutoMode
import androidx.compose.material.icons.rounded.ExpandMore
import androidx.compose.material.icons.rounded.Flag
import androidx.compose.material.icons.rounded.Language
import androidx.compose.material.icons.rounded.PlayCircle
import androidx.compose.material.icons.rounded.Public
import androidx.compose.material.icons.rounded.PushPin
import androidx.compose.material.icons.rounded.Shield
import androidx.compose.material.icons.rounded.Terminal
import androidx.compose.material.icons.rounded.Tune
import androidx.compose.material3.Icon
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.rotate
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import app.boltx.BuildConfig
import app.boltx.R
import app.boltx.data.AppState
import app.boltx.ui.Platform
import androidx.compose.material.icons.automirrored.rounded.KeyboardArrowRight
import app.boltx.ui.Lang
import app.boltx.ui.LocalLang
import app.boltx.ui.components.BxSwitch
import app.boltx.ui.components.Glass
import app.boltx.ui.components.pressable
import app.boltx.ui.s
import app.boltx.ui.tr
import app.boltx.ui.theme.Look
import app.boltx.ui.theme.pageTransition
import androidx.activity.compose.BackHandler
import androidx.compose.animation.AnimatedContent
import androidx.compose.material.icons.rounded.Palette
import androidx.compose.ui.platform.LocalLayoutDirection
import androidx.compose.ui.unit.LayoutDirection
import app.boltx.ui.theme.BX
import app.boltx.ui.theme.T

@Composable
fun SettingsScreen(state: AppState, platform: Platform, onOpenLogs: () -> Unit, initiallyAdvanced: Boolean = false, initiallyAppearance: Boolean = false) {
    var appearance by rememberSaveable { mutableStateOf(initiallyAppearance) }
    BackHandler(enabled = appearance) { appearance = false }
    val rtl = LocalLayoutDirection.current == LayoutDirection.Rtl
    AnimatedContent(appearance, transitionSpec = { pageTransition(Look.a.pageAnim, targetState, rtl) }, label = "settingsPage") { open ->
        if (open) AppearanceScreen(state, onBack = { appearance = false })
        else SettingsMain(state, platform, onOpenLogs, initiallyAdvanced, onOpenAppearance = { appearance = true })
    }
}

@Composable
private fun SettingsMain(state: AppState, platform: Platform, onOpenLogs: () -> Unit, initiallyAdvanced: Boolean, onOpenAppearance: () -> Unit) {
    var advanced by rememberSaveable { mutableStateOf(initiallyAdvanced) }

    Column(
        Modifier.fillMaxSize().verticalScroll(rememberScrollState()).padding(horizontal = 22.dp),
        verticalArrangement = Arrangement.spacedBy(12.dp),
    ) {
        T(s("tab_settings"), size = 22.sp, weight = FontWeight.Bold, modifier = Modifier.padding(top = 14.dp))

        // Logo card
        Glass(Modifier.fillMaxWidth()) {
            Row(Modifier.padding(14.dp), verticalAlignment = Alignment.CenterVertically) {
                Image(painterResource(R.drawable.ic_boltx_logo), null, Modifier.size(56.dp))
                Spacer(Modifier.width(12.dp))
                Column {
                    T("BoltX", size = 18.sp, weight = FontWeight.Bold)
                    T("${s("version")} ${BuildConfig.VERSION_NAME}", color = BX.Muted, size = 12.sp)
                }
            }
        }

        Group(s("g_connection")) {
            Item(Icons.Rounded.Apps, s("bypass_ir"), s("bypass_ir_sub")) { BxSwitch(state.bypassIran, state::setBypass) }
            Item(Icons.Rounded.AutoMode, s("smart_auto"), s("smart_auto_sub")) { BxSwitch(state.smartAuto, state::setSmart) }
            // Always visible (build.9 had it hidden under Advanced, where it was missed).
            Item(Icons.Rounded.Terminal, s("logs"), s("logs_sub"), onClick = onOpenLogs) {
                Icon(Icons.AutoMirrored.Rounded.KeyboardArrowRight, null, tint = BX.Muted)
            }
        }

        Group(s("g_look")) {
            Item(Icons.Rounded.Palette, tr("رابط کاربری", "Interface"), tr("تم، زبان، چیدمان فهرست", "Theme, language, list layout"), onClick = onOpenAppearance) {
                Icon(Icons.AutoMirrored.Rounded.KeyboardArrowRight, null, tint = BX.Muted)
            }
        }

        Glass(Modifier.fillMaxWidth()) {
            Column(Modifier.padding(vertical = 4.dp)) {
                val rot by animateFloatAsState(if (advanced) 180f else 0f, label = "chev")
                Item(Icons.Rounded.Tune, s("advanced"), onClick = { advanced = !advanced }) {
                    Icon(Icons.Rounded.ExpandMore, null, tint = BX.Muted, modifier = Modifier.rotate(rot))
                }
                AnimatedVisibility(advanced, enter = expandVertically() + fadeIn(), exit = shrinkVertically() + fadeOut()) {
                    Column {
                        Item(Icons.Rounded.Shield, s("kill_switch"), s("kill_switch_sub"), onClick = { platform.openVpnSystemSettings() }) {
                            Icon(Icons.AutoMirrored.Rounded.KeyboardArrowRight, null, tint = BX.Muted)
                        }
                    }
                }
            }
        }
        Spacer(Modifier.height(12.dp))
    }
}

@Composable
private fun Group(title: String, content: @Composable () -> Unit) {
    Glass(Modifier.fillMaxWidth()) {
        Column(Modifier.padding(vertical = 4.dp)) {
            T(title, color = BX.Muted, size = 12.sp, modifier = Modifier.padding(start = 16.dp, top = 8.dp, bottom = 2.dp))
            content()
        }
    }
}

@Composable
private fun Item(
    icon: ImageVector,
    title: String,
    subtitle: String? = null,
    onClick: (() -> Unit)? = null,
    trailing: @Composable () -> Unit,
) {
    Row(
        Modifier
            .fillMaxWidth()
            .let { if (onClick != null) it.pressable(onClick) else it }
            .padding(horizontal = 14.dp, vertical = 9.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Box(
            Modifier.size(34.dp).clip(CircleShape).background(BX.Turquoise.copy(alpha = 0.10f)),
            contentAlignment = Alignment.Center,
        ) {
            Icon(icon, null, tint = BX.TurquoiseSoft, modifier = Modifier.size(18.dp))
        }
        Spacer(Modifier.width(12.dp))
        Column(Modifier.weight(1f)) {
            T(title, size = 14.sp, weight = FontWeight.Medium)
            if (subtitle != null) T(subtitle, color = BX.Muted, size = 11.sp)
        }
        trailing()
    }
}
