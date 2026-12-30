import express from "express";
import cors from "cors";

const app = express();
app.use(cors());
app.use(express.json({ limit: "24mb" }));

const API_BASE = "https://api.magichour.ai";
const API_KEY = process.env.MAGIC_HOUR_API_KEY;
const GEMINI_API_KEY = process.env.GEMINI_API_KEY;
const PORT = Number(process.env.PORT || 8080);

function requireKey(res) {
  if (!API_KEY) {
    res.status(503).json({ error: "خدمة Magic Hour غير مهيأة: أضف MAGIC_HOUR_API_KEY إلى أسرار الخادم." });
    return false;
  }
  return true;
}

async function magicHour(path, options = {}) {
  const response = await fetch(API_BASE + path, {
    ...options,
    headers: {
      Authorization: `Bearer ${API_KEY}`,
      Accept: "application/json",
      ...(options.body ? { "Content-Type": "application/json" } : {}),
      ...(options.headers || {})
    },
    signal: AbortSignal.timeout(120000)
  });
  const raw = await response.text();
  let data;
  try { data = raw ? JSON.parse(raw) : {}; }
  catch { throw new Error(`استجابة غير صالحة من Magic Hour (HTTP ${response.status})`); }
  if (!response.ok) {
    const err = new Error(data.message || data.error || `Magic Hour HTTP ${response.status}`);
    err.status = response.status;
    err.provider = data;
    throw err;
  }
  return data;
}

app.get("/health", (_req, res) => res.json({ status: "ok", service: "MK7LKO AI Magic Hour" }));

function requireGeminiKey(res) {
  if (!GEMINI_API_KEY) {
    res.status(503).json({ error: "خدمة Gemini غير مهيأة: أضف GEMINI_API_KEY إلى أسرار الخادم." });
    return false;
  }
  return true;
}

// Gemini image generation/editing proxy. The provider key remains on the server.
app.post("/v1/gemini/image", async (req, res) => {
  if (!requireGeminiKey(res)) return;
  try {
    const prompt = String(req.body?.prompt || "").trim();
    const model = String(req.body?.model || "gemini-3.1-flash-image");
    const imageBase64 = String(req.body?.imageBase64 || "");
    const mimeType = String(req.body?.mimeType || "");
    if (!prompt) return res.status(400).json({ error: "اكتب وصف الصورة أولاً." });
    if (!/^[a-zA-Z0-9._-]{2,80}$/.test(model)) {
      return res.status(400).json({ error: "اسم نموذج الصور غير صالح." });
    }
    const parts = [{ text: "أنشئ أو عدّل الصورة حسب تعليمات المستخدم. إذا أُرفقت صورة مرجعية، حافظ على محتواها الأصلي ولا تغيّر أي عنصر لم يطلب المستخدم تغييره.\\n" + prompt }];
    if (imageBase64) {
      if (!["image/jpeg", "image/png", "image/webp"].includes(mimeType)) {
        return res.status(400).json({ error: "صيغة الصورة المرجعية يجب أن تكون JPG أو PNG أو WEBP." });
      }
      if (imageBase64.length > 18_000_000) return res.status(413).json({ error: "الصورة المرجعية كبيرة جداً." });
      parts.push({ inlineData: { mimeType, data: imageBase64 } });
    }
    const response = await fetch(
      `https://generativelanguage.googleapis.com/v1beta/models/${encodeURIComponent(model)}:generateContent`,
      {
        method: "POST",
        headers: { "Content-Type": "application/json", "x-goog-api-key": GEMINI_API_KEY },
        body: JSON.stringify({
          contents: [{ role: "user", parts }],
          generationConfig: { responseModalities: ["TEXT", "IMAGE"] }
        }),
        signal: AbortSignal.timeout(180000)
      }
    );
    const data = await response.json();
    if (!response.ok) {
      return res.status(response.status).json({
        error: "فشل توليد أو تعديل الصورة عبر Gemini.",
        details: data.error?.message || "خطأ من مزود الخدمة."
      });
    }
    for (const part of data.candidates?.[0]?.content?.parts || []) {
      const inline = part.inlineData || part.inline_data;
      if (inline?.data) {
        return res.json({ success: true, imageBase64: inline.data, mimeType: inline.mimeType || "image/png", model });
      }
    }
    return res.status(502).json({ error: "لم يرجع Gemini بيانات صورة. تحقق من دعم النموذج وحصة API." });
  } catch (e) {
    res.status(502).json({ error: "تعذر الاتصال بخدمة توليد الصور.", details: e.message });
  }
});

// Gemini text proxy. The provider key remains on the server, never in the APK.
app.post("/v1/gemini/text", async (req, res) => {
  if (!requireGeminiKey(res)) return;
  try {
    const prompt = String(req.body?.prompt || "").trim();
    const model = String(req.body?.model || "gemini-2.5-flash");
    if (!prompt) return res.status(400).json({ error: "اكتب الأمر المطلوب أولاً." });
    if (!/^[a-zA-Z0-9._-]{2,80}$/.test(model)) {
      return res.status(400).json({ error: "اسم نموذج Gemini غير صالح." });
    }
    const response = await fetch(
      `https://generativelanguage.googleapis.com/v1beta/models/${encodeURIComponent(model)}:generateContent?key=${encodeURIComponent(GEMINI_API_KEY)}`,
      {
        method: "POST",
        headers: { "Content-Type": "application/json" },
        body: JSON.stringify({
          contents: [{ role: "user", parts: [{ text: prompt }] }],
          generationConfig: { temperature: 0.7 }
        }),
        signal: AbortSignal.timeout(120000)
      }
    );
    const data = await response.json();
    if (!response.ok) {
      return res.status(response.status).json({
        error: "فشل طلب Gemini.",
        details: data.error?.message || "خطأ من مزود الخدمة."
      });
    }
    const text = (data.candidates?.[0]?.content?.parts || [])
      .map(part => part.text || "")
      .join("\\n").trim();
    if (!text) return res.status(502).json({ error: "لم يرجع Gemini نصاً." });
    res.json({ success: true, text, model });
  } catch (e) {
    res.status(502).json({ error: "تعذر الاتصال بخدمة Gemini.", details: e.message });
  }
});



