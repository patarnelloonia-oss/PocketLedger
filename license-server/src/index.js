const ALPHABET = "23456789ABCDEFGHJKLMNPQRSTUVWXYZ";
const FREE_MONTHLY_LIMIT = 20;

function jsonResponse(data, status = 200) {
  return new Response(JSON.stringify(data), {
    status,
    headers: {
      "Content-Type": "application/json; charset=UTF-8",
      "Access-Control-Allow-Origin": "*",
      "Access-Control-Allow-Methods": "GET, POST, OPTIONS",
      "Access-Control-Allow-Headers": "Content-Type, Authorization",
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

function isAdminAuthorized(request, env) {
  const auth = request.headers.get("Authorization") || "";
  const expected = env.ADMIN_SECRET;
  if (!expected || expected.length < 8) return false;
  return auth === `Bearer ${expected}`;
}

function isValidYearMonth(ym) {
  return typeof ym === "string" && /^\d{4}-\d{2}$/.test(ym);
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

  // 检查是否有关联激活码被管理员作废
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

export default {
  async fetch(request, env) {
    if (request.method === "OPTIONS") {
      return jsonResponse({ ok: true }, 204);
    }

    const url = new URL(request.url);
    const path = url.pathname;

    try {
      // 1. 健康检查
      if (request.method === "GET" && path === "/health") {
        return jsonResponse({ ok: true, service: "pocketledger-license" });
      }

      // 2. 启动联网校验设备序列号与当月云端额度：POST /api/device/check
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

      // 3. 记账扣减云端月度额度（防卸载重装/删账刷次数）：POST /api/device/consume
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

      // 4. 客户端激活接口（严格一次性核销并永久绑定设备）：POST /api/activate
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

      // 5. 客户端复验接口：POST /api/verify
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

      // 6. 管理员批量生成激活码：POST /api/admin/generate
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

      // 7. 管理员查看激活码列表：GET /api/admin/list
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

      // 8. 管理员作废激活码（同时取消对应设备 Pro 权益）：POST /api/admin/revoke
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
