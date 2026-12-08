package io.github.ra5on.titanos.terminal

import io.github.ra5on.titanos.compute.ConsoleRequest
import org.junit.Assert.*
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner

@RunWith(RobolectricTestRunner::class)
class ConsoleSessionsTest {
    @Test fun eachOwnerHasIndependentTabsAndRetiringEndsItsLifetime() {
        val original = Consoles()
        val current = Consoles()
        val vm = ConsoleRequest.vm("work")
        original.open(vm)
        current.open(vm)
        assertNotSame(original.sessions.single(), current.sessions.single())
        original.retire()
        original.open(vm)
        assertTrue(original.sessions.isEmpty())
        assertEquals(1, current.sessions.size)
        current.open(ConsoleRequest.container("app", "App", user = "first"))
        current.open(ConsoleRequest.container("app", "App", user = "second"))
        assertEquals(3, current.sessions.size)
        current.retire()
    }
}
