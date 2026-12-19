package com.dsnox.aurix

import android.content.Context
import android.os.SystemClock
import android.security.keystore.KeyGenParameterSpec
import android.security.keystore.KeyProperties
import android.util.Base64
import org.json.JSONArray
import org.json.JSONObject
import java.security.KeyStore
import java.security.MessageDigest
import javax.crypto.KeyGenerator
import javax.crypto.Mac
import javax.crypto.SecretKey

class Transaction(val time: Long, val amount: Int, val note: String)

/**
 * Coin ledger signed with a Keystore HMAC key: an edited balance is rejected.
 * There is no server, so this cannot stop someone with a rooted phone.
 */
class Wallet(context: Context) {
    private val prefs = context.getSharedPreferences("wallet", Context.MODE_PRIVATE)

    private fun key(): SecretKey {
        val store = KeyStore.getInstance("AndroidKeyStore").apply { load(null) }
        (store.getKey("aurix_wallet", null) as SecretKey?)?.let { return it }
        return KeyGenerator.getInstance(KeyProperties.KEY_ALGORITHM_HMAC_SHA256, "AndroidKeyStore").run {
            init(KeyGenParameterSpec.Builder("aurix_wallet", KeyProperties.PURPOSE_SIGN).build())
            generateKey()
        }
    }

    private fun sign(text: String) = Base64.encodeToString(
        Mac.getInstance("HmacSHA256").run { init(key()); doFinal(text.toByteArray()) }, Base64.NO_WRAP)

    private fun load(): JSONObject {
        val text = prefs.getString("data", null) ?: return JSONObject()
        val valid = MessageDigest.isEqual(sign(text).toByteArray(), (prefs.getString("mac", "") ?: "").toByteArray())
        return if (valid) JSONObject(text) else JSONObject()
    }

    private fun save(data: JSONObject) {
        val text = data.toString()
        prefs.edit().putString("data", text).putString("mac", sign(text)).commit()
    }

    fun history(): List<Transaction> {
        val array = load().optJSONArray("log") ?: JSONArray()
        return (0 until array.length()).map {
            val t = array.getJSONObject(it)
            Transaction(t.getLong("time"), t.getInt("amount"), t.getString("note"))
        }
    }

    fun balance() = history().sumOf { it.amount }
    fun owns(theme: String) = history().any { it.note == "theme:$theme" }

    private fun add(data: JSONObject, amount: Int, note: String) {
        val log = data.optJSONArray("log") ?: JSONArray().also { data.put("log", it) }
        log.put(JSONObject().put("time", System.currentTimeMillis()).put("amount", amount).put("note", note))
    }

    /** Call only from the ad SDK's reward callback. */
    @Synchronized fun reward() {
        val data = load()
        add(data, Config.REWARD_COINS, "Rewarded ad")
        save(data)
    }

    @Synchronized fun buyTheme(id: String, price: Int): Boolean {
        if (owns(id)) return true
        if (balance() < price) return false
        val data = load()
        add(data, -price, "theme:$id")
        save(data)
        return true
    }

    @Synchronized fun buyAdFree(): Boolean {
        if (balance() < Config.AD_FREE_PRICE) return false
        val length = adFreeLeft() + Config.AD_FREE_MINUTES * 60_000L
        val data = load()
        add(data, -Config.AD_FREE_PRICE, "Ad-free ${Config.AD_FREE_MINUTES} min")
        data.put("until", System.currentTimeMillis() + length)
            .put("start", SystemClock.elapsedRealtime()).put("length", length)
        save(data)
        return true
    }

    /** Adds ad-free time that was earned (not bought), e.g. from invites. */
    @Synchronized fun grantAdFree(ms: Long) {
        if (ms <= 0) return
        val length = adFreeLeft() + ms
        val data = load()
        data.put("until", System.currentTimeMillis() + length)
            .put("start", SystemClock.elapsedRealtime()).put("length", length)
        save(data)
    }

    fun adFreeLeft(): Long {
        val data = load()
        return Logic.adFreeLeft(System.currentTimeMillis(), SystemClock.elapsedRealtime(),
            data.optLong("until"), data.optLong("start"), data.optLong("length"))
    }
}
