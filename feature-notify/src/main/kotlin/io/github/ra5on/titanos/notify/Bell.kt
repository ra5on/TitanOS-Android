package io.github.ra5on.titanos.notify

import kotlinx.serialization.Serializable

@Serializable
data class BellMessage(
    val id: Int, val time: String, val title: String = "", val text: String = "",
    val severity: String = "info", val link: String? = null,
) {
    fun note() = Note("bell:$time", time, title = title, text = text, severity = severity, link = link, bellTime = time)
}

@Serializable
data class Bell(val messages: List<BellMessage>?, val readTimes: List<String>? = null) {
    private fun unique() = messages.orEmpty().filter { it.id > 0 && it.time.isNotBlank() }
        .groupBy { it.time }.values.mapNotNull { it.singleOrNull() }

    fun dismissed(state: InboxState, now: Long) = unique().filter {
        val removed = state.deleted["dismiss:${it.time}"]
        removed != null && now - removed >= 10_000L
    }.map { it.id }

    fun reconcile(state: InboxState, now: Long): InboxState {
        val current = unique().associateBy { it.time }
        val notes = state.items.filter { it.bellTime == null || it.bellTime in current }.toMutableList()
        for ((time, message) in current) {
            if ("dismiss:$time" in state.deleted || notes.any { it.bellTime == time }) continue
            val bell = message.note()
            // The app stream has unrelated sequence numbers. Link only unique matches.
            val push = notes.singleOrNull {
                it.bellTime == null && it.kind == Category.Nas && it.title == bell.title &&
                    it.text == bell.text && it.millis > 0 && kotlin.math.abs(it.millis - bell.millis) < 2000
            }
            if (push != null && current.values.count { it.title == bell.title && it.text == bell.text } == 1) {
                notes[notes.indexOf(push)] = push.copy(bellTime = time)
            } else notes.add(bell)
        }
        val items = notes.filter { it.millis == 0L || it.millis >= now - Inbox.KEEP_MILLIS }
            .sortedBy { it.millis }.takeLast(Inbox.MAX_ITEMS)
        val ids = items.map { it.id }.toSet()
        val read = items.filter { it.bellTime in readTimes.orEmpty() && it.id !in state.keptUnread }.map { it.id }
        return state.copy(items = items, read = state.read.intersect(ids) + read, keptUnread = state.keptUnread.intersect(ids))
    }
}
