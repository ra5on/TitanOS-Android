package io.github.ra5on.titanos.net

import kotlinx.serialization.Serializable

/**
 * Eine gekoppelte Adresse: der beim Koppeln festgehaltene SPKI-Wert und ob die
 * Adresse ein öffentliches Zertifikat hat (dann gilt eine normale Prüfung als
 * Ersatz, wenn sich der Schlüssel bei der Erneuerung ändert).
 *
 * [kind] ist leer für Adressen aus der Kopplung und [KIND_VPN] für das NAS im
 * eigenen WireGuard-Tunnel (feature-vpn): die gilt nur, solange der Tunnel läuft,
 * dann aber zuerst.
 */
@Serializable
data class PinnedAddress(val server: String, val spki: String = "", val publicCert: Boolean = false, val kind: String = "") {
    val address: ServerAddress? get() = ServerAddress.parse(server)
    val isVpn: Boolean get() = kind == KIND_VPN

    companion object {
        const val KIND_VPN = "vpn"
    }
}

/**
 * Was nach der Kopplung bleibt. user und device kommen zusammen aus `pair/wait`.
 *
 * [node] ist der gewählte andere Knoten eines Clusters (wie `titanos.cluster.node`
 * im Web, lib/cluster-node.ts); leer: dieses NAS. Die Anfragen gehen dann über
 * dieses NAS an den Knoten ([ClusterRoute]).
 */
@Serializable
data class Pairing(
    val user: String,
    val device: String,
    val addresses: List<PinnedAddress>,
    val hostname: String = "",
    val node: String = "",
    val nodeName: String = "",
) {
    /** Unveränderliche Herkunft für den Mediencache der jeweiligen Verbindung. */
    fun mediaScope(profileId: String): String {
        val direct = addresses.filterNot { it.isVpn }
        val pins = direct.map { it.spki }.filter { it.isNotEmpty() }.distinct().sorted()
        val origin = pins.ifEmpty { direct.map { it.server }.distinct().sorted() }
        return (listOf(profileId, device, user, node) + origin).joinToString("") { "${it.length}:$it" }
    }

    /** Dieselbe Kopplung ohne gewählten Cluster-Knoten: alle Anfragen meinen das gekoppelte NAS. */
    fun withoutNode(): Pairing = if (node.isEmpty() && nodeName.isEmpty()) this else copy(node = "", nodeName = "")
}

interface PairingStore {
    fun load(): Pairing?
    fun save(pairing: Pairing)
    fun clear()
}

class MemoryPairingStore(private var value: Pairing? = null) : PairingStore {
    override fun load(): Pairing? = value
    override fun save(pairing: Pairing) {
        value = pairing
    }
    override fun clear() {
        value = null
    }
}
