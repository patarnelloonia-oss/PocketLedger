const ALPHABET = "23456789ABCDEFGHJKLMNPQRSTUVWXYZ";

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

      // 2. 客户端激活接口：POST /api/activate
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
        if (row.status !== "active") {
          return jsonResponse({ ok: false, error: "该激活码已被停用或退款作废" }, 403);
        }

        let devices = [];
        try {
          devices = JSON.parse(row.bound_devices || "[]");
          if (!Array.isArray(devices)) devices = [];
        } catch {
          devices = [];
        }

        const now = Date.now();
        const alreadyBound = devices.includes(deviceId);

        if (!alreadyBound) {
          if (devices.length >= row.max_devices) {
            return jsonResponse(
              {
                ok: false,
                error: `该激活码已达到最大绑定设备数（${row.max_devices} 台）`,
              },
              409
            );
          }
          devices.push(deviceId);
          await env.DB.prepare(
            "UPDATE license_codes SET bound_devices = ?, activated_at = COALESCE(activated_at, ?) WHERE code = ?"
          )
            .bind(JSON.stringify(devices), now, code)
            .run();
        }

        const activatedAt = row.activated_at || now;
        const signature = await signPayload(
          env.SIGNING_SECRET,
          `${code}|${deviceId}|${row.plan}|${activatedAt}`
        );

        return jsonResponse({
          ok: true,
          code,
          plan: row.plan,
          activatedAt,
          signature,
        });
      }

      // 3. 客户端复验接口：POST /api/verify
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

        if (!row || row.status !== "active") {
          return jsonResponse({ ok: false, valid: false }, 200);
        }

        const devices = JSON.parse(row.bound_devices || "[]");
        const valid = Array.isArray(devices) && devices.includes(deviceId);
        return jsonResponse({ ok: true, valid, plan: row.plan });
      }

      // 4. 管理员批量生成激活码：POST /api/admin/generate
      if (request.method === "POST" && path === "/api/admin/generate") {
        if (!isAdminAuthorized(request, env)) {
          return jsonResponse({ ok: false, error: "Unauthorized" }, 401);
        }

        const body = await request.json().catch(() => ({}));
        const count = Math.min(Math.max(Number(body?.count || 10), 1), 500);
        const maxDevices = Math.min(Math.max(Number(body?.maxDevices || 2), 1), 10);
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

      // 5. 管理员查看激活码列表：GET /api/admin/list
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

      // 6. 管理员作废激活码（如用户退款）：POST /api/admin/revoke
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
