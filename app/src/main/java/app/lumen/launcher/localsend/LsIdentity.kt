package app.lumen.launcher.localsend

import android.annotation.SuppressLint
import android.content.Context
import java.io.ByteArrayInputStream
import java.io.ByteArrayOutputStream
import java.io.DataInputStream
import java.io.DataOutputStream
import java.io.File
import java.math.BigInteger
import java.net.Socket
import java.security.KeyFactory
import java.security.KeyPairGenerator
import java.security.MessageDigest
import java.security.Principal
import java.security.PrivateKey
import java.security.SecureRandom
import java.security.Signature
import java.security.cert.CertificateException
import java.security.cert.CertificateFactory
import java.security.cert.X509Certificate
import java.security.spec.PKCS8EncodedKeySpec
import javax.net.ssl.SSLContext
import javax.net.ssl.SSLEngine
import javax.net.ssl.X509ExtendedKeyManager
import javax.net.ssl.X509TrustManager

/**
 * Dauerhafte LocalSend-Identität: RSA-Schlüssel + selbstsigniertes Zertifikat.
 * LocalSend verlangt das Zertifikat bei jeder HTTPS-Verbindung (mTLS) und erkennt
 * Geräte an dessen SHA-256 – genau dieser Wert muss auch als "fingerprint" gemeldet werden.
 */
class LsIdentity private constructor(private val key: PrivateKey, private val cert: X509Certificate) {

    /** SHA-256 des Zertifikats, Großbuchstaben wie in der LocalSend-App. */
    val fingerprint: String = sha256Hex(cert.encoded)

    fun sslContext(trust: X509TrustManager): SSLContext =
        SSLContext.getInstance("TLS").apply { init(arrayOf(KeyManager()), arrayOf(trust), SecureRandom()) }

    /**
     * Liefert immer unser Zertifikat. Der Standard-KeyManager filtert nach den Ausstellern, die der
     * Server nennt – bei selbstsignierten Zertifikaten passt davon keiner und es würde keins gesendet.
     */
    private inner class KeyManager : X509ExtendedKeyManager() {
        override fun getClientAliases(keyType: String?, issuers: Array<out Principal>?) = arrayOf(ALIAS)
        override fun chooseClientAlias(keyType: Array<out String>?, issuers: Array<out Principal>?, socket: Socket?) = ALIAS
        override fun chooseEngineClientAlias(keyType: Array<out String>?, issuers: Array<out Principal>?, engine: SSLEngine?) = ALIAS
        override fun getServerAliases(keyType: String?, issuers: Array<out Principal>?) = arrayOf(ALIAS)
        override fun chooseServerAlias(keyType: String?, issuers: Array<out Principal>?, socket: Socket?) =
            ALIAS.takeIf { keyType?.startsWith("RSA") == true }
        override fun chooseEngineServerAlias(keyType: String?, issuers: Array<out Principal>?, engine: SSLEngine?) =
            ALIAS.takeIf { keyType?.startsWith("RSA") == true }
        override fun getCertificateChain(alias: String?) = arrayOf(cert)
        override fun getPrivateKey(alias: String?) = key
    }

