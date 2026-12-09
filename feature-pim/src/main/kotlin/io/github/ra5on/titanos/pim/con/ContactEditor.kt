package io.github.ra5on.titanos.pim.con

import androidx.activity.compose.BackHandler
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.PickVisualMediaRequest
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.input.key.type
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.role
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.unit.dp
import io.github.ra5on.titanos.pim.R
import io.github.ra5on.titanos.pim.ToggleRow
import io.github.ra5on.titanos.pim.cal.DatePick
import io.github.ra5on.titanos.ui.components.ButtonKind
import io.github.ra5on.titanos.ui.components.Card
import io.github.ra5on.titanos.ui.components.Chip
import io.github.ra5on.titanos.ui.components.IconButton
import io.github.ra5on.titanos.ui.components.ListRow
import io.github.ra5on.titanos.ui.components.Page
import io.github.ra5on.titanos.ui.components.Problem
import io.github.ra5on.titanos.ui.components.SectionHeader
import io.github.ra5on.titanos.ui.components.TextInput
import io.github.ra5on.titanos.ui.components.TitanButton
import io.github.ra5on.titanos.ui.theme.Titan
import io.github.ra5on.titanos.ui.theme.TitanIcons
import io.github.ra5on.titanos.ui.theme.TitanType
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import java.time.LocalDate
import io.github.ra5on.titanos.ui.R as UiR

