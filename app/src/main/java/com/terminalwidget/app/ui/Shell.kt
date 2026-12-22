package com.terminalwidget.app.ui

import com.terminalwidget.core.tr
import androidx.compose.animation.animateColorAsState
import androidx.compose.animation.core.LinearEasing
import androidx.compose.animation.core.RepeatMode
import androidx.compose.animation.core.animateDpAsState
import androidx.compose.animation.core.animateFloat
import androidx.compose.animation.core.infiniteRepeatable
import androidx.compose.animation.core.rememberInfiniteTransition
import androidx.compose.animation.core.spring
import androidx.compose.animation.core.tween
import androidx.compose.foundation.background
import androidx.compose.foundation.selection.selectable
import androidx.compose.foundation.selection.selectableGroup
import androidx.compose.ui.semantics.*
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.verticalScroll
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxScope
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.imePadding
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.statusBarsPadding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.ArrowBack
import androidx.compose.material.icons.filled.Add
import androidx.compose.material.icons.filled.Refresh
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.Icon
import androidx.compose.material3.Text
import androidx.compose.material3.pulltorefresh.PullToRefreshBox
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.remember
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.rotate
import androidx.compose.ui.draw.shadow
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.hapticfeedback.HapticFeedbackType
import androidx.compose.ui.platform.LocalHapticFeedback
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp

/** App bar: large title with a quiet subtitle, back arrow on detail screens, spinning refresh while loading. */
@Composable
fun TopBar(title: String, subtitle: String, brand: Boolean, onBack: (() -> Unit)?, refreshing: Boolean, onRefresh: () -> Unit, onSettings: (() -> Unit)? = null, onSearch: (() -> Unit)? = null) {
    Column(Modifier.fillMaxWidth().background(Brush.verticalGradient(listOf(TwColors.Glow, TwColors.Bg))).statusBarsPadding()) {
        Row(Modifier.fillMaxWidth().heightIn(min = 60.dp).padding(start = if (onBack != null) 4.dp else 20.dp, end = 8.dp), verticalAlignment = Alignment.CenterVertically) {
            if (onBack != null) IconCircle(Icons.AutoMirrored.Filled.ArrowBack, tr("Zurück"), onBack)
            Column(Modifier.weight(1f).padding(start = if (onBack != null) 4.dp else 0.dp)) {
                if (brand) {
                    Row(verticalAlignment = Alignment.CenterVertically) {
                        Box(Modifier.size(8.dp).clip(CircleShape).background(TwColors.Accent))
                        Spacer(Modifier.width(8.dp))
                        Text("TERMINAL", style = TwType.Headline.copy(letterSpacing = androidx.compose.ui.unit.TextUnit(0.18f, androidx.compose.ui.unit.TextUnitType.Em)), color = TwColors.Text)
                    }
                } else {
                    Text(title, Modifier.semantics { heading() }, style = TwType.Title, color = TwColors.Text, maxLines = 1, overflow = TextOverflow.Ellipsis)
                }
                if (subtitle.isNotEmpty()) Text(subtitle, style = TwType.Caption, color = TwColors.Muted, maxLines = 1, overflow = TextOverflow.Ellipsis)
            }
            val angle = if (refreshing) {
                val spin = rememberInfiniteTransition(label = "spin")
                spin.animateFloat(0f, 360f, infiniteRepeatable(tween(900, easing = LinearEasing), RepeatMode.Restart), label = "angle").value
            } else 0f
            if (onSearch != null) IconCircle(TwIcons.Search, tr("Suchen"), onSearch, tint = TwColors.Muted)
            if (onSettings != null) IconCircle(TwIcons.More, tr("Einstellungen"), onSettings, tint = TwColors.Muted)
            IconCircle(Icons.Filled.Refresh, tr("Aktualisieren"), onRefresh, Modifier.rotate(angle), tint = if (refreshing) TwColors.Accent else TwColors.Muted)
        }
    }
}

@Composable
fun IconCircle(icon: ImageVector, desc: String, onClick: () -> Unit, modifier: Modifier = Modifier, tint: Color = TwColors.Text) {
    Box(Modifier.size(48.dp).clip(CircleShape).pressable(onClick), contentAlignment = Alignment.Center) {
        Icon(icon, desc, tint = tint, modifier = modifier.size(22.dp))
    }
}

