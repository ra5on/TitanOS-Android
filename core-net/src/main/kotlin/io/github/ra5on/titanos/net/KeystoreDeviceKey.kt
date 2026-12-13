package io.github.ra5on.titanos.net

import android.security.keystore.KeyGenParameterSpec
import android.security.keystore.KeyProperties
import java.io.IOException
import java.security.GeneralSecurityException
import java.security.KeyPairGenerator
import java.security.KeyStore
import java.security.PrivateKey
import java.security.ProviderException
import java.security.Signature
import java.security.spec.ECGenParameterSpec
import java.util.concurrent.ConcurrentHashMap

/** Geräteschlüssel im Android Keystore: EC P-256, nur zum Unterschreiben, nicht exportierbar. */
class KeystoreDeviceKey(private val alias: String = DEFAULT_ALIAS) : DeviceKey {

    private fun lock(): Any = locks.computeIfAbsent(alias) { Any() }

    private fun keyStore(): KeyStore = KeyStore.getInstance(PROVIDER).apply { load(null) }

    private fun ensure(): KeyStore.PrivateKeyEntry = synchronized(lock()) {
        val ks = keyStore()
        (ks.getEntry(alias, null) as? KeyStore.PrivateKeyEntry)?.let { return it }
        val gen = KeyPairGenerator.getInstance(KeyProperties.KEY_ALGORITHM_EC, PROVIDER)
        gen.initialize(
            KeyGenParameterSpec.Builder(alias, KeyProperties.PURPOSE_SIGN)
                .setAlgorithmParameterSpec(ECGenParameterSpec("secp256r1"))
                .setDigests(KeyProperties.DIGEST_SHA256)
                .build(),
        )
        gen.generateKeyPair()
        ks.getEntry(alias, null) as KeyStore.PrivateKeyEntry
    }

    override fun publicKeyDer(): ByteArray = ensure().certificate.publicKey.encoded

    override fun sign(data: ByteArray): ByteArray {
        val entry = synchronized(lock()) {
            try {
                keyStore().getEntry(alias, null) as? KeyStore.PrivateKeyEntry
            } catch (e: GeneralSecurityException) {
                throw IOException("device key unavailable", e)
            } catch (e: ProviderException) {
                throw IOException("device key unavailable", e)
            }
        } ?: throw IOException("device key missing")
        val key: PrivateKey = entry.privateKey
        return try {
            Signature.getInstance("SHA256withECDSA").run {
                initSign(key)
                update(data)
                sign()
            }
        } catch (e: GeneralSecurityException) {
            throw IOException("device key unavailable", e)
        } catch (e: ProviderException) {
            throw IOException("device key unavailable", e)
        }
    }

    override fun delete() {
        synchronized(lock()) {
            keyStore().deleteEntry(alias)
        }
    }

    companion object {
        const val DEFAULT_ALIAS = "titanos-device"
        private const val PROVIDER = "AndroidKeyStore"
        private val locks = ConcurrentHashMap<String, Any>()
    }
}
