package com.terminalwidget.app.ui

import com.terminalwidget.core.tr
import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.remember
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.unit.dp
import com.terminalwidget.app.R

/** Covers the app until fingerprint, face or screen lock succeeds. */
@Composable
fun LockScreen(onUnlock: () -> Unit) {
    Box(
        Modifier.fillMaxSize().background(TwColors.Bg)
            // swallow touches so nothing underneath reacts
            .clickable(remember { MutableInteractionSource() }, indication = null) {},
        contentAlignment = Alignment.Center,
    ) {
        Column(horizontalAlignment = Alignment.CenterHorizontally, verticalArrangement = Arrangement.Center, modifier = Modifier.padding(32.dp)) {
            Box(Modifier.size(84.dp).clip(RoundedCornerShape(24.dp)).background(TwColors.Card), contentAlignment = Alignment.Center) {
                Image(painterResource(R.drawable.ic_launcher_background), null, Modifier.size(84.dp))
                Image(painterResource(R.drawable.ic_launcher_foreground), null, Modifier.size(84.dp))
            }
            Spacer(Modifier.height(24.dp))
            Text(tr("TerminalWidget ist gesperrt"), style = TwType.Title, color = TwColors.Text)
            Spacer(Modifier.height(6.dp))
            Text(tr("Mit Fingerabdruck, Gesicht oder Displaysperre entsperren."), style = TwType.Caption, color = TwColors.Muted)
            Spacer(Modifier.height(28.dp))
            PrimaryButton(tr("Entsperren"), onUnlock)
        }
    }
}
