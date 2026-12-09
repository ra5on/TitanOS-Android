package io.github.ra5on.titanos.pim.con

import androidx.activity.compose.BackHandler
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.input.key.key
import androidx.compose.ui.input.key.type
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.pluralStringResource
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.onClick
import androidx.compose.ui.unit.dp
import io.github.ra5on.titanos.pim.ChoiceRows
import io.github.ra5on.titanos.pim.PimIcons
import io.github.ra5on.titanos.pim.R
import io.github.ra5on.titanos.pim.SettingsGroup
import io.github.ra5on.titanos.pim.ToggleRow
import io.github.ra5on.titanos.ui.components.ButtonKind
import io.github.ra5on.titanos.ui.components.Card
import io.github.ra5on.titanos.ui.components.ConfirmDialog
import io.github.ra5on.titanos.ui.components.DialogAction
import io.github.ra5on.titanos.ui.components.EmptyState
import io.github.ra5on.titanos.ui.components.ListRow
import io.github.ra5on.titanos.ui.components.Note
import io.github.ra5on.titanos.ui.components.Page
import io.github.ra5on.titanos.ui.components.Problem
import io.github.ra5on.titanos.ui.components.RowIcon
import io.github.ra5on.titanos.ui.components.SectionHeader
import io.github.ra5on.titanos.ui.components.TitanButton
import io.github.ra5on.titanos.ui.theme.Titan
import io.github.ra5on.titanos.ui.theme.TitanIcons
import io.github.ra5on.titanos.ui.theme.TitanType
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import io.github.ra5on.titanos.ui.R as UiR

/** Dubletten (MergeView-Liste): Sätze möglicher Doppelter mit dem Grund. */
@Composable
internal fun DuplicatesPage(model: ContactsModel, go: (ConRoute) -> Unit, onBack: () -> Unit) {
    BackHandler(onBack = onBack)
    var sets by remember { mutableStateOf<List<DuplicateSet>?>(null) }
    var problem by remember { mutableStateOf<ConProblem?>(null) }
    LaunchedEffect(Unit) { runCatching { model.api.duplicates() }.onSuccess { sets = it }.onFailure { problem = conProblemOf(it) } }
    Page(topBar = { ConTop(stringResource(R.string.con_duplicates), onBack) }) {
        problem?.let { Problem(conProblemText(it), Modifier.padding(top = 10.dp)) }
        val list = sets
        when {
            list == null -> Text(stringResource(UiR.string.ui_loading), style = TitanType.body, color = Titan.colors.muted, modifier = Modifier.padding(16.dp))
            list.isEmpty() -> EmptyState(stringResource(R.string.con_no_duplicates), stringResource(R.string.con_no_duplicates_text))
            else -> {
                Note(stringResource(R.string.con_duplicates_note), Modifier.padding(top = 10.dp))
                for (s in list) {
                    Card(Modifier.padding(top = 10.dp)) {
                        val names = s.ids.mapNotNull { model.item(it) }.joinToString(" · ") { model.display(it) }
                        ListRow(names, sub = s.matches.joinToString("\n") { m ->
                            when (m.kind) { "email" -> "E-Mail"; "phone" -> "☎"; else -> "Name" }.let { k -> "$k: ${m.value}" }
                        }, chevron = true, onClick = { go(ConRoute.Merge(s)) })
                    }
                }
            }
        }
        Box(Modifier.navigationBarsPadding())
    }
}

