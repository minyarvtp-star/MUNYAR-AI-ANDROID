import test from "node:test";
import assert from "node:assert/strict";
import worker from "./index.js";

function envWithAI(handler, rateLimit = async () => ({ success: true })) {
  return {
    AI: { run: async (model, input) => handler(model, input) },
    MUNYAR_RATE_LIMITER: { limit: rateLimit },
    ALLOWED_ORIGINS: ""
  };
}

test("health reports the configured free inference adapter", async () => {
  const response = await worker.fetch(new Request("https://example.test/health"), envWithAI(() => ({})));
  const body = await response.json();
  assert.equal(response.status, 200);
  assert.equal(body.ok, true);
  assert.equal(body.provider, "cloudflare-workers-ai");
  assert.equal(body.configured, true);
});

test("chat accepts the Android multi-turn contract and returns model text", async () => {
  let seen;
  const env = envWithAI(async (model, input) => {
    seen = { model, input };
    return { response: "أهلاً! أنا MUNYAR AI." };
  });
  const response = await worker.fetch(new Request("https://example.test/v1/chat", {
    method: "POST",
    headers: { "content-type": "application/json" },
    body: JSON.stringify({ messages: [
      { role: "user", content: "مرحبا" },
      { role: "assistant", content: "أهلاً بك" },
      { role: "user", content: "من أنت؟" }
    ] })
  }), env);
  const body = await response.json();
  assert.equal(response.status, 200);
  assert.match(body.reply, /MUNYAR AI/);
  assert.equal(seen.input.messages.length, 4);
  assert.match(seen.input.messages[0].content, /You are MUNYAR AI/);
  assert.equal(seen.input.messages.at(-1).content, "من أنت؟");
  assert.equal(seen.input.tools.length, 3);
});


test("agent executes only a registered calculator tool and returns the model's final answer", async () => {
  const calls = [];
  const env = envWithAI(async (model, input) => {
    calls.push(input);
    if (calls.length === 1) return { choices: [{ message: {
      role: "assistant",
      content: "",
      tool_calls: [{ id: "call-1", type: "function", function: { name: "calculator", arguments: JSON.stringify({ operation: "add", a: 19, b: 23 }) } }]
    } }] };
    return { choices: [{ message: { role: "assistant", content: "الناتج هو 42." } }] };
  });
  const response = await worker.fetch(new Request("https://example.test/v1/chat", {
    method: "POST",
    headers: { "content-type": "application/json" },
    body: JSON.stringify({ message: "احسب 19 + 23" })
  }), env);
  const body = await response.json();
  assert.equal(response.status, 200);
  assert.equal(body.reply, "الناتج هو 42.");
  assert.equal(calls.length, 2);
  const toolMessage = calls[1].messages.find(message => message.role === "tool");
  assert.ok(toolMessage);
  assert.match(toolMessage.content, /42/);
});
test("planner validates model output and marks every step pending for approval", async () => {
  const env = envWithAI(async () => ({
    response: JSON.stringify({ goal: "تنظيم مشروع", steps: [
      { title: "فهم المتطلبات", description: "جمع المتطلبات وتحديد القيود." },
      { title: "إعداد الخطة", description: "ترتيب التنفيذ والاختبارات." }
    ] })
  }));
  const response = await worker.fetch(new Request("https://example.test/v1/agent/plan", {
    method: "POST",
    headers: { "content-type": "application/json" },
    body: JSON.stringify({ task: "خطط لبناء تطبيق مهام" })
  }), env);
  const body = await response.json();
  assert.equal(response.status, 200);
  assert.equal(body.executed, false);
  assert.equal(body.steps.length, 2);
  assert.equal(body.steps[0].status, "pending");
  assert.equal(body.steps[0].requiresApproval, true);
});

test("planner rejects malformed model output and never reports execution", async () => {
  const env = envWithAI(async () => ({ response: "I completed the task." }));
  const response = await worker.fetch(new Request("https://example.test/v1/agent/plan", {
    method: "POST",
    headers: { "content-type": "application/json" },
    body: JSON.stringify({ task: "احذف الملفات القديمة" })
  }), env);
  assert.equal(response.status, 502);
  const body = await response.json();
  assert.match(body.error, /خطة صالحة/);
});

test("invalid chat input is rejected before inference", async () => {
  let called = false;
  const env = envWithAI(async () => { called = true; return { response: "unexpected" }; });
  const response = await worker.fetch(new Request("https://example.test/v1/chat", {
    method: "POST",
    headers: { "content-type": "application/json" },
    body: JSON.stringify({ messages: [{ role: "assistant", content: "bad turn" }] })
  }), env);
  assert.equal(response.status, 400);
  assert.equal(called, false);
});


test("rate limiter rejects a request before model inference", async () => {
  let called = false;
  const env = envWithAI(async () => { called = true; return { response: "should not run" }; }, async () => ({ success: false }));
  const response = await worker.fetch(new Request("https://example.test/v1/chat", {
    method: "POST",
    headers: { "content-type": "application/json", "cf-connecting-ip": "203.0.113.4" },
    body: JSON.stringify({ message: "مرحبا" })
  }), env);
  assert.equal(response.status, 429);
  assert.equal(called, false);
});
\ntest("disallowed browser origin is rejected", async () => {
  const env = { ...envWithAI(() => ({})), ALLOWED_ORIGINS: "https://app.example" };
  const response = await worker.fetch(new Request("https://example.test/health", {
    headers: { Origin: "https://evil.example" }
  }), env);
  assert.equal(response.status, 403);
});

test("provider quota errors fail closed with no paid fallback", async () => {
  const env = envWithAI(async () => { throw new Error("daily neuron quota exceeded"); });
  const response = await worker.fetch(new Request("https://example.test/v1/chat", {
    method: "POST",
    headers: { "content-type": "application/json" },
    body: JSON.stringify({ message: "اختبار" })
  }), env);
  assert.equal(response.status, 429);
  const body = await response.json();
  assert.match(body.error, /الحصة المجانية/);
});
