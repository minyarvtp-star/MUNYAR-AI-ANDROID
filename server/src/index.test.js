import test from "node:test";
import assert from "node:assert/strict";
import { createGatewayServer } from "./index.js";
import WebSocket from "ws";
import { EventEmitter } from "node:events";

const nativeFetch = globalThis.fetch;

async function withServer(t, options = {}) {
  const server = createGatewayServer(options);
  await new Promise((resolve, reject) => {
    server.once("error", reject);
    server.listen(0, "127.0.0.1", resolve);
  });
  const address = server.address();
  t.after(() => new Promise(resolve => server.close(resolve)));
  return `http://127.0.0.1:${address.port}`;
}

function setEnv(t, values) {
  const previous = {};
  for (const [key, value] of Object.entries(values)) {
    previous[key] = process.env[key];
    if (value == null) delete process.env[key];
    else process.env[key] = value;
  }
  t.after(() => {
    for (const [key, value] of Object.entries(previous)) {
      if (value == null) delete process.env[key];
      else process.env[key] = value;
    }
  });
}

test("health reports configured Gemini model without exposing credentials", async t => {
  setEnv(t, { GEMINI_API_KEY: "test-secret", GEMINI_MODEL: "gemini-4-hydrogen" });
  const base = await withServer(t);
  const response = await nativeFetch(`${base}/health`);
  const body = await response.json();
  assert.equal(response.status, 200);
  assert.equal(body.ok, true);
  assert.equal(body.configured, true);
  assert.equal(body.provider, "gemini");
  assert.equal(body.model, "gemini-4-hydrogen");
  assert.equal(JSON.stringify(body).includes("test-secret"), false);
});

test("chat sends a stateless multi-turn Interactions request", async t => {
  setEnv(t, {
    GEMINI_API_KEY: "unit-test-key",
    GEMINI_MODEL: "gemini-4-hydrogen",
    GEMINI_INTERACTIONS_URL: "https://mock-gemini.invalid/v1beta/interactions"
  });
  const base = await withServer(t);
  let upstreamRequest;
  globalThis.fetch = async (url, options) => {
    if (String(url).startsWith("https://mock-gemini.invalid/")) {
      upstreamRequest = { url: String(url), options };
      return new Response(JSON.stringify({
        id: "interaction-test",
        steps: [{ type: "model_output", content: [{ type: "text", text: "مرحباً من Gemini." }] }]
      }), { status: 200, headers: { "content-type": "application/json" } });
    }
    return nativeFetch(url, options);
  };
  t.after(() => { globalThis.fetch = nativeFetch; });

  const response = await nativeFetch(`${base}/v1/chat`, {
    method: "POST",
    headers: { "content-type": "application/json" },
    body: JSON.stringify({ messages: [
      { role: "user", content: "مرحبا" },
      { role: "assistant", content: "أهلاً بك." },
      { role: "user", content: "كيف حالك؟" }
    ] })
  });
  const body = await response.json();
  assert.equal(response.status, 200);
  assert.equal(body.reply, "مرحباً من Gemini.");
  assert.equal(upstreamRequest.url, "https://mock-gemini.invalid/v1beta/interactions");
  assert.equal(upstreamRequest.options.headers["x-goog-api-key"], "unit-test-key");
  const payload = JSON.parse(upstreamRequest.options.body);
  assert.equal(payload.model, "gemini-4-hydrogen");
  assert.equal(payload.input.length, 3);
  assert.equal(payload.input[0].type, "user_input");
  assert.equal(payload.input[1].type, "model_output");
  assert.equal(payload.input[2].content[0].text, "كيف حالك؟");
  assert.equal(payload.store, false);
});

