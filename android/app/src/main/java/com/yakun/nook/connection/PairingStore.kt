package com.yakun.nook.connection

import android.content.Context
import android.security.keystore.KeyGenParameterSpec
import android.security.keystore.KeyProperties
import android.util.Base64
import androidx.datastore.preferences.core.edit
import androidx.datastore.preferences.core.stringPreferencesKey
import androidx.datastore.preferences.preferencesDataStore
import com.yakun.nook.Host
import kotlinx.coroutines.flow.first
import org.json.JSONArray
import org.json.JSONObject
import java.security.GeneralSecurityException
import java.security.KeyStore
import javax.crypto.Cipher
import javax.crypto.KeyGenerator
import javax.crypto.SecretKey
import javax.crypto.spec.GCMParameterSpec

private val Context.pairings by preferencesDataStore(name = "nook_pairings")
private val records = stringPreferencesKey("hosts")
private const val ALIAS = "nook.pairings"
private const val NONCE_SIZE = 12
private const val CIPHER = "AES/GCM/NoPadding"

internal class PairRecord(val host: Host, val token: String)

internal class PairingStore(context: Context) {
    private val store = context.pairings

    suspend fun load(): List<PairRecord> {
        val encoded = store.data.first()[records] ?: return emptyList()
        val bytes = Base64.decode(encoded, Base64.NO_WRAP)
        require(bytes.size > NONCE_SIZE)
        val cipher = Cipher.getInstance(CIPHER)
        cipher.init(Cipher.DECRYPT_MODE, key(create = false), GCMParameterSpec(128, bytes, 0, NONCE_SIZE))
        val data = cipher.doFinal(bytes, NONCE_SIZE, bytes.size - NONCE_SIZE)
        return JSONArray(data.toString(Charsets.UTF_8)).objects {
            val host = Host(it.getString("id"), it.getString("name"), it.getBoolean("mini"))
            PairRecord(host, it.getString("token"))
        }
    }

    suspend fun save(hosts: Collection<PairRecord>) {
        val array = JSONArray()
        hosts.forEach { record ->
            array.put(
                JSONObject()
                    .put("id", record.host.id)
                    .put("name", record.host.name)
                    .put("mini", record.host.isMini)
                    .put("token", record.token)
            )
        }
        val cipher = Cipher.getInstance(CIPHER)
        cipher.init(Cipher.ENCRYPT_MODE, key(create = true))
        val data = cipher.iv + cipher.doFinal(array.toString().toByteArray())
        store.edit { it[records] = Base64.encodeToString(data, Base64.NO_WRAP) }
    }

    private fun key(create: Boolean): SecretKey {
        val keys = KeyStore.getInstance("AndroidKeyStore").apply { load(null) }
        val existing = keys.getKey(ALIAS, null)
        if (existing is SecretKey) return existing
        if (!create) throw GeneralSecurityException("Missing pairing key")
        val generator = KeyGenerator.getInstance(KeyProperties.KEY_ALGORITHM_AES, "AndroidKeyStore")
        val purposes = KeyProperties.PURPOSE_ENCRYPT or KeyProperties.PURPOSE_DECRYPT
        generator.init(
            KeyGenParameterSpec.Builder(ALIAS, purposes)
                .setBlockModes(KeyProperties.BLOCK_MODE_GCM)
                .setEncryptionPaddings(KeyProperties.ENCRYPTION_PADDING_NONE)
                .setKeySize(256)
                .build()
        )
        return generator.generateKey()
    }
}
