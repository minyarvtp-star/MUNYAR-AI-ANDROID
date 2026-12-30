const MODEL = "@cf/google/gemma-4-26b-a4b-it";
const MAX_BODY_BYTES = 128 * 1024;
const MAX_MESSAGES = 30;
const MAX_MESSAGE_CHARS = 12_000;
const MAX_TOTAL_CHARS = 30_000;
const HEADERS = { "content-type": "application/json; charset=utf-8", "cache-control": "no-store", "x-content-type-options": "nosniff", "referrer-policy": "no-referrer", "x-frame-options": "DENY" };
function json(body, status = 200, extra = {}) { return new Response(JSON.stringify(body), { status, headers: { ...HEADERS, ...extra } }); }
function cors(request, env) {
  const origin = request.headers.get("Origin"); if (!origin) return {};
  const allowed = String(env.ALLOWED_ORIGINS || "").split(",").map(v => v.trim()).filter(Boolean);
  if (allowed.length && !allowed.includes(origin)) return null;
  return { "access-control-allow-origin": origin, "access-control-allow-methods": "GET, POST, OPTIONS", "access-control-allow-headers": "content-type", "vary": "Origin" };
}
async function readBody(request) {
  if (!(request.headers.get("content-type") || "").toLowerCase().startsWith("application/json")) throw Object.assign(new Error("unsupported_media_type"), { status: 415 });
  const declared = Number(request.headers.get("content-length") || 0); if (declared > MAX_BODY_BYTES) throw Object.assign(new Error("body_too_large"), { status: 413 });
  const raw = await request.text(); if (new TextEncoder().encode(raw).byteLength > MAX_BODY_BYTES) throw Object.assign(new Error("body_too_large"), { status: 413 });
  try { return JSON.parse(raw); } catch { throw Object.assign(new Error("invalid_json"), { status: 400 }); }
}
function normalizeMessages(body) {
  const source = Array.isArray(body?.messages) ? body.messages : typeof body?.message === "string" ? [{ role: "user", content: body.message }] : null;
  if (!source || source.length < 1 || source.length > MAX_MESSAGES) throw Object.assign(new Error("invalid_messages"), { status: 400 });
  let total = 0;
  const messages = source.map(item => {
    const role = item?.role, content = typeof item?.content === "string" ? item.content.trim() : "";
    if (!["user", "assistant"].includes(role) || !content || content.length > MAX_MESSAGE_CHARS) throw Object.assign(new Error("invalid_message"), { status: 400 });
    total += content.length; if (total > MAX_TOTAL_CHARS) throw Object.assign(new Error("conversation_too_large"), { status: 400 });
    return { role, content };
  });
  if (messages.at(-1)?.role !== "user") throw Object.assign(new Error("last_message_must_be_user"), { status: 400 });
  return messages;
}
async function infer(env, messages, max_tokens = 1200, tools = undefined) {
  if (!env.AI || typeof env.AI.run !== "function") throw Object.assign(new Error("ai_binding_missing"), { status: 503 });
  const input = { messages, max_tokens, temperature: 0.4 };
  if (tools) input.tools = tools;
  const result = await env.AI.run(MODEL, input);
  const message = result?.choices?.[0]?.message;
  const response = typeof message?.content === "string" ? message.content.trim()
    : typeof result?.response === "string" ? result.response.trim() : "";
  return { response, toolCalls: Array.isArray(message?.tool_calls) ? message.tool_calls : [], raw: result };
}
const AGENT_TOOLS = [
  { type: "function", function: { name: "calculator", description: "Perform one basic arithmetic operation on two finite numbers.", parameters: { type: "object", properties: { operation: { type: "string", enum: ["add", "subtract", "multiply", "divide"] }, a: { type: "number" }, b: { type: "number" } }, required: ["operation", "a", "b"] } } },
  { type: "function", function: { name: "count_words", description: "Count words and characters in a text supplied by the user.", parameters: { type: "object", properties: { text: { type: "string" } }, required: ["text"] } } },
  { type: "function", function: { name: "search_wikipedia", description: "Search public Wikipedia articles for general factual background. This is not a full web search.", parameters: { type: "object", properties: { query: { type: "string" } }, required: ["query"] } } }
];

