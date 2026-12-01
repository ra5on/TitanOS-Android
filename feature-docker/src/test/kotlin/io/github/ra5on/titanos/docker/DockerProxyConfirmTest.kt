package io.github.ra5on.titanos.docker

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class DockerProxyConfirmTest {
    /** F12 (App 1.04): „HTTPS-Name entfernen“ fragt erst und entfernt nur nach Bestätigung. */
    @Test
    fun removingTheHttpsNameAsksFirst() {
        var removed = false
        val asked = mutableListOf<String>()
        val ask = proxyRemoveAsk(
            "immich",
            ProxyRoute(app = "immich", name = "fotos", urls = listOf("https://fotos.titan.local")),
            { key, params -> asked += key; key + params.joinToString("") { " ${it.first}=${it.second}" } },
        ) { removed = true }
        assertFalse(removed)
        assertEquals("proxy.removeTitle", ask.title)
        assertEquals("proxy.removeText app=immich name=https://fotos.titan.local", ask.text)
        assertEquals("proxy.remove", ask.confirm)
        assertTrue(ask.danger)
        ask.onConfirm()
        assertTrue(removed)
        // Ohne Adresse nennt die Rückfrage den Namen.
        val bare = proxyRemoveAsk("immich", ProxyRoute(app = "immich", name = "fotos"), { k, p -> k + p.joinToString("") { " ${it.first}=${it.second}" } }) {}
        assertEquals("proxy.removeText app=immich name=fotos", bare.text)
    }
}
