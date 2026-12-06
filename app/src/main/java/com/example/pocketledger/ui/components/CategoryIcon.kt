package com.example.pocketledger.ui.components

import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.AccountBalanceWallet
import androidx.compose.material.icons.rounded.CardGiftcard
import androidx.compose.material.icons.rounded.Devices
import androidx.compose.material.icons.rounded.DirectionsBus
import androidx.compose.material.icons.rounded.Flight
import androidx.compose.material.icons.rounded.Home
import androidx.compose.material.icons.rounded.LocalHospital
import androidx.compose.material.icons.rounded.MoreHoriz
import androidx.compose.material.icons.rounded.Payments
import androidx.compose.material.icons.rounded.Restaurant
import androidx.compose.material.icons.rounded.Savings
import androidx.compose.material.icons.rounded.School
import androidx.compose.material.icons.rounded.ShoppingBag
import androidx.compose.material.icons.rounded.ShoppingCart
import androidx.compose.material.icons.rounded.SportsEsports
import androidx.compose.material.icons.rounded.TrendingUp
import androidx.compose.material.icons.rounded.Work
import androidx.compose.material3.Icon
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp

object CategoryIcons {
    val allIconKeys: List<Pair<String, String>> = listOf(
        "food" to "餐饮",
        "transport" to "交通",
        "shopping" to "购物",
        "home" to "居住",
        "daily" to "日用",
        "entertainment" to "娱乐",
        "medical" to "医疗",
        "study" to "学习",
        "digital" to "数码",
        "travel" to "旅行",
        "gift" to "人情",
        "salary" to "工资",
        "bonus" to "奖金",
        "invest" to "理财",
        "parttime" to "兼职",
        "wallet" to "账户",
        "more" to "其他"
    )

    val presetColors: List<Long> = listOf(
        0xFFEF6C00, 0xFF0288D1, 0xFFD81B60, 0xFF5E35B1,
        0xFF00897B, 0xFF8E24AA, 0xFFE53935, 0xFF3949AB,
        0xFF0F766E, 0xFF2E7D32, 0xFF00ACC1, 0xFF546E7A
    )

    fun resolve(iconKey: String): ImageVector = when (iconKey) {
        "food" -> Icons.Rounded.Restaurant
        "transport" -> Icons.Rounded.DirectionsBus
        "shopping" -> Icons.Rounded.ShoppingBag
        "home" -> Icons.Rounded.Home
        "daily" -> Icons.Rounded.ShoppingCart
        "entertainment" -> Icons.Rounded.SportsEsports
        "medical" -> Icons.Rounded.LocalHospital
        "study" -> Icons.Rounded.School
        "digital" -> Icons.Rounded.Devices
        "travel" -> Icons.Rounded.Flight
        "gift" -> Icons.Rounded.CardGiftcard
        "salary" -> Icons.Rounded.Payments
        "bonus" -> Icons.Rounded.Savings
        "invest" -> Icons.Rounded.TrendingUp
        "parttime" -> Icons.Rounded.Work
        "wallet" -> Icons.Rounded.AccountBalanceWallet
        else -> Icons.Rounded.MoreHoriz
    }
}

@Composable
fun CategoryBadge(
    iconKey: String,
    colorHex: Long,
    modifier: Modifier = Modifier,
    size: Dp = 40.dp,
    selected: Boolean = false
) {
    val tintColor = Color(colorHex)
    val bgColor = if (selected) tintColor else tintColor.copy(alpha = 0.14f)
    val fgColor = if (selected) Color.White else tintColor

    Box(
        modifier = modifier
            .size(size)
            .clip(CircleShape)
            .background(bgColor),
        contentAlignment = Alignment.Center
    ) {
        Icon(
            imageVector = CategoryIcons.resolve(iconKey),
            contentDescription = null,
            tint = fgColor,
            modifier = Modifier.size(size * 0.52f)
        )
    }
}
