const ALPHABET = "23456789ABCDEFGHJKLMNPQRSTUVWXYZ";
const FREE_MONTHLY_LIMIT = 20;
const ORDER_TTL_MS = 5 * 60 * 1000; // 5 分钟支付有效期
const DEFAULT_BASE_PRICE_CENTS = 1990; // 默认 ¥19.90

const SETTING_WECHAT_QR_DATA = "wechat_qr_base64";
const SETTING_WECHAT_QR_MIME = "wechat_qr_mime";
const SETTING_WECHAT_QR_NOTE = "wechat_qr_note";
const SETTING_WECHAT_PRICE = "wechat_price_text";
const SETTING_WECHAT_BASE_PRICE_CENTS = "wechat_base_price_cents";

function jsonResponse(data, status = 200) {
  return new Response(JSON.stringify(data), {
    status,
    headers: {
      "Content-Type": "application/json; charset=UTF-8",
      "Cache-Control": "no-store",
      "Access-Control-Allow-Origin": "*",
      "Access-Control-Allow-Methods": "GET, POST, OPTIONS",
      "Access-Control-Allow-Headers": "Content-Type, Authorization",
    },
  });
}

function htmlResponse(html, status = 200) {
  return new Response(html, {
    status,
    headers: {
      "Content-Type": "text/html; charset=UTF-8",
      "Cache-Control": "no-store",
    },
  });
}

function generateRandomSegment(len) {
  const bytes = new Uint8Array(len);
  crypto.getRandomValues(bytes);
  let out = "";
  for (let i = 0; i < len; i++) {
    out += ALPHABET[bytes[i] % ALPHABET.length];
  }
  return out;
}

function generateLicenseCode(prefix = "PL") {
  return `${prefix}-${generateRandomSegment(4)}-${generateRandomSegment(4)}-${generateRandomSegment(4)}`;
}

function generateOrderId() {
  const ts = Date.now().toString(36).toUpperCase();
  return `ORD-${ts}-${generateRandomSegment(4)}`;
}

function formatCentsToYuan(cents) {
  return (Number(cents) / 100).toFixed(2);
}

function parseYuanToCents(raw) {
  if (raw === null || raw === undefined) return null;
  const str = String(raw).trim().replace(/[¥￥,\s]/g, "");
  const num = Number(str);
  if (!Number.isFinite(num) || num <= 0 || num > 100000) return null;
  return Math.round(num * 100);
}

/**
 * 从微信收款通知原文中提取金额（分），支持如：
 * - "微信支付收款19.89元"
 * - "微信收款助手: 收款到账19.90元"
 * - "到账¥19.89"
 */
function extractAmountCentsFromText(text) {
  if (!text || typeof text !== "string") return null;
  const patterns = [
    /(?:收款|到账|支付|付款)[^\d¥￥]{0,8}[¥￥]?\s*(\d+(?:\.\d{1,2})?)\s*元?/,
    /[¥￥]\s*(\d+(?:\.\d{1,2})?)/,
    /(\d+(?:\.\d{1,2})?)\s*元/,
  ];
  for (const re of patterns) {
    const m = text.match(re);
    if (m && m[1]) {
      const cents = parseYuanToCents(m[1]);
      if (cents) return cents;
    }
  }
  return null;
}

async function signPayload(secret, message) {
  const enc = new TextEncoder();
  const key = await crypto.subtle.importKey(
    "raw",
    enc.encode(secret || "default-dev-secret"),
    { name: "HMAC", hash: "SHA-256" },
    false,
    ["sign"]
  );
  const sigBuf = await crypto.subtle.sign("HMAC", key, enc.encode(message));
  return Array.from(new Uint8Array(sigBuf))
    .map((b) => b.toString(16).padStart(2, "0"))
    .join("");
}

function isAdminAuthorized(request, env, bodySecret = null, querySecret = null) {
  const expected = env.ADMIN_SECRET;
  if (!expected || expected.length < 8) return false;
  const auth = request.headers.get("Authorization") || "";
  if (auth === `Bearer ${expected}`) return true;
  if (bodySecret && String(bodySecret).trim() === expected) return true;
  if (querySecret && String(querySecret).trim() === expected) return true;
  return false;
}

function isValidYearMonth(ym) {
  return typeof ym === "string" && /^\d{4}-\d{2}$/.test(ym);
}

function base64ToUint8Array(base64) {
  const binary = atob(base64);
  const len = binary.length;
  const bytes = new Uint8Array(len);
  for (let i = 0; i < len; i++) {
    bytes[i] = binary.charCodeAt(i);
  }
  return bytes;
}

async function getSetting(env, key) {
  return env.DB.prepare("SELECT value, updated_at FROM app_settings WHERE key = ?")
    .bind(key)
    .first();
}

async function setSetting(env, key, value, now = Date.now()) {
  await env.DB.prepare(
    `INSERT INTO app_settings (key, value, updated_at)
     VALUES (?, ?, ?)
     ON CONFLICT(key) DO UPDATE SET value = excluded.value, updated_at = excluded.updated_at`
  )
    .bind(key, value, now)
    .run();
}

async function getBasePriceCents(env) {
  const row = await getSetting(env, SETTING_WECHAT_BASE_PRICE_CENTS);
  const val = Number(row?.value);
  return Number.isInteger(val) && val > 0 ? val : DEFAULT_BASE_PRICE_CENTS;
}