async function executeSafeTool(name, rawArgs) {
  let args;
  try { args = typeof rawArgs === "string" ? JSON.parse(rawArgs) : rawArgs; }
  catch { throw new Error("tool_arguments_invalid"); }
  if (name === "calculator") {
    const { operation, a, b } = args || {};
    if (!["add", "subtract", "multiply", "divide"].includes(operation) ||
        typeof a !== "number" || typeof b !== "number" || !Number.isFinite(a) || !Number.isFinite(b) ||
        (operation === "divide" && b === 0)) throw new Error("calculator_arguments_invalid");
    const value = operation === "add" ? a + b : operation === "subtract" ? a - b : operation === "multiply" ? a * b : a / b;
    if (!Number.isFinite(value)) throw new Error("calculator_result_invalid");
    return { value };
  }
  if (name === "count_words") {
    const text = typeof args?.text === "string" ? args.text : "";
    if (text.length > 20_000) throw new Error("text_too_long");
    const trimmed = text.trim();
    return { words: trimmed ? trimmed.split(/\s+/u).length : 0, characters: text.length };
  }
  if (name === "search_wikipedia") {
    const query = typeof args?.query === "string" ? args.query.trim() : "";
    if (!query || query.length > 160) throw new Error("search_query_invalid");
    const wikiHost = /[\u0600-\u06FF]/u.test(query) ? "https://ar.wikipedia.org/w/api.php" : "https://en.wikipedia.org/w/api.php";
    const url = new URL(wikiHost);
    url.search = new URLSearchParams({ action: "opensearch", search: query, limit: "5", namespace: "0", format: "json" }).toString();
    const response = await fetch(url, { headers: { "accept": "application/json", "user-agent": "MUNYAR-AI/0.1 (Wikipedia lookup)" }, signal: AbortSignal.timeout(8000) });
    if (!response.ok) throw new Error("wikipedia_unavailable");
    const data = await response.json();
    return { query, results: (Array.isArray(data?.[1]) ? data[1] : []).slice(0, 5).map((title, i) => ({ title, summary: String(data?.[2]?.[i] || "").slice(0, 700), url: data?.[3]?.[i] || "" })) };
  }
  throw new Error("tool_not_allowed");
}

async function chat(request, env) {
  const messages = normalizeMessages(await readBody(request));
  const system = { role: "system", content: "You are MUNYAR AI, an Arabic-first capable assistant and task-planning agent. Respond in the user language. Be accurate and transparent. You may call only the provided calculator, count_words, and search_wikipedia tools. Wikipedia is background research, not comprehensive web search. Never claim to have used tools, accessed files, changed settings, sent messages, or completed actions unless the server actually did so. Never request or reveal credentials. Consequential actions require explicit user approval. If a capability is unavailable, say so and offer a concrete plan." };
  const transcript = [system, ...messages];
  let result = await infer(env, transcript, 1200, AGENT_TOOLS);
  for (let turn = 0; turn < 3 && result.toolCalls.length > 0; turn += 1) {
    const calls = result.toolCalls.slice(0, 3);
    transcript.push({ role: "assistant", content: result.response || "", tool_calls: calls });
    for (const call of calls) {
      const name = call?.function?.name;
      let output;
      try { output = await executeSafeTool(name, call?.function?.arguments); }
      catch (error) { output = { error: error?.message || "tool_failed" }; }
      transcript.push({ role: "tool", tool_call_id: String(call?.id || ""), content: JSON.stringify(output) });
    }
    result = await infer(env, transcript, 1200, AGENT_TOOLS);
  }
  if (result.toolCalls.length > 0) return json({ error: "تجاوز الوكيل الحد الآمن لاستدعاء الأدوات في الطلب الواحد." }, 422);
  if (!result.response) throw Object.assign(new Error("empty_model_response"), { status: 502 });
  return json({ reply: result.response, model: MODEL, mode: "agent", toolsAvailable: ["calculator", "count_words", "search_wikipedia"] });
}
async function enforceRateLimit(request, env, weight) {
  if (!env.MUNYAR_RATE_LIMITER || typeof env.MUNYAR_RATE_LIMITER.limit !== "function") {
    throw Object.assign(new Error("rate_limiter_missing"), { status: 503 });
  }
  const address = request.headers.get("cf-connecting-ip") || "unknown-client";
  const { success } = await env.MUNYAR_RATE_LIMITER.limit({ key: address, delta: weight });
  if (!success) throw Object.assign(new Error("rate_limited"), { status: 429 });
}

