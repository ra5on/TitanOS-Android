package io.github.ra5on.titanos.tools

import java.time.DayOfWeek
import java.time.Instant
import java.time.LocalDate
import java.time.LocalDateTime
import java.time.ZoneId
import java.time.YearMonth

private fun pad(n: Int) = n.toString().padStart(2, '0')

private fun clock(time: String): Pair<Int, Int>? {
    val m = Regex("""^(\d{1,2}):(\d{2})$""").find(time) ?: return null
    val h = m.groupValues[1].toInt()
    val mi = m.groupValues[2].toInt()
    return if (h < 24 && mi < 60) h to mi else null
}

fun toCron(s: Simple): String? {
    when (s) {
        is Simple.Minutes -> return if (s.every in MINUTE_STEPS) "*/${s.every} * * * *" else null
        is Simple.Hourly -> return if (s.minute in 0..59) "${s.minute} * * * *" else null
        else -> {}
    }
    val (h, m) = clock(s.timeOrNull ?: "") ?: return null
    return when (s) {
        is Simple.Daily -> "$m $h * * *"
        is Simple.Weekdays -> {
            val days = WEEK.filter { it in s.days }
            when {
                days.isEmpty() -> null
                days.size == 7 -> "$m $h * * *"
                else -> "$m $h * * ${days.sorted().joinToString(",")}"
            }
        }
        is Simple.Monthly -> if (s.day != LAST_DAY && s.day !in 1..28) null else "$m $h ${if (s.day == LAST_DAY) "L" else s.day} * *"
        else -> null
    }
}

private fun num(v: String, low: Int, high: Int): Int? =
    if (Regex("""^\d{1,2}$""").matches(v) && v.toInt() in low..high) v.toInt() else null

internal fun weekdays(field: String): List<Int>? {
    val days = mutableSetOf<Int>()
    for (part in field.split(',')) {
        val range = Regex("""^(\d)-(\d)$""").find(part)
        if (range != null) {
            val a = range.groupValues[1].toInt()
            val b = range.groupValues[2].toInt()
            if (a > b || b > 7) return null
            for (d in a..b) days += d % 7
        } else {
            val d = num(part, 0, 7) ?: return null
            days += d % 7
        }
    }
    return WEEK.filter { it in days }
}

fun fromCron(expr: String): Simple? {
    val f = expr.trim().split(Regex("""\s+"""))
    if (f.size != 5) return null
    val (mi, h, dom, month, dow) = f
    if (month != "*") return null
    val step = Regex("""^\*/(\d+)$""").find(mi)
    if (step != null && h == "*" && dom == "*" && dow == "*") {
        val every = step.groupValues[1].toInt()
        return if (every in MINUTE_STEPS) Simple.Minutes(every) else null
    }
    val minute = num(mi, 0, 59) ?: return null
    if (h == "*") return if (dom == "*" && dow == "*") Simple.Hourly(minute) else null
    val hour = num(h, 0, 23) ?: return null
    val time = "${pad(hour)}:${pad(minute)}"
    if (dom == "*" && dow == "*") return Simple.Daily(time)
    if (dom == "*") {
        val days = weekdays(dow)
        if (days.isNullOrEmpty()) return null
        return if (days.size == 7) Simple.Daily(time) else Simple.Weekdays(days, time)
    }
    if (dow != "*") return null
    if (dom == "L") return Simple.Monthly(LAST_DAY, time)
    val day = num(dom, 1, 28) ?: return null
    return Simple.Monthly(day, time)
}

fun simpleOf(kind: String, before: Simple?): Simple {
    val time = before?.timeOrNull ?: "03:00"
    return when (kind) {
        "minutes" -> Simple.Minutes(15)
        "hourly" -> Simple.Hourly(0)
        "weekdays" -> Simple.Weekdays(if (before is Simple.Weekdays) before.days else listOf(1), time)
        "monthly" -> Simple.Monthly(1, time)
        else -> Simple.Daily(time)
    }
}