async function upsertAndResolveDevice(env, deviceId) {
  const now = Date.now();
  await env.DB.prepare(
    `INSERT INTO devices (device_id, is_pro, first_seen_at, last_seen_at)
     VALUES (?, 0, ?, ?)
     ON CONFLICT(device_id) DO UPDATE SET last_seen_at = excluded.last_seen_at`
  )
    .bind(deviceId, now, now)
    .run();

  const device = await env.DB.prepare(
    "SELECT device_id, is_pro, activated_code, plan FROM devices WHERE device_id = ?"
  )
    .bind(deviceId)
    .first();

  if (device?.is_pro && device?.activated_code) {
    const codeRow = await env.DB.prepare(
      "SELECT status, plan FROM license_codes WHERE code = ?"
    )
      .bind(device.activated_code)
      .first();
    if (!codeRow || codeRow.status === "revoked") {
      await env.DB.prepare(
        "UPDATE devices SET is_pro = 0, activated_code = NULL, plan = NULL WHERE device_id = ?"
      )
        .bind(deviceId)
        .run();
      return { isPro: false, activatedCode: null, plan: null };
    }
    return {
      isPro: true,
      activatedCode: device.activated_code,
      plan: codeRow.plan || device.plan || "永久 Pro 会员",
    };
  }

  return {
    isPro: Boolean(device?.is_pro),
    activatedCode: device?.activated_code || null,
    plan: device?.plan || null,
  };
}

/**
 * 标记订单已支付并自动生成一次性激活码、直接绑定解锁该设备 Pro
 */
async function fulfillPaymentOrder(env, order, sourceNote = "微信自动发卡") {
  const now = Date.now();
  const code = generateLicenseCode("PL");
  const plan = "永久 Pro 会员";

  const updateRes = await env.DB.prepare(
    "UPDATE payment_orders SET status = 'paid', issued_code = ?, paid_at = ? WHERE order_id = ? AND status = 'pending'"
  )
    .bind(code, now, order.order_id)
    .run();

  if (!updateRes.meta?.changes) {
    return null;
  }

  await env.DB.prepare(
    "INSERT INTO license_codes (code, plan, max_devices, bound_devices, status, note, created_at, activated_at) VALUES (?, ?, 1, ?, 'used', ?, ?, ?)"
  )
    .bind(
      code,
      plan,
      JSON.stringify([order.device_id]),
      `${sourceNote}:${order.order_id}`,
      now,
      now
    )
    .run();

  await env.DB.prepare(
    `INSERT INTO devices (device_id, is_pro, activated_code, plan, first_seen_at, last_seen_at)
     VALUES (?, 1, ?, ?, ?, ?)
     ON CONFLICT(device_id) DO UPDATE SET
       is_pro = 1,
       activated_code = excluded.activated_code,
       plan = excluded.plan,
       last_seen_at = excluded.last_seen_at`
  )
    .bind(order.device_id, code, plan, now, now)
    .run();

  return { orderId: order.order_id, deviceId: order.device_id, issuedCode: code, plan, paidAt: now };
}

