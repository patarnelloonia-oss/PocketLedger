# PocketLedger 激活码校验后端（Cloudflare Workers + D1）

本目录是「轻记账」Pro 会员的免费轻量级激活码校验服务，运行在 **Cloudflare Workers + D1（免费额度：每日 10 万次请求 + 5GB SQLite 数据库）**，非常适合个人开发者配合 **爱发电 / 闲鱼 / 小红书 / 发卡网** 使用。

---

## 1. 免费部署步骤（约 5 分钟）

### 第 1 步：准备环境
本机安装 Node.js（18+），然后进入本目录安装 Wrangler：

```bash
cd license-server
npm install
npx wrangler login
```

### 第 2 步：创建 D1 数据库并初始化表结构

```bash
npx wrangler d1 create pocketledger_licenses
```

命令行会输出一段 `database_id`，把它复制替换到 [wrangler.toml](wrangler.toml) 中的 `REPLACE_WITH_YOUR_D1_DATABASE_ID`。

接着执行建表脚本：

```bash
npm run db:init:remote
```

### 第 3 步：设置管理员密钥与签名密钥

```bash
npx wrangler secret put ADMIN_SECRET
npx wrangler secret put SIGNING_SECRET
```
> 建议各输入一串 16 位以上的随机字符串（`ADMIN_SECRET` 用于调用批量生成激活码接口，妥善保管）。

### 第 4 步：发布上线

```bash
npm run deploy
```

部署成功后会获得一个地址，例如：`https://pocketledger-license.你的账号.workers.dev`（国内建议绑定一个自己的域名以保证稳定直连）。

### 第 5 步：把地址填回 Android 项目
打开 `app/src/main/java/com/example/pocketledger/data/pro/ProConfig.kt`，修改：

```kotlin
const val LICENSE_SERVER_BASE_URL = "https://pocketledger-license.你的账号.workers.dev"
```

提交推送后，GitHub Actions 会自动编译出接入了你后端的最新 APK。

---

## 2. 批量生成激活码（导入发卡网 / 爱发电）

部署完成后，用 PowerShell 或 `curl` 调用管理员接口一次生成 50 个激活码（默认每个激活码最多绑定 2 台设备，换机不丢权益）：

```powershell
$headers = @{
  "Authorization" = "Bearer 你设置的ADMIN_SECRET"
  "Content-Type"  = "application/json"
}
$body = '{"count": 50, "maxDevices": 2, "plan": "永久 Pro 会员", "note": "爱发电第一批"}'
$res = Invoke-RestMethod -Method Post -Uri "https://你的域名/api/admin/generate" -Headers $headers -Body $body
$res.plainText
```

输出的 `plainText` 是一行一个 `PL-XXXX-XXXX-XXXX` 格式的激活码，**直接整段复制到爱发电“自动发货卡密”或发卡网商品库存里即可自动售卖**。

## 3. 作废激活码（如遇到退款）

```powershell
$body = '{"code": "PL-XXXX-XXXX-XXXX"}'
Invoke-RestMethod -Method Post -Uri "https://你的域名/api/admin/revoke" -Headers $headers -Body $body
```
