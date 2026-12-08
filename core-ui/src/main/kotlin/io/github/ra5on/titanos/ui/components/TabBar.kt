package io.github.ra5on.titanos.ui.components

import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.IntrinsicSize
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.offset
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.statusBarsPadding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.displayCutout
import androidx.compose.foundation.layout.windowInsetsPadding
import androidx.compose.foundation.layout.only
import androidx.compose.foundation.layout.WindowInsetsSides
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.Icon
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.shadow
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.res.pluralStringResource
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.selected
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.semantics.stateDescription
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import io.github.ra5on.titanos.ui.R
import io.github.ra5on.titanos.ui.theme.Titan
import io.github.ra5on.titanos.ui.theme.TitanType
import io.github.ra5on.titanos.ui.theme.glassSurface

/** Ein Reiter der Leiste: Schlüssel, Name, Symbol, ungelesene Zahl; [note]: ein Punkt mit Hinweis in Worten (neue Version). */
data class TabItem(val key: String, val label: String, val icon: ImageVector, val badge: Int = 0, val note: String? = null)

/**
 * Die Leiste wie im Web 1.67 (PLAN §148 C11, Inhaber 01.12.2026: „wie im
 * Web“, „das dock unten sieht grauenhaft aus“): eine schwebende Glaskapsel
 * mit Start · Apps · Dateien · Konto, Symbol und Name, der gewählte Reiter als
 * Pille in der Akzentfarbe (Symbol und Name in Akzent, nie nur Farbe: TalkBack
 * sagt „ausgewählt“). [vertical]: im Querformat als schmale Leiste links
 * (Handy quer hat wenig Höhe, §148 B3), die Kamera-Aussparung bleibt frei.
 */
@Composable
fun TabBar(items: List<TabItem>, selected: String?, onSelect: (String) -> Unit, vertical: Boolean = false, modifier: Modifier = Modifier) {
    val c = Titan.colors
    val name = stringResource(R.string.ui_tabbar)
    if (vertical) {
        val shape = RoundedCornerShape(30.dp)
        Box(
            modifier.fillMaxHeight()
                .windowInsetsPadding(WindowInsets.displayCutout.only(WindowInsetsSides.Start))
                .statusBarsPadding().navigationBarsPadding()
                .padding(start = 10.dp, end = 4.dp, top = 10.dp, bottom = 10.dp),
            contentAlignment = Alignment.Center,
        ) {
            Column(
                Modifier.widthIn(min = 84.dp, max = 128.dp).width(IntrinsicSize.Max)
                    .shadow(16.dp, shape, ambientColor = Color.Black.copy(alpha = .3f), spotColor = Color.Black.copy(alpha = .3f))
                    .glassSurface(shape)
                    .verticalScroll(rememberScrollState())
                    .padding(5.dp)
                    .semantics { contentDescription = name },
                verticalArrangement = Arrangement.spacedBy(4.dp),
            ) {
                for (item in items) TabButton(item, item.key == selected, Modifier.fillMaxWidth().heightIn(min = 58.dp)) { onSelect(item.key) }
            }
        }
        return
    }
    val shape = RoundedCornerShape(34.dp)
    Box(
        modifier.fillMaxWidth().navigationBarsPadding().padding(start = 14.dp, end = 14.dp, top = 6.dp, bottom = 10.dp),
        contentAlignment = Alignment.Center,
    ) {
        Row(
            Modifier.widthIn(max = 560.dp).fillMaxWidth().heightIn(min = 66.dp)
                .shadow(18.dp, shape, ambientColor = Color.Black.copy(alpha = .35f), spotColor = Color.Black.copy(alpha = .35f))
                .glassSurface(shape)
                .padding(5.dp)
                .semantics { contentDescription = name },
            horizontalArrangement = Arrangement.spacedBy(4.dp),
        ) {
            for (item in items) TabButton(item, item.key == selected, Modifier.weight(1f).heightIn(min = 56.dp)) { onSelect(item.key) }
        }
    }
}

@Composable
private fun TabButton(item: TabItem, on: Boolean, modifier: Modifier, onClick: () -> Unit) {
    val c = Titan.colors
    val unread = if (item.badge > 0) pluralStringResource(R.plurals.ui_unread, item.badge, item.badge) else null
    val ink = if (on) c.accent else c.text
    Column(
        modifier.clip(RoundedCornerShape(30.dp))
            .background(if (on) c.accent.copy(alpha = if (c.dark) .20f else .16f) else Color.Transparent)
            .clickable(role = Role.Tab, onClick = onClick)
            .semantics(mergeDescendants = true) {
                contentDescription = item.label
                selected = on
                listOfNotNull(unread, item.note).takeIf { it.isNotEmpty() }?.let { stateDescription = it.joinToString(", ") }
            }
            .padding(horizontal = 4.dp, vertical = 6.dp),
        horizontalAlignment = Alignment.CenterHorizontally,
        verticalArrangement = Arrangement.Center,
    ) {
        Box(contentAlignment = Alignment.Center) {
            Icon(item.icon, null, tint = ink, modifier = Modifier.size(23.dp))
            if (item.note != null && item.badge == 0) {
                Box(Modifier.align(Alignment.TopEnd).offset(x = 5.dp, y = (-2).dp).size(9.dp).clip(CircleShape).background(c.accent))
            }
            if (item.badge > 0) {
                Box(
                    Modifier.align(Alignment.TopEnd).offset(x = 10.dp, y = (-6).dp).heightIn(min = 17.dp).widthIn(min = 17.dp)
                        .clip(CircleShape).background(Color(0xFFDC2626)).padding(horizontal = 4.dp),
                    contentAlignment = Alignment.Center,
                ) {
                    Text(if (item.badge > 99) "99+" else item.badge.toString(), style = TitanType.nav, color = Color.White, fontWeight = FontWeight.SemiBold)
                }
            }
        }
        // Ganze Wörter: der Name bricht nur zwischen Wörtern um, nie mitten im Wort.
        Text(item.label, style = TitanType.nav, fontWeight = FontWeight.SemiBold, color = ink, textAlign = TextAlign.Center, modifier = Modifier.padding(top = 3.dp))
    }
}