test("chat rejects invalid input without contacting Gemini", async t => {
  setEnv(t, { GEMINI_API_KEY: "unit-test-key" });
  const base = await withServer(t);
  let called = false;
  globalThis.fetch = async (url, options) => {
    if (String(url).startsWith("https://generativelanguage.googleapis.com/")) called = true;
    return nativeFetch(url, options);
  };
  t.after(() => { globalThis.fetch = nativeFetch; });

  const response = await nativeFetch(`${base}/v1/chat`, {
    method: "POST",
    headers: { "content-type": "application/json" },
    body: JSON.stringify({ message: "   " })
  });
  assert.equal(response.status, 400);
  assert.equal(called, false);
});

test("Gemini quota errors are returned as HTTP 429", async t => {
  setEnv(t, { GEMINI_API_KEY: "unit-test-key" });
  const base = await withServer(t);
  globalThis.fetch = async (url, options) => {
    if (String(url).startsWith("https://generativelanguage.googleapis.com/")) {
      return new Response("quota exceeded", { status: 429 });
    }
    return nativeFetch(url, options);
  };
  t.after(() => { globalThis.fetch = nativeFetch; });

  const response = await nativeFetch(`${base}/v1/chat`, {
    method: "POST",
    headers: { "content-type": "application/json" },
    body: JSON.stringify({ message: "اختبار الحصة" })
  });
  const body = await response.json();
  assert.equal(response.status, 429);
  assert.match(body.error, /حصة Gemini/);
});

test("missing Gemini key returns a clear configuration error", async t => {
  setEnv(t, { GEMINI_API_KEY: null });
  const base = await withServer(t);
  const response = await nativeFetch(`${base}/v1/chat`, {
    method: "POST",
    headers: { "content-type": "application/json" },
    body: JSON.stringify({ message: "مرحبا" })
  });
  const body = await response.json();
  assert.equal(response.status, 503);
  assert.match(body.error, /غير مهيأة/);
});

test("Gemini authentication errors are mapped without exposing upstream data", async t => {
  setEnv(t, { GEMINI_API_KEY: "unit-test-key" });
  const base = await withServer(t);
  globalThis.fetch = async (url, options) => {
    if (String(url).startsWith("https://generativelanguage.googleapis.com/")) {
      return new Response("private upstream details", { status: 403 });
    }
    return nativeFetch(url, options);
  };
  t.after(() => { globalThis.fetch = nativeFetch; });
  const response = await nativeFetch(`${base}/v1/chat`, {
    method: "POST",
    headers: { "content-type": "application/json" },
    body: JSON.stringify({ message: "مرحبا" })
  });
  const body = await response.json();
  assert.equal(response.status, 503);
  assert.match(body.error, /مفتاح Gemini/);
  assert.equal(JSON.stringify(body).includes("private upstream details"), false);
});

test("Gemini timeouts return a distinct gateway timeout", async t => {
  setEnv(t, { GEMINI_API_KEY: "unit-test-key" });
  const base = await withServer(t);
  globalThis.fetch = async (url, options) => {
    if (String(url).startsWith("https://generativelanguage.googleapis.com/")) {
      const error = new Error("timeout");
      error.name = "TimeoutError";
      throw error;
    }
    return nativeFetch(url, options);
  };
  t.after(() => { globalThis.fetch = nativeFetch; });
  const response = await nativeFetch(`${base}/v1/chat`, {
    method: "POST",
    headers: { "content-type": "application/json" },
    body: JSON.stringify({ message: "مرحبا" })
  });
  assert.equal(response.status, 504);
});


test("live voice endpoint stays unavailable when the Gemini key is absent", async t => {
  setEnv(t, { GEMINI_API_KEY: null });
  const base = await withServer(t);
  const status = await new Promise((resolve, reject) => {
    const socket = new WebSocket(base.replace(/^http/, "ws") + "/v1/live");
    socket.on("unexpected-response", (_request, response) => {
      response.resume();
      resolve(response.statusCode);
    });
    socket.on("open", () => reject(new Error("live endpoint must not open without provider credentials")));
    socket.on("error", () => {});
  });
  assert.equal(status, 503);
});