function validatePlan(raw) {
  const start = raw.indexOf("{"), end = raw.lastIndexOf("}"); if (start < 0 || end <= start) throw new Error("invalid_json");
  const data = JSON.parse(raw.slice(start, end + 1));
  if (typeof data?.goal !== "string" || !data.goal.trim() || !Array.isArray(data.steps) || data.steps.length < 1 || data.steps.length > 8) throw new Error("invalid_schema");
  const steps = data.steps.map((s, i) => {
    if (typeof s?.title !== "string" || !s.title.trim() || typeof s?.description !== "string" || !s.description.trim()) throw new Error("invalid_step");
    return { id: i + 1, title: s.title.trim().slice(0, 120), description: s.description.trim().slice(0, 500), status: "pending", requiresApproval: true };
  });
  return { goal: data.goal.trim().slice(0, 500), steps };
}
async function plan(request, env) {
  const body = await readBody(request), task = typeof body?.task === "string" ? body.task.trim() : "";
  if (!task || task.length > 8000) throw Object.assign(new Error("invalid_task"), { status: 400 });
  const prompt = "Return ONLY valid JSON: {\"goal\":\"...\",\"steps\":[{\"title\":\"...\",\"description\":\"...\"}]}. Create 1-8 safe, realistic steps. Do not claim execution. No destructive, external, or sensitive action without explicit user approval. Task:\n" + task;
  const generated = await infer(env, [{ role: "system", content: "You are the MUNYAR AI planning component. Return JSON only." }, { role: "user", content: prompt }], 900);
  const raw = generated.response;
  let result; try { result = validatePlan(raw); } catch { throw Object.assign(new Error("invalid_model_plan"), { status: 502 }); }
  return json({ ...result, model: MODEL, executed: false });
}
function withCors(response, extra) { const h = new Headers(response.headers); for (const [k,v] of Object.entries(extra || {})) h.set(k,v); return new Response(response.body, { status: response.status, headers: h }); }
export default { async fetch(request, env) {
  const allow = cors(request, env); if (allow === null) return json({ error: "هذا المصدر غير مسموح." }, 403);
  if (request.method === "OPTIONS") return new Response(null, { status: 204, headers: { ...HEADERS, ...allow } });
  const path = new URL(request.url).pathname;
  try {
    if (request.method === "GET" && path === "/health") return json({ ok: true, service: "munyar-ai-free-gateway", provider: "cloudflare-workers-ai", model: MODEL, configured: Boolean(env.AI), rateLimited: Boolean(env.MUNYAR_RATE_LIMITER) }, 200, allow);
    if (request.method !== "POST") return json({ error: "الطريقة غير مدعومة." }, 405, allow);
    if (path === "/v1/chat") {
      await enforceRateLimit(request, env, 4);
      return withCors(await chat(request, env), allow);
    }
    if (path === "/v1/agent/plan") {
      await enforceRateLimit(request, env, 2);
      return withCors(await plan(request, env), allow);
    }
    return json({ error: "المسار غير موجود." }, 404, allow);
  } catch (error) {
    const status = Number.isInteger(error?.status) ? error.status : /quota|limit|neuron/i.test(String(error?.message || "")) ? 429 : 502;
    if (status >= 500) console.error("munyar_request_failed", error?.message || "unknown");
    const msg = status === 400 ? "صيغة الطلب غير صحيحة." : status === 413 ? "حجم الطلب أكبر من الحد المسموح." : status === 415 ? "يجب إرسال الطلب بصيغة JSON." : status === 429 && error?.message === "rate_limited" ? "تم تجاوز عدد الطلبات المسموح مؤقتاً. انتظر قليلاً ثم حاول مجدداً." : status === 429 ? "تم استهلاك الحصة المجانية الحالية. حاول بعد تجددها." : status === 503 && error?.message === "rate_limiter_missing" ? "حماية الطلبات غير مهيأة بعد." : status === 503 && error?.message === "ai_binding_missing" ? "خدمة النموذج غير مهيأة بعد." : status === 502 && error?.message === "invalid_model_plan" ? "لم يتمكن النموذج من إنشاء خطة صالحة. حاول مجدداً." : status === 502 ? "تعذر الوصول إلى نموذج MUNYAR AI حالياً. حاول مجدداً." : "تعذر معالجة الطلب.";
    return json({ error: msg }, status, allow);
  }
} };