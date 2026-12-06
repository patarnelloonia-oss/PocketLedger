package com.example.pocketledger.data.pro

object ProConfig {
    /**
     * 非会员每月免费记账次数上限
     */
    const val FREE_MONTHLY_TRANSACTION_LIMIT = 20

    /**
     * 你的 Cloudflare Workers 激活码校验服务地址（部署后替换成你自己的域名）
     * 例如：https://pocketledger-license.yourname.workers.dev
     */
    const val LICENSE_SERVER_BASE_URL = "https://pocketledger-license.example.workers.dev"

    /**
     * 展示在会员页的获取激活码引导文案（可改成你的爱发电/小红书/卡网说明）
     */
    const val PURCHASE_GUIDE_TEXT = "可通过爱发电、小红书或发卡网获取专属激活码，输入后即可永久解锁无限记账。"
}
