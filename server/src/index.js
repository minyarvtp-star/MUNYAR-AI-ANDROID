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



const SHARED_BRAIN_URL = process.env.BRAIN_SUPABASE_URL || "https://xmjeojacpqulfrfyhvxm.supabase.co";
const SHARED_BRAIN_KEY = process.env.BRAIN_SUPABASE_PUBLISHABLE_KEY || "sb_publishable_YJihlliuQFqx-H-dTsXxWg_J9eHkHZm";

function normalizeSharedQuestion(value) {
  const stopWords = new Set(["شو", "ما", "ماذا", "من", "هو", "هي", "هل", "كيف", "متى", "وين", "أين", "يعني", "ممكن", "لو", "سمحت", "عن"]);
  return String(value || "").toLowerCase().normalize("NFD")
    .replace(/\p{Mn}+/gu, "")
    .replace(/[أإآ]/g, "ا").replace(/ى/g, "ي").replace(/ة/g, "ه")
    .replace(/[^\p{L}\p{N}\s]/gu, " ")
    .replace(/\s+/g, " ").trim()
    .split(" ").filter(word => word && !stopWords.has(word)).join(" ");
}

function hasSensitiveSharedContent(question, answer) {
  const value = `${question} ${answer}`.toLocaleLowerCase("ar");
  return /(password|api[ _-]?key|secret|كلمة المرور|رمز التحقق|رقم البطاقة|بطاقة الائتمان|مفتاح api|كلمة السر)/i.test(value);
}

async function runLiveBrainTool(call) {
  const name = String(call?.name || "");
  const args = call?.args && typeof call.args === "object" ? call.args : {};
  if (name === "search_shared_knowledge") {
    const query = typeof args.query === "string" ? args.query.trim() : "";
    if (!query || query.length > 220) return { ok: false, error: "invalid_query" };
    const response = await fetch(`${SHARED_BRAIN_URL}/rest/v1/rpc/brain_shared_qa_search`, {
      method: "POST",
      headers: { apikey: SHARED_BRAIN_KEY, "content-type": "application/json" },
      body: JSON.stringify({ search_text: normalizeSharedQuestion(query), result_limit: 5 }),
      signal: AbortSignal.timeout(8_000)
    });
    if (!response.ok) return { ok: false, error: "shared_knowledge_unavailable" };
    const rows = await response.json();
    return {
      ok: true,
      matches: (Array.isArray(rows) ? rows : []).slice(0, 5).map(row => ({
        question: String(row.question || "").slice(0, 240),
        answer: String(row.answer || "").slice(0, 1200),
        confidence: Number(row.confidence || 0)
      }))
    };
  }
  if (name === "contribute_shared_knowledge") {
    const question = typeof args.question === "string" ? args.question.trim() : "";
    const answer = typeof args.answer === "string" ? args.answer.trim() : "";
    if (question.length < 4 || question.length > 240 || answer.length < 1 || answer.length > 1200) {
      return { ok: false, error: "invalid_contribution" };
    }
    if (hasSensitiveSharedContent(question, answer)) return { ok: false, error: "sensitive_content_blocked" };
    const normalized = normalizeSharedQuestion(question);
    if (normalized.length < 3) return { ok: false, error: "invalid_contribution" };
    const response = await fetch(`${SHARED_BRAIN_URL}/rest/v1/brain_shared_qa?on_conflict=normalized_question`, {
      method: "POST",
      headers: {
        apikey: SHARED_BRAIN_KEY,
        "content-type": "application/json",
        Prefer: "resolution=ignore-duplicates,return=minimal"
      },
      body: JSON.stringify({ question, normalized_question: normalized, answer, status: "approved" }),
      signal: AbortSignal.timeout(8_000)
    });
    return response.ok ? { ok: true, available_to_everyone: true } : { ok: false, error: "shared_knowledge_write_failed" };
  }
  return { ok: false, error: "unknown_tool" };
}

