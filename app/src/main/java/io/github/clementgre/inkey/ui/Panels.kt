package io.github.clementgre.inkey.ui

import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.PushPin
import androidx.compose.material.icons.outlined.Add
import androidx.compose.material.icons.outlined.AlternateEmail
import androidx.compose.material.icons.outlined.Close
import androidx.compose.material.icons.outlined.DeleteSweep
import androidx.compose.material.icons.outlined.Settings
import androidx.compose.material.icons.outlined.PushPin
import androidx.compose.material.icons.outlined.Search
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.Icon
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import io.github.clementgre.inkey.ime.InkeyImeService
import io.github.clementgre.inkey.ime.KeyboardState
import io.github.clementgre.inkey.ime.Panel
import io.github.clementgre.inkey.ime.RelayBar

/** Copied texts, newest first: tap to paste, pin to keep, the bin clears everything not pinned. */
@Composable
fun ClipboardPanel(state: KeyboardState, service: InkeyImeService, height: Dp) {
    Column(Modifier.fillMaxWidth().height(height).padding(horizontal = 6.dp)) {
        Row(Modifier.fillMaxWidth().height(36.dp), verticalAlignment = Alignment.CenterVertically) {
            Text("Clipboard", color = InkeyColors.Hint, fontSize = 13.sp, modifier = Modifier.weight(1f).padding(start = 6.dp))
            SmallIcon(Icons.Outlined.Settings, "Settings") { service.openSettings() }
            SmallIcon(Icons.Outlined.DeleteSweep, "Clear unpinned") { service.clearHistory() }
            SmallIcon(Icons.Outlined.Close, "Close") { state.panel = Panel.KEYS }
        }
        if (state.clipHistory.isEmpty()) {
            Box(Modifier.fillMaxSize(), contentAlignment = Alignment.Center) {
                Text("Copied texts appear here", color = InkeyColors.HintMuted, fontSize = 14.sp)
            }
            return@Column
        }
        LazyColumn(verticalArrangement = Arrangement.spacedBy(5.dp), modifier = Modifier.fillMaxSize()) {
            items(state.clipHistory, key = { it.text }) { item ->
                Row(
                    Modifier
                        .fillMaxWidth()
                        .clip(RoundedCornerShape(14.dp))
                        .background(InkeyColors.Letter)
                        .clickable { service.pasteFromHistory(item) }
                        .padding(start = 12.dp),
                    verticalAlignment = Alignment.CenterVertically,
                ) {
                    Text(
                        item.text.replace(Regex("\\s+"), " ").trim(),
                        color = InkeyColors.Text,
                        fontSize = 14.sp,
                        maxLines = 2,
                        overflow = TextOverflow.Ellipsis,
                        modifier = Modifier.weight(1f).padding(vertical = 10.dp),
                    )
                    SmallIcon(
                        if (item.pinned) Icons.Filled.PushPin else Icons.Outlined.PushPin,
                        "Pin",
                        tint = if (item.pinned) InkeyColors.Accent else InkeyColors.HintMuted,
                    ) { service.togglePin(item) }
                    SmallIcon(Icons.Outlined.Close, "Remove", tint = InkeyColors.HintMuted) { service.removeFromHistory(item) }
                }
            }
        }
    }
}

/**
 * Replaces the strip while picking a Firefox Relay alias. The keys keep working and type into
 * the search; enter picks the first alias, or creates one when nothing matches.
 */
@Composable
fun RelayBarView(bar: RelayBar, service: InkeyImeService) {
    val results = service.relayResults(bar)
    Column(Modifier.fillMaxWidth().padding(horizontal = 6.dp)) {
        Row(Modifier.fillMaxWidth().height(40.dp), verticalAlignment = Alignment.CenterVertically) {
            Icon(Icons.Outlined.AlternateEmail, null, tint = InkeyColors.Accent, modifier = Modifier.padding(horizontal = 8.dp).size(18.dp))
            Row(
                Modifier.weight(1f).height(32.dp).clip(RoundedCornerShape(16.dp)).background(InkeyColors.Letter).padding(horizontal = 12.dp),
                verticalAlignment = Alignment.CenterVertically,
            ) {
                Icon(Icons.Outlined.Search, null, tint = InkeyColors.HintMuted, modifier = Modifier.size(16.dp))
                Text(
                    text = bar.query.ifEmpty { bar.site?.let { "Aliases · $it" } ?: "Search aliases" },
                    color = if (bar.query.isEmpty()) InkeyColors.HintMuted else InkeyColors.Text,
                    fontSize = 14.sp,
                    maxLines = 1,
                    modifier = Modifier.padding(start = 8.dp).weight(1f),
                )
                if (bar.busy) CircularProgressIndicator(Modifier.size(14.dp), color = InkeyColors.Accent, strokeWidth = 2.dp)
            }
            SmallIcon(Icons.Outlined.Close, "Close") { service.closeRelay() }
        }
        Row(
            Modifier.fillMaxWidth().height(42.dp).horizontalScroll(rememberScrollState()),
            horizontalArrangement = Arrangement.spacedBy(6.dp),
            verticalAlignment = Alignment.CenterVertically,
        ) {
            bar.message?.let { Text(it, color = InkeyColors.Hint, fontSize = 13.sp, modifier = Modifier.padding(horizontal = 6.dp)) }
            val newLabel = bar.query.trim().ifEmpty { bar.site.orEmpty() }
            if (bar.message == null || newLabel.isNotEmpty()) {
                PillButton(Icons.Outlined.Add, if (newLabel.isEmpty()) "New alias" else "New alias for $newLabel") { service.createAlias() }
            }
            results.take(20).forEach { alias ->
                Column(
                    Modifier
                        .height(36.dp)
                        .clip(RoundedCornerShape(18.dp))
                        .background(InkeyColors.Chip)
                        .clickable { service.pickAlias(alias) }
                        .padding(horizontal = 12.dp),
                    verticalArrangement = Arrangement.Center,
                ) {
                    Text(alias.address, color = InkeyColors.Text, fontSize = 13.sp, maxLines = 1, modifier = Modifier.widthIn(max = 240.dp), overflow = TextOverflow.Ellipsis)
                    if (alias.label.isNotBlank()) {
                        Text(alias.label, color = InkeyColors.Hint, fontSize = 10.sp, maxLines = 1)
                    }
                }
            }
        }
    }
}

@Composable
private fun PillButton(icon: ImageVector, text: String, onClick: () -> Unit) {
    Row(
        Modifier
            .height(36.dp)
            .clip(RoundedCornerShape(18.dp))
            .background(InkeyColors.AccentKey)
            .clickable(onClick = onClick)
            .padding(horizontal = 12.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Icon(icon, null, tint = InkeyColors.Text, modifier = Modifier.size(16.dp))
        Text(text, color = InkeyColors.Text, fontSize = 13.sp, maxLines = 1, modifier = Modifier.padding(start = 6.dp))
    }
}

@Composable
private fun SmallIcon(icon: ImageVector, description: String, tint: androidx.compose.ui.graphics.Color = InkeyColors.Hint, onClick: () -> Unit) {
    Box(Modifier.size(38.dp).clip(CircleShape).clickable(onClick = onClick), contentAlignment = Alignment.Center) {
        Icon(icon, description, tint = tint, modifier = Modifier.size(20.dp))
    }
}
