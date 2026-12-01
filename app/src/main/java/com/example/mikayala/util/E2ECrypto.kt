package com.example.mikayala.util

import android.content.Context
import android.security.keystore.KeyGenParameterSpec
import android.security.keystore.KeyProperties
import android.util.Base64
import android.util.Log
import java.security.KeyFactory
import java.security.KeyPairGenerator
import java.security.KeyStore
import java.security.MessageDigest
import java.security.PrivateKey
import java.security.PublicKey
import java.security.SecureRandom
import java.security.spec.ECGenParameterSpec
import java.security.spec.PKCS8EncodedKeySpec
import java.security.spec.X509EncodedKeySpec
import javax.crypto.Cipher
import javax.crypto.KeyAgreement
import javax.crypto.KeyGenerator
import javax.crypto.Mac
import javax.crypto.SecretKey
import javax.crypto.spec.GCMParameterSpec
import javax.crypto.spec.SecretKeySpec

/**
 * Chiffrement de bout en bout des messages texte.
 *
 * - Chaque téléphone crée sa paire de clés (courbe P-256). La clé privée ne quitte jamais le
 *   téléphone : elle est elle-même enfermée par une clé AES du coffre matériel Android (Keystore).
 * - La clé PUBLIQUE est publiée dans le profil (colonne e2e_public_key).
 * - Les deux téléphones calculent le même secret (ECDH) sans jamais l'envoyer, puis une clé
 *   AES-256-GCM (HKDF-SHA256). Le serveur ne stocke que du texte chiffré illisible.
 * - Format d'un message chiffré : « e2e1: » + base64(nonce 12 octets + texte chiffré + tag).
 *
 * Le chiffrement ne s'active que si le partenaire a publié sa clé (il a la même version de
 * l'application) : sinon il verrait un texte illisible.
 */
object E2ECrypto {
    const val PREFIX = "e2e1:"
    private const val TAG = "MikaylaE2E"
    private const val PREFS = "mikayla_e2e"
    private const val KEY_WRAPPED_PRIV = "wrapped_private_v1"
    private const val KEY_PUBLIC = "public_v1"
    private const val KEY_PARTNER = "partner_keys_v1" // historique des clés publiques du partenaire
    private const val KEYSTORE_ALIAS = "mikayla_e2e_wrap"
    private const val INFO = "mikayla-e2e-v1"

    @Volatile private var appContext: Context? = null
    @Volatile private var privateKey: PrivateKey? = null
    @Volatile private var publicKeyB64: String? = null
    private val sharedKeys = HashMap<String, SecretKey>() // clé publique partenaire -> clé AES

    fun init(context: Context) {
        if (appContext != null) return
        appContext = context.applicationContext
        try { ensureKeyPair() } catch (e: Exception) { Log.w(TAG, "Clés E2E indisponibles : ${e.message}") }
    }

    private fun prefs() = appContext?.getSharedPreferences(PREFS, Context.MODE_PRIVATE)

    /** Ma clé publique (base64) à publier dans mon profil. */
    fun myPublicKey(): String? = publicKeyB64

    // ------------------------------------------------------------------ clés

    @Synchronized
    private fun ensureKeyPair() {
        if (privateKey != null) return
        val p = prefs() ?: return
        val wrapped = p.getString(KEY_WRAPPED_PRIV, null)
        val pub = p.getString(KEY_PUBLIC, null)
        if (wrapped != null && pub != null) {
            val raw = unwrap(Base64.decode(wrapped, Base64.NO_WRAP))
            if (raw != null) {
                privateKey = KeyFactory.getInstance("EC").generatePrivate(PKCS8EncodedKeySpec(raw))
                publicKeyB64 = pub
                return
            }
            Log.w(TAG, "Clé privée illisible : nouvelle paire de clés")
        }
        val kpg = KeyPairGenerator.getInstance("EC")
        kpg.initialize(ECGenParameterSpec("secp256r1"), SecureRandom())
        val kp = kpg.generateKeyPair()
        val wrappedNew = wrap(kp.private.encoded) ?: return
        val pubB64 = Base64.encodeToString(kp.public.encoded, Base64.NO_WRAP)
        p.edit().putString(KEY_WRAPPED_PRIV, Base64.encodeToString(wrappedNew, Base64.NO_WRAP))
            .putString(KEY_PUBLIC, pubB64).apply()
        privateKey = kp.private
        publicKeyB64 = pubB64
    }

