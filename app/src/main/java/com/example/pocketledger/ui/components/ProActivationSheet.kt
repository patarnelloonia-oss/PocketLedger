package com.example.pocketledger.ui.components

import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.rounded.ArrowBack
import androidx.compose.material.icons.rounded.AllInclusive
import androidx.compose.material.icons.rounded.CheckCircle
import androidx.compose.material.icons.rounded.ChevronRight
import androidx.compose.material.icons.rounded.Key
import androidx.compose.material.icons.rounded.QrCode2
import androidx.compose.material.icons.rounded.Refresh
import androidx.compose.material.icons.rounded.WorkspacePremium
import androidx.compose.material3.Button
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.ModalBottomSheet
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.rememberModalBottomSheetState
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import com.example.pocketledger.data.pro.ActivationResult
import com.example.pocketledger.data.pro.PaymentOrderPollResult
import com.example.pocketledger.data.pro.ProConfig
import com.example.pocketledger.data.pro.ProState
import com.example.pocketledger.data.pro.WechatPaymentInfo
import com.example.pocketledger.ui.theme.IncomeGreen
import kotlinx.coroutines.delay
import java.time.Instant
import java.time.ZoneId
import java.time.format.DateTimeFormatter

private enum class ProSheetStep {
    MAIN,
    WECHAT_QR
}

