import { createServer } from "node:http";

const port = Number(process.env.PORT || 10000);
const maxBodyBytes = 32 * 1024;
const rateWindowMs = 60_000;
const requestLimit = 20;
const clients = new Map();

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

function allowRequest(req) {
  const forwarded = req.headers["x-forwarded-for"];
  const ip = (typeof forwarded === "string" ? forwarded.split(",")[0] : req.socket.remoteAddress) || "unknown";
  const now = Date.now();
  const entry = clients.get(ip);
  if (!entry || now - entry.start >= rateWindowMs) {
    clients.set(ip, { start: now, count: 1 });
    return true;
  }
  entry.count += 1;
  return entry.count <= requestLimit;
}

async function readJson(req) {
  let size = 0;
  const chunks = [];
  for await (const chunk of req) {
    size += chunk.length;
    if (size > maxBodyBytes) throw Object.assign(new Error("body_too_large"), { status: 413 });
    chunks.push(chunk);
  }
  try { return JSON.parse(Buffer.concat(chunks).toString("utf8")); }
  catch { throw Object.assign(new Error("invalid_json"), { status: 400 }); }
}

async function askGemini(message) {
  const model = process.env.GEMINI_MODEL || "gemini-2.5-flash";
  const url = `https://generativelanguage.googleapis.com/v1beta/models/${encodeURIComponent(model)}:generateContent`;
  const response = await fetch(url, {
    method: "POST",
    headers: { "content-type": "application/json", "x-goog-api-key": process.env.GEMINI_API_KEY },
    body: JSON.stringify({ contents: [{ parts: [{ text: message }] }] }),
    signal: AbortSignal.timeout(75_000)
  });
  if (!response.ok) throw new Error("upstream_failed");
  const data = await response.json();
  const reply = data?.candidates?.[0]?.content?.parts?.map(p => p.text || "").join("").trim();
  if (!reply) throw new Error("empty_upstream");
  return reply;
}

async function askCompatible(message) {
  const base = (process.env.OPENAI_COMPAT_BASE_URL || "https://api.groq.com/openai/v1").replace(/\/$/, "");
  const model = process.env.OPENAI_COMPAT_MODEL || "llama-3.3-70b-versatile";
  const response = await fetch(`${base}/chat/completions`, {
    method: "POST",
    headers: { "content-type": "application/json", authorization: `Bearer ${process.env.OPENAI_COMPAT_API_KEY}` },
    body: JSON.stringify({
      model,
      messages: [
        { role: "system", content: "You are MUNYAR AI, a helpful, safe, multilingual assistant. Reply in the user's language." },
        { role: "user", content: message }
      ]
    }),
    signal: AbortSignal.timeout(75_000)
  });
  if (!response.ok) throw new Error("upstream_failed");
  const data = await response.json();
  const reply = data?.choices?.[0]?.message?.content?.trim();
  if (!reply) throw new Error("empty_upstream");
  return reply;
}

const server = createServer(async (req, res) => {
  const url = new URL(req.url || "/", "http://localhost");
  if (req.method === "GET" && url.pathname === "/health") {
    return send(res, 200, {
      ok: true,
      service: "munyar-ai-gateway",
      configured: Boolean(process.env.GEMINI_API_KEY || process.env.OPENAI_COMPAT_API_KEY)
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
    const reply = process.env.GEMINI_API_KEY
      ? await askGemini(message)
      : process.env.OPENAI_COMPAT_API_KEY
        ? await askCompatible(message)
        : null;
    if (!reply) {
      return send(res, 503, { error: "خدمة الذكاء الاصطناعي لم تُفعّل بعد. يلزم إعداد اعتماد مزوّد الخدمة على الخادم." });
    }
    return send(res, 200, { reply });
  } catch (error) {
    if (error?.status === 413) return send(res, 413, { error: "حجم الطلب أكبر من المسموح." });
    if (error?.status === 400) return send(res, 400, { error: "صيغة الطلب غير صحيحة." });
    // Never log prompts, credentials, or upstream response bodies.
    console.error("request_failed", error?.message === "upstream_failed" ? "upstream" : "request");
    return send(res, 502, { error: "تعذر الوصول إلى خدمة الذكاء الاصطناعي. حاول مجدداً." });
  }
});

server.listen(port, "0.0.0.0", () => {
  console.log(`MUNYAR AI gateway listening on ${port}`);
});
