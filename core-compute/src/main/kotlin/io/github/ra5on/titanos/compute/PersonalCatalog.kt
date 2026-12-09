package io.github.ra5on.titanos.compute

import io.github.ra5on.titanos.model.OwnDockerApps
import io.github.ra5on.titanos.model.OwnWebApps
import io.github.ra5on.titanos.model.PersonalCatalog
import io.github.ra5on.titanos.model.personalPrograms
import io.github.ra5on.titanos.net.ApiException
import kotlinx.coroutines.CancellationException

suspend fun ComputeAccess.personalCatalog(direct: Boolean): PersonalCatalog {
    var incomplete = false
    var denied = false
    suspend fun <T> read(fallback: T, load: suspend () -> T): T = try {
        load()
    } catch (e: CancellationException) {
        throw e
    } catch (e: Exception) {
        if (e is ApiException && e.status == 403) denied = true else incomplete = true
        fallback
    }
    val docker = read(OwnDockerApps()) { get<OwnDockerApps>("/apps/mine") }
    val web = if (direct) read(OwnWebApps()) { get<OwnWebApps>("/webapps") } else OwnWebApps()
    return PersonalCatalog(personalPrograms(docker, web), incomplete, denied, remoteNode = !direct)
}
