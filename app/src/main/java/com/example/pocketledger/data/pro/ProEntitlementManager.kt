package com.example.pocketledger.data.pro

import android.annotation.SuppressLint
import android.content.Context
import android.graphics.BitmapFactory
import android.os.Build
import android.provider.Settings
import androidx.compose.ui.graphics.ImageBitmap
import androidx.compose.ui.graphics.asImageBitmap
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
import java.security.MessageDigest
import java.time.YearMonth
import java.util.UUID

data class ProState(
    val isPro: Boolean = false,
    val activatedCode: String? = null,
    val planName: String? = null,
    val activatedAtMillis: Long? = null
)

sealed interface DeviceCheckState {
    data object Checking : DeviceCheckState
    data object Verified : DeviceCheckState
    data class Failed(val message: String) : DeviceCheckState
}

sealed interface ActivationResult {
    data class Success(val message: String) : ActivationResult
    data class Error(val message: String) : ActivationResult
}

sealed interface QuotaConsumeResult {
    data class Allowed(val cloudUsedCount: Int) : QuotaConsumeResult
    data class QuotaExceeded(val message: String, val cloudUsedCount: Int) : QuotaConsumeResult
    data class NetworkError(val message: String) : QuotaConsumeResult
}

data class WechatPaymentInfo(
    val hasWechatQr: Boolean = false,
    val qrBitmap: ImageBitmap? = null,
    val priceText: String = "¥19.90 永久买断无限记账",
    val noteText: String = "请严格按上方精确金额付款，到账后自动解锁 Pro 会员",
    val updatedAtMillis: Long = 0L,
    val orderId: String? = null,
    val payAmountYuan: String? = null,
    val expiresAtMillis: Long = 0L,
    val errorMessage: String? = null
)

data class PaymentOrderPollResult(
    val status: String, // pending | paid | expired | error
    val issuedCode: String? = null,
    val plan: String? = null,
    val remainingSeconds: Int = 0,
    val errorMessage: String? = null
)

class ProEntitlementManager(context: Context) {
    private val appContext = context.applicationContext
    private val prefs = appContext.getSharedPreferences(PREFS_NAME, Context.MODE_PRIVATE)

    private val _proState = MutableStateFlow(loadStoredState())
    val proState: StateFlow<ProState> = _proState.asStateFlow()

    private val _deviceCheckState = MutableStateFlow<DeviceCheckState>(DeviceCheckState.Checking)
    val deviceCheckState: StateFlow<DeviceCheckState> = _deviceCheckState.asStateFlow()

    private val _cloudUsageByMonth = MutableStateFlow<Map<String, Int>>(emptyMap())
    val cloudUsageByMonth: StateFlow<Map<String, Int>> = _cloudUsageByMonth.asStateFlow()

    /**
     * 基于 Android 持久化 ANDROID_ID + 硬件信息生成稳定的设备序列号，
     * 即使卸载重装应用也能保持一致，用于云端防刷额度与自动恢复 Pro 权益。
     */
    fun getDeviceId(): String {
        @SuppressLint("HardwareIds")
        val androidId = runCatching {
            Settings.Secure.getString(appContext.contentResolver, Settings.Secure.ANDROID_ID)
        }.getOrNull()

        if (!androidId.isNullOrBlank() && androidId != "9774d56d682e549c") {
            val raw = "$androidId|${Build.BRAND}|${Build.MODEL}|${Build.DEVICE}"
            val hash = sha256Hex(raw).take(20).uppercase()
            val id = "DEV-$hash"
            prefs.edit().putString(KEY_DEVICE_ID, id).apply()
            return id
        }

        val cached = prefs.getString(KEY_DEVICE_ID, null)
        if (!cached.isNullOrBlank()) return cached

        val fallback = "DEV-${sha256Hex(UUID.randomUUID().toString()).take(20).uppercase()}"
        prefs.edit().putString(KEY_DEVICE_ID, fallback).apply()
        return fallback
    }