class Cron(
    val minute: Set<Int>,
    val hour: Set<Int>,
    val dom: Set<Int>,
    val lastDay: Boolean,
    val month: Set<Int>,
    val dow: Set<Int>,
    val domAny: Boolean,
    val dowAny: Boolean,
)

private fun field(text: String, low: Int, high: Int): Set<Int>? {
    val out = mutableSetOf<Int>()
    for (raw in text.split(',')) {
        var part = raw
        var step = 1
        val slash = part.indexOf('/')
        if (slash >= 0) {
            step = part.substring(slash + 1).toIntOrNull() ?: return null
            part = part.substring(0, slash)
            if (step < 1 || step > high) return null
        }
        var from = low
        var to = high
        if (part != "*") {
            val range = Regex("""^(\d+)-(\d+)$""").find(part)
            if (range != null) {
                from = range.groupValues[1].toInt()
                to = range.groupValues[2].toInt()
                if (from > to) return null
            } else if (Regex("""^\d+$""").matches(part)) {
                from = part.toInt()
                to = if (slash >= 0) high else from
            } else {
                return null
            }
        }
        if (from < low || to > high) return null
        var v = from
        while (v <= to) {
            out += v
            v += step
        }
    }
    return out
}

/** Prüft einen Cron-Ausdruck wie titand; null, wenn titand ihn ablehnt. */
fun parseCron(expr: String): Cron? {
    val f = expr.trim().split(Regex("""\s+"""))
    if (f.size != 5) return null
    var days = f[2].split(',')
    val lastDay = "L" in days
    days = days.filter { it != "L" }
    val minute = field(f[0], 0, 59) ?: return null
    val hour = field(f[1], 0, 23) ?: return null
    val dom = (if (days.isNotEmpty()) field(days.joinToString(","), 1, 31) else emptySet()) ?: return null
    val month = field(f[3], 1, 12) ?: return null
    val dow = (field(f[4], 0, 7) ?: return null).toMutableSet()
    if (7 in dow) dow += 0
    return Cron(minute, hour, dom, lastDay, month, dow, f[2] == "*", f[4] == "*")
}

private fun dayMatches(c: Cron, date: LocalDate): Boolean {
    if (date.monthValue !in c.month) return false
    val last = YearMonth.from(date).lengthOfMonth() == date.dayOfMonth
    val dom = date.dayOfMonth in c.dom || (c.lastDay && last)
    val dow = (date.dayOfWeek.value % 7) in c.dow
    if (c.domAny && c.dowAny) return true
    if (c.domAny) return dow
    if (c.dowAny) return dom
    return dom || dow
}

/** Die nächsten Läufe nach [from] in der Zone des NAS (höchstens ein Jahr voraus). */
fun nextRuns(expr: String, count: Int = 3, timeZone: String = "UTC", from: Instant = Instant.now()): List<Instant> {
    val c = parseCron(expr) ?: return emptyList()
    val zone = try {
        ZoneId.of(timeZone)
    } catch (_: Exception) {
        ZoneId.of("UTC")
    }
    val start = LocalDateTime.ofInstant(from, zone)
    val hours = c.hour.sorted()
    val minutes = c.minute.sorted()
    val out = mutableListOf<Instant>()
    var day = start.toLocalDate()
    for (i in 0 until 400) {
        if (out.size >= count) break
        if (dayMatches(c, day)) {
            val today = i == 0
            for (h in hours) {
                if (today && h < start.hour) continue
                for (mi in minutes) {
                    if (today && h == start.hour && mi <= start.minute) continue
                    val local = day.atTime(h, mi)
                    // Eine Uhrzeit, die es wegen der Zeitumstellung nicht gibt, fällt aus.
                    if (zone.rules.getValidOffsets(local).isEmpty()) continue
                    val at = local.atZone(zone).toInstant()
                    if (at.isAfter(from)) out += at
                    if (out.size >= count) return out
                }
            }
        }
        day = day.plusDays(1)
    }
    return out
}

