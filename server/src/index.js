import express from "express";
import helmet from "helmet";
import rateLimit from "express-rate-limit";

const app = express();
const port = Number(process.env.PORT || 10000);
const maxBodyBytes = 32 * 1024;

app.disable("x-powered-by");
app.use(helmet({ contentSecurityPolicy: false }));
app.use(express.json({ limit: maxBodyBytes }));
app.use("/v1/", rateLimit({
  windowMs: 60_000,
  limit: 20,
  standardHeaders: "draft-7",
  legacyHeaders: false,
  message: { error: "تم تجاوز حد الطلبات مؤقتاً. حاول بعد قليل." }
}));

app.get("/health", (_req, res) => {
  res.json({ ok: true, service: "munyar-ai-gateway", configured: Boolean(
    process.env.GEMINI_API_KEY || process.env.OPENAI_COMPAT_API_KEY
  ) });
});

app.post("/v1/chat", async (req, res) => {
  const message = typeof req.body?.message === "string" ? req.body.message.trim() : "";
  if (!message || message.length > 12_000) {
    return res.status(400).json({ error: "الطلب فارغ أو يتجاوز الحد المسموح." });
  }

  try {
    const reply = process.env.GEMINI_API_KEY
      ? await askGemini(message)
      : process.env.OPENAI_COMPAT_API_KEY
        ? await askCompatible(message)
        : null;

    if (!reply) {
      return res.status(503).json({
        error: "خدمة الذكاء الاصطناعي لم تُفعّل بعد. يلزم إعداد اعتماد مزوّد الخدمة على الخادم."
      });
    }
    return res.json({ reply });
  } catch (error) {
    // Never log prompts, provider credentials, or upstream response bodies.
    console.error("upstream_request_failed", { kind: error?.name || "Error" });
    return res.status(502).json({ error: "تعذر الوصول إلى خدمة الذكاء الاصطناعي. حاول مجدداً." });
  }
});

async function askGemini(message) {
  const model = process.env.GEMINI_MODEL || "gemini-2.5-flash";
  const url = `https://generativelanguage.googleapis.com/v1beta/models/${encodeURIComponent(model)}:generateContent`;
  const response = await fetch(url, {
    method: "POST",
    headers: {
      "content-type": "application/json",
      "x-goog-api-key": process.env.GEMINI_API_KEY
    },
    body: JSON.stringify({ contents: [{ parts: [{ text: message }] }] }),
    signal: AbortSignal.timeout(75_000)
  });
  if (!response.ok) throw new Error("Gemini upstream error");
  const data = await response.json();
  const text = data?.candidates?.[0]?.content?.parts
    ?.map(part => part.text || "").join("").trim();
  if (!text) throw new Error("Empty upstream response");
  return text;
}

async function askCompatible(message) {
  const base = (process.env.OPENAI_COMPAT_BASE_URL || "https://api.groq.com/openai/v1").replace(/\/$/, "");
  const model = process.env.OPENAI_COMPAT_MODEL || "llama-3.3-70b-versatile";
  const response = await fetch(`${base}/chat/completions`, {
    method: "POST",
    headers: {
      "content-type": "application/json",
      authorization: `Bearer ${process.env.OPENAI_COMPAT_API_KEY}`
    },
    body: JSON.stringify({
      model,
      messages: [
        { role: "system", content: "You are MUNYAR AI, a helpful, safe, multilingual assistant. Reply in the user's language." },
        { role: "user", content: message }
      ]
    }),
    signal: AbortSignal.timeout(75_000)
  });
  if (!response.ok) throw new Error("Compatible upstream error");
  const data = await response.json();
  const text = data?.choices?.[0]?.message?.content?.trim();
  if (!text) throw new Error("Empty upstream response");
  return text;
}

app.use((error, _req, res, _next) => {
  if (error?.type === "entity.too.large") {
    return res.status(413).json({ error: "حجم الطلب أكبر من المسموح." });
  }
  return res.status(400).json({ error: "تعذر قراءة الطلب." });
});

app.listen(port, "0.0.0.0", () => {
  console.log(`MUNYAR AI gateway listening on ${port}`);
});