    private fun sha256Hex(input: String): String {
        val digest = MessageDigest.getInstance("SHA-256").digest(input.toByteArray(Charsets.UTF_8))
        return digest.joinToString("") { "%02x".format(it) }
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

    private fun persistProState(isPro: Boolean, code: String?, plan: String?, activatedAt: Long?, signature: String? = null) {
        val editor = prefs.edit()
        if (isPro && !code.isNullOrBlank()) {
            editor.putBoolean(KEY_IS_PRO, true)
                .putString(KEY_ACTIVATED_CODE, code)
                .putString(KEY_PLAN_NAME, plan ?: "永久 Pro 会员")
                .putLong(KEY_ACTIVATED_AT, activatedAt ?: System.currentTimeMillis())
            if (signature != null) editor.putString(KEY_SIGNATURE, signature)
        } else {
            editor.remove(KEY_IS_PRO)
                .remove(KEY_ACTIVATED_CODE)
                .remove(KEY_PLAN_NAME)
                .remove(KEY_ACTIVATED_AT)
                .remove(KEY_SIGNATURE)
        }
        editor.apply()

        _proState.value = ProState(
            isPro = isPro && !code.isNullOrBlank(),
            activatedCode = if (isPro) code else null,
            planName = if (isPro) (plan ?: "永久 Pro 会员") else null,
            activatedAtMillis = if (isPro) activatedAt else null
        )
    }

    /**
     * 启动时强制联网校验设备序列号与云端当月记账次数
     */
    suspend fun checkDeviceOnline(
        yearMonth: YearMonth,
        updateGateState: Boolean = true
    ): Boolean = withContext(Dispatchers.IO) {
        if (updateGateState) {
            _deviceCheckState.value = DeviceCheckState.Checking
        }

        val ym = yearMonth.toString()
        val payload = JSONObject().apply {
            put("deviceId", getDeviceId())
            put("yearMonth", ym)
        }

        val response = postJson("/api/device/check", payload)
        if (response.isSuccess) {
            val json = response.json
            if (json?.optBoolean("ok", false) == true) {
                val isPro = json.optBoolean("isPro", false)
                val code = json.optString("activatedCode", "").takeIf { it.isNotBlank() && it != "null" }
                val plan = json.optString("plan", "").takeIf { it.isNotBlank() && it != "null" }
                val cloudUsed = json.optInt("cloudUsedCount", 0)

                persistProState(
                    isPro = isPro,
                    code = code,
                    plan = plan,
                    activatedAt = _proState.value.activatedAtMillis
                )
                _cloudUsageByMonth.value = _cloudUsageByMonth.value + (ym to cloudUsed)
                if (updateGateState) {
                    _deviceCheckState.value = DeviceCheckState.Verified
                }
                return@withContext true
            }
        }

        val errMsg = response.errorMessage ?: "无法连接校验服务器，请检查网络后重试"
        if (updateGateState) {
            _deviceCheckState.value = DeviceCheckState.Failed(errMsg)
        }
        false
    }

    /**
     * 非会员新增账单前联网核减云端额度（防止卸载重装或删账刷次数）
     */
    suspend fun consumeCloudQuota(yearMonth: YearMonth): QuotaConsumeResult = withContext(Dispatchers.IO) {
        val ym = yearMonth.toString()
        val payload = JSONObject().apply {
            put("deviceId", getDeviceId())
            put("yearMonth", ym)
        }

        val response = postJson("/api/device/consume", payload)
        val json = response.json

        if (response.statusCode == 403 && json != null) {
            val count = json.optInt("cloudUsedCount", ProConfig.FREE_MONTHLY_TRANSACTION_LIMIT)
            _cloudUsageByMonth.value = _cloudUsageByMonth.value + (ym to count)
            val msg = json.optString("error")
                .takeIf { it.isNotBlank() }
                ?: "本月免费记账额度（${ProConfig.FREE_MONTHLY_TRANSACTION_LIMIT} 笔）已用完，请激活 Pro 会员"
            return@withContext QuotaConsumeResult.QuotaExceeded(msg, count)
        }

        if (response.isSuccess && json?.optBoolean("ok", false) == true && json.optBoolean("allowed", false)) {
            val count = json.optInt("cloudUsedCount", 0)
            if (!json.optBoolean("isPro", false)) {
                _cloudUsageByMonth.value = _cloudUsageByMonth.value + (ym to count)
            }
            return@withContext QuotaConsumeResult.Allowed(count)
        }

        QuotaConsumeResult.NetworkError(
            response.errorMessage ?: "联网核验额度失败，请检查网络连接后重试"
        )
    }

    suspend fun fetchWechatPaymentInfo(): WechatPaymentInfo = withContext(Dispatchers.IO) {
        val baseUrl = ProConfig.LICENSE_SERVER_BASE_URL.trimEnd('/')
        runCatching {
            val configUrl = URL("$baseUrl/api/payment/config?t=${System.currentTimeMillis()}")
            val configConn = (configUrl.openConnection() as HttpURLConnection).apply {
                requestMethod = "GET"
                connectTimeout = 10_000
                readTimeout = 10_000
                setRequestProperty("Accept", "application/json")
            }
            val code = configConn.responseCode
            val configText = (if (code in 200..299) configConn.inputStream else configConn.errorStream)
                ?.use { BufferedReader(InputStreamReader(it, Charsets.UTF_8)).readText() }
                .orEmpty()
            configConn.disconnect()

            val json = JSONObject(configText)
            if (code !in 200..299 || !json.optBoolean("ok", false)) {
                return@withContext WechatPaymentInfo(
                    errorMessage = json.optString("error").ifBlank { "获取收款信息失败（$code）" }
                )
            }

            val hasQr = json.optBoolean("hasWechatQr", false)
            val priceText = json.optString("priceText", "¥19.9 永久买断无限记账")
            val noteText = json.optString("noteText", "微信扫码付款后，联系管理员获取专属激活码")
            val updatedAt = json.optLong("updatedAt", 0L)

            if (!hasQr) {
                return@withContext WechatPaymentInfo(
                    hasWechatQr = false,
                    priceText = priceText,
                    noteText = noteText,
                    updatedAtMillis = updatedAt,
                    errorMessage = "管理员暂未上传今日微信收款码，请稍后刷新重试"
                )
            }

            val qrUrl = URL("$baseUrl/api/payment/wechat-qr?t=${System.currentTimeMillis()}")
            val qrConn = (qrUrl.openConnection() as HttpURLConnection).apply {
                requestMethod = "GET"
                connectTimeout = 10_000
                readTimeout = 15_000
            }
            val qrCode = qrConn.responseCode
            val bytes = if (qrCode in 200..299) {
                qrConn.inputStream.use { it.readBytes() }
            } else {
                null
            }
            qrConn.disconnect()

            val bitmap = bytes?.let { BitmapFactory.decodeByteArray(it, 0, it.size)?.asImageBitmap() }
            if (bitmap == null) {
                return@withContext WechatPaymentInfo(
                    hasWechatQr = false,
                    priceText = priceText,
                    noteText = noteText,
                    updatedAtMillis = updatedAt,
                    errorMessage = "收款码图片加载失败，请点击刷新重试"
                )
            }

            // 创建唯一精确金额订单（5 分钟有效，用于到账自动匹配发卡）
            val orderRes = postJson(
                "/api/payment/order/create",
                JSONObject().apply { put("deviceId", getDeviceId()) }
            )
            val orderJson = orderRes.json
            if (!orderRes.isSuccess || orderJson?.optBoolean("ok", false) != true) {
                return@withContext WechatPaymentInfo(
                    hasWechatQr = true,
                    qrBitmap = bitmap,
                    priceText = priceText,
                    noteText = noteText,
                    updatedAtMillis = updatedAt,
                    errorMessage = orderRes.errorMessage ?: "创建收款订单失败，请重试"
                )
            }

            WechatPaymentInfo(
                hasWechatQr = true,
                qrBitmap = bitmap,
                priceText = priceText,
                noteText = noteText,
                updatedAtMillis = updatedAt,
                orderId = orderJson.optString("orderId", "").takeIf { it.isNotBlank() },
                payAmountYuan = orderJson.optString("payAmountYuan", "").takeIf { it.isNotBlank() },
                expiresAtMillis = orderJson.optLong("expiresAt", 0L)
            )
        }.getOrElse { e ->
            WechatPaymentInfo(
                errorMessage = "加载收款码失败：${e.localizedMessage ?: "请检查网络后重试"}"
            )
        }
    }

    /**
     * 轮询订单是否已收到微信付款并自动发卡
     */
    suspend fun pollPaymentOrder(orderId: String): PaymentOrderPollResult = withContext(Dispatchers.IO) {
        val baseUrl = ProConfig.LICENSE_SERVER_BASE_URL.trimEnd('/')
        runCatching {
            val url = URL("$baseUrl/api/payment/order/status?orderId=$orderId&deviceId=${getDeviceId()}&t=${System.currentTimeMillis()}")
            val conn = (url.openConnection() as HttpURLConnection).apply {
                requestMethod = "GET"
                connectTimeout = 8_000
                readTimeout = 8_000
                setRequestProperty("Accept", "application/json")
            }
            val code = conn.responseCode
            val text = (if (code in 200..299) conn.inputStream else conn.errorStream)
                ?.use { BufferedReader(InputStreamReader(it, Charsets.UTF_8)).readText() }
                .orEmpty()
            conn.disconnect()

            val json = runCatching { JSONObject(text) }.getOrNull()
            if (code !in 200..299 || json?.optBoolean("ok", false) != true) {
                return@withContext PaymentOrderPollResult(
                    status = "error",
                    errorMessage = json?.optString("error")?.ifBlank { null } ?: "查询状态失败"
                )
            }

            val status = json.optString("status", "pending")
            val issuedCode = json.optString("issuedCode", "").takeIf { it.isNotBlank() && it != "null" }
            val plan = json.optString("plan", "永久 Pro 会员").takeIf { it.isNotBlank() && it != "null" }
            val remaining = json.optInt("remainingSeconds", 0)

            if (status == "paid" && !issuedCode.isNullOrBlank()) {
                persistProState(
                    isPro = true,
                    code = issuedCode,
                    plan = plan ?: "永久 Pro 会员",
                    activatedAt = json.optLong("paidAt", System.currentTimeMillis())
                )
            }

            PaymentOrderPollResult(
                status = status,
                issuedCode = issuedCode,
                plan = plan,
                remainingSeconds = remaining
            )
        }.getOrElse {
            PaymentOrderPollResult(status = "error", errorMessage = "网络波动，继续检测中...")
        }
    }

    suspend fun activateCode(rawCode: String): ActivationResult = withContext(Dispatchers.IO) {
        val code = rawCode.trim().uppercase()
        if (code.length < 6) {
            return@withContext ActivationResult.Error("请输入完整的激活码")
        }

        val payload = JSONObject().apply {
            put("code", code)
            put("deviceId", getDeviceId())
        }

        val response = postJson("/api/activate", payload)
        val json = response.json
        if (response.isSuccess && json?.optBoolean("ok", false) == true) {
            val plan = json.optString("plan", "永久 Pro 会员")
            val activatedAt = json.optLong("activatedAt", System.currentTimeMillis())
            val signature = json.optString("signature", "")

            persistProState(
                isPro = true,
                code = code,
                plan = plan,
                activatedAt = activatedAt,
                signature = signature
            )
            ActivationResult.Success("激活成功！已解锁无限记账权益")
        } else {
            val msg = json?.optString("error")?.takeIf { it.isNotBlank() }
                ?: response.errorMessage
                ?: "激活失败，请检查激活码是否正确"
            ActivationResult.Error(msg)
        }
    }

    private data class HttpJsonResult(
        val statusCode: Int,
        val json: JSONObject?,
        val errorMessage: String?
    ) {
        val isSuccess: Boolean get() = statusCode in 200..299
    }

    private fun postJson(path: String, payload: JSONObject): HttpJsonResult {
        val baseUrl = ProConfig.LICENSE_SERVER_BASE_URL.trimEnd('/')
        return runCatching {
            val url = URL("$baseUrl$path")
            val conn = (url.openConnection() as HttpURLConnection).apply {
                requestMethod = "POST"
                connectTimeout = 10_000
                readTimeout = 10_000
                doOutput = true
                setRequestProperty("Content-Type", "application/json; charset=UTF-8")
                setRequestProperty("Accept", "application/json")
            }

            OutputStreamWriter(conn.outputStream, Charsets.UTF_8).use { writer ->
                writer.write(payload.toString())
                writer.flush()
            }

            val statusCode = conn.responseCode
            val stream = if (statusCode in 200..299) conn.inputStream else conn.errorStream
            val responseText = stream?.use { input ->
                BufferedReader(InputStreamReader(input, Charsets.UTF_8)).readText()
            }.orEmpty()
            conn.disconnect()

            val json = runCatching { JSONObject(responseText) }.getOrNull()
            val errMsg = if (statusCode !in 200..299) {
                json?.optString("error")?.takeIf { it.isNotBlank() } ?: "服务器返回异常（$statusCode）"
            } else null

            HttpJsonResult(statusCode, json, errMsg)
        }.getOrElse { e ->
            HttpJsonResult(-1, null, "网络连接失败：${e.localizedMessage ?: "请检查网络后重试"}")
        }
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