private val WeChatGreen = Color(0xFF07C160)

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun ProActivationSheet(
    proState: ProState,
    quotaWarningMessage: String?,
    onDismiss: () -> Unit,
    onFetchWechatPayment: suspend () -> WechatPaymentInfo,
    onPollPaymentOrder: suspend (orderId: String) -> PaymentOrderPollResult,
    onAutoUnlocked: (issuedCode: String) -> Unit,
    onActivateCode: (code: String, onResult: (ActivationResult) -> Unit) -> Unit
) {
    val sheetState = rememberModalBottomSheetState(skipPartiallyExpanded = true)
    var step by remember { mutableStateOf(ProSheetStep.MAIN) }
    var codeInput by remember { mutableStateOf("") }
    var isSubmitting by remember { mutableStateOf(false) }
    var feedbackError by remember { mutableStateOf<String?>(null) }

    ModalBottomSheet(
        onDismissRequest = { if (!isSubmitting) onDismiss() },
        sheetState = sheetState
    ) {
        if (!proState.isPro && step == ProSheetStep.WECHAT_QR) {
            WechatPaymentQrView(
                onBack = { step = ProSheetStep.MAIN },
                onFetchWechatPayment = onFetchWechatPayment,
                onPollPaymentOrder = onPollPaymentOrder,
                onAutoUnlocked = { issuedCode ->
                    onAutoUnlocked(issuedCode)
                    onDismiss()
                }
            )
            return@ModalBottomSheet
        }

        Column(
            modifier = Modifier
                .fillMaxWidth()
                .verticalScroll(rememberScrollState())
                .navigationBarsPadding()
                .padding(horizontal = 20.dp)
                .padding(bottom = 24.dp),
            verticalArrangement = Arrangement.spacedBy(14.dp)
        ) {
            Row(
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(10.dp)
            ) {
                Icon(
                    imageVector = Icons.Rounded.WorkspacePremium,
                    contentDescription = null,
                    tint = MaterialTheme.colorScheme.primary,
                    modifier = Modifier.size(30.dp)
                )
                Column {
                    Text(
                        text = if (proState.isPro) "轻记账 Pro 会员" else "升级轻记账 Pro",
                        style = MaterialTheme.typography.titleLarge
                    )
                    Text(
                        text = if (proState.isPro) "您已解锁全部 Pro 权益" else "解锁每月无限次记账",
                        style = MaterialTheme.typography.bodyMedium,
                        color = MaterialTheme.colorScheme.onSurfaceVariant
                    )
                }
            }

            if (!quotaWarningMessage.isNullOrBlank() && !proState.isPro) {
                Surface(
                    shape = RoundedCornerShape(12.dp),
                    color = MaterialTheme.colorScheme.error.copy(alpha = 0.1f)
                ) {
                    Text(
                        text = quotaWarningMessage,
                        style = MaterialTheme.typography.bodyMedium,
                        color = MaterialTheme.colorScheme.error,
                        modifier = Modifier
                            .fillMaxWidth()
                            .padding(12.dp)
                    )
                }
            }

            if (proState.isPro) {
                Surface(
                    shape = RoundedCornerShape(16.dp),
                    color = IncomeGreen.copy(alpha = 0.12f)
                ) {
                    Row(
                        modifier = Modifier
                            .fillMaxWidth()
                            .padding(16.dp),
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        Icon(
                            imageVector = Icons.Rounded.CheckCircle,
                            contentDescription = null,
                            tint = IncomeGreen,
                            modifier = Modifier.size(28.dp)
                        )
                        Spacer(modifier = Modifier.width(12.dp))
                        Column(verticalArrangement = Arrangement.spacedBy(2.dp)) {
                            Text(
                                text = proState.planName ?: "永久 Pro 会员",
                                style = MaterialTheme.typography.titleMedium,
                                color = IncomeGreen
                            )
                            proState.activatedCode?.let { code ->
                                Text(
                                    text = "激活码：$code",
                                    style = MaterialTheme.typography.labelMedium,
                                    color = MaterialTheme.colorScheme.onSurfaceVariant
                                )
                            }
                        }
                    }
                }
            } else {
                // 权益说明
                Surface(
                    shape = RoundedCornerShape(16.dp),
                    color = MaterialTheme.colorScheme.surfaceVariant.copy(alpha = 0.6f)
                ) {
                    Row(
                        modifier = Modifier
                            .fillMaxWidth()
                            .padding(14.dp),
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(10.dp)
                    ) {
                        Icon(
                            imageVector = Icons.Rounded.AllInclusive,
                            contentDescription = null,
                            tint = MaterialTheme.colorScheme.primary
                        )
                        Text(
                            text = "突破非会员每月 ${ProConfig.FREE_MONTHLY_TRANSACTION_LIMIT} 笔上限，随时无限记账",
                            style = MaterialTheme.typography.bodyMedium,
                            fontWeight = FontWeight.Medium
                        )
                    }
                }

                // 选择收款方式
                Text(
                    text = "选择收款方式",
                    style = MaterialTheme.typography.labelMedium,
                    color = MaterialTheme.colorScheme.onSurfaceVariant
                )

                Surface(
                    modifier = Modifier
                        .fillMaxWidth()
                        .clip(RoundedCornerShape(16.dp))
                        .clickable { step = ProSheetStep.WECHAT_QR },
                    shape = RoundedCornerShape(16.dp),
                    color = WeChatGreen.copy(alpha = 0.10f)
                ) {
                    Row(
                        modifier = Modifier
                            .fillMaxWidth()
                            .padding(horizontal = 16.dp, vertical = 14.dp),
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        Box(
                            modifier = Modifier
                                .size(40.dp)
                                .clip(CircleShape)
                                .background(WeChatGreen),
                            contentAlignment = Alignment.Center
                        ) {
                            Icon(
                                imageVector = Icons.Rounded.QrCode2,
                                contentDescription = null,
                                tint = Color.White,
                                modifier = Modifier.size(22.dp)
                            )
                        }
                        Spacer(modifier = Modifier.width(12.dp))
                        Column(modifier = Modifier.weight(1f)) {
                            Text(
                                text = "微信收款",
                                style = MaterialTheme.typography.titleMedium,
                                color = MaterialTheme.colorScheme.onSurface
                            )
                            Text(
                                text = "点击查看最新微信收款二维码",
                                style = MaterialTheme.typography.labelMedium,
                                color = MaterialTheme.colorScheme.onSurfaceVariant
                            )
                        }
                        Icon(
                            imageVector = Icons.Rounded.ChevronRight,
                            contentDescription = null,
                            tint = MaterialTheme.colorScheme.onSurfaceVariant
                        )
                    }
                }

                HorizontalDivider(color = MaterialTheme.colorScheme.surfaceVariant)

                // 输入激活码
                Text(
                    text = "已有激活码？直接输入解锁",
                    style = MaterialTheme.typography.labelMedium,
                    color = MaterialTheme.colorScheme.onSurfaceVariant
                )

                OutlinedTextField(
                    value = codeInput,
                    onValueChange = { input ->
                        if (input.length <= 32) {
                            codeInput = input.uppercase()
                            feedbackError = null
                        }
                    },
                    label = { Text("输入 Pro 激活码") },
                    placeholder = { Text("例如：PL-XXXX-XXXX-XXXX") },
                    leadingIcon = { Icon(Icons.Rounded.Key, contentDescription = null) },
                    isError = feedbackError != null,
                    supportingText = feedbackError?.let { { Text(it) } },
                    singleLine = true,
                    enabled = !isSubmitting,
                    modifier = Modifier.fillMaxWidth()
                )

                Button(
                    onClick = {
                        isSubmitting = true
                        feedbackError = null
                        onActivateCode(codeInput) { result ->
                            isSubmitting = false
                            when (result) {
                                is ActivationResult.Success -> onDismiss()
                                is ActivationResult.Error -> feedbackError = result.message
                            }
                        }
                    },
                    enabled = !isSubmitting && codeInput.isNotBlank(),
                    modifier = Modifier
                        .fillMaxWidth()
                        .height(50.dp),
                    shape = RoundedCornerShape(14.dp)
                ) {
                    if (isSubmitting) {
                        CircularProgressIndicator(
                            modifier = Modifier.size(20.dp),
                            strokeWidth = 2.dp,
                            color = MaterialTheme.colorScheme.onPrimary
                        )
                        Spacer(modifier = Modifier.width(8.dp))
                        Text("正在联网校验...")
                    } else {
                        Text("立即校验并激活")
                    }
                }
            }
        }
    }
}

