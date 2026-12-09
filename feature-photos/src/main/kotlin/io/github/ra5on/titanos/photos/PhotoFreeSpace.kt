package io.github.ra5on.titanos.photos

import androidx.compose.foundation.layout.BoxScope
import androidx.compose.foundation.layout.padding
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.setValue
import androidx.compose.runtime.getValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.res.pluralStringResource
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.unit.dp
import io.github.ra5on.titanos.ui.Format
import io.github.ra5on.titanos.ui.R as UiR
import io.github.ra5on.titanos.ui.components.ConfirmDialog
import io.github.ra5on.titanos.ui.components.DialogAction
import io.github.ra5on.titanos.ui.theme.Titan
import io.github.ra5on.titanos.ui.theme.TitanType
import java.time.Instant
import java.time.LocalDate
import java.time.ZoneId

/** Einfacher Bestätigungsdialog, kein Eintippen; der gefährliche Knopf links von „Abbrechen“. */
@Composable
fun BoxScope.FreeDialog(state: FreeState, onDelete: () -> Unit, onDismiss: () -> Unit) {
    val cancel = stringResource(UiR.string.ui_cancel)
    when (state) {
        is FreeState.Ready -> ConfirmDialog(
            title = stringResource(R.string.photos_free_title),
            text = stringResource(R.string.photos_free_body, count(state.count), Format.bytes(state.bytes)),
            actions = listOf(
                DialogAction(stringResource(R.string.photos_free_do, count(state.count)), danger = true, onClick = onDelete),
                DialogAction(cancel, onClick = onDismiss),
            ),
            onDismiss = onDismiss,
        ) {
            Text(stringResource(R.string.photos_free_android), style = TitanType.body, color = Titan.colors.muted, modifier = Modifier.padding(bottom = 14.dp))
            if (state.more) Text(stringResource(R.string.photos_free_more, count(state.count)), style = TitanType.body, color = Titan.colors.muted, modifier = Modifier.padding(bottom = 14.dp))
        }
        else -> ConfirmDialog(
            title = stringResource(R.string.photos_free_title),
            text = stringResource(
                when (state) {
                    FreeState.Checking -> R.string.photos_free_checking
                    FreeState.Nothing -> R.string.photos_free_nothing
                    FreeState.Done -> R.string.photos_free_done
                    else -> R.string.photos_free_failed
                },
            ),
            actions = listOf(DialogAction(if (state == FreeState.Checking) cancel else stringResource(R.string.photos_ok), onClick = onDismiss)),
            onDismiss = onDismiss,
        )
    }
}

/** Kachel der Startseite (Entwurf 10): „Foto-Sicherung · 12 418 gesichert“. */
@Composable
fun homeTileText(view: PhotosView): String = when {
    !view.settings.enabled -> stringResource(R.string.photos_home_off)
    !view.settings.hasTarget -> stringResource(R.string.photos_target_none)
    view.access == Access.None -> stringResource(R.string.photos_no_access)
    !view.upToDate && view.pending.values.sum() > 0 -> pluralStringResource(R.plurals.photos_pending, view.pending.values.sum(), count(view.pending.values.sum()))
    else -> pluralStringResource(R.plurals.photos_home_saved, view.savedCount, count(view.savedCount))
}

/** „9:12“ heute, sonst „gestern“ bzw. das Datum. */
@Composable
internal fun lastText(at: Instant): String {
    val zone = ZoneId.systemDefault()
    val d = at.atZone(zone).toLocalDate()
    return if (d == LocalDate.now(zone)) {
        java.time.format.DateTimeFormatter.ofLocalizedTime(java.time.format.FormatStyle.SHORT).format(at.atZone(zone))
    } else {
        Format.shortDate(at, stringResource(R.string.photos_today), stringResource(R.string.photos_yesterday))
    }
}
