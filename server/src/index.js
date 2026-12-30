import { createServer as createHttpServer } from "node:http";
import { resolve } from "node:path";
import { pathToFileURL } from "node:url";

const PORT = Number(process.env.PORT || 10000);
const MAX_BODY_BYTES = 32 * 1024;
const RATE_WINDOW_MS = 60_000;
const REQUEST_LIMIT = 20;
const MAX_RATE_BUCKETS = 10_000;

class UpstreamError extends Error {
  constructor(status) {
    super("gemini_upstream_error");
    this.status = status;
  }
}

function send(res, status, body) {
  const payload = JSON.stringify(body);
  res.writeHead(status, {
    "content-type": "application/json; charset=utf-8",
    "content-length": Buffer.byteLength(payload),
    "cache-control": "no-store",
    "x-content-type-options": "nosniff",
    "referrer-policy": "no-referrer",
    "x-frame-options": "DENY"
  });
  res.end(payload);
}

// Render's edge proxy appends the client address to X-Forwarded-For.
// Use the last entry, not the caller-controlled first entry.
function clientAddress(req) {
  const forwarded = req.headers["x-forwarded-for"];
  const chain = typeof forwarded === "string" ? forwarded.split(",").map(v => v.trim()).filter(Boolean) : [];
  return chain.at(-1) || req.socket.remoteAddress || "unknown";
}

function createRateLimiter() {
  const buckets = new Map();
  return function allow(req) {
    const ip = clientAddress(req);
    const now = Date.now();
    let entry = buckets.get(ip);
    if (!entry || now - entry.startedAt >= RATE_WINDOW_MS) {
      if (buckets.size >= MAX_RATE_BUCKETS) {
        const oldestKey = buckets.keys().next().value;
        if (oldestKey) buckets.delete(oldestKey);
      }
      entry = { startedAt: now, count: 0 };
      buckets.set(ip, entry);
    }
    entry.count += 1;
    return entry.count <= REQUEST_LIMIT;
  };
}

async function readJson(req) {
  const contentType = String(req.headers["content-type"] || "").toLowerCase();
  if (!contentType.startsWith("application/json")) {
    throw Object.assign(new Error("unsupported_media_type"), { status: 415 });
  }
  let size = 0;
  const chunks = [];
  for await (const chunk of req) {
    size += chunk.length;
    if (size > MAX_BODY_BYTES) {
      throw Object.assign(new Error("body_too_large"), { status: 413 });
    }
    chunks.push(chunk);
  }
  try {
    return JSON.parse(Buffer.concat(chunks).toString("utf8"));
  } catch {
    throw Object.assign(new Error("invalid_json"), { status: 400 });
  }
}

function extractInteractionText(data) {
  if (typeof data?.output_text === "string" && data.output_text.trim()) {
    return data.output_text.trim();
  }
  const chunks = [];
  for (const step of Array.isArray(data?.steps) ? data.steps : []) {
    if (step?.type !== "model_output" || !Array.isArray(step.content)) continue;
    for (const item of step.content) {
      if (item?.type === "text" && typeof item.text === "string" && item.text.trim()) {
        chunks.push(item.text.trim());
      }
    }
  }
  return chunks.join("\n").trim();
}

async function askGemini(message) {
  const apiKey = process.env.GEMINI_API_KEY;
  if (!apiKey) throw Object.assign(new Error("provider_not_configured"), { status: 503 });
  const model = process.env.GEMINI_MODEL || "gemini-4-hydrogen";
  const endpoint = (process.env.GEMINI_INTERACTIONS_URL || "https://generativelanguage.googleapis.com/v1beta/interactions").replace(/\/$/, "");
  const response = await fetch(endpoint, {
    method: "POST",
    headers: {
      "content-type": "application/json",
      "x-goog-api-key": apiKey
    },
    body: JSON.stringify({
      model,
      input: message,
      store: false
    }),
    signal: AbortSignal.timeout(75_000)
  });
  if (!response.ok) throw new UpstreamError(response.status);
  const data = await response.json();
  const reply = extractInteractionText(data);
  if (!reply) throw new Error("empty_upstream");
  return reply;
}

export function createGatewayServer() {
  const allowRequest = createRateLimiter();
  return createHttpServer(async (req, res) => {
    const url = new URL(req.url || "/", "http://localhost");
    if (req.method === "GET" && url.pathname === "/health") {
      return send(res, 200, {
        ok: true,
        service: "munyar-ai-gateway",
        configured: Boolean(process.env.GEMINI_API_KEY),
        provider: "gemini",
        model: process.env.GEMINI_MODEL || "gemini-4-hydrogen"
      });
    }
    if (req.method !== "POST" || url.pathname !== "/v1/chat") {
      return send(res, 404, { error: "المسار غير موجود." });
    }
    if (!allowRequest(req)) {
      return send(res, 429, { error: "تم تجاوز حد الطلبات مؤقتاً. حاول بعد قليل." });
    }

    try {
      const body = await readJson(req);
      const message = typeof body?.message === "string" ? body.message.trim() : "";
      if (!message || message.length > 12_000) {
        return send(res, 400, { error: "الطلب فارغ أو يتجاوز الحد المسموح." });
      }
      const reply = await askGemini(message);
      return send(res, 200, { reply, model: process.env.GEMINI_MODEL || "gemini-4-hydrogen" });
    } catch (error) {
      if (error?.status === 400) return send(res, 400, { error: "صيغة الطلب غير صحيحة." });
      if (error?.status === 413) return send(res, 413, { error: "حجم الطلب أكبر من المسموح." });
      if (error?.status === 415) return send(res, 415, { error: "يجب إرسال الطلب بصيغة JSON." });
      if (error instanceof UpstreamError) {
        if (error.status === 429) return send(res, 429, { error: "تم بلوغ حصة Gemini مؤقتاً. حاول لاحقاً." });
        if (error.status === 401 || error.status === 403) {
          return send(res, 503, { error: "تعذر اعتماد مفتاح Gemini أو لا يملك صلاحية استخدام هذا النموذج." });
        }
        if (error.status === 400) {
          return send(res, 502, { error: "رفض Gemini الطلب. تحقق من إعداد النموذج وصيغة الطلب." });
        }
      }
      // Never log prompts, credentials, or upstream response bodies.
      console.error("request_failed", error?.message === "empty_upstream" ? "empty_upstream" : "upstream_or_network");
      return send(res, 502, { error: "تعذر الوصول إلى Gemini حالياً. حاول مجدداً." });
    }
  });
}

if (process.argv[1] && import.meta.url === pathToFileURL(resolve(process.argv[1])).href) {
  const server = createGatewayServer();
  server.listen(PORT, "0.0.0.0", () => {
    console.log(`MUNYAR AI gateway listening on ${PORT}`);
  });
}