    companion object {
        private const val ALIAS = "lumen"
        private const val FILE = "localsend_identity"

        @Volatile private var instance: LsIdentity? = null

        /** Beim ersten Mal wird der Schlüssel erzeugt (dauert kurz) – nicht im Main-Thread aufrufen. */
        fun get(context: Context): LsIdentity = instance ?: synchronized(this) {
            instance ?: run {
                // noBackup: Der private Schlüssel darf nicht in Backups oder auf andere Geräte gelangen.
                val file = File(context.noBackupFilesDir, FILE)
                (runCatching { read(file) }.getOrNull() ?: create(file)).also { instance = it }
            }
        }

        private fun read(file: File): LsIdentity? {
            if (!file.exists()) return null
            DataInputStream(file.inputStream().buffered()).use { input ->
                val key = ByteArray(input.readInt()).also(input::readFully)
                val cert = ByteArray(input.readInt()).also(input::readFully)
                return LsIdentity(KeyFactory.getInstance("RSA").generatePrivate(PKCS8EncodedKeySpec(key)), parse(cert))
            }
        }

        private fun create(file: File): LsIdentity {
            val pair = KeyPairGenerator.getInstance("RSA").apply { initialize(2048) }.generateKeyPair()
            val der = selfSigned(pair.public.encoded, pair.private)
            val tmp = File(file.path + ".tmp")
            DataOutputStream(tmp.outputStream().buffered()).use { out ->
                val key = pair.private.encoded
                out.writeInt(key.size); out.write(key)
                out.writeInt(der.size); out.write(der)
            }
            tmp.renameTo(file)
            return LsIdentity(pair.private, parse(der))
        }

        private fun parse(der: ByteArray) =
            CertificateFactory.getInstance("X.509").generateCertificate(ByteArrayInputStream(der)) as X509Certificate

        // ---------- X.509 v3 von Hand (Android hat dafür keine öffentliche API) ----------

        private fun tlv(tag: Int, vararg parts: ByteArray): ByteArray {
            val length = parts.sumOf { it.size }
            val out = ByteArrayOutputStream(length + 6)
            out.write(tag)
            if (length < 0x80) {
                out.write(length)
            } else {
                val bytes = BigInteger.valueOf(length.toLong()).toByteArray().dropWhile { it == 0.toByte() }.toByteArray()
                out.write(0x80 or bytes.size)
                out.write(bytes)
            }
            parts.forEach { out.write(it) }
            return out.toByteArray()
        }

        private fun hex(s: String) = s.chunked(2).map { it.toInt(16).toByte() }.toByteArray()

        private fun selfSigned(publicKeyInfo: ByteArray, key: PrivateKey): ByteArray {
            val sha256WithRsa = tlv(0x30, hex("06092A864886F70D01010B"), hex("0500"))
            val name = tlv(0x30, tlv(0x31, tlv(0x30, hex("0603550403"), tlv(0x0C, "LocalSend User".toByteArray()))))
            // Fester, weiter Zeitraum: eine falsch gehende Uhr macht das Zertifikat nicht ungültig.
            val validity = tlv(0x30, tlv(0x17, "200101000000Z".toByteArray()), tlv(0x18, "20991231235959Z".toByteArray()))
            val serial = BigInteger(64, SecureRandom()).setBit(62)
            val tbs = tlv(
                0x30,
                tlv(0xA0, hex("020102")), // Version 3
                tlv(0x02, serial.toByteArray()),
                sha256WithRsa, name, validity, name, publicKeyInfo,
            )
            val signature = Signature.getInstance("SHA256withRSA").run { initSign(key); update(tbs); sign() }
            return tlv(0x30, tbs, sha256WithRsa, tlv(0x03, byteArrayOf(0), signature))
        }
    }
}

internal fun sha256Hex(bytes: ByteArray): String =
    MessageDigest.getInstance("SHA-256").digest(bytes).joinToString("") { "%02X".format(it) }

/**
 * Akzeptiert selbstsignierte Zertifikate – ist ein Fingerabdruck bekannt, aber nur genau dieses.
 * Nur für LocalSend-Verbindungen im lokalen Netz.
 */
@SuppressLint("CustomX509TrustManager")
internal class PinningTrustManager(private val expected: String? = null) : X509TrustManager {
    @Volatile var seen: String? = null
        private set

    override fun checkClientTrusted(chain: Array<out X509Certificate>?, authType: String?) = check(chain)
    override fun checkServerTrusted(chain: Array<out X509Certificate>?, authType: String?) = check(chain)

    private fun check(chain: Array<out X509Certificate>?) {
        val cert = chain?.firstOrNull() ?: throw CertificateException("Kein Zertifikat")
        val fingerprint = sha256Hex(cert.encoded)
        seen = fingerprint
        if (expected != null && !expected.equals(fingerprint, ignoreCase = true)) {
            throw CertificateException("Fingerabdruck passt nicht – anderes Gerät unter dieser Adresse?")
        }
    }

    override fun getAcceptedIssuers(): Array<X509Certificate> = emptyArray()
}