/** Bottom navigation: icon over label, the selected one in the accent with a soft pill behind the icon. */
@Composable
fun BottomBar(selected: Int, items: List<Pair<String, ImageVector>>, onSelect: (Int) -> Unit) {
    val haptic = LocalHapticFeedback.current
    Column(Modifier.fillMaxWidth().background(TwColors.Header)) {
        Box(Modifier.fillMaxWidth().height(1.dp).background(TwColors.Stroke))
        Row(Modifier.selectableGroup().fillMaxWidth().navigationBarsPadding().heightIn(min = 66.dp), verticalAlignment = Alignment.CenterVertically) {
            items.forEachIndexed { i, (label, icon) ->
                val on = i == selected
                val c by animateColorAsState(if (on) TwColors.Accent else TwColors.Faint, tween(200), label = "nav")
                val pill by animateDpAsState(if (on) 48.dp else 32.dp, spring(dampingRatio = 0.7f, stiffness = 500f), label = "pill")
                Column(
                    Modifier.weight(1f).heightIn(min = 52.dp).selectable(selected = on, role = Role.Tab, interactionSource = remember { MutableInteractionSource() }, indication = null) {
                        if (!on) haptic.performHapticFeedback(HapticFeedbackType.TextHandleMove); onSelect(i)
                    },
                    horizontalAlignment = Alignment.CenterHorizontally,
                ) {
                    Box(Modifier.width(pill).height(30.dp).clip(RoundedCornerShape(15.dp)).background(if (on) TwColors.Accent.copy(alpha = 0.14f) else Color.Transparent), contentAlignment = Alignment.Center) {
                        Icon(icon, null, tint = c, modifier = Modifier.size(22.dp))
                    }
                    Spacer(Modifier.height(3.dp))
                    Text(label, style = TwType.Overline.copy(letterSpacing = androidx.compose.ui.unit.TextUnit(0.02f, androidx.compose.ui.unit.TextUnitType.Em)), color = c, maxLines = 1)
                }
            }
        }
    }
}

/** Round accent button with a soft glow. */
@Composable
fun Fab(onClick: () -> Unit) {
    Box(
        Modifier.size(58.dp).shadow(14.dp, CircleShape, ambientColor = TwColors.Accent, spotColor = TwColors.Accent)
            .clip(CircleShape).background(Brush.linearGradient(listOf(TwColors.Accent, TwColors.AccentDeep))).pressable(onClick),
        contentAlignment = Alignment.Center,
    ) { Icon(Icons.Filled.Add, tr("Hinzufügen"), tint = TwColors.Header, modifier = Modifier.size(26.dp)) }
}

/** Pull down to refresh, with the accent spinner. */
@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun Refreshable(refreshing: Boolean, onRefresh: () -> Unit, content: @Composable BoxScope.() -> Unit) {
    PullToRefreshBox(isRefreshing = refreshing, onRefresh = onRefresh, modifier = Modifier.fillMaxSize(), content = content)
}

/**
 * Input sheet sliding up from the bottom: replaces the stock dialogs with the same parameters,
 * so every editor (position, booking, alert, cash, search, IBKR) looks and moves the same.
 */
@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun TwSheet(
    onDismissRequest: () -> Unit,
    confirmButton: @Composable () -> Unit,
    dismissButton: (@Composable () -> Unit)? = null,
    title: (@Composable () -> Unit)? = null,
    text: (@Composable () -> Unit)? = null,
    containerColor: Color = TwColors.Elevated,
    @Suppress("UNUSED_PARAMETER") shape: androidx.compose.ui.graphics.Shape = RoundedCornerShape(28.dp),
) {
    val state = androidx.compose.material3.rememberModalBottomSheetState(skipPartiallyExpanded = true)
    androidx.compose.material3.ModalBottomSheet(
        onDismissRequest = onDismissRequest,
        sheetState = state,
        containerColor = containerColor,
        contentColor = TwColors.Text,
        scrimColor = Color(0x99000000),
        shape = RoundedCornerShape(topStart = 28.dp, topEnd = 28.dp),
        dragHandle = {
            Box(Modifier.padding(top = 10.dp, bottom = 6.dp).width(40.dp).height(4.dp).clip(RoundedCornerShape(2.dp)).background(TwColors.Faint.copy(alpha = 0.6f)))
        },
    ) {
        Column(
            Modifier.fillMaxWidth().imePadding().verticalScroll(androidx.compose.foundation.rememberScrollState())
                .padding(start = 24.dp, end = 24.dp, top = 8.dp, bottom = 20.dp),
        ) { Haptics {
            if (title != null) {
                androidx.compose.material3.ProvideTextStyle(TwType.Title) { title() }
                Spacer(Modifier.height(14.dp))
            }
            if (text != null) {
                androidx.compose.material3.ProvideTextStyle(TwType.Body.copy(color = TwColors.Muted)) { text() }
            }
            Spacer(Modifier.height(18.dp))
            Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.End, verticalAlignment = Alignment.CenterVertically) {
                dismissButton?.invoke()
                Spacer(Modifier.width(8.dp))
                confirmButton()
            }
        } }
    }
}

@Composable
internal fun SideBar(selected: Int, items: List<Pair<String, ImageVector>>, onSelect: (Int) -> Unit) {
    Column(Modifier.width(88.dp).background(TwColors.Header).statusBarsPadding().navigationBarsPadding()
        .selectableGroup().verticalScroll(rememberScrollState()).padding(vertical = 8.dp)) {
        items.forEachIndexed { index, (label, icon) ->
            val active = selected == index
            val color = if (active) TwColors.Accent else TwColors.Muted
            Column(Modifier.fillMaxWidth().padding(4.dp).clip(RoundedCornerShape(12.dp))
                .background(if (active) color.copy(alpha = 0.14f) else Color.Transparent)
                .selectable(active, role = Role.Tab) { onSelect(index) }.padding(vertical = 10.dp),
                horizontalAlignment = Alignment.CenterHorizontally) {
                Icon(icon, null, tint = color)
                Text(label, style = TwType.Caption, color = color)
            }
        }
    }
}