/** Zusammenführen (MergeView.svelte): welcher bleibt, Felder vereint, Bild wählen. */
@Composable
internal fun MergePage(model: ContactsModel, set: DuplicateSet, onDone: () -> Unit) {
    BackHandler(onBack = onDone)
    val scope = rememberCoroutineScope()
    var contacts by remember { mutableStateOf<List<Contact>>(emptyList()) }
    var keep by remember { mutableStateOf(0) }
    var photo by remember { mutableStateOf("keep") }
    var problem by remember { mutableStateOf<ConProblem?>(null) }
    LaunchedEffect(set) { contacts = set.ids.take(2).mapNotNull { runCatching { model.api.contact(it) }.getOrNull() } }
    Page(topBar = { ConTop(stringResource(R.string.con_merge), onDone) }) {
        problem?.let { Problem(conProblemText(it), Modifier.padding(top = 10.dp)) }
        if (contacts.size < 2) { Text(stringResource(UiR.string.ui_loading), style = TitanType.body, color = Titan.colors.muted, modifier = Modifier.padding(16.dp)); return@Page }
        val a = contacts[keep]
        val b = contacts[1 - keep]
        SectionHeader(stringResource(R.string.con_merge_keep))
        Card {
            ChoiceRows(contacts.mapIndexed { i, c -> i to c.name.ifBlank { c.org } }, keep, { keep = it },
                subs = contacts.mapIndexed { i, c -> i to listOf(c.phones.size, c.emails.size).let { (p, m) -> "☎ $p · @ $m" } }.toMap())
        }
        fun <T> union(x: List<T>, y: List<T>, key: (T) -> String) = (x + y).distinctBy(key)
        val merged = ContactInput(
            first = a.first.ifBlank { b.first }, last = a.last.ifBlank { b.last }, org = a.org.ifBlank { b.org },
            phones = union(a.phones, b.phones) { it.value.filter(Char::isDigit) }.map { TypedValue(it.type, it.value) },
            emails = union(a.emails, b.emails) { it.value.lowercase() }.map { TypedValue(it.type, it.value) },
            addresses = union(a.addresses, b.addresses) { (it.street + it.city).lowercase() }.map { AddressInput(it.type, it.street, it.city, it.postcode, it.region, it.country) },
            birthday = a.birthday.ifBlank { b.birthday }, notes = listOf(a.notes, b.notes).filter { it.isNotBlank() }.distinct().joinToString("\n\n"),
        )
        SectionHeader(stringResource(R.string.con_merge_result))
        Card {
            ListRow(listOf(merged.first, merged.last).filter { it.isNotBlank() }.joinToString(" ").ifBlank { merged.org }, sub = merged.org.takeIf { it.isNotBlank() })
            if (merged.phones.isNotEmpty()) ListRow(stringResource(R.string.con_phones), sub = merged.phones.joinToString("\n") { it.value }, divider = true)
            if (merged.emails.isNotEmpty()) ListRow(stringResource(R.string.con_emails), sub = merged.emails.joinToString("\n") { it.value }, divider = true)
            if (merged.addresses.isNotEmpty()) ListRow(stringResource(R.string.con_addresses), sub = merged.addresses.joinToString("\n") { "${it.street}, ${it.postcode} ${it.city}" }, divider = true)
            if (merged.birthday.isNotBlank()) ListRow(stringResource(R.string.con_birthday), sub = birthdayText(merged.birthday), divider = true)
        }
        if (a.hasPhoto || b.hasPhoto) {
            SectionHeader(stringResource(R.string.con_merge_photo))
            Card {
                ChoiceRows(listOf("keep" to stringResource(R.string.con_merge_photo_keep), "drop" to stringResource(R.string.con_merge_photo_drop), "none" to stringResource(R.string.con_merge_photo_none)), photo, { photo = it })
            }
        }
        Note(stringResource(R.string.con_merge_note), Modifier.padding(top = 10.dp))
        TitanButton(stringResource(R.string.con_merge_do), {
            scope.launch {
                runCatching { model.api.merge(EtagRef(a.id, a.etag), EtagRef(b.id, b.etag), merged, photo) }.onSuccess { onDone() }.onFailure { problem = conProblemOf(it) }
            }
        }, Modifier.fillMaxWidth().padding(top = 14.dp), kind = ButtonKind.Primary, icon = PimIcons.merge)
        Box(Modifier.navigationBarsPadding())
    }
}

/** Vorschläge aus Mail (SuggestionRow.svelte): gelernte Adressen als Kontakt übernehmen. */
@Composable
internal fun SuggestionsPage(model: ContactsModel, onBack: () -> Unit, onOpen: (String) -> Unit) {
    BackHandler(onBack = onBack)
    val scope = rememberCoroutineScope()
    var list by remember { mutableStateOf<List<Suggestion>?>(null) }
    var problem by remember { mutableStateOf<ConProblem?>(null) }
    LaunchedEffect(Unit) { runCatching { model.api.suggestions() }.onSuccess { list = it }.onFailure { problem = conProblemOf(it) } }
    Page(topBar = { ConTop(stringResource(R.string.con_suggestions), onBack) }) {
        problem?.let { Problem(conProblemText(it), Modifier.padding(top = 10.dp)) }
        val l = list
        when {
            l == null -> Text(stringResource(UiR.string.ui_loading), style = TitanType.body, color = Titan.colors.muted, modifier = Modifier.padding(16.dp))
            l.isEmpty() -> EmptyState(stringResource(R.string.con_no_suggestions), stringResource(R.string.con_no_suggestions_text))
            else -> Card(Modifier.padding(top = 10.dp)) {
                l.forEachIndexed { i, s ->
                    ListRow(s.name.ifBlank { s.addr }, sub = s.addr + " · " + pluralStringResource(R.plurals.con_mails, s.count, s.count), divider = i > 0, right = {
                        TitanButton(stringResource(R.string.con_add), {
                            scope.launch { runCatching { model.api.fromSuggestion(s.addr) }.onSuccess { model.reload(); onOpen(it.id) }.onFailure { problem = conProblemOf(it) } }
                        })
                    })
                }
            }
        }
        Box(Modifier.navigationBarsPadding())
    }
}