test("live gateway bridges phone action tool calls to Android and relays the result", async t => {
  setEnv(t, { GEMINI_API_KEY: "live-test-key" });

  class MockUpstream extends EventEmitter {
    readyState = WebSocket.OPEN;
    receivedToolResponse = null;
    send(payload) {
      const message = JSON.parse(String(payload));
      if (message.setup) {
        queueMicrotask(() => this.emit("message", Buffer.from(JSON.stringify({ setupComplete: {} })), true));
      } else if (message.toolResponse) {
        this.receivedToolResponse = message.toolResponse;
      }
      return true;
    }
    close() {
      if (this.readyState === WebSocket.CLOSED) return;
      this.readyState = WebSocket.CLOSED;
      this.emit("close", 1000);
    }
  }

  let upstream;
  const base = await withServer(t, {
    upstreamFactory: () => {
      upstream = new MockUpstream();
      queueMicrotask(() => upstream.emit("open"));
      return upstream;
    }
  });
  const client = new WebSocket(base.replace(/^http/, "ws") + "/v1/live");
  t.after(() => { if (client.readyState !== WebSocket.CLOSED) client.terminate(); });

  await new Promise((resolve, reject) => {
    const timeout = setTimeout(() => reject(new Error("timed out waiting for setup")), 5_000);
    client.on("message", data => {
      if (JSON.parse(data.toString()).setupComplete) {
        clearTimeout(timeout);
        resolve();
      }
    });
    client.once("error", reject);
  });

  const actionCall = {
    toolCall: {
      functionCalls: [
        { id: "phone-call-1", name: "open_phone_app", args: { app_name: "Instagram" } },
        { id: "phone-call-2", name: "prepare_phone_task", args: { goal: "Open Instagram", steps: [{ action: "open_phone_app", app_name: "Instagram" }] } }
      ]
    }
  };
  const forwarded = new Promise((resolve, reject) => {
    const timeout = setTimeout(() => reject(new Error("phone tool call was not forwarded")), 5_000);
    client.on("message", (data, isBinary) => {
      const message = JSON.parse(data.toString());
      if (message.toolCall) {
        clearTimeout(timeout);
        resolve({ message, isBinary });
      }
    });
  });
  upstream.emit("message", Buffer.from(JSON.stringify(actionCall)), false);
  const frame = await forwarded;
  assert.equal(frame.isBinary, false);
  assert.equal(frame.message.toolCall.functionCalls[0].name, "open_phone_app");
  assert.equal(frame.message.toolCall.functionCalls[1].name, "prepare_phone_task");

  client.send(JSON.stringify({
    toolResponse: {
      functionResponses: [{
        id: "phone-call-1",
        name: "open_phone_app",
        response: { ok: true, code: "launched", message: "تم فتح التطبيق." }
      }]
    }
  }));
  await new Promise(resolve => setTimeout(resolve, 25));
  assert.equal(upstream.receivedToolResponse.functionResponses[0].id, "phone-call-1");
  assert.equal(upstream.receivedToolResponse.functionResponses[0].response.code, "launched");
  client.close();
});