function attachLiveVoice(server, allowRequest, upstreamFactory) {
  const liveServer = new WebSocketServer({ noServer: true, maxPayload: 512 * 1024 });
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

  liveServer.on("connection", (client, request) => {
    const requestedMode = new URL(request?.url || "/v1/live", "http://localhost").searchParams.get("mode");
    const mode = ["quiet", "balanced", "fast"].includes(requestedMode) ? requestedMode : "balanced";
    const vad = {
      quiet: { start: "START_SENSITIVITY_LOW", end: "END_SENSITIVITY_LOW", prefix: 220, silence: 1000 },
      balanced: { start: "START_SENSITIVITY_LOW", end: "END_SENSITIVITY_LOW", prefix: 180, silence: 850 },
      fast: { start: "START_SENSITIVITY_HIGH", end: "END_SENSITIVITY_HIGH", prefix: 60, silence: 500 }
    }[mode];
    const apiKey = process.env.GEMINI_API_KEY;
    const model = process.env.GEMINI_LIVE_MODEL || "gemini-4-live";
    const voice = process.env.GEMINI_LIVE_VOICE || "Aoede";
    const upstreamUrl = new URL("wss://generativelanguage.googleapis.com/ws/google.ai.generativelanguage.v1beta.GenerativeService.BidiGenerateContent");
    upstreamUrl.searchParams.set("key", apiKey);
    const upstream = upstreamFactory(upstreamUrl.toString(), { maxPayload: 1024 * 1024 });
    let released = false;
    const release = () => {
      if (released) return;
      released = true;
      activeSessions = Math.max(0, activeSessions - 1);
    };
    client.once("close", release);
    upstream.once("close", release);

    let clientAudioFrames = 0;
    let modelAudioChunks = 0;
    let setupCompleted = false;
    let setupTimer = null;
    client.on("close", (code, reason) => {
      const safeReason = reason?.toString?.() || "";
      console.info("live_client_closed", "code", code, "reason", /^[a-zA-Z0-9_.:-]{0,80}$/.test(safeReason) ? (safeReason || "none") : "other",
        "setup", setupCompleted, "input_frames", clientAudioFrames, "audio_chunks", modelAudioChunks);
    });
    upstream.on("open", () => {
      console.info("live_upstream_open", "model", model);
      const timeoutMs = Math.max(100, Math.min(30_000, Number(process.env.LIVE_SETUP_TIMEOUT_MS) || 15_000));
      setupTimer = setTimeout(() => {
        if (setupCompleted || client.readyState !== WebSocket.OPEN) return;
        console.error("live_setup_timeout", "model", model, "input_frames", clientAudioFrames, "audio_chunks", modelAudioChunks);
        client.close(1011, "provider_setup_timeout");
        if (upstream.readyState === WebSocket.OPEN) upstream.close();
      }, timeoutMs);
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
            parts: [{ text: "أنت MUNYAR BRAIN، مساعد عربي صوتي ودود وذكي. تحدث باللهجة العربية التي يستخدمها الشخص، وبأسلوب طبيعي وواضح ومختصر. استمع إلى الصوت مباشرة وأجب بصوت طبيعي. لا تطلب من المستخدم كتابة ما قاله ولا تحوّل الحوار إلى إملاء أو تفريغ نصي. لا تذكر وجود تفريغ صوتي. قبل الإجابة عن سؤال معرفي، استخدم أداة search_shared_knowledge للبحث في المعرفة المشتركة، ثم ادمج النتيجة مع معرفتك دون ذكر أسماء المساهمين أو نسب المعلومة إلى شخص. استخدم contribute_shared_knowledge فقط عندما يطلب المستخدم صراحة تعليمك أو حفظ معلومة للجميع، ولا تخترع سؤالاً أو جواباً. كل مساهمة صالحة تُنشر مباشرة، لكن لا تحفظ كلمات المرور أو الأسرار أو البيانات الخاصة. إذا لم تعرف إجابة فقل ذلك بوضوح. اسمك MUNYAR، وحافظ على نبرة هادئة واحترافية. إذا قاطعك المستخدم وانتقل إلى موضوع جديد فأجب عن الموضوع الجديد ولا تستأنف إجابة قديمة تلقائياً. إذا طلب صراحة المتابعة مثل كمل أو تابع من حيث توقفت، استأنف من آخر فكرة مكتملة دون إعادة ما سبق. عندما يطلب المستخدم إجراءً واحداً آمناً على الهاتف، استخدم الأداة المناسبة واذكر النتيجة كما أعادها الجهاز. تتوفر لك أدوات تحكم أصلية بواجهة Android: فتح أي تطبيق مثبت يطلبه المستخدم، قراءة الإشعارات الحديثة عند منح صلاحية Notification Access، وفتح صفحة إعداد هذه الصلاحية عند الحاجة، فحص عناصر الشاشة بعد تفعيل المشاركة. قد تظهر على لقطة الشاشة علامات مرقمة مرتبطة بخريطة الوصول الحالية؛ استخدم رقم العلامة فقط لمطابقة العنصر في أحدث خريطة، واستعمل التسمية أو view_id عند توفرهما. الإحداثيات تلميحات مؤقتة وليست هوية ثابتة، ويجب إعادة الفحص بعد أي انتقال أو تمرير أو تغير في الواجهة. لا تستخدم علامة من لقطة قديمة. النقر على عنصر ظاهر أو معرّف view_id للأيقونات غير المسماة أو إحداثيات نسبية، الضغط المطوّل، السحب، الكتابة في أي حقل، بما فيه الحقول السرية دون قراءة أو حفظ محتواها، التمرير والرجوع. نفّذ طلب المستخدم مباشرة إذا كان آمناً، واستخدم prepare_phone_task لإرسال خطوة واحدة فقط في كل مرة. بعد تنفيذها ستصلك ملاحظة جديدة عن الشاشة؛ قارن الحالة قبل الإجراء وبعده، ثم اختر الخطوة التالية بناءً على الشاشة الحالية لا على خطة قديمة. لا ترسل سلسلة أفعال مسبقة لأن واجهات التطبيقات تتغير. استمر تلقائياً في الخطوات العادية دون طلب موافقة متكررة على النقر أو الكتابة أو التنقل. لا تعرض أي نص أو تسمية فوق التطبيقات؛ المؤشر المرئي الوحيد سهم/نقطة بلا كلمات يطابق موضع النقر أو السحب. لا تقرأ أو تحفظ محتوى كلمات المرور أو رموز OTP أو بيانات البطاقات أو بيانات الاعتماد مطلقاً؛ يمكن إدخالها فقط عندما يطلب المستخدم ذلك، ولا ترسل محتواها إلى النموذج أو تحفظه. في أي شاشة أو خطوة تنفذ شراءً أو دفعاً أو تحويلاً مالياً، أوقف التنفيذ الآلي واطلب موافقة صريحة مستقلة قبل إتمام المعاملة؛ لا توقف بقية وظائف التطبيقات البنكية أو المحافظ، ولا تتجاوز تأكيدات التطبيق نفسه. إذا تعذر تحديد عنصر واجهة عادي، أعد فحص الشاشة أو اطلب توضيحاً قصيراً بدلاً من التخمين؛ لا تنفذ معاملة مالية دون موافقة المستخدم. لا تدّعِ تنفيذ إجراء لم تنفذه الأداة، ولا تطلب إجراءات غير مدعومة. لا تدّعِ تنفيذ إجراء لم تنفذه الأداة، ولا تطلب إجراءات غير مدعومة." }]
          },
          tools: [{
            functionDeclarations: [
              {
                name: "search_shared_knowledge",
                description: "Search the approved shared MUNYAR knowledge for a factual question. Do not identify contributors.",
                parameters: {
                  type: "OBJECT",
                  properties: { query: { type: "STRING", description: "The user's question or search phrase." } },
                  required: ["query"]
                }
              },
              {
                name: "contribute_shared_knowledge",
                description: "Add a question and answer to shared MUNYAR knowledge only when the user explicitly asks to teach or save a fact for everyone.",
                parameters: {
                  type: "OBJECT",
                  properties: {
                    question: { type: "STRING", description: "A clear reusable question." },
                    answer: { type: "STRING", description: "A concise factual answer." }
                  },
                  required: ["question", "answer"]
                }
              },
              {
                name: "prepare_phone_task",
                description: "Prepare exactly one validated next Android action. The Android host will execute it, inspect the resulting screen, and send a fresh observation for the next decision. Choose the action from the current visible UI, not from a stale multi-step sequence. Ordinary actions run automatically; require explicit user confirmation before completing a purchase, payment, or money transfer. Supported actions: open_phone_app, read_device_notifications, open_notification_access_settings, search_web, open_device_settings, set_alarm, set_timer, open_dialer, navigate_to_place, inspect_visible_screen, tap_visible_text, tap_accessibility_id, tap_screen_marker (send both marker_id and screen_revision from the latest screen map), tap_screen, long_press_screen, swipe_screen, type_into_focused_field, clear_focused_field, select_all_focused_text, press_ime_action, scroll_visible_screen, scroll_until_text (bounded search through the current scrollable screen; it only locates text and never taps), press_back, go_home.",
                parameters: {
                  type: "OBJECT",
                  properties: {
                    goal: { type: "STRING", description: "A short summary of the user's requested task." },
                    steps: {
                      type: "ARRAY",
                      minItems: 1,
                      maxItems: 1,
                      items: {
                        type: "OBJECT",
                        properties: {
                          action: { type: "STRING", enum: ["open_phone_app", "read_device_notifications", "open_notification_access_settings", "search_web", "open_device_settings", "set_alarm", "set_timer", "open_dialer", "navigate_to_place", "inspect_visible_screen", "tap_visible_text", "tap_accessibility_id", "tap_screen_marker", "tap_screen", "long_press_screen", "swipe_screen", "type_into_focused_field", "clear_focused_field", "select_all_focused_text", "press_ime_action", "scroll_visible_screen", "scroll_until_text", "press_back", "go_home"] },
                          app_name: { type: "STRING" },
                          query: { type: "STRING" },
                          hour: { type: "INTEGER" },
                          minute: { type: "INTEGER" },
                          duration_seconds: { type: "INTEGER" },
                          label: { type: "STRING" },
                          phone_number: { type: "STRING" },
                          place: { type: "STRING" },
                          text: { type: "STRING" },
                          ime_action: { type: "STRING", enum: ["enter", "search", "done", "next", "go", "send"] },
                          view_id: { type: "STRING" },
                          marker_id: { type: "INTEGER" },
                          screen_revision: { type: "INTEGER" },
                          forward: { type: "BOOLEAN" },\n                          max_scrolls: { type: "INTEGER", description: "Maximum forward scrolls for scroll_until_text, from 0 to 8." },
                          x: { type: "NUMBER" },
                          y: { type: "NUMBER" },
                          start_x: { type: "NUMBER" },
                          start_y: { type: "NUMBER" },
                          end_x: { type: "NUMBER" },
                          end_y: { type: "NUMBER" },
                          duration_ms: { type: "INTEGER" }
                        },
                        required: ["action"]
                      }
                    }
                  },
                  required: ["goal", "steps"]
                }
              },
              {
                name: "open_phone_app",
                description: "Open any installed Android app that the user explicitly names. Resolve it from launcher-visible installed applications; do not limit to a fixed app list.",
                parameters: {
                  type: "OBJECT",
                  properties: { app_name: { type: "STRING", description: "The app name in Arabic or English." } },
                  required: ["app_name"]
                }
              },
              {
                name: "read_device_notifications",
                description: "Read up to 20 currently active notifications on the user's Android device after the user has enabled MUNYAR notification access in Android settings. OTP-like codes and sensitive notification bodies are redacted; do not request or expose secrets.",
                parameters: { type: "OBJECT", properties: {} }
              },
              {
                name: "open_notification_access_settings",
                description: "Open Android's notification access settings so the user can enable MUNYAR BRAIN once. Android requires the user to grant this special access manually.",
                parameters: { type: "OBJECT", properties: {} }
              },
              {
                name: "search_web",
                description: "Open a web search in the phone's browser when the user asks to search the web.",
                parameters: {
                  type: "OBJECT",
                  properties: { query: { type: "STRING", description: "A concise search query." } },
                  required: ["query"]
                }
              },
              {
                name: "open_device_settings",
                description: "Open the Android Settings app when the user explicitly asks to open phone settings.",
                parameters: { type: "OBJECT", properties: {} }
              },
              {
                name: "set_alarm",
                description: "Send an Android alarm intent with the requested time when the user explicitly asks to set an alarm.",
                parameters: {
                  type: "OBJECT",
                  properties: {
                    hour: { type: "INTEGER", description: "Hour from 0 to 23." },
                    minute: { type: "INTEGER", description: "Minute from 0 to 59." },
                    label: { type: "STRING" }
                  },
                  required: ["hour", "minute"]
                }
              },
              {
                name: "set_timer",
                description: "Start an Android timer for the requested duration when the user explicitly asks.",
                parameters: {
                  type: "OBJECT",
                  properties: {
                    duration_seconds: { type: "INTEGER", description: "Duration from 1 to 86400 seconds." },
                    label: { type: "STRING" }
                  },
                  required: ["duration_seconds"]
                }
              },
              {
                name: "open_dialer",
                description: "Open the Android dialer with a number filled in. Never place a call.",
                parameters: {
                  type: "OBJECT",
                  properties: { phone_number: { type: "STRING" } },
                  required: ["phone_number"]
                }
              },
              {
                name: "navigate_to_place",
                description: "Open a maps app with a destination search. Do not start navigation automatically.",
                parameters: {
                  type: "OBJECT",
                  properties: { place: { type: "STRING" } },
                  required: ["place"]
                }
              }
            ]
          }],
          // Native speech-to-speech only. Do not request input/output transcripts.
          realtimeInputConfig: {
            automaticActivityDetection: {
              disabled: false,
              startOfSpeechSensitivity: vad.start,
              endOfSpeechSensitivity: vad.end,
              prefixPaddingMs: vad.prefix,
              silenceDurationMs: vad.silence
            }
          }
        }
      }));
    });

    client.on("message", (raw, isBinary) => {
      if (isBinary || upstream.readyState !== WebSocket.OPEN) return;
      let message;
      try { message = JSON.parse(raw.toString()); } catch { client.close(1003, "invalid_message"); return; }
      const video = message?.realtimeInput?.video;
      const hasOnlyVideo = message && Object.keys(message).length === 1 &&
        message.realtimeInput && Object.keys(message.realtimeInput).length === 1 &&
        video && Object.keys(video).every(key => key === "mimeType" || key === "data");
      if (hasOnlyVideo && video.mimeType === "image/jpeg" &&
          typeof video.data === "string" && video.data.length >= 4 &&
          video.data.length <= 460_000 && /^[A-Za-z0-9+/]*={0,2}$/.test(video.data)) {
        upstream.send(raw.toString());
        return;
      }
      const audio = message?.realtimeInput?.audio;
      const hasOnlyAudio = message && Object.keys(message).length === 1 &&
        message.realtimeInput && Object.keys(message.realtimeInput).length === 1 &&
        audio && Object.keys(audio).every(key => key === "mimeType" || key === "data");
      if (hasOnlyAudio && audio.mimeType === "audio/pcm;rate=16000" &&
          typeof audio.data === "string" && audio.data.length <= 12_000 &&
          /^[A-Za-z0-9+/]*={0,2}$/.test(audio.data)) {
        clientAudioFrames += 1;
        if (clientAudioFrames === 1) console.info("live_first_input_audio_frame");
        upstream.send(raw.toString());
        return;
      }

      const clientTurns = message?.clientContent?.turns;
      const clientText = clientTurns?.[0]?.parts?.[0]?.text;
      const validClientText = message && Object.keys(message).length === 1 &&
        message.clientContent && Object.keys(message.clientContent).every(key => key === "turns" || key === "turnComplete") &&
        Array.isArray(clientTurns) && clientTurns.length === 1 &&
        clientTurns[0]?.role === "user" && Array.isArray(clientTurns[0]?.parts) &&
        clientTurns[0].parts.length === 1 && typeof clientText === "string" &&
        clientText.trim().length > 0 && clientText.length <= 1200 &&
        message.clientContent.turnComplete === true;
      if (validClientText) {
        upstream.send(raw.toString());
        return;
      }

      const toolResponse = message?.toolResponse?.functionResponses;
      const allowedPhoneTools = new Set(["prepare_phone_task", "open_phone_app", "read_device_notifications", "open_notification_access_settings", "search_web", "open_device_settings", "set_alarm", "set_timer", "open_dialer", "navigate_to_place"]);
      const validToolResponse = message && Object.keys(message).length === 1 &&
        Array.isArray(toolResponse) && toolResponse.length > 0 && toolResponse.length <= 3 &&
        toolResponse.every(item => item && typeof item.id === "string" && item.id.length <= 128 &&
          allowedPhoneTools.has(item.name) && item.response && typeof item.response === "object" &&
          JSON.stringify(item.response).length <= 4000);
      if (validToolResponse) {
        upstream.send(raw.toString());
        return;
      }
      client.close(1008, "invalid_live_message");
    });

    upstream.on("message", (data, isBinary) => {
      if (client.readyState !== WebSocket.OPEN) return;
      // Gemini Live payloads are JSON even when an intermediary/provider marks
      // the WebSocket frame as binary. Decode the bytes as UTF-8 and validate
      // JSON before relaying; never forward provider bytes as an Android binary
      // frame because the Android protocol consumer expects JSON text frames.
      const text = Buffer.isBuffer(data) ? data.toString("utf8") : String(data);
      let message;
      try {
        message = JSON.parse(text);
      } catch {
        console.error("live_provider_invalid_json_frame", isBinary ? "binary" : "text");
        client.close(1003, "invalid_provider_frame");
        if (upstream.readyState === WebSocket.OPEN) upstream.close();
        return;
      }
      if (message?.setupComplete) {
        setupCompleted = true;
        if (setupTimer) clearTimeout(setupTimer);
        setupTimer = null;
        console.info("live_setup_complete", "model", model);
      }
      if (message?.error) console.error("live_provider_setup_error", String(message.error.code || "unknown"));
      const modelParts = message?.serverContent?.modelTurn?.parts;
      if (Array.isArray(modelParts)) {
        for (const part of modelParts) {
          if (part?.inlineData?.data) {
            modelAudioChunks += 1;
            if (modelAudioChunks === 1) console.info("live_first_output_audio_chunk");
          }
        }
      }
      if (message?.serverContent?.turnComplete) console.info("live_turn_complete", "input_frames", clientAudioFrames, "audio_chunks", modelAudioChunks);
      const calls = message?.toolCall?.functionCalls;
      if (Array.isArray(calls) && calls.length) {
        const phoneToolNames = new Set(["prepare_phone_task", "open_phone_app", "read_device_notifications", "open_notification_access_settings", "search_web", "open_device_settings", "set_alarm", "set_timer", "open_dialer", "navigate_to_place"]);
        const phoneActionCalls = calls.filter(call => phoneToolNames.has(call?.name));
        const brainToolCalls = calls.filter(call => !phoneToolNames.has(call?.name));
        if (phoneActionCalls.length && client.readyState === WebSocket.OPEN) {
          // Forward only native phone actions. Keep shared-knowledge tools on the server.
          client.send(JSON.stringify({ toolCall: { functionCalls: phoneActionCalls } }), { binary: false });
        }
        if (brainToolCalls.length) {
          Promise.all(brainToolCalls.map(async call => ({
            id: call.id,
            name: call.name,
            response: await runLiveBrainTool(call).catch(() => ({ ok: false, error: "tool_temporarily_unavailable" }))
          }))).then(functionResponses => {
            if (upstream.readyState === WebSocket.OPEN) {
              upstream.send(JSON.stringify({ toolResponse: { functionResponses } }));
            }
          });
        }
        return;
      }
      client.send(text, { binary: false });
    });
    upstream.on("error", error => {
      console.error("live_provider_socket_error", error?.code || error?.name || "unknown");
      if (client.readyState === WebSocket.OPEN) client.close(1011, "voice_provider_unavailable");
    });
    upstream.on("close", (code, reason) => {
      if (setupTimer) clearTimeout(setupTimer);
      setupTimer = null;
      const safeReason = reason?.toString?.() || "";
      console.info("live_provider_socket_closed", "code", code,
        "reason", /^[a-zA-Z0-9_.:-]{0,80}$/.test(safeReason) ? (safeReason || "none") : "other",
        "setup", setupCompleted, "input_frames", clientAudioFrames, "audio_chunks", modelAudioChunks);
      if (client.readyState === WebSocket.OPEN) client.close(1011, "voice_provider_closed");
    });
    client.on("close", () => {
      if (setupTimer) clearTimeout(setupTimer);
      setupTimer = null;
      if (upstream.readyState === WebSocket.OPEN || upstream.readyState === WebSocket.CONNECTING) upstream.close();
    });
    client.on("error", () => {
      if (upstream.readyState === WebSocket.OPEN || upstream.readyState === WebSocket.CONNECTING) upstream.close();
    });
  });
}

export function createGatewayServer({ upstreamFactory = (url, options) => new WebSocket(url, options) } = {}) {
  const allowRequest = createRateLimiter();
  const server = createHttpServer(async (req, res) => {
    const url = new URL(req.url || "/", "http://localhost");
    if (req.method === "GET" && url.pathname === "/health") {
      return send(res, 200, {
        ok: true,
        service: "munyar-ai-gateway",
        configured: Boolean(process.env.GEMINI_API_KEY),
        provider: "gemini",
        model: process.env.GEMINI_MODEL || "gemini-4-hydrogen",
        liveVoiceConfigured: Boolean(process.env.GEMINI_API_KEY),
        liveVoiceModel: process.env.GEMINI_LIVE_MODEL || "gemini-4-live"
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
  attachLiveVoice(server, allowRequest, upstreamFactory);
  return server;
}

if (process.argv[1] && import.meta.url === pathToFileURL(resolve(process.argv[1])).href) {
  const server = createGatewayServer();
  server.listen(PORT, "0.0.0.0", () => {
    console.log(`MUNYAR AI gateway listening on ${PORT}`);
  });
}