function renderAdminHtml() {
  return `<!DOCTYPE html>
<html lang="zh-CN">
<head>
  <meta charset="UTF-8" />
  <meta name="viewport" content="width=device-width, initial-scale=1.0" />
  <title>轻记账 · 收款码与自动发卡后台</title>
  <style>
    :root { --primary: #0f766e; --bg: #f4f7f8; --card: #ffffff; --text: #0f172a; --muted: #64748b; --danger: #dc2626; --ok: #059669; }
    * { box-sizing: border-box; }
    body { margin: 0; font-family: -apple-system, BlinkMacSystemFont, "Segoe UI", Roboto, sans-serif; background: var(--bg); color: var(--text); padding: 20px; }
    .wrap { max-width: 820px; margin: 0 auto; display: grid; gap: 18px; }
    .card { background: var(--card); border-radius: 16px; padding: 20px; box-shadow: 0 2px 12px rgba(15,23,42,.06); }
    h1 { margin: 0 0 6px; font-size: 22px; }
    h2 { margin: 0 0 12px; font-size: 17px; }
    p.sub { margin: 0; color: var(--muted); font-size: 13px; }
    label { display: block; font-size: 13px; font-weight: 600; margin: 12px 0 6px; }
    input[type="text"], input[type="password"], input[type="number"], textarea {
      width: 100%; padding: 10px 12px; border: 1px solid #cbd5e1; border-radius: 10px; font-size: 14px;
    }
    .row { display: flex; gap: 10px; align-items: center; flex-wrap: wrap; }
    button {
      background: var(--primary); color: #fff; border: 0; border-radius: 10px;
      padding: 9px 15px; font-size: 13px; font-weight: 600; cursor: pointer;
    }
    button:disabled { opacity: .55; cursor: not-allowed; }
    button.secondary { background: #e2e8f0; color: #0f172a; }
    button.small { padding: 5px 10px; font-size: 12px; }
    .badge { display: inline-block; padding: 3px 9px; border-radius: 999px; font-size: 12px; font-weight: 600; }
    .badge.ok { background: #d1fae5; color: #065f46; }
    .badge.warn { background: #fef3c7; color: #92400e; }
    .badge.err { background: #fee2e2; color: #991b1b; }
    .preview-box { margin-top: 12px; text-align: center; padding: 16px; border: 1px dashed #cbd5e1; border-radius: 12px; background: #f8fafc; }
    .preview-box img { max-width: 220px; max-height: 220px; border-radius: 10px; border: 1px solid #e2e8f0; }
    .msg { margin-top: 10px; font-size: 13px; font-weight: 500; }
    .msg.ok { color: var(--ok); }
    .msg.err { color: var(--danger); }
    textarea.codes { font-family: ui-monospace, SFMono-Regular, Menlo, monospace; min-height: 100px; margin-top: 10px; }
    table { width: 100%; border-collapse: collapse; font-size: 13px; margin-top: 10px; }
    th, td { text-align: left; padding: 8px 6px; border-bottom: 1px solid #e2e8f0; }
    th { color: var(--muted); font-weight: 600; }
    code { background: #f1f5f9; padding: 2px 6px; border-radius: 6px; font-size: 12px; word-break: break-all; }
  </style>
</head>
<body>
  <div class="wrap">
    <div class="card">
      <h1>轻记账 · 收款码与自动发卡后台</h1>
      <p class="sub">管理 24 小时微信收款码、基础售价、自动发卡 Webhook 以及待支付订单。</p>
      <label for="secret">管理员密钥（ADMIN_SECRET）</label>
      <div class="row">
        <input id="secret" type="password" placeholder="粘贴 .admin-secret.txt 中的密钥" style="flex:1" />
        <button onclick="saveSecret()">保存并刷新订单</button>
      </div>
      <div id="secretMsg" class="msg"></div>
    </div>

    <div class="card">
      <div class="row" style="justify-content:space-between">
        <h2>微信收款码与定价（每 24 小时更新）</h2>
        <span id="qrStatusBadge" class="badge warn">加载中...</span>
      </div>
      <div class="preview-box" id="qrPreview">暂无已上传的收款码</div>

      <label for="qrFile">选择新收款码图片（PNG / JPG，自动压缩上传）</label>
      <input id="qrFile" type="file" accept="image/*" />

      <div class="row">
        <div style="flex:1;min-width:140px">
          <label for="basePriceYuan">自动发卡基础价格（元）</label>
          <input id="basePriceYuan" type="number" step="0.01" min="0.01" placeholder="19.90" />
        </div>
        <div style="flex:2;min-width:220px">
          <label for="priceText">App 顶部价格标题</label>
          <input id="priceText" type="text" placeholder="例如：¥19.90 永久买断无限记账" />
        </div>
      </div>

      <label for="noteText">付款提示说明（显示在二维码下方）</label>
      <input id="noteText" type="text" placeholder="例如：请严格按上方精确金额付款，到账后约 3 秒自动解锁 Pro" />

      <div class="row" style="margin-top:14px">
        <button id="uploadBtn" onclick="uploadQr()">保存配置并上传收款码</button>
        <button class="secondary" onclick="loadCurrentQr()">刷新预览</button>
      </div>
      <div id="qrMsg" class="msg"></div>
    </div>

    <div class="card">
      <div class="row" style="justify-content:space-between">
        <h2>自动发卡订单（实时检测 & 手动补单兜底）</h2>
        <button class="secondary small" onclick="loadOrders()">刷新订单</button>
      </div>
      <p class="sub">当手机监听工具推送微信收款通知到 <code>POST https://api.qingjizhang.cc.cd/api/webhook/payment</code> 后，系统会自动匹配金额并发卡解锁。</p>

      <div class="row" style="margin-top:12px">
        <input id="simAmount" type="text" placeholder="测试用：输入收款金额如 19.90 模拟到账" style="flex:1" />
        <button class="secondary" onclick="simulateWebhook()">模拟收到微信收款</button>
      </div>
      <div id="orderMsg" class="msg"></div>
      <div style="overflow-x:auto">
        <table>
          <thead>
            <tr>
              <th>精确金额</th>
              <th>状态</th>
              <th>设备号</th>
              <th>自动发放的激活码</th>
              <th>操作</th>
            </tr>
          </thead>
          <tbody id="ordersBody">
            <tr><td colspan="5" style="color:#64748b">填写管理员密钥后点击「保存并刷新订单」查看</td></tr>
          </tbody>
        </table>
      </div>
    </div>

    <div class="card">
      <h2>手动批量生成激活码</h2>
      <div class="row">
        <div style="flex:1;min-width:120px">
          <label for="genCount">生成数量</label>
          <input id="genCount" type="number" min="1" max="200" value="10" />
        </div>
        <div style="flex:2;min-width:200px">
          <label for="genNote">批次备注</label>
          <input id="genNote" type="text" placeholder="例如：人工发货" />
        </div>
      </div>
      <div class="row" style="margin-top:12px">
        <button onclick="generateCodes()">生成一次性激活码</button>
      </div>
      <textarea id="codesOut" class="codes" readonly placeholder="生成的激活码会显示在这里，每行一个..."></textarea>
      <div id="genMsg" class="msg"></div>
    </div>
  </div>

<script>
const secretInput = document.getElementById("secret");
secretInput.value = localStorage.getItem("pl_admin_secret") || "";

function saveSecret() {
  localStorage.setItem("pl_admin_secret", secretInput.value.trim());
  const el = document.getElementById("secretMsg");
  el.className = "msg ok";
  el.textContent = "密钥已保存在当前浏览器本地。";
  loadOrders();
}

function getAuthHeaders() {
  const s = secretInput.value.trim();
  return { "Authorization": "Bearer " + s, "Content-Type": "application/json" };
}

async function loadCurrentQr() {
  const badge = document.getElementById("qrStatusBadge");
  const box = document.getElementById("qrPreview");
  try {
    const res = await fetch("/api/payment/config?t=" + Date.now());
    const data = await res.json();
    document.getElementById("basePriceYuan").value = data.basePriceYuan || "19.90";
    document.getElementById("priceText").value = data.priceText || "¥19.90 永久买断无限记账";
    document.getElementById("noteText").value = data.noteText || "请严格按上方精确金额付款，到账后自动解锁 Pro 会员";

    if (!data.hasWechatQr) {
      badge.className = "badge warn";
      badge.textContent = "未上传收款码";
      box.innerHTML = "尚未上传微信收款码，请在下方选择图片上传";
      return;
    }

    const updatedAt = Number(data.updatedAt || 0);
    const hoursAgo = (Date.now() - updatedAt) / 3600000;
    const remainHours = Math.max(0, 24 - hoursAgo);
    const timeStr = new Date(updatedAt).toLocaleString("zh-CN");

    if (hoursAgo >= 24) {
      badge.className = "badge err";
      badge.textContent = "已超过 24 小时，请立即替换！";
    } else if (remainHours <= 3) {
      badge.className = "badge warn";
      badge.textContent = "即将过期（剩余约 " + remainHours.toFixed(1) + " 小时）";
    } else {
      badge.className = "badge ok";
      badge.textContent = "有效中（剩余约 " + remainHours.toFixed(1) + " 小时）";
    }

    box.innerHTML = '<img src="/api/payment/wechat-qr?t=' + Date.now() + '" alt="微信收款码" />' +
      '<div style="margin-top:8px;font-size:12px;color:#64748b">上次更新：' + timeStr + '</div>';
  } catch (e) {
    badge.className = "badge err";
    badge.textContent = "加载失败";
  }
}

function compressImageToBase64(file) {
  return new Promise((resolve, reject) => {
    const reader = new FileReader();
    reader.onload = () => {
      const img = new Image();
      img.onload = () => {
        const maxSide = 720;
        let w = img.width, h = img.height;
        if (w > maxSide || h > maxSide) {
          if (w >= h) { h = Math.round(h * maxSide / w); w = maxSide; }
          else { w = Math.round(w * maxSide / h); h = maxSide; }
        }
        const canvas = document.createElement("canvas");
        canvas.width = w; canvas.height = h;
        const ctx = canvas.getContext("2d");
        ctx.fillStyle = "#ffffff";
        ctx.fillRect(0, 0, w, h);
        ctx.drawImage(img, 0, 0, w, h);
        const dataUrl = canvas.toDataURL("image/jpeg", 0.88);
        resolve({ mime: "image/jpeg", base64: dataUrl.split(",")[1] });
      };
      img.onerror = () => reject(new Error("图片解析失败"));
      img.src = reader.result;
    };
    reader.onerror = () => reject(new Error("文件读取失败"));
    reader.readAsDataURL(file);
  });
}

async function uploadQr() {
  const msg = document.getElementById("qrMsg");
  const btn = document.getElementById("uploadBtn");
  const file = document.getElementById("qrFile").files[0];
  const basePriceYuan = document.getElementById("basePriceYuan").value.trim();
  const priceText = document.getElementById("priceText").value.trim();
  const noteText = document.getElementById("noteText").value.trim();

  if (!secretInput.value.trim()) {
    msg.className = "msg err";
    msg.textContent = "请先在上方填写管理员密钥（ADMIN_SECRET）";
    return;
  }

  btn.disabled = true;
  msg.className = "msg";
  msg.textContent = "正在保存...";

  try {
    let payload = { basePriceYuan, priceText, noteText };
    if (file) {
      const compressed = await compressImageToBase64(file);
      payload.imageBase64 = compressed.base64;
      payload.mimeType = compressed.mime;
    }

    const res = await fetch("/api/admin/payment/wechat-qr", {
      method: "POST",
      headers: getAuthHeaders(),
      body: JSON.stringify(payload),
    });
    const data = await res.json();
    if (!res.ok || !data.ok) throw new Error(data.error || ("保存失败: " + res.status));
    msg.className = "msg ok";
    msg.textContent = "更新成功！App 端已立即同步最新价格与微信收款码。";
    document.getElementById("qrFile").value = "";
    await loadCurrentQr();
  } catch (e) {
    msg.className = "msg err";
    msg.textContent = e.message;
  } finally {
    btn.disabled = false;
  }
}

async function loadOrders() {
  const tbody = document.getElementById("ordersBody");
  if (!secretInput.value.trim()) return;
  try {
    const res = await fetch("/api/admin/orders", { headers: getAuthHeaders() });
    const data = await res.json();
    if (!res.ok || !data.ok) {
      tbody.innerHTML = '<tr><td colspan="5" style="color:#dc2626">' + (data.error || "加载失败") + '</td></tr>';
      return;
    }
    if (!data.items || data.items.length === 0) {
      tbody.innerHTML = '<tr><td colspan="5" style="color:#64748b">暂无订单记录</td></tr>';
      return;
    }
    tbody.innerHTML = data.items.map(o => {
      const badgeClass = o.status === "paid" ? "ok" : (o.status === "pending" ? "warn" : "err");
      const statusLabel = o.status === "paid" ? "已自动发卡" : (o.status === "pending" ? "待付款" : "已过期");
      const actionBtn = o.status === "pending"
        ? '<button class="small" onclick="confirmOrder(\\'' + o.order_id + '\\')">手动确认发卡</button>'
        : '-';
      return '<tr>' +
        '<td><strong>¥' + (o.pay_amount_cents / 100).toFixed(2) + '</strong></td>' +
        '<td><span class="badge ' + badgeClass + '">' + statusLabel + '</span></td>' +
        '<td><code>' + o.device_id.slice(0, 14) + '...</code></td>' +
        '<td>' + (o.issued_code ? '<code>' + o.issued_code + '</code>' : '-') + '</td>' +
        '<td>' + actionBtn + '</td>' +
      '</tr>';
    }).join("");
  } catch (e) {
    tbody.innerHTML = '<tr><td colspan="5" style="color:#dc2626">请求失败</td></tr>';
  }
}

async function confirmOrder(orderId) {
  const msg = document.getElementById("orderMsg");
  try {
    const res = await fetch("/api/admin/orders/confirm", {
      method: "POST",
      headers: getAuthHeaders(),
      body: JSON.stringify({ orderId }),
    });
    const data = await res.json();
    if (!res.ok || !data.ok) throw new Error(data.error || "补单失败");
    msg.className = "msg ok";
    msg.textContent = "已手动确认并自动发卡：" + data.issuedCode + "（用户 App 将在 3 秒内自动解锁）";
    await loadOrders();
  } catch (e) {
    msg.className = "msg err";
    msg.textContent = e.message;
  }
}

async function simulateWebhook() {
  const msg = document.getElementById("orderMsg");
  const amount = document.getElementById("simAmount").value.trim();
  if (!secretInput.value.trim() || !amount) {
    msg.className = "msg err";
    msg.textContent = "请先填写管理员密钥和要模拟的收款金额";
    return;
  }
  try {
    const res = await fetch("/api/webhook/payment", {
      method: "POST",
      headers: getAuthHeaders(),
      body: JSON.stringify({ amount }),
    });
    const data = await res.json();
    if (!res.ok || !data.ok) throw new Error(data.error || "模拟失败");
    msg.className = data.matched ? "msg ok" : "msg err";
    msg.textContent = data.matched
      ? "匹配成功！已自动发卡 " + data.issuedCode + "，用户手机将立即解锁 Pro。"
      : (data.message || "未匹配到对应金额的待支付订单");
    await loadOrders();
  } catch (e) {
    msg.className = "msg err";
    msg.textContent = e.message;
  }
}

async function generateCodes() {
  const msg = document.getElementById("genMsg");
  const out = document.getElementById("codesOut");
  if (!secretInput.value.trim()) {
    msg.className = "msg err";
    msg.textContent = "请先填写管理员密钥";
    return;
  }
  msg.className = "msg";
  msg.textContent = "正在生成...";
  try {
    const count = Number(document.getElementById("genCount").value || 10);
    const note = document.getElementById("genNote").value.trim();
    const res = await fetch("/api/admin/generate", {
      method: "POST",
      headers: getAuthHeaders(),
      body: JSON.stringify({ count, note }),
    });
    const data = await res.json();
    if (!res.ok || !data.ok) throw new Error(data.error || "生成失败");
    out.value = data.plainText;
    msg.className = "msg ok";
    msg.textContent = "成功生成 " + data.count + " 个一次性激活码！";
  } catch (e) {
    msg.className = "msg err";
    msg.textContent = e.message;
  }
}

loadCurrentQr();
if (secretInput.value.trim()) loadOrders();
</script>
</body>
</html>`;
}