test("live gateway relays Gemini JSON frames as WebSocket text and forwards microphone audio", async t => {
  setEnv(t, { GEMINI_API_KEY: "live-test-key" });

  class MockUpstream extends EventEmitter {
    readyState = WebSocket.OPEN;
    receivedAudio = false;
    setupConfig = null;

    send(payload) {
      const message = JSON.parse(String(payload));
      if (message.setup) {
        this.setupConfig = message.setup;
        queueMicrotask(() => this.emit("message", Buffer.from(JSON.stringify({ setupComplete: {} })), false));
      } else if (message.realtimeInput?.audio) {
        this.receivedAudio = true;
        queueMicrotask(() => this.emit("message", Buffer.from(JSON.stringify({
          serverContent: {
            modelTurn: { parts: [{ inlineData: { mimeType: "audio/pcm;rate=24000", data: "AQIDBA==" } }] },
            turnComplete: true
          }
        })), true));
      }
      return true;
    }

    close() {
      if (this.readyState === WebSocket.CLOSED) return;
      this.readyState = WebSocket.CLOSED;
      this.emit("close", 1000);
    }
  }

  let upstream;
  const base = await withServer(t, {
    upstreamFactory: () => {
      upstream = new MockUpstream();
      queueMicrotask(() => upstream.emit("open"));
      return upstream;
    }
  });
  const client = new WebSocket(base.replace(/^http/, "ws") + "/v1/live");
  t.after(() => { if (client.readyState !== WebSocket.CLOSED) client.terminate(); });

  const setupFrame = await new Promise((resolve, reject) => {
    const timeout = setTimeout(() => reject(new Error("timed out waiting for setupComplete")), 5_000);
    client.on("message", (data, isBinary) => {
      const message = JSON.parse(data.toString());
      if (message.setupComplete) {
        clearTimeout(timeout);
        resolve({ message, isBinary });
      }
    });
    client.once("error", reject);
  });
  assert.equal(setupFrame.isBinary, false, "setupComplete must reach Android as a text frame");
  assert.equal(upstream.setupConfig?.inputAudioTranscription, undefined,
    "input transcription must stay disabled for native speech-to-speech");
  assert.equal(upstream.setupConfig?.outputAudioTranscription, undefined,
    "output transcription must stay disabled for native speech-to-speech");
  const detection = upstream.setupConfig?.realtimeInputConfig?.automaticActivityDetection;
  assert.equal(detection?.startOfSpeechSensitivity, "START_SENSITIVITY_LOW");
  assert.equal(detection?.endOfSpeechSensitivity, "END_SENSITIVITY_LOW");
  assert.equal(detection?.prefixPaddingMs, 120);
  assert.equal(detection?.silenceDurationMs, 700);

  const responseFramePromise = new Promise((resolve, reject) => {
    const timeout = setTimeout(() => reject(new Error("timed out waiting for model response")), 5_000);
    client.on("message", (data, isBinary) => {
      const message = JSON.parse(data.toString());
      if (message.serverContent?.modelTurn) {
        clearTimeout(timeout);
        resolve({ message, isBinary });
      }
    });
    client.once("error", reject);
  });

  client.send(JSON.stringify({
    realtimeInput: { audio: { mimeType: "audio/pcm;rate=16000", data: "AQIDBA==" } }
  }));
  const responseFrame = await responseFramePromise;
  assert.equal(upstream.receivedAudio, true, "microphone PCM must be forwarded to Gemini");
  assert.equal(responseFrame.isBinary, false, "model audio response must reach Android as a text frame");
  assert.equal(responseFrame.message.serverContent.modelTurn.parts[0].inlineData.mimeType, "audio/pcm;rate=24000");

  client.close();
  await new Promise(resolve => {
    if (client.readyState === WebSocket.CLOSED) return resolve();
    const timeout = setTimeout(() => { client.terminate(); resolve(); }, 1_000);
    client.once("close", () => { clearTimeout(timeout); resolve(); });
  });
});


test("live gateway reports a provider setup timeout instead of leaving a connected silent session", async t => {
  setEnv(t, { GEMINI_API_KEY: "live-test-key", LIVE_SETUP_TIMEOUT_MS: "100" });

  class StalledUpstream extends EventEmitter {
    readyState = WebSocket.OPEN;
    send() { return true; }
    close(code = 1000, reason = "") {
      if (this.readyState === WebSocket.CLOSED) return;
      this.readyState = WebSocket.CLOSED;
      this.emit("close", code, Buffer.from(reason));
    }
  }

  let upstream;
  const base = await withServer(t, {
    upstreamFactory: () => {
      upstream = new StalledUpstream();
      queueMicrotask(() => upstream.emit("open"));
      return upstream;
    }
  });
  const client = new WebSocket(base.replace(/^http/, "ws") + "/v1/live");
  const closed = await new Promise((resolve, reject) => {
    const timeout = setTimeout(() => reject(new Error("setup timeout was not surfaced")), 3_000);
    client.once("close", (code, reason) => {
      clearTimeout(timeout);
      resolve({ code, reason: reason.toString() });
    });
    client.once("error", reject);
  });
  assert.equal(closed.code, 1011);
  assert.equal(closed.reason, "provider_setup_timeout");
  assert.equal(upstream.readyState, WebSocket.CLOSED);
});


