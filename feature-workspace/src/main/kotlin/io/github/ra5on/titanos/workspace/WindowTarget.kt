package io.github.ra5on.titanos.workspace

import java.net.URLDecoder

/** Match launchers, saved layouts and deep links to the same window. */
internal fun windowKey(program: String, href: String): String {
    val path = href.substringBefore('?').substringBefore('#').trimEnd('/')
    return when {
        program == "app:docker" && path == "/docker/catalog" -> "app:appcenter"
        program == "app:settings" && path == "/settings/firewall" -> "app:security"
        program == "app:settings" && path == "/settings/backups" -> "app:backup"
        program == "app:tools" && path == "/tools/logs" -> "app:logs"
        program == "app:vms" -> {
            val value = href.substringAfter('?', "").substringBefore('#').split('&')
                .firstOrNull { it.startsWith("vm=") }?.substringAfter('=')
            val name = value?.let { runCatching { URLDecoder.decode(it, "UTF-8") }.getOrNull() }
            if (name.isNullOrBlank()) program else "vm:$name"
        }
        else -> program
    }
}
