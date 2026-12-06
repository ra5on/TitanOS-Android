package io.github.ra5on.titanos.net

// TitanOS b5d5ac4c, personal routes and the file/mail sources of Workspace.
internal object AgentRoutes {
    private val routes = """
DELETE /api/v1/personal-agent/chats/{id}
DELETE /api/v1/personal-agent/memory/entries/{id}
DELETE /api/v1/personal-agent/monitor/rules/{id}
DELETE /api/v1/personal-agent/skills/{id}
DELETE /api/v1/personal-agent/tasks/{id}
DELETE /api/v1/personal-agent/templates/{id}
GET /api/v1/kyce/devices
POST /api/v1/kyce/chats
POST /api/v1/kyce/queue/{id}
POST /api/v1/kyce/devices/{id}
GET /api/v1/personal-agent/activity
GET /api/v1/personal-agent/approvals
GET /api/v1/personal-agent/attachments
GET /api/v1/personal-agent/attachments/{id}/content
GET /api/v1/personal-agent/audit
GET /api/v1/personal-agent/audit/verify
GET /api/v1/personal-agent/cloud-tools
GET /api/v1/personal-agent/jobs/{id}
GET /api/v1/personal-agent/limits/{account}
GET /api/v1/personal-agent/memory
GET /api/v1/personal-agent/model
GET /api/v1/personal-agent/model-health
GET /api/v1/personal-agent/model/readiness
GET /api/v1/personal-agent/models
GET /api/v1/personal-agent/monitor/rules
GET /api/v1/personal-agent/monitor/state
GET /api/v1/personal-agent/monitor/templates
GET /api/v1/personal-agent/notify-state
GET /api/v1/personal-agent/presentation
GET /api/v1/personal-agent/routines
GET /api/v1/personal-agent/search
GET /api/v1/personal-agent/skills
GET /api/v1/personal-agent/state
GET /api/v1/personal-agent/tasks
GET /api/v1/personal-agent/tasks/{id}/runs
GET /api/v1/personal-agent/tasks/{id}/runs/{runId}
GET /api/v1/personal-agent/templates
GET /api/v1/personal-agent/templates/{id}/export
GET /api/v1/personal-agent/tuning
GET /api/v1/personal-agent/usage
GET /api/v1/personal-agent/web
POST /api/v1/personal-agent/approvals/{id}/{action}
POST /api/v1/personal-agent/attachments
POST /api/v1/personal-agent/attachments/{id}/delete
POST /api/v1/personal-agent/contexts
POST /api/v1/personal-agent/contexts/{id}/consume
POST /api/v1/personal-agent/jobs
POST /api/v1/personal-agent/jobs/{id}/speech
POST /api/v1/personal-agent/jobs/{id}/{action}
POST /api/v1/personal-agent/kill
POST /api/v1/personal-agent/kill/resume
POST /api/v1/personal-agent/memory/entries
POST /api/v1/personal-agent/model-health/selftest
POST /api/v1/personal-agent/monitor/rules
POST /api/v1/personal-agent/monitor/rules/{id}/test
POST /api/v1/personal-agent/presence
POST /api/v1/personal-agent/runs/{id}/resume
POST /api/v1/personal-agent/skills
POST /api/v1/personal-agent/skills/{id}/run
POST /api/v1/personal-agent/tasks
POST /api/v1/personal-agent/tasks/from-template
POST /api/v1/personal-agent/tasks/{id}/ack
POST /api/v1/personal-agent/tasks/{id}/reminder
POST /api/v1/personal-agent/tasks/{id}/run
POST /api/v1/personal-agent/tasks/{id}/runs/{runId}/cancel
POST /api/v1/personal-agent/templates
POST /api/v1/personal-agent/templates/import
POST /api/v1/personal-agent/voice
PUT /api/v1/personal-agent/chats/{id}
PUT /api/v1/personal-agent/cloud-tools
PUT /api/v1/personal-agent/limits/{account}
PUT /api/v1/personal-agent/memory
PUT /api/v1/personal-agent/memory/entries/{id}
PUT /api/v1/personal-agent/model
PUT /api/v1/personal-agent/model-health/unattended
PUT /api/v1/personal-agent/monitor/rules/{id}
PUT /api/v1/personal-agent/settings
PUT /api/v1/personal-agent/tasks/{id}
PUT /api/v1/personal-agent/tuning
PUT /api/v1/personal-agent/web
GET /api/v1/files/list
GET /api/v1/mail/accounts
GET /api/v1/webapps
GET /api/v1/notifications/push
PUT /api/v1/notifications/push/{id}
POST /api/v1/notifications/push/{id}/test
DELETE /api/v1/notifications/push/{id}
GET /api/v1/files/roots
POST /api/v1/files/search
GET /api/v1/files/download
GET /api/v1/mail/accounts/{id}/part
    """.trim().lines().map { it.split('/') }

    fun allows(method: String, path: String): Boolean {
        if (path.length > 16384 || path.any { it < ' ' || it == '#' || it == '\\' }) return false
        val parts = "$method ${path.substringBefore('?')}".split('/')
        return routes.any { route ->
            route.size == parts.size && route.indices.all { i ->
                if (route[i].startsWith("{")) safeSegment(parts[i]) else route[i] == parts[i]
            }
        }
    }

    private fun safeSegment(segment: String): Boolean {
        val s = runCatching { java.net.URLDecoder.decode(segment, "UTF-8") }.getOrNull() ?: return false
        return s.isNotBlank() && s != "." && s != ".." && s.none { it < ' ' || it in "/%\\?#" }
    }
}