    private fun wrappingKey(): SecretKey {
        val ks = KeyStore.getInstance("AndroidKeyStore").apply { load(null) }
        (ks.getKey(KEYSTORE_ALIAS, null) as? SecretKey)?.let { return it }
        val kg = KeyGenerator.getInstance(KeyProperties.KEY_ALGORITHM_AES, "AndroidKeyStore")
        kg.init(
            KeyGenParameterSpec.Builder(KEYSTORE_ALIAS, KeyProperties.PURPOSE_ENCRYPT or KeyProperties.PURPOSE_DECRYPT)
                .setBlockModes(KeyProperties.BLOCK_MODE_GCM)
                .setEncryptionPaddings(KeyProperties.ENCRYPTION_PADDING_NONE)
                .setKeySize(256)
                .build()
        )
        return kg.generateKey()
    }

    private fun wrap(data: ByteArray): ByteArray? = try {
        val c = Cipher.getInstance("AES/GCM/NoPadding")
        c.init(Cipher.ENCRYPT_MODE, wrappingKey())
        c.iv + c.doFinal(data)
    } catch (e: Exception) { Log.w(TAG, "wrap : ${e.message}"); null }

    private fun unwrap(data: ByteArray): ByteArray? = try {
        val c = Cipher.getInstance("AES/GCM/NoPadding")
        c.init(Cipher.DECRYPT_MODE, wrappingKey(), GCMParameterSpec(128, data, 0, 12))
        c.doFinal(data, 12, data.size - 12)
    } catch (e: Exception) { Log.w(TAG, "unwrap : ${e.message}"); null }

    // ------------------------------------------------------- clé du partenaire

    /** Enregistre la clé publique du partenaire (les anciennes restent pour relire l'historique). */
    @Synchronized
    fun setPartnerKey(partnerPublicB64: String?) {
        val key = partnerPublicB64?.trim().orEmpty()
        if (key.isEmpty() || !isValidPublicKey(key)) return
        val p = prefs() ?: return
        val list = partnerKeys()
        if (list.firstOrNull() == key) return
        val updated = (listOf(key) + list.filter { it != key }).take(6)
        p.edit().putString(KEY_PARTNER, updated.joinToString(",")).apply()
    }

    private fun partnerKeys(): List<String> =
        prefs()?.getString(KEY_PARTNER, "")?.split(',')?.filter { it.isNotBlank() } ?: emptyList()

    /** Vrai si les messages vont partir chiffrés (le partenaire a publié sa clé). */
    fun isActive(): Boolean = privateKey != null && partnerKeys().isNotEmpty()

    private fun isValidPublicKey(b64: String): Boolean = try {
        KeyFactory.getInstance("EC").generatePublic(X509EncodedKeySpec(Base64.decode(b64, Base64.NO_WRAP))); true
    } catch (_: Exception) { false }

    /**
     * Code de sécurité à comparer de vive voix (comme WhatsApp) : identique sur les deux téléphones
     * si personne ne s'est glissé entre vous.
     */
    fun safetyCode(): String? {
        val mine = publicKeyB64 ?: return null
        val partner = partnerKeys().firstOrNull() ?: return null
        val sorted = listOf(mine, partner).sorted()
        val digest = MessageDigest.getInstance("SHA-256").digest((sorted[0] + "|" + sorted[1]).toByteArray())
        val num = digest.take(15).joinToString("") { ((it.toInt() and 0xFF) % 100).toString().padStart(2, '0') }
        return num.chunked(5).joinToString(" ")
    }