/** Kontakt anlegen oder bearbeiten mit allen Feldern des Webs (ContactEditor.svelte) und Bild. */
@Composable
internal fun ContactEditor(model: ContactsModel, id: String?, onDone: (String?) -> Unit) {
    BackHandler { onDone(id) }
    val context = LocalContext.current
    val scope = rememberCoroutineScope()
    var before by remember { mutableStateOf<Contact?>(null) }
    LaunchedEffect(id) { if (id != null) runCatching { model.api.contact(id) }.onSuccess { before = it } }
    val c = before
    var first by remember(c) { mutableStateOf(c?.first.orEmpty()) }
    var last by remember(c) { mutableStateOf(c?.last.orEmpty()) }
    var org by remember(c) { mutableStateOf(c?.org.orEmpty()) }
    var phones by remember(c) { mutableStateOf(c?.phones?.map { it.type to it.value } ?: emptyList()) }
    var emails by remember(c) { mutableStateOf(c?.emails?.map { it.type to it.value } ?: emptyList()) }
    var addresses by remember(c) { mutableStateOf(c?.addresses ?: emptyList()) }
    var birthday by remember(c) { mutableStateOf(c?.birthday.orEmpty()) }
    var noYear by remember(c) { mutableStateOf(c?.birthday?.startsWith("--") == true) }
    var notes by remember(c) { mutableStateOf(c?.notes.orEmpty()) }
    var newPhoto by remember { mutableStateOf<Pair<ByteArray, String>?>(null) }
    var dropPhoto by remember { mutableStateOf(false) }
    var problem by remember { mutableStateOf<ConProblem?>(null) }
    var nameMissing by remember { mutableStateOf(false) }
    var pickDate by remember { mutableStateOf(false) }
    val pick = rememberLauncherForActivityResult(ActivityResultContracts.PickVisualMedia()) { uri ->
        if (uri != null) scope.launch {
            val bytes = withContext(Dispatchers.IO) { context.contentResolver.openInputStream(uri)?.use { it.readBytes() } }
            if (bytes != null) { newPhoto = bytes to (context.contentResolver.getType(uri) ?: "image/jpeg"); dropPhoto = false }
        }
    }
    fun input() = ContactInput(
        first = first.trim(), last = last.trim(), org = org.trim(),
        phones = phones.filter { it.second.isNotBlank() }.map { TypedValue(it.first, it.second.trim()) },
        emails = emails.filter { it.second.isNotBlank() }.map { TypedValue(it.first, it.second.trim()) },
        addresses = addresses.filter { listOf(it.street, it.city, it.postcode, it.region, it.country).any { s -> s.isNotBlank() } }
            .map { AddressInput(it.type, it.street.trim(), it.city.trim(), it.postcode.trim(), it.region.trim(), it.country.trim()) },
        birthday = birthday, notes = notes,
    )
    fun save() {
        val i = input()
        if (i.first.isEmpty() && i.last.isEmpty() && i.org.isEmpty() && i.emails.isEmpty() && i.phones.isEmpty()) { nameMissing = true; return }
        scope.launch {
            try {
                var saved = if (c == null) model.api.create(i) else model.api.update(c.id, c.etag, i)
                newPhoto?.let { (bytes, type) -> saved = model.api.putPhoto(saved.id, saved.etag, "bild." + (type.substringAfter('/').ifBlank { "jpg" }), bytes, type); model.forgetPhoto(saved.id) }
                if (dropPhoto && c?.hasPhoto == true) { saved = model.api.removePhoto(saved.id, saved.etag); model.forgetPhoto(saved.id) }
                onDone(saved.id)
            } catch (e: Exception) { problem = conProblemOf(e) }
        }
    }
    val types = listOf("mobile" to stringResource(R.string.con_type_mobile), "home" to stringResource(R.string.con_type_home), "work" to stringResource(R.string.con_type_work), "other" to stringResource(R.string.con_type_other))
    val mailTypes = types.drop(1)
    Page(topBar = {
        ConTop(stringResource(if (id == null) R.string.con_new else R.string.con_edit_title), { onDone(id) }, backLabel = stringResource(UiR.string.ui_cancel)) {
            Text(stringResource(R.string.con_done), style = TitanType.button, color = Titan.colors.accent,
                modifier = Modifier.clip(RoundedCornerShape(16.dp)).clickable(role = Role.Button) { save() }.padding(horizontal = 12.dp, vertical = 10.dp))
        }
    }) {
        problem?.let { Problem(conProblemText(it), Modifier.padding(top = 10.dp)) }
        Column(Modifier.fillMaxWidth().padding(top = 12.dp), horizontalAlignment = Alignment.CenterHorizontally) {
            val bmp = newPhoto?.first?.let { android.graphics.BitmapFactory.decodeByteArray(it, 0, it.size)?.asImageBitmapSafe() }
            Avatar(listOf(first, last).joinToString(" "), org, bmp, 96.dp)
            Row(horizontalArrangement = Arrangement.spacedBy(8.dp), modifier = Modifier.padding(top = 8.dp)) {
                Chip(stringResource(R.string.con_photo_pick)) { pick.launch(PickVisualMediaRequest(ActivityResultContracts.PickVisualMedia.ImageOnly)) }
                if ((c?.hasPhoto == true && !dropPhoto) || newPhoto != null) Chip(stringResource(R.string.con_photo_remove)) { newPhoto = null; dropPhoto = true }
            }
            if (dropPhoto) Text(stringResource(R.string.con_photo_removed), style = TitanType.small, color = Titan.colors.muted)
        }
        SectionHeader(stringResource(R.string.con_name))
        TextInput(first, { first = it; nameMissing = false }, stringResource(R.string.con_first), placeholder = stringResource(R.string.con_first))
        TextInput(last, { last = it; nameMissing = false }, stringResource(R.string.con_last), Modifier.padding(top = 8.dp), placeholder = stringResource(R.string.con_last))
        TextInput(org, { org = it; nameMissing = false }, stringResource(R.string.con_org), Modifier.padding(top = 8.dp), placeholder = stringResource(R.string.con_org))
        if (nameMissing) Problem(stringResource(R.string.con_name_missing), Modifier.padding(top = 6.dp))

        SectionHeader(stringResource(R.string.con_phones))
        phones.forEachIndexed { i, (t, v) ->
            ValueEditor(t, v, types, KeyboardType.Phone, onType = { nt -> phones = phones.toMutableList().also { it[i] = nt to v } },
                onValue = { nv -> phones = phones.toMutableList().also { it[i] = t to nv } }, onRemove = { phones = phones.filterIndexed { j, _ -> j != i } })
        }
        Chip("+ " + stringResource(R.string.con_add_phone)) { phones = phones + (model.prefs.phoneType to "") }

        SectionHeader(stringResource(R.string.con_emails))
        emails.forEachIndexed { i, (t, v) ->
            ValueEditor(t, v, mailTypes, KeyboardType.Email, onType = { nt -> emails = emails.toMutableList().also { it[i] = nt to v } },
                onValue = { nv -> emails = emails.toMutableList().also { it[i] = t to nv } }, onRemove = { emails = emails.filterIndexed { j, _ -> j != i } })
        }
        Chip("+ " + stringResource(R.string.con_add_email)) { emails = emails + ("home" to "") }

        SectionHeader(stringResource(R.string.con_addresses))
        addresses.forEachIndexed { i, a ->
            Card(Modifier.padding(bottom = 8.dp)) {
                Column(Modifier.padding(12.dp), verticalArrangement = Arrangement.spacedBy(6.dp)) {
                    Row(horizontalArrangement = Arrangement.spacedBy(6.dp), verticalAlignment = Alignment.CenterVertically) {
                        for ((k, l) in mailTypes) Chip(l, a.type == k) { addresses = addresses.toMutableList().also { it[i] = a.copy(type = k) } }
                        Spacer(Modifier.weight(1f))
                        IconButton(TitanIcons.x, stringResource(R.string.con_remove), { addresses = addresses.filterIndexed { j, _ -> j != i } })
                    }
                    TextInput(a.street, { v -> addresses = addresses.toMutableList().also { it[i] = a.copy(street = v) } }, stringResource(R.string.con_street), placeholder = stringResource(R.string.con_street))
                    Row(horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                        TextInput(a.postcode, { v -> addresses = addresses.toMutableList().also { it[i] = a.copy(postcode = v) } }, stringResource(R.string.con_postcode), Modifier.weight(0.4f), placeholder = stringResource(R.string.con_postcode))
                        TextInput(a.city, { v -> addresses = addresses.toMutableList().also { it[i] = a.copy(city = v) } }, stringResource(R.string.con_city), Modifier.weight(0.6f), placeholder = stringResource(R.string.con_city))
                    }
                    TextInput(a.region, { v -> addresses = addresses.toMutableList().also { it[i] = a.copy(region = v) } }, stringResource(R.string.con_region), placeholder = stringResource(R.string.con_region))
                    TextInput(a.country, { v -> addresses = addresses.toMutableList().also { it[i] = a.copy(country = v) } }, stringResource(R.string.con_country), placeholder = stringResource(R.string.con_country))
                }
            }
        }
        Chip("+ " + stringResource(R.string.con_add_address)) { addresses = addresses + PostalAddress() }

        SectionHeader(stringResource(R.string.con_birthday))
        Card {
            ListRow(stringResource(R.string.con_birthday), right = {
                Chip(if (birthday.isBlank()) stringResource(R.string.con_birthday_none) else birthdayText(birthday)) { pickDate = true }
                if (birthday.isNotBlank()) IconButton(TitanIcons.x, stringResource(R.string.con_remove), { birthday = ""; noYear = false })
            })
            ToggleRow(stringResource(R.string.con_no_year), noYear, { on ->
                noYear = on
                birthday = when {
                    birthday.isBlank() -> ""
                    on && !birthday.startsWith("--") -> "--" + birthday.substring(5)
                    !on && birthday.startsWith("--") -> "${LocalDate.now().year - 30}-" + birthday.substring(2)
                    else -> birthday
                }
            }, divider = true)
        }
        SectionHeader(stringResource(R.string.con_notes))
        TextInput(notes, { notes = it }, stringResource(R.string.con_notes), Modifier.heightIn(min = 120.dp), placeholder = stringResource(R.string.con_notes))
        TitanButton(stringResource(R.string.con_save), { save() }, Modifier.fillMaxWidth().padding(top = 16.dp), kind = ButtonKind.Primary)
        Box(Modifier.navigationBarsPadding())
    }
    if (pickDate) {
        val init = runCatching { if (birthday.startsWith("--")) LocalDate.parse("2000-" + birthday.substring(2)) else LocalDate.parse(birthday) }.getOrDefault(LocalDate.now().minusYears(30))
        DatePick(init, { d -> birthday = if (noYear) "--%02d-%02d".format(d.monthValue, d.dayOfMonth) else d.toString() }) { pickDate = false }
    }
}

@OptIn(ExperimentalLayoutApi::class)
@Composable
private fun ValueEditor(type: String, value: String, types: List<Pair<String, String>>, kb: KeyboardType, onType: (String) -> Unit, onValue: (String) -> Unit, onRemove: () -> Unit) {
    Card(Modifier.padding(bottom = 8.dp)) {
        Column(Modifier.padding(12.dp), verticalArrangement = Arrangement.spacedBy(6.dp)) {
            FlowRow(horizontalArrangement = Arrangement.spacedBy(6.dp), verticalArrangement = Arrangement.spacedBy(6.dp)) {
                for ((k, l) in types) Chip(l, type == k) { onType(k) }
            }
            Row(verticalAlignment = Alignment.CenterVertically) {
                TextInput(value, onValue, types.firstOrNull { it.first == type }?.second ?: type, Modifier.weight(1f), keyboard = KeyboardOptions(keyboardType = kb))
                IconButton(TitanIcons.x, stringResource(R.string.con_remove), onRemove)
            }
        }
    }
}