test("live gateway forwards bounded ephemeral task results into the voice conversation", async t => {
  setEnv(t, { GEMINI_API_KEY: "live-test-key" });
  class MockUpstream extends EventEmitter {
    readyState = WebSocket.OPEN;
    receivedClientContent = null;
    send(payload) {
      const message = JSON.parse(String(payload));
      if (message.setup) {
        queueMicrotask(() => this.emit("message", Buffer.from(JSON.stringify({ setupComplete: {} })), false));
      } else if (message.clientContent) {
        this.receivedClientContent = message.clientContent;
      }
      return true;
    }
    close(code = 1000, reason = "") {
      if (this.readyState === WebSocket.CLOSED) return;
      this.readyState = WebSocket.CLOSED;
      this.emit("close", code, Buffer.from(reason));
    }
  }
  let upstream;
  const base = await withServer(t, {
    upstreamFactory: () => {
      upstream = new MockUpstream();
      queueMicrotask(() => upstream.emit("open"));
      return upstream;
    }
  });
  const client = new WebSocket(base.replace(/^http/, "ws") + "/v1/live");
  t.after(() => { if (client.readyState !== WebSocket.CLOSED) client.terminate(); });
  await new Promise((resolve, reject) => {
    const timeout = setTimeout(() => reject(new Error("timed out waiting for setup")), 5_000);
    client.on("message", data => {
      if (JSON.parse(data.toString()).setupComplete) {
        clearTimeout(timeout);
        resolve();
      }
    });
    client.once("error", reject);
  });
  client.send(JSON.stringify({
    clientContent: {
      turns: [{ role: "user", parts: [{ text: "اكتملت المهمة بنجاح." }] }],
      turnComplete: true
    }
  }));
  await new Promise(resolve => setTimeout(resolve, 25));
  assert.equal(upstream.receivedClientContent.turns[0].parts[0].text, "اكتملت المهمة بنجاح.");
  client.close();
});


test("live gateway forwards bounded JPEG screen frames only as valid video input", async t => {
  setEnv(t, { GEMINI_API_KEY: "live-test-key" });
  class MockUpstream extends EventEmitter {
    readyState = WebSocket.OPEN;
    receivedVideo = null;
    send(payload) {
      const message = JSON.parse(String(payload));
      if (message.setup) {
        queueMicrotask(() => this.emit("message", Buffer.from(JSON.stringify({ setupComplete: {} })), false));
      } else if (message.realtimeInput?.video) {
        this.receivedVideo = message.realtimeInput.video;
      }
      return true;
    }
    close(code = 1000, reason = "") {
      if (this.readyState === WebSocket.CLOSED) return;
      this.readyState = WebSocket.CLOSED;
      this.emit("close", code, Buffer.from(reason));
    }
  }
  let upstream;
  const base = await withServer(t, {
    upstreamFactory: () => {
      upstream = new MockUpstream();
      queueMicrotask(() => upstream.emit("open"));
      return upstream;
    }
  });
  const client = new WebSocket(base.replace(/^http/, "ws") + "/v1/live");
  t.after(() => { if (client.readyState !== WebSocket.CLOSED) client.terminate(); });
  await new Promise((resolve, reject) => {
    const timeout = setTimeout(() => reject(new Error("timed out waiting for setup")), 5_000);
    client.on("message", data => {
      if (JSON.parse(data.toString()).setupComplete) {
        clearTimeout(timeout);
        resolve();
      }
    });
    client.once("error", reject);
  });

  const video = { mimeType: "image/jpeg", data: "AQIDBA==" };
  client.send(JSON.stringify({ realtimeInput: { video } }));
  await new Promise(resolve => setTimeout(resolve, 25));
  assert.deepEqual(upstream.receivedVideo, video);
  client.close();
});