/**
 * Der Zeitplan in Worten (describe): [form] "when" kurz für Listen, "say" als Satz.
 * [tr] übersetzt einen Schlüssel, [join] verbindet „a, b und c“.
 */
fun describeCron(expr: String, tr: (String, Map<String, Any?>) -> String, join: (List<String>) -> String, form: String = "when"): String {
    val s = fromCron(expr)
    fun key(name: String) = "schedule.$form.$name"
    if (s == null) return tr(key("custom"), mapOf("cron" to expr.trim()))
    val text = when (s) {
        is Simple.Minutes -> tr(key("minutes"), mapOf("n" to s.every))
        is Simple.Hourly -> tr(key("hourly"), mapOf("minute" to pad(s.minute)))
        is Simple.Daily -> tr(key("daily"), mapOf("time" to s.time))
        is Simple.Weekdays -> {
            val workdays = s.days.size == 5 && listOf(1, 2, 3, 4, 5).all { it in s.days }
            val days = if (workdays) tr("schedule.days.workdays", emptyMap()) else join(s.days.map { tr("schedule.days.$it", emptyMap()) })
            tr(key("weekdays"), mapOf("days" to days, "time" to s.time))
        }
        is Simple.Monthly -> if (s.day == LAST_DAY) tr(key("monthlyLast"), mapOf("time" to s.time)) else tr(key("monthly"), mapOf("day" to s.day, "time" to s.time))
    }
    return text.replaceFirstChar { it.uppercaseChar() }
}

/** Cron-Ausdruck eines Zeitplans in der älteren Form (Skripte). */
fun cronOfPreset(s: ScriptSchedule): String {
    val (h, m) = clock(s.time ?: "") ?: (3 to 0)
    return when (s.every) {
        "hourly" -> "${s.minute ?: 0} * * * *"
        "daily" -> "$m $h * * *"
        "weekly" -> "$m $h * * ${s.weekday ?: 1}"
        "monthly" -> "$m $h ${s.monthDay ?: 1} * *"
        else -> (s.cron ?: "").trim()
    }
}

/** Wochentag 0–6 (0 Sonntag) als DayOfWeek. */
fun dayOfWeek(d: Int): DayOfWeek = if (d == 0) DayOfWeek.SUNDAY else DayOfWeek.of(d)

// ---------------------------------------------------------------- Skripte (scripts.ts)

val TRIGGERS = listOf("manual", "schedule", "start", "shutdown")

data class ScriptDraft(val name: String = "", val description: String = "", val trigger: String = "manual", val cron: String = "", val content: String = "#!/bin/bash\n")

fun draftOf(s: ScriptDetail): ScriptDraft =
    ScriptDraft(s.name, s.description, s.trigger, s.schedule?.let { cronOfPreset(it) } ?: "", s.content)

/** Körper für POST/PUT; der Zeitplan geht immer als Cron-Ausdruck. */
fun draftBody(d: ScriptDraft): ScriptBody = ScriptBody(
    name = d.name.trim(),
    description = d.description,
    trigger = d.trigger,
    schedule = if (d.trigger == "schedule") ScriptSchedule(every = "custom", cron = d.cron.trim()) else null,
    content = d.content,
)

const val SCRIPT_MAX_BYTES = 256 * 1024

fun scriptTooLarge(d: ScriptDraft) = d.content.toByteArray(Charsets.UTF_8).size > SCRIPT_MAX_BYTES

fun outcomeTone(outcome: String): String = when (outcome) {
    "ok" -> "ok"
    "running" -> "info"
    "canceled", "interrupted" -> "warn"
    else -> "error"
}

fun shortDuration(ms: Long): String {
    if (ms < 1000) return "$ms ms"
    val s = Math.round(ms / 1000.0)
    if (s < 120) return "$s s"
    return "${s / 60} min ${s % 60} s"
}
