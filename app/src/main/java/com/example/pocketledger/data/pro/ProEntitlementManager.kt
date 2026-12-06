package com.example.pocketledger.data.pro

import android.annotation.SuppressLint
import android.content.Context
import android.provider.Settings
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.withContext
import org.json.JSONObject
import java.io.BufferedReader
import java.io.InputStreamReader
import java.io.OutputStreamWriter
import java.net.HttpURLConnection
import java.net.URL
import java.util.UUID

data class ProState(
    val isPro: Boolean = false,
    val activatedCode: String? = null,
    val planName: String? = null,
    val activatedAtMillis: Long? = null
)

sealed interface ActivationResult {
    data class Success(val message: String) : ActivationResult
    data class Error(val message: String) : ActivationResult
}

class ProEntitlementManager(context: Context) {
    private val appContext = context.applicationContext
    private val prefs = appContext.getSharedPreferences(PREFS_NAME, Context.MODE_PRIVATE)

    private val _proState = MutableStateFlow(loadStoredState())
    val proState: StateFlow<ProState> = _proState.asStateFlow()

    fun getDeviceId(): String {
        val cached = prefs.getString(KEY_DEVICE_ID, null)
        if (!cached.isNullOrBlank()) return cached

        @SuppressLint("HardwareIds")
        val androidId = runCatching {
            Settings.Secure.getString(appContext.contentResolver, Settings.Secure.ANDROID_ID)
        }.getOrNull()

        val generated = if (!androidId.isNullOrBlank() && androidId != "9774d56d682e549c") {
            "and_$androidId"
        } else {
            "uuid_${UUID.randomUUID()}"
        }
        prefs.edit().putString(KEY_DEVICE_ID, generated).apply()
        return generated
    }

    private fun loadStoredState(): ProState {
        val isPro = prefs.getBoolean(KEY_IS_PRO, false)
        val code = prefs.getString(KEY_ACTIVATED_CODE, null)
        val plan = prefs.getString(KEY_PLAN_NAME, null)
        val activatedAt = prefs.getLong(KEY_ACTIVATED_AT, 0L).takeIf { it > 0L }
        return ProState(
            isPro = isPro && !code.isNullOrBlank(),
            activatedCode = code,
            planName = plan,
            activatedAtMillis = activatedAt
        )
    }

    suspend fun activateCode(rawCode: String): ActivationResult = withContext(Dispatchers.IO) {
        val code = rawCode.trim().uppercase()
        if (code.length < 6) {
            return@withContext ActivationResult.Error("请输入完整的激活码")
        }

        val baseUrl = ProConfig.LICENSE_SERVER_BASE_URL.trimEnd('/')
        if (baseUrl.contains("example.workers.dev")) {
            return@withContext ActivationResult.Error("尚未配置激活服务器地址，请先部署后端并在 ProConfig.kt 中填入域名")
        }

        runCatching {
            val url = URL("$baseUrl/api/activate")
            val conn = (url.openConnection() as HttpURLConnection).apply {
                requestMethod = "POST"
                connectTimeout = 10_000
                readTimeout = 10_000
                doOutput = true
                setRequestProperty("Content-Type", "application/json; charset=UTF-8")
                setRequestProperty("Accept", "application/json")
            }

            val payload = JSONObject().apply {
                put("code", code)
                put("deviceId", getDeviceId())
            }.toString()

            OutputStreamWriter(conn.outputStream, Charsets.UTF_8).use { writer ->
                writer.write(payload)
                writer.flush()
            }

            val statusCode = conn.responseCode
            val stream = if (statusCode in 200..299) conn.inputStream else conn.errorStream
            val responseText = stream?.use { input ->
                BufferedReader(InputStreamReader(input, Charsets.UTF_8)).readText()
            }.orEmpty()
            conn.disconnect()

            val json = runCatching { JSONObject(responseText) }.getOrNull()
            if (statusCode in 200..299 && json?.optBoolean("ok", false) == true) {
                val plan = json.optString("plan", "永久 Pro 会员")
                val activatedAt = json.optLong("activatedAt", System.currentTimeMillis())
                val signature = json.optString("signature", "")

                prefs.edit()
                    .putBoolean(KEY_IS_PRO, true)
                    .putString(KEY_ACTIVATED_CODE, code)
                    .putString(KEY_PLAN_NAME, plan)
                    .putLong(KEY_ACTIVATED_AT, activatedAt)
                    .putString(KEY_SIGNATURE, signature)
                    .apply()

                _proState.value = ProState(
                    isPro = true,
                    activatedCode = code,
                    planName = plan,
                    activatedAtMillis = activatedAt
                )
                ActivationResult.Success("激活成功！已解锁无限记账权益")
            } else {
                val msg = json?.optString("error")?.takeIf { it.isNotBlank() }
                    ?: "激活失败（状态码 $statusCode），请检查激活码是否正确"
                ActivationResult.Error(msg)
            }
        }.getOrElse { e ->
            ActivationResult.Error("网络连接失败：${e.localizedMessage ?: "请检查网络后重试"}")
        }
    }

    fun clearLocalActivation() {
        prefs.edit()
            .remove(KEY_IS_PRO)
            .remove(KEY_ACTIVATED_CODE)
            .remove(KEY_PLAN_NAME)
            .remove(KEY_ACTIVATED_AT)
            .remove(KEY_SIGNATURE)
            .apply()
        _proState.value = ProState()
    }

    companion object {
        private const val PREFS_NAME = "pocket_ledger_pro_prefs"
        private const val KEY_DEVICE_ID = "device_id"
        private const val KEY_IS_PRO = "is_pro"
        private const val KEY_ACTIVATED_CODE = "activated_code"
        private const val KEY_PLAN_NAME = "plan_name"
        private const val KEY_ACTIVATED_AT = "activated_at"
        private const val KEY_SIGNATURE = "signature"
    }
}