@Composable
private fun WechatPaymentQrView(
    onBack: () -> Unit,
    onFetchWechatPayment: suspend () -> WechatPaymentInfo,
    onPollPaymentOrder: suspend (orderId: String) -> PaymentOrderPollResult,
    onAutoUnlocked: (issuedCode: String) -> Unit
) {
    var refreshTrigger by remember { mutableIntStateOf(0) }
    var isLoading by remember { mutableStateOf(true) }
    var paymentInfo by remember { mutableStateOf<WechatPaymentInfo?>(null) }
    var remainingSeconds by remember { mutableIntStateOf(0) }
    var orderExpired by remember { mutableStateOf(false) }

    LaunchedEffect(refreshTrigger) {
        isLoading = true
        orderExpired = false
        val info = onFetchWechatPayment()
        paymentInfo = info
        remainingSeconds = if (info.expiresAtMillis > System.currentTimeMillis()) {
            ((info.expiresAtMillis - System.currentTimeMillis()) / 1000L).toInt()
        } else {
            0
        }
        isLoading = false
    }

    // 每 3 秒自动轮询后端是否已检测到微信收款并自动发卡
    val activeOrderId = paymentInfo?.orderId
    LaunchedEffect(activeOrderId, orderExpired) {
        if (activeOrderId.isNullOrBlank() || orderExpired) return@LaunchedEffect
        while (true) {
            delay(3_000L)
            val poll = onPollPaymentOrder(activeOrderId)
            when (poll.status) {
                "paid" -> {
                    onAutoUnlocked(poll.issuedCode.orEmpty())
                    return@LaunchedEffect
                }
                "expired" -> {
                    orderExpired = true
                    remainingSeconds = 0
                    return@LaunchedEffect
                }
                "pending" -> {
                    remainingSeconds = poll.remainingSeconds
                }
            }
        }
    }

    Column(
        modifier = Modifier
            .fillMaxWidth()
            .verticalScroll(rememberScrollState())
            .navigationBarsPadding()
            .padding(horizontal = 20.dp)
            .padding(bottom = 24.dp),
        horizontalAlignment = Alignment.CenterHorizontally,
        verticalArrangement = Arrangement.spacedBy(12.dp)
    ) {
        Row(
            modifier = Modifier.fillMaxWidth(),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.SpaceBetween
        ) {
            IconButton(onClick = onBack) {
                Icon(Icons.AutoMirrored.Rounded.ArrowBack, contentDescription = "返回")
            }
            Text(
                text = "微信收款（自动发卡）",
                style = MaterialTheme.typography.titleLarge,
                fontWeight = FontWeight.Bold
            )
            IconButton(onClick = { refreshTrigger++ }, enabled = !isLoading) {
                Icon(Icons.Rounded.Refresh, contentDescription = "刷新收款码")
            }
        }

        val info = paymentInfo
        if (info?.payAmountYuan != null && !orderExpired) {
            Surface(
                shape = RoundedCornerShape(14.dp),
                color = WeChatGreen.copy(alpha = 0.12f),
                modifier = Modifier.fillMaxWidth()
            ) {
                Column(
                    modifier = Modifier.padding(horizontal = 14.dp, vertical = 10.dp),
                    horizontalAlignment = Alignment.CenterHorizontally,
                    verticalArrangement = Arrangement.spacedBy(4.dp)
                ) {
                    Text(
                        text = "请精确付款：¥${info.payAmountYuan}",
                        style = MaterialTheme.typography.titleLarge,
                        color = WeChatGreen,
                        fontWeight = FontWeight.Bold
                    )
                    val mins = remainingSeconds / 60
                    val secs = remainingSeconds % 60
                    Text(
                        text = "请勿修改金额，到账后自动发卡解锁 Pro（剩余 %02d:%02d）".format(mins, secs),
                        style = MaterialTheme.typography.labelMedium,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                        textAlign = TextAlign.Center
                    )
                }
            }
        } else if (orderExpired) {
            Surface(
                shape = RoundedCornerShape(14.dp),
                color = MaterialTheme.colorScheme.error.copy(alpha = 0.12f),
                modifier = Modifier.fillMaxWidth()
            ) {
                Column(
                    modifier = Modifier.padding(12.dp),
                    horizontalAlignment = Alignment.CenterHorizontally,
                    verticalArrangement = Arrangement.spacedBy(8.dp)
                ) {
                    Text(
                        text = "本次付款金额已超时失效，请重新获取后再付款",
                        style = MaterialTheme.typography.bodyMedium,
                        color = MaterialTheme.colorScheme.error,
                        textAlign = TextAlign.Center
                    )
                    OutlinedButton(onClick = { refreshTrigger++ }) {
                        Text("重新获取付款金额")
                    }
                }
            }
        }

        Surface(
            shape = RoundedCornerShape(20.dp),
            color = Color.White,
            tonalElevation = 2.dp,
            shadowElevation = 2.dp
        ) {
            Box(
                modifier = Modifier
                    .size(240.dp)
                    .padding(14.dp),
                contentAlignment = Alignment.Center
            ) {
                when {
                    isLoading -> {
                        Column(
                            horizontalAlignment = Alignment.CenterHorizontally,
                            verticalArrangement = Arrangement.spacedBy(10.dp)
                        ) {
                            CircularProgressIndicator(color = WeChatGreen)
                            Text(
                                text = "正在生成订单与收款码...",
                                style = MaterialTheme.typography.labelMedium,
                                color = Color(0xFF475569)
                            )
                        }
                    }

                    info?.qrBitmap != null -> {
                        Image(
                            bitmap = info.qrBitmap,
                            contentDescription = "微信收款二维码",
                            contentScale = ContentScale.Fit,
                            modifier = Modifier
                                .size(212.dp)
                                .clip(RoundedCornerShape(12.dp))
                        )
                    }

                    else -> {
                        Column(
                            horizontalAlignment = Alignment.CenterHorizontally,
                            verticalArrangement = Arrangement.spacedBy(10.dp)
                        ) {
                            Text(
                                text = info?.errorMessage ?: "收款码加载失败",
                                style = MaterialTheme.typography.bodyMedium,
                                color = Color(0xFF475569),
                                textAlign = TextAlign.Center
                            )
                            OutlinedButton(onClick = { refreshTrigger++ }) {
                                Text("点击重试")
                            }
                        }
                    }
                }
            }
        }

        if (info != null) {
            if (!orderExpired && info.orderId != null && info.qrBitmap != null) {
                Row(
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(8.dp)
                ) {
                    CircularProgressIndicator(
                        modifier = Modifier.size(14.dp),
                        strokeWidth = 2.dp,
                        color = WeChatGreen
                    )
                    Text(
                        text = "正在实时监听到账，付款后保持此页面几秒即可自动解锁",
                        style = MaterialTheme.typography.labelMedium,
                        color = WeChatGreen
                    )
                }
            }
            Text(
                text = info.noteText,
                style = MaterialTheme.typography.bodyMedium,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
                textAlign = TextAlign.Center
            )
            if (info.updatedAtMillis > 0L) {
                val timeText = remember(info.updatedAtMillis) {
                    Instant.ofEpochMilli(info.updatedAtMillis)
                        .atZone(ZoneId.systemDefault())
                        .format(DateTimeFormatter.ofPattern("MM-dd HH:mm"))
                }
                Text(
                    text = "收款码更新于 $timeText",
                    style = MaterialTheme.typography.labelMedium,
                    color = MaterialTheme.colorScheme.onSurfaceVariant.copy(alpha = 0.7f)
                )
            }
        }

        OutlinedButton(
            onClick = onBack,
            modifier = Modifier
                .fillMaxWidth()
                .height(46.dp),
            shape = RoundedCornerShape(14.dp)
        ) {
            Text("已有激活码？返回手动输入")
        }
    }
}