    @Synchronized
    private fun sharedKeyFor(partnerB64: String): SecretKey? {
        sharedKeys[partnerB64]?.let { return it }
        val priv = privateKey ?: return null
        val mine = publicKeyB64 ?: return null
        return try {
            val partnerPub: PublicKey = KeyFactory.getInstance("EC")
                .generatePublic(X509EncodedKeySpec(Base64.decode(partnerB64, Base64.NO_WRAP)))
            val ka = KeyAgreement.getInstance("ECDH")
            ka.init(priv)
            ka.doPhase(partnerPub, true)
            val secret = ka.generateSecret()
            // Sel identique des deux côtés : les deux clés publiques triées
            val salt = MessageDigest.getInstance("SHA-256").digest(listOf(mine, partnerB64).sorted().joinToString("|").toByteArray())
            val keyBytes = hkdf(secret, salt, INFO.toByteArray(), 32)
            SecretKeySpec(keyBytes, "AES").also { sharedKeys[partnerB64] = it }
        } catch (e: Exception) {
            Log.w(TAG, "Clé partagée impossible : ${e.message}")
            null
        }
    }

    private fun hkdf(ikm: ByteArray, salt: ByteArray, info: ByteArray, len: Int): ByteArray {
        val mac = Mac.getInstance("HmacSHA256")
        mac.init(SecretKeySpec(salt, "HmacSHA256"))
        val prk = mac.doFinal(ikm)
        mac.init(SecretKeySpec(prk, "HmacSHA256"))
        var t = ByteArray(0)
        val out = java.io.ByteArrayOutputStream()
        var i = 1
        while (out.size() < len) {
            mac.update(t); mac.update(info); mac.update(i.toByte())
            t = mac.doFinal()
            out.write(t)
            i++
        }
        return out.toByteArray().copyOf(len)
    }

    // ------------------------------------------------------ chiffrer / déchiffrer

    fun isEncrypted(content: String?): Boolean = content?.startsWith(PREFIX) == true

    /** Texte chiffré pour le partenaire, ou null si le chiffrement n'est pas encore possible. */
    fun encrypt(plain: String): String? {
        if (plain.isEmpty() || isEncrypted(plain)) return null
        val partner = partnerKeys().firstOrNull() ?: return null
        val key = sharedKeyFor(partner) ?: return null
        return try {
            val nonce = ByteArray(12).also { SecureRandom().nextBytes(it) }
            val c = Cipher.getInstance("AES/GCM/NoPadding")
            c.init(Cipher.ENCRYPT_MODE, key, GCMParameterSpec(128, nonce))
            c.updateAAD(INFO.toByteArray())
            PREFIX + Base64.encodeToString(nonce + c.doFinal(plain.toByteArray(Charsets.UTF_8)), Base64.NO_WRAP)
        } catch (e: Exception) {
            Log.w(TAG, "Chiffrement impossible : ${e.message}")
            null
        }
    }

    /** Texte en clair ; un texte non chiffré est rendu tel quel. Null si illisible sur ce téléphone. */
    fun decrypt(content: String): String? {
        if (!isEncrypted(content)) return content
        val data = try { Base64.decode(content.removePrefix(PREFIX), Base64.NO_WRAP) } catch (_: Exception) { return null }
        if (data.size < 13) return null
        for (partner in partnerKeys()) {
            val key = sharedKeyFor(partner) ?: continue
            try {
                val c = Cipher.getInstance("AES/GCM/NoPadding")
                c.init(Cipher.DECRYPT_MODE, key, GCMParameterSpec(128, data, 0, 12))
                c.updateAAD(INFO.toByteArray())
                return String(c.doFinal(data, 12, data.size - 12), Charsets.UTF_8)
            } catch (_: Exception) {
                // Essai avec une ancienne clé du partenaire
            }
        }
        return null
    }

    const val UNREADABLE = "🔒 Message chiffré illisible sur ce téléphone"

    fun decryptForDisplay(content: String): String = decrypt(content) ?: UNREADABLE
}