export default {
  async fetch(request, env) {
    if (request.method === "OPTIONS") {
      return jsonResponse({ ok: true }, 204);
    }

    const url = new URL(request.url);
    const path = url.pathname;

    try {
      // 0. 网页管理后台：GET /admin
      if (request.method === "GET" && (path === "/admin" || path === "/admin/")) {
        return htmlResponse(renderAdminHtml());
      }

      // 1. 健康检查
      if (request.method === "GET" && path === "/health") {
        return jsonResponse({ ok: true, service: "pocketledger-license" });
      }

      // 2. 获取收款方式配置：GET /api/payment/config
      if (request.method === "GET" && path === "/api/payment/config") {
        const qrRow = await getSetting(env, SETTING_WECHAT_QR_DATA);
        const noteRow = await getSetting(env, SETTING_WECHAT_QR_NOTE);
        const priceRow = await getSetting(env, SETTING_WECHAT_PRICE);
        const basePriceCents = await getBasePriceCents(env);
        const hasWechatQr = Boolean(qrRow?.value);
        const updatedAt = qrRow?.updated_at ? Number(qrRow.updated_at) : 0;

        return jsonResponse({
          ok: true,
          hasWechatQr,
          wechatQrUrl: hasWechatQr ? `${url.origin}/api/payment/wechat-qr?v=${updatedAt}` : null,
          updatedAt,
          basePriceCents,
          basePriceYuan: formatCentsToYuan(basePriceCents),
          priceText: priceRow?.value || `¥${formatCentsToYuan(basePriceCents)} 永久买断无限记账`,
          noteText: noteRow?.value || "请严格按上方精确金额付款，到账后自动解锁 Pro 会员",
        });
      }

      // 3. 获取最新微信收款码图片流：GET /api/payment/wechat-qr
      if (request.method === "GET" && path === "/api/payment/wechat-qr") {
        const qrRow = await getSetting(env, SETTING_WECHAT_QR_DATA);
        const mimeRow = await getSetting(env, SETTING_WECHAT_QR_MIME);
        if (!qrRow?.value) {
          return jsonResponse({ ok: false, error: "管理员尚未上传微信收款码" }, 404);
        }
        const bytes = base64ToUint8Array(qrRow.value);
        return new Response(bytes, {
          status: 200,
          headers: {
            "Content-Type": mimeRow?.value || "image/jpeg",
            "Cache-Control": "no-store, no-cache, must-revalidate",
            "Access-Control-Allow-Origin": "*",
          },
        });
      }

      // 4. 创建唯一金额待支付订单（防撞单）：POST /api/payment/order/create
      if (request.method === "POST" && path === "/api/payment/order/create") {
        const body = await request.json().catch(() => null);
        const deviceId = (body?.deviceId || "").trim();
        if (!deviceId || deviceId.length < 8) {
          return jsonResponse({ ok: false, error: "无效的设备号" }, 400);
        }

        const now = Date.now();
        // 先清理过期订单
        await env.DB.prepare(
          "UPDATE payment_orders SET status = 'expired' WHERE status = 'pending' AND expires_at <= ?"
        )
          .bind(now)
          .run();

        // 若该设备已有未过期订单且剩超过 30 秒，直接复用
        const existing = await env.DB.prepare(
          "SELECT order_id, pay_amount_cents, expires_at FROM payment_orders WHERE device_id = ? AND status = 'pending' AND expires_at > ? ORDER BY created_at DESC LIMIT 1"
        )
          .bind(deviceId, now + 30_000)
          .first();

        if (existing) {
          return jsonResponse({
            ok: true,
            orderId: existing.order_id,
            payAmountCents: existing.pay_amount_cents,
            payAmountYuan: formatCentsToYuan(existing.pay_amount_cents),
            expiresAt: existing.expires_at,
            serverNow: now,
          });
        }

        const basePriceCents = await getBasePriceCents(env);
        const { results: activeRows } = await env.DB.prepare(
          "SELECT pay_amount_cents FROM payment_orders WHERE status = 'pending' AND expires_at > ?"
        )
          .bind(now)
          .all();

        const occupied = new Set((activeRows || []).map((r) => Number(r.pay_amount_cents)));
        const offsets = [0, -1, -2, -3, -4, -5, 1, 2, 3, 4, 5, -6, -7, -8, -9, -10, 6, 7, 8, 9, 10];
        let chosenCents = null;
        for (const diff of offsets) {
          const candidate = basePriceCents + diff;
          if (candidate >= 1 && !occupied.has(candidate)) {
            chosenCents = candidate;
            break;
          }
        }
        if (chosenCents === null) {
          return jsonResponse({ ok: false, error: "当前付款人数较多，请 1 分钟后重试" }, 503);
        }

        const orderId = generateOrderId();
        const expiresAt = now + ORDER_TTL_MS;
        await env.DB.prepare(
          `INSERT INTO payment_orders (order_id, device_id, base_amount_cents, pay_amount_cents, status, created_at, expires_at)
           VALUES (?, ?, ?, ?, 'pending', ?, ?)`
        )
          .bind(orderId, deviceId, basePriceCents, chosenCents, now, expiresAt)
          .run();

        return jsonResponse({
          ok: true,
          orderId,
          payAmountCents: chosenCents,
          payAmountYuan: formatCentsToYuan(chosenCents),
          expiresAt,
          serverNow: now,
        });
      }

      // 5. 查询订单支付状态（App 轮询）：GET /api/payment/order/status
      if (request.method === "GET" && path === "/api/payment/order/status") {
        const orderId = (url.searchParams.get("orderId") || "").trim();
        const deviceId = (url.searchParams.get("deviceId") || "").trim();
        if (!orderId || !deviceId) {
          return jsonResponse({ ok: false, error: "参数缺失" }, 400);
        }

        const order = await env.DB.prepare(
          "SELECT order_id, device_id, pay_amount_cents, status, issued_code, expires_at, paid_at FROM payment_orders WHERE order_id = ? AND device_id = ?"
        )
          .bind(orderId, deviceId)
          .first();

        if (!order) {
          return jsonResponse({ ok: false, error: "订单不存在" }, 404);
        }

        const now = Date.now();
        let status = order.status;
        if (status === "pending" && order.expires_at <= now) {
          status = "expired";
          await env.DB.prepare("UPDATE payment_orders SET status = 'expired' WHERE order_id = ?")
            .bind(orderId)
            .run();
        }

        return jsonResponse({
          ok: true,
          orderId: order.order_id,
          status,
          payAmountCents: order.pay_amount_cents,
          payAmountYuan: formatCentsToYuan(order.pay_amount_cents),
          issuedCode: order.issued_code || null,
          plan: status === "paid" ? "永久 Pro 会员" : null,
          paidAt: order.paid_at || null,
          remainingSeconds: status === "pending" ? Math.max(0, Math.floor((order.expires_at - now) / 1000)) : 0,
        });
      }

      // 6. 微信收款通知监听 Webhook（匹配金额 → 自动发卡解锁）：POST /api/webhook/payment
      if (request.method === "POST" && path === "/api/webhook/payment") {
        const body = await request.json().catch(() => ({}));
        const querySecret = url.searchParams.get("secret");
        if (!isAdminAuthorized(request, env, body?.secret, querySecret)) {
          return jsonResponse({ ok: false, error: "密钥校验失败" }, 401);
        }

        let amountCents = parseYuanToCents(body?.amount);
        if (!amountCents) {
          const combinedText = [body?.title, body?.text, body?.content, body?.msg]
            .filter(Boolean)
            .join(" ");
          amountCents = extractAmountCentsFromText(combinedText);
        }

        if (!amountCents) {
          return jsonResponse(
            { ok: false, error: "未能从请求中解析到有效收款金额，请传 amount 或包含金额的微信通知文本" },
            400
          );
        }

        const now = Date.now();
        await env.DB.prepare(
          "UPDATE payment_orders SET status = 'expired' WHERE status = 'pending' AND expires_at <= ?"
        )
          .bind(now)
          .run();

        const order = await env.DB.prepare(
          "SELECT order_id, device_id, pay_amount_cents FROM payment_orders WHERE status = 'pending' AND pay_amount_cents = ? AND expires_at > ? ORDER BY created_at DESC LIMIT 1"
        )
          .bind(amountCents, now)
          .first();

        if (!order) {
          return jsonResponse({
            ok: true,
            matched: false,
            amountYuan: formatCentsToYuan(amountCents),
            message: `收到 ¥${formatCentsToYuan(amountCents)}，但未找到对应的待支付订单`,
          });
        }

        const fulfilled = await fulfillPaymentOrder(env, order, "微信监听自动发卡");
        if (!fulfilled) {
          return jsonResponse({ ok: true, matched: false, message: "订单已被处理" });
        }

        return jsonResponse({
          ok: true,
          matched: true,
          amountYuan: formatCentsToYuan(amountCents),
          ...fulfilled,
        });
      }

      // 7. 管理员上传/替换微信收款码与基础定价：POST /api/admin/payment/wechat-qr
      if (request.method === "POST" && path === "/api/admin/payment/wechat-qr") {
        if (!isAdminAuthorized(request, env)) {
          return jsonResponse({ ok: false, error: "管理员密钥不正确" }, 401);
        }

        const body = await request.json().catch(() => null);
        const imageBase64 = (body?.imageBase64 || "").trim();
        const mimeType = (body?.mimeType || "image/jpeg").trim();
        const priceText = (body?.priceText || "").trim();
        const noteText = (body?.noteText || "").trim();
        const basePriceCents = parseYuanToCents(body?.basePriceYuan);
        const now = Date.now();

        if (imageBase64) {
          if (imageBase64.length > 900_000) {
            return jsonResponse({ ok: false, error: "图片过大，请上传小于 600KB 的收款码" }, 400);
          }
          await setSetting(env, SETTING_WECHAT_QR_DATA, imageBase64, now);
          await setSetting(env, SETTING_WECHAT_QR_MIME, mimeType, now);
        }
        if (basePriceCents) {
          await setSetting(env, SETTING_WECHAT_BASE_PRICE_CENTS, String(basePriceCents), now);
        }
        if (priceText) {
          await setSetting(env, SETTING_WECHAT_PRICE, priceText.slice(0, 80), now);
        }
        if (noteText) {
          await setSetting(env, SETTING_WECHAT_QR_NOTE, noteText.slice(0, 200), now);
        }

        return jsonResponse({ ok: true, updatedAt: now });
      }

      // 8. 管理员查看最近订单：GET /api/admin/orders
      if (request.method === "GET" && path === "/api/admin/orders") {
        if (!isAdminAuthorized(request, env)) {
          return jsonResponse({ ok: false, error: "Unauthorized" }, 401);
        }
        const now = Date.now();
        await env.DB.prepare(
          "UPDATE payment_orders SET status = 'expired' WHERE status = 'pending' AND expires_at <= ?"
        )
          .bind(now)
          .run();

        const { results } = await env.DB.prepare(
          "SELECT order_id, device_id, pay_amount_cents, status, issued_code, created_at, expires_at, paid_at FROM payment_orders ORDER BY created_at DESC LIMIT 30"
        ).all();

        return jsonResponse({ ok: true, items: results || [] });
      }

      // 9. 管理员手动确认订单并发卡（漏监听兜底）：POST /api/admin/orders/confirm
      if (request.method === "POST" && path === "/api/admin/orders/confirm") {
        if (!isAdminAuthorized(request, env)) {
          return jsonResponse({ ok: false, error: "Unauthorized" }, 401);
        }
        const body = await request.json().catch(() => null);
        const orderId = (body?.orderId || "").trim();
        if (!orderId) {
          return jsonResponse({ ok: false, error: "缺少 orderId" }, 400);
        }
        const order = await env.DB.prepare(
          "SELECT order_id, device_id, pay_amount_cents, status FROM payment_orders WHERE order_id = ?"
        )
          .bind(orderId)
          .first();
        if (!order) {
          return jsonResponse({ ok: false, error: "订单不存在" }, 404);
        }
        if (order.status !== "pending") {
          return jsonResponse({ ok: false, error: "该订单不是待支付状态" }, 409);
        }
        const fulfilled = await fulfillPaymentOrder(env, order, "管理员手动补单");
        return jsonResponse({ ok: true, ...fulfilled });
      }

      // 10. 启动联网校验设备序列号与当月云端额度：POST /api/device/check
      if (request.method === "POST" && path === "/api/device/check") {
        const body = await request.json().catch(() => null);
        const deviceId = (body?.deviceId || "").trim();
        const yearMonth = (body?.yearMonth || "").trim();

        if (!deviceId || deviceId.length < 8) {
          return jsonResponse({ ok: false, error: "无效的设备标识" }, 400);
        }
        if (!isValidYearMonth(yearMonth)) {
          return jsonResponse({ ok: false, error: "无效的月份格式" }, 400);
        }

        const deviceStatus = await upsertAndResolveDevice(env, deviceId);
        const usageRow = await env.DB.prepare(
          "SELECT used_count FROM device_usage WHERE device_id = ? AND year_month = ?"
        )
          .bind(deviceId, yearMonth)
          .first();

        return jsonResponse({
          ok: true,
          deviceId,
          isPro: deviceStatus.isPro,
          activatedCode: deviceStatus.activatedCode,
          plan: deviceStatus.plan,
          yearMonth,
          cloudUsedCount: Number(usageRow?.used_count || 0),
          freeMonthlyLimit: FREE_MONTHLY_LIMIT,
        });
      }

      // 11. 记账扣减云端月度额度：POST /api/device/consume
      if (request.method === "POST" && path === "/api/device/consume") {
        const body = await request.json().catch(() => null);
        const deviceId = (body?.deviceId || "").trim();
        const yearMonth = (body?.yearMonth || "").trim();

        if (!deviceId || deviceId.length < 8 || !isValidYearMonth(yearMonth)) {
          return jsonResponse({ ok: false, error: "参数无效" }, 400);
        }

        const deviceStatus = await upsertAndResolveDevice(env, deviceId);
        if (deviceStatus.isPro) {
          return jsonResponse({
            ok: true,
            allowed: true,
            isPro: true,
            cloudUsedCount: 0,
            freeMonthlyLimit: FREE_MONTHLY_LIMIT,
          });
        }

        const now = Date.now();
        await env.DB.prepare(
          `INSERT OR IGNORE INTO device_usage (device_id, year_month, used_count, updated_at)
           VALUES (?, ?, 0, ?)`
        )
          .bind(deviceId, yearMonth, now)
          .run();

        const incRes = await env.DB.prepare(
          `UPDATE device_usage
           SET used_count = used_count + 1, updated_at = ?
           WHERE device_id = ? AND year_month = ? AND used_count < ?`
        )
          .bind(now, deviceId, yearMonth, FREE_MONTHLY_LIMIT)
          .run();

        const usageRow = await env.DB.prepare(
          "SELECT used_count FROM device_usage WHERE device_id = ? AND year_month = ?"
        )
          .bind(deviceId, yearMonth)
          .first();
        const currentCount = Number(usageRow?.used_count || 0);

        if (!incRes.meta?.changes) {
          return jsonResponse(
            {
              ok: false,
              allowed: false,
              isPro: false,
              cloudUsedCount: currentCount,
              freeMonthlyLimit: FREE_MONTHLY_LIMIT,
              error: `该设备 ${yearMonth} 月免费记账额度（${FREE_MONTHLY_LIMIT} 笔）已用完，请激活 Pro 会员`,
            },
            403
          );
        }

        return jsonResponse({
          ok: true,
          allowed: true,
          isPro: false,
          cloudUsedCount: currentCount,
          freeMonthlyLimit: FREE_MONTHLY_LIMIT,
        });
      }

      // 12. 客户端激活接口：POST /api/activate
      if (request.method === "POST" && path === "/api/activate") {
        const body = await request.json().catch(() => null);
        const code = (body?.code || "").trim().toUpperCase();
        const deviceId = (body?.deviceId || "").trim();

        if (!code || !deviceId) {
          return jsonResponse({ ok: false, error: "激活码和设备标识不能为空" }, 400);
        }

        const row = await env.DB.prepare(
          "SELECT code, plan, max_devices, bound_devices, status, activated_at FROM license_codes WHERE code = ?"
        )
          .bind(code)
          .first();

        if (!row) {
          return jsonResponse({ ok: false, error: "激活码不存在，请核对后重试" }, 404);
        }
        if (row.status === "revoked") {
          return jsonResponse({ ok: false, error: "该激活码已被停用或退款作废" }, 403);
        }
        if (row.status === "used" || row.activated_at != null) {
          return jsonResponse(
            { ok: false, error: "该激活码已被使用，每个激活码仅限激活一次" },
            409
          );
        }

        const now = Date.now();
        const devices = [deviceId];
        const updateRes = await env.DB.prepare(
          "UPDATE license_codes SET status = 'used', bound_devices = ?, activated_at = ? WHERE code = ? AND status = 'active' AND activated_at IS NULL"
        )
          .bind(JSON.stringify(devices), now, code)
          .run();

        if (!updateRes.meta?.changes) {
          return jsonResponse(
            { ok: false, error: "该激活码已被使用，每个激活码仅限激活一次" },
            409
          );
        }

        await env.DB.prepare(
          `INSERT INTO devices (device_id, is_pro, activated_code, plan, first_seen_at, last_seen_at)
           VALUES (?, 1, ?, ?, ?, ?)
           ON CONFLICT(device_id) DO UPDATE SET
             is_pro = 1,
             activated_code = excluded.activated_code,
             plan = excluded.plan,
             last_seen_at = excluded.last_seen_at`
        )
          .bind(deviceId, code, row.plan, now, now)
          .run();

        const signature = await signPayload(
          env.SIGNING_SECRET,
          `${code}|${deviceId}|${row.plan}|${now}`
        );

        return jsonResponse({
          ok: true,
          code,
          plan: row.plan,
          activatedAt: now,
          signature,
        });
      }

      // 13. 客户端复验接口：POST /api/verify
      if (request.method === "POST" && path === "/api/verify") {
        const body = await request.json().catch(() => null);
        const code = (body?.code || "").trim().toUpperCase();
        const deviceId = (body?.deviceId || "").trim();

        if (!code || !deviceId) {
          return jsonResponse({ ok: false, error: "参数缺失" }, 400);
        }

        const row = await env.DB.prepare(
          "SELECT code, plan, bound_devices, status FROM license_codes WHERE code = ?"
        )
          .bind(code)
          .first();

        if (!row || row.status === "revoked") {
          return jsonResponse({ ok: false, valid: false }, 200);
        }

        const devices = JSON.parse(row.bound_devices || "[]");
        const valid = Array.isArray(devices) && devices.includes(deviceId);
        return jsonResponse({ ok: true, valid, plan: row.plan });
      }

      // 14. 管理员批量生成激活码：POST /api/admin/generate
      if (request.method === "POST" && path === "/api/admin/generate") {
        if (!isAdminAuthorized(request, env)) {
          return jsonResponse({ ok: false, error: "Unauthorized" }, 401);
        }

        const body = await request.json().catch(() => ({}));
        const count = Math.min(Math.max(Number(body?.count || 10), 1), 500);
        const maxDevices = 1;
        const plan = String(body?.plan || "永久 Pro 会员").slice(0, 32);
        const note = String(body?.note || "").slice(0, 100);
        const now = Date.now();

        const generated = [];
        const stmt = env.DB.prepare(
          "INSERT OR IGNORE INTO license_codes (code, plan, max_devices, bound_devices, status, note, created_at) VALUES (?, ?, ?, '[]', 'active', ?, ?)"
        );

        for (let i = 0; i < count; i++) {
          const code = generateLicenseCode("PL");
          await stmt.bind(code, plan, maxDevices, note, now).run();
          generated.push(code);
        }

        return jsonResponse({
          ok: true,
          count: generated.length,
          plan,
          maxDevices,
          codes: generated,
          plainText: generated.join("\n"),
        });
      }

      // 15. 管理员查看激活码列表：GET /api/admin/list
      if (request.method === "GET" && path === "/api/admin/list") {
        if (!isAdminAuthorized(request, env)) {
          return jsonResponse({ ok: false, error: "Unauthorized" }, 401);
        }

        const limit = Math.min(Math.max(Number(url.searchParams.get("limit") || 50), 1), 200);
        const { results } = await env.DB.prepare(
          "SELECT code, plan, max_devices, bound_devices, status, note, created_at, activated_at FROM license_codes ORDER BY created_at DESC LIMIT ?"
        )
          .bind(limit)
          .all();

        return jsonResponse({ ok: true, items: results });
      }

      // 16. 管理员作废激活码：POST /api/admin/revoke
      if (request.method === "POST" && path === "/api/admin/revoke") {
        if (!isAdminAuthorized(request, env)) {
          return jsonResponse({ ok: false, error: "Unauthorized" }, 401);
        }

        const body = await request.json().catch(() => null);
        const code = (body?.code || "").trim().toUpperCase();
        if (!code) {
          return jsonResponse({ ok: false, error: "请提供要作废的激活码" }, 400);
        }

        const res = await env.DB.prepare(
          "UPDATE license_codes SET status = 'revoked' WHERE code = ?"
        )
          .bind(code)
          .run();

        await env.DB.prepare(
          "UPDATE devices SET is_pro = 0, activated_code = NULL, plan = NULL WHERE activated_code = ?"
        )
          .bind(code)
          .run();

        return jsonResponse({
          ok: true,
          code,
          updated: res.meta?.changes || 0,
        });
      }

      return jsonResponse({ ok: false, error: "Not Found" }, 404);
    } catch (err) {
      return jsonResponse(
        { ok: false, error: "服务器内部错误", detail: String(err?.message || err) },
        500
      );
    }
  },
};
