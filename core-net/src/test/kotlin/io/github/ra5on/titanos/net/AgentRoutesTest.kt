package io.github.ra5on.titanos.net

import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class AgentRoutesTest {
    @Test fun restrictedWorkspaceRoutes() {
        assertTrue(AgentRoutes.allows("POST", "/api/v1/personal-agent/jobs/246/speech"))
        assertTrue(AgentRoutes.allows("GET", "/api/v1/personal-agent/tasks/abc/runs/def"))
        assertTrue(AgentRoutes.allows("GET", "/api/v1/files/download?root=Data&path=a%2Fb.pdf"))
        assertTrue(AgentRoutes.allows("GET", "/api/v1/personal-agent/limits/J%C3%B6rg"))
        assertFalse(AgentRoutes.allows("POST", "/api/v1/files/download"))
        assertFalse(AgentRoutes.allows("GET", "/api/v1/session"))
        assertFalse(AgentRoutes.allows("GET", "//agent.invalid/api/v1/personal-agent/state"))
        assertFalse(AgentRoutes.allows("GET", "https://nas/api/v1/personal-agent/state"))
    }

    @Test fun rejectAmbiguousSegments() {
        for (id in listOf("", ".", "..", "%2e%2E", "%252E", "%2F", "%5c", "a/b", "%00", "a#b", "%XY")) {
            assertFalse(id, AgentRoutes.allows("GET", "/api/v1/personal-agent/jobs/$id"))
        }
    }
}
