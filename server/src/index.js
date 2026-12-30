import { createServer as createHttpServer } from "node:http";
import { resolve } from "node:path";
import { pathToFileURL } from "node:url";
import WebSocket, { WebSocketServer } from "ws";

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

async function askGemini(input) {
  const apiKey = process.env.GEMINI_API_KEY;
  if (!apiKey?.trim()) throw Object.assign(new Error("provider_not_configured"), { status: 503 });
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
      input,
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


function attachLiveVoice(server, allowRequest) {
  const liveServer = new WebSocketServer({ noServer: true, maxPayload: 16 * 1024 });
  const maxSessions = Math.max(1, Math.min(8, Number(process.env.GEMINI_LIVE_MAX_SESSIONS || 3)));
  let activeSessions = 0;

  server.on("upgrade", (req, socket, head) => {
    const pathname = new URL(req.url || "/", "http://localhost").pathname;
    if (pathname !== "/v1/live") {
      socket.destroy();
      return;
    }
    if (!process.env.GEMINI_API_KEY?.trim()) {
      socket.write("HTTP/1.1 503 Service Unavailable\r\nConnection: close\r\n\r\n");
      socket.destroy();
      return;
    }
    if (!allowRequest(req)) {
      socket.write("HTTP/1.1 429 Too Many Requests\r\nConnection: close\r\n\r\n");
      socket.destroy();
      return;
    }
    if (activeSessions >= maxSessions) {
      socket.write("HTTP/1.1 503 Service Unavailable\r\nConnection: close\r\n\r\n");
      socket.destroy();
      return;
    }
    liveServer.handleUpgrade(req, socket, head, client => {
      activeSessions += 1;
      liveServer.emit("connection", client, req);
    });
  });

  liveServer.on("connection", client => {
    const apiKey = process.env.GEMINI_API_KEY;
    const model = process.env.GEMINI_LIVE_MODEL || "gemini-live-2.5-flash-native-audio";
    const voice = process.env.GEMINI_LIVE_VOICE || "Aoede";
    const upstreamUrl = new URL("wss://generativelanguage.googleapis.com/ws/google.ai.generativelanguage.v1beta.GenerativeService.BidiGenerateContent");
    upstreamUrl.searchParams.set("key", apiKey);
    const upstream = new WebSocket(upstreamUrl.toString(), { maxPayload: 1024 * 1024 });
    let released = false;
    const release = () => {
      if (released) return;
      released = true;
      activeSessions = Math.max(0, activeSessions - 1);
    };
    client.once("close", release);
    upstream.once("close", release);

    upstream.on("open", () => {
      upstream.send(JSON.stringify({
        setup: {
          model: `models/${model}`,
          generationConfig: {
            responseModalities: ["AUDIO"],
            speechConfig: {
              voiceConfig: { prebuiltVoiceConfig: { voiceName: voice } },
              languageCode: "ar-EG"
            }
          },
          systemInstruction: {
            parts: [{
              text: "أنت MUNYAR BRAIN، مساعد عربي صوتي ودود وذكي. تحدث باللهجة العربية التي يستخدمها الشخص، وبأسلوب طبيعي وواضح ومختصر. استمع إلى الصوت مباشرة وأجب بصوت طبيعي. لا تطلب من المستخدم كتابة ما قاله ولا تحوّل الحوار إلى إملاء أو تفريغ نصي. لا تذكر وجود تفريغ صوتي. إذا لم تعرف إجابة فقل ذلك بوضوح. لا تختلق حقائق أو تدّعِ أنك بحثت في قاعدة المعرفة المشتركة إذا لم يحدث ذلك. اسمك MUNYAR، وحافظ على نبرة هادئة واحترافية."
            }]
          },
          realtimeInputConfig: {
            automaticActivityDetection: { disabled: false }
          }
        }
      }));
    });

    client.on("message", (raw, isBinary) => {
      if (isBinary || upstream.readyState !== WebSocket.OPEN) return;
      let message;
      try { message = JSON.parse(raw.toString()); } catch { client.close(1003, "invalid_message"); return; }
      const audio = message?.realtimeInput?.audio;
      const hasOnlyAudio = message && Object.keys(message).length === 1 &&
        message.realtimeInput && Object.keys(message.realtimeInput).length === 1 &&
        audio && Object.keys(audio).every(key => key === "mimeType" || key === "data");
      if (!hasOnlyAudio || audio.mimeType !== "audio/pcm;rate=16000" ||
          typeof audio.data !== "string" || audio.data.length > 12_000 ||
          !/^[A-Za-z0-9+/]*={0,2}$/.test(audio.data)) {
        client.close(1008, "invalid_audio_frame");
        return;
      }
      upstream.send(raw.toString());
    });

    upstream.on("message", data => {
      if (client.readyState === WebSocket.OPEN) client.send(data);
    });
    upstream.on("error", () => {
      if (client.readyState === WebSocket.OPEN) client.close(1011, "voice_provider_unavailable");
    });
    upstream.on("close", () => {
      if (client.readyState === WebSocket.OPEN) client.close(1011, "voice_provider_closed");
    });
    client.on("close", () => {
      if (upstream.readyState === WebSocket.OPEN || upstream.readyState === WebSocket.CONNECTING) upstream.close();
    });
    client.on("error", () => {
      if (upstream.readyState === WebSocket.OPEN || upstream.readyState === WebSocket.CONNECTING) upstream.close();
    });
  });
}

export function createGatewayServer() {
  const allowRequest = createRateLimiter();
  const server = createHttpServer(async (req, res) => {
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
      let input;
      if (Array.isArray(body?.messages)) {
        if (body.messages.length < 1 || body.messages.length > 30) {
          return send(res, 400, { error: "عدد رسائل المحادثة غير صالح." });
        }
        let totalLength = 0;
        input = [];
        for (const item of body.messages) {
          const role = item?.role;
          const text = typeof item?.content === "string" ? item.content.trim() : "";
          if (!["user", "assistant"].includes(role) || !text || text.length > 12_000) {
            return send(res, 400, { error: "صيغة سجل المحادثة غير صحيحة." });
          }
          totalLength += text.length;
          if (totalLength > 30_000) return send(res, 400, { error: "سجل المحادثة أكبر من الحد المسموح." });
          input.push({
            type: role === "assistant" ? "model_output" : "user_input",
            content: [{ type: "text", text }]
          });
        }
        if (body.messages.at(-1)?.role !== "user") {
          return send(res, 400, { error: "يجب أن تنتهي المحادثة برسالة من المستخدم." });
        }
      } else {
        const message = typeof body?.message === "string" ? body.message.trim() : "";
        if (!message || message.length > 12_000) {
          return send(res, 400, { error: "الطلب فارغ أو يتجاوز الحد المسموح." });
        }
        input = [{ type: "user_input", content: [{ type: "text", text: message }] }];
      }
      const reply = await askGemini(input);
      return send(res, 200, { reply, model: process.env.GEMINI_MODEL || "gemini-4-hydrogen" });
    } catch (error) {
      if (error?.status === 400) return send(res, 400, { error: "صيغة الطلب غير صحيحة." });
      if (error?.status === 413) return send(res, 413, { error: "حجم الطلب أكبر من المسموح." });
      if (error?.status === 415) return send(res, 415, { error: "يجب إرسال الطلب بصيغة JSON." });
      if (error?.message === "provider_not_configured") {
        console.error("request_failed provider_not_configured");
        return send(res, 503, { error: "خدمة Gemini غير مهيأة على الخادم. يرجى مراجعة إعدادات الخدمة." });
      }
      if (error?.name === "TimeoutError" || error?.name === "AbortError") {
        console.error("request_failed upstream_timeout");
        return send(res, 504, { error: "استغرق Gemini وقتاً أطول من المعتاد. حاول مجدداً." });
      }
      if (error instanceof UpstreamError) {
        console.error("gemini_upstream_status", String(error.status));
        if (error.status === 429) return send(res, 429, { error: "تم بلوغ حصة Gemini مؤقتاً. حاول لاحقاً." });
        if (error.status === 401 || error.status === 403) {
          return send(res, 503, { error: "تعذر اعتماد مفتاح Gemini أو لا يملك صلاحية استخدام هذا النموذج." });
        }
        if (error.status === 400) {
          return send(res, 502, { error: "رفض Gemini الطلب. تحقق من إعداد النموذج وصيغة الطلب." });
        }
        if (error.status === 404) {
          return send(res, 503, { error: "نموذج Gemini أو واجهة Interactions غير متاحين لهذا المفتاح حالياً." });
        }
        if (error.status >= 500) {
          return send(res, 502, { error: "خدمة Gemini تواجه عطلاً مؤقتاً. حاول بعد قليل." });
        }
      }
      // Log only safe error categories/codes; never log prompts, credentials, URLs, or upstream bodies.
      const causeCode = typeof error?.cause?.code === "string" ? error.cause.code : "";
      const category = error?.message === "empty_upstream" ? "empty_upstream"
        : error instanceof SyntaxError ? "invalid_upstream_json"
        : error?.name === "TypeError" ? "network_or_fetch_error"
        : "unexpected_upstream_error";
      console.error("request_failed", category, causeCode || "no_cause_code");
      return send(res, 502, { error: "تعذر الوصول إلى Gemini حالياً. حاول مجدداً." });
    }
  });
  attachLiveVoice(server, allowRequest);
  return server;
}

if (process.argv[1] && import.meta.url === pathToFileURL(resolve(process.argv[1])).href) {
  const server = createGatewayServer();
  server.listen(PORT, "0.0.0.0", () => {
    console.log(`MUNYAR AI gateway listening on ${PORT}`);
  });
}