/** Einstellungen von Kontakte, aufklappbar; Import/Export und Abgleich mit dem Handy. */
@Composable
internal fun ContactsSettings(model: ContactsModel, onBack: () -> Unit, onSyncSettings: () -> Unit) {
    BackHandler(onBack = onBack)
    val context = LocalContext.current
    val scope = rememberCoroutineScope()
    val p = model.prefs
    var message by remember { mutableStateOf<String?>(null) }
    var replace by remember { mutableStateOf(false) }
    val doneText = stringResource(R.string.con_imported)
    val pick = rememberLauncherForActivityResult(ActivityResultContracts.OpenDocument()) { uri ->
        if (uri != null) scope.launch {
            runCatching {
                val bytes = withContext(Dispatchers.IO) { context.contentResolver.openInputStream(uri)!!.use { it.readBytes() } }
                model.api.importVcf(bytes, replace)
            }.onSuccess { r -> message = doneText.format(r.added, r.updated, r.skipped, r.failed.size); model.reload() }.onFailure { model.problem = conProblemOf(it) }
        }
    }
    val save = rememberLauncherForActivityResult(ActivityResultContracts.CreateDocument("text/vcard")) { uri ->
        if (uri != null) scope.launch {
            runCatching { withContext(Dispatchers.IO) { context.contentResolver.openOutputStream(uri)!!.use { out -> kotlinx.coroutines.runBlocking { model.api.exportVcf(out) } } } }
                .onFailure { model.problem = conProblemOf(it) }
        }
    }
    Page(topBar = { ConTop(stringResource(R.string.con_settings), onBack) }, overlay = {
        message?.let { m -> ConfirmDialog(stringResource(R.string.con_import), m, listOf(DialogAction(stringResource(UiR.string.ui_close)) { message = null }), onDismiss = { message = null }) }
    }) {
        model.problem?.let { Problem(conProblemText(it), Modifier.padding(top = 10.dp)) }
        val sorts = listOf("last" to stringResource(R.string.con_sort_last), "first" to stringResource(R.string.con_sort_first))
        SettingsGroup(stringResource(R.string.con_set_sort), sorts.first { it.first == p.sortBy }.second, initiallyOpen = true) {
            ChoiceRows(sorts, p.sortBy, { model.updatePrefs(p.copy(sortBy = it)) })
        }
        val shows = listOf("first" to stringResource(R.string.con_show_first), "last" to stringResource(R.string.con_show_last))
        SettingsGroup(stringResource(R.string.con_set_show), shows.first { it.first == p.showAs }.second) {
            ChoiceRows(shows, p.showAs, { model.updatePrefs(p.copy(showAs = it)) })
        }
        SettingsGroup(stringResource(R.string.con_set_display), null) {
            ToggleRow(stringResource(R.string.con_set_photos), p.photos, { model.updatePrefs(p.copy(photos = it)) })
            ToggleRow(stringResource(R.string.con_set_org), p.showOrg, { model.updatePrefs(p.copy(showOrg = it)) }, divider = true)
            ToggleRow(stringResource(R.string.con_set_index), p.index, { model.updatePrefs(p.copy(index = it)) }, divider = true)
            ToggleRow(stringResource(R.string.con_set_birthdays), p.birthdaysSoon, { model.updatePrefs(p.copy(birthdaysSoon = it)) }, divider = true)
            ToggleRow(stringResource(R.string.con_set_suggestions), p.suggestions, { model.updatePrefs(p.copy(suggestions = it)) }, sub = stringResource(R.string.con_set_suggestions_sub), divider = true)
            ToggleRow(stringResource(R.string.con_set_confirm), p.confirmDelete, { model.updatePrefs(p.copy(confirmDelete = it)) }, divider = true)
        }
        val phoneTypes = listOf("mobile" to stringResource(R.string.con_type_mobile), "home" to stringResource(R.string.con_type_home), "work" to stringResource(R.string.con_type_work), "other" to stringResource(R.string.con_type_other))
        SettingsGroup(stringResource(R.string.con_set_phone_type), phoneTypes.first { it.first == p.phoneType }.second) {
            ChoiceRows(phoneTypes, p.phoneType, { model.updatePrefs(p.copy(phoneType = it)) })
        }
        SettingsGroup(stringResource(R.string.con_set_me), model.me?.let { model.item(it) }?.let { model.display(it) } ?: stringResource(R.string.con_me_none)) {
            ListRow(stringResource(R.string.con_me_hint))
            if (model.me != null) ListRow(stringResource(R.string.con_unset_me), divider = true, onClick = { model.chooseMe(null) })
        }
        SettingsGroup(stringResource(R.string.con_set_files), null) {
            ListRow(stringResource(R.string.con_export), icon = { RowIcon(TitanIcons.download) }, onClick = { save.launch("Kontakte.vcf") })
            ListRow(stringResource(R.string.con_import_skip), divider = true, icon = { RowIcon(TitanIcons.upload) }, onClick = { replace = false; pick.launch(arrayOf("text/vcard", "text/x-vcard", "*/*")) })
            ListRow(stringResource(R.string.con_import_replace), divider = true, icon = { RowIcon(TitanIcons.upload) }, onClick = { replace = true; pick.launch(arrayOf("text/vcard", "text/x-vcard", "*/*")) })
        }
        SectionHeader(stringResource(R.string.con_phone))
        Card { ListRow(stringResource(R.string.sync_title), sub = stringResource(R.string.con_phone_sub), chevron = true, icon = { RowIcon(TitanIcons.sync) }, onClick = onSyncSettings) }
        Box(Modifier.navigationBarsPadding())
    }
}