// Estimate only: this endpoint does not create a project or spend credits.
app.get("/v1/magic-hour/account", async (_req, res) => {
  if (!requireKey(res)) return;
  try {
    const data = await magicHour("/v1/account");
    res.json({ credits: data.credits ?? null, plan: data.subscription ?? data.plan ?? null });
  } catch (e) {
    res.status(e.status || 502).json({ error: "تعذر قراءة رصيد Magic Hour.", details: e.message });
  }
});

// Uploads the user's exact image bytes, then queues one Image-to-Video project.
// Credits are charged by Magic Hour when the project is queued.
app.post("/v1/magic-hour/image-to-video", async (req, res) => {
  if (!requireKey(res)) return;
  try {
    const imageBase64 = String(req.body?.imageBase64 || "");
    const mimeType = String(req.body?.mimeType || "").toLowerCase();
    const prompt = String(req.body?.prompt || "").trim();
    const allowed = {
      "image/jpeg": "jpg",
      "image/png": "png",
      "image/webp": "webp"
    };
    if (!imageBase64 || !allowed[mimeType]) {
      return res.status(400).json({ error: "اختر صورة JPG أو PNG أو WEBP أولاً." });
    }
    if (!prompt) return res.status(400).json({ error: "اكتب وصف الحركة أولاً." });
    if (imageBase64.length > 18_000_000) {
      return res.status(413).json({ error: "حجم الصورة كبير جداً. اختر صورة أصغر." });
    }

    const endSeconds = Number(req.body?.durationSeconds ?? 3);
    if (!Number.isFinite(endSeconds) || endSeconds < 1 || endSeconds > 15) {
      return res.status(400).json({ error: "مدة الفيديو يجب أن تكون بين 1 و15 ثانية." });
    }
    const model = String(req.body?.model || "minimax-h3");
    const resolution = String(req.body?.resolution || "480p");
    const audio = req.body?.audio === true;

    const bytes = Buffer.from(imageBase64, "base64");
    if (!bytes.length) return res.status(400).json({ error: "ملف الصورة غير صالح." });

    const upload = await magicHour("/v1/files/upload-urls", {
      method: "POST",
      body: JSON.stringify({ items: [{ type: "image", extension: allowed[mimeType] }] })
    });
    const item = upload.items?.[0];
    if (!item?.upload_url || !item?.file_path) {
      throw new Error("لم تُرجع خدمة الرفع رابطاً صالحاً للصورة.");
    }

    const put = await fetch(item.upload_url, {
      method: "PUT",
      headers: { "Content-Type": mimeType },
      body: bytes,
      signal: AbortSignal.timeout(120000)
    });
    if (!put.ok) throw new Error(`فشل رفع الصورة إلى Magic Hour (HTTP ${put.status}).`);

    const created = await magicHour("/v1/image-to-video", {
      method: "POST",
      body: JSON.stringify({
        name: "MK7LKO AI - Image to Video",
        end_seconds: endSeconds,
        model,
        resolution,
        audio,
        style: { prompt },
        assets: { image_file_path: item.file_path }
      })
    });

    res.status(202).json({
      success: true,
      projectId: created.id,
      creditsCharged: created.credits_charged ?? null,
      status: "queued",
      message: "تم إرسال مشروع الفيديو إلى Magic Hour."
    });
  } catch (e) {
    console.error("Magic Hour image-to-video:", e);
    res.status(e.status || 502).json({
      error: "تعذر إنشاء الفيديو عبر Magic Hour.",
      details: e.message,
      provider: e.provider || undefined
    });
  }
});

// Check the same project ID until status=complete; no new credits are spent.
app.get("/v1/magic-hour/video/:id", async (req, res) => {
  if (!requireKey(res)) return;
  const id = String(req.params.id || "");
  if (!/^[a-zA-Z0-9_-]{5,100}$/.test(id)) {
    return res.status(400).json({ error: "معرّف المشروع غير صالح." });
  }
  try {
    const data = await magicHour("/v1/video-projects/" + encodeURIComponent(id));
    res.json({
      id: data.id,
      status: data.status,
      error: data.error ?? null,
      creditsCharged: data.credits_charged ?? null,
      downloadUrl: data.status === "complete" ? (data.downloads?.[0]?.url ?? null) : null
    });
  } catch (e) {
    res.status(e.status || 502).json({
      error: "تعذر فحص حالة الفيديو.",
      details: e.message
    });
  }
});

app.listen(PORT, "0.0.0.0", () => {
  console.log(`MK7LKO AI Magic Hour backend listening on ${PORT}`);
});
