import "dotenv/config";
import express from "express";
import cors from "cors";
import { GoogleGenAI } from "@google/genai";

const app = express();
app.use(cors());
app.use(express.json({ limit: "16mb" }));

const apiKey = process.env.GEMINI_API_KEY;
if (!apiKey) console.warn("GEMINI_API_KEY is not configured.");
const ai = apiKey ? new GoogleGenAI({ apiKey }) : null;

app.get("/health", (_req, res) => res.json({ status: "ok", service: "SOL CINEMA STUDIO AI" }));

app.post("/v1/generate-text", async (req, res) => {
  try {
    if (!ai) return res.status(503).json({ error: "AI service is not configured on the server." });
    const prompt = String(req.body?.prompt ?? "").trim();
    if (!prompt) return res.status(400).json({ error: "prompt is required" });
    if (prompt.length > 12000) return res.status(413).json({ error: "prompt is too long" });

    const response = await ai.models.generateContent({
      model: process.env.GEMINI_TEXT_MODEL || "gemini-3.5-flash-lite",
      contents: prompt
    });
    res.json({ text: response.text ?? "" });
  } catch (error) {
    console.error(error);
    res.status(502).json({ error: "AI provider request failed." });
  }
});




app.post("/v1/analyze-reference", async (req, res) => {
  try {
    if (!ai) return res.status(503).json({ error: "AI service is not configured on the server." });
    const imageBase64 = String(req.body?.imageBase64 ?? "");
    const mimeType = String(req.body?.mimeType ?? "");
    const instruction = String(req.body?.instruction ?? "").trim();
    if (!imageBase64 || !mimeType.startsWith("image/"))
      return res.status(400).json({ error: "A valid reference image is required." });
    if (imageBase64.length > 12000000)
      return res.status(413).json({ error: "Reference image is too large." });

    const response = await ai.models.generateContent({
      model: process.env.GEMINI_VISION_MODEL || process.env.GEMINI_TEXT_MODEL || "gemini-3.5-flash-lite",
      contents: [{
        role: "user",
        parts: [
          { text: "Analyze this reference image for a film production brief. Describe only visible facts: subject, objects, layout, colors, lighting, text/signage, and camera viewpoint. Do not invent details. Explicitly state that the original image must remain unchanged and no objects may be added. User instruction: " + instruction },
          { inlineData: { mimeType, data: imageBase64 } }
        ]
      }]
    });
    res.json({ text: response.text ?? "" });
  } catch (error) {
    console.error("Reference image analysis failed:", error);
    res.status(502).json({ error: "Reference image analysis failed." });
  }
});

// Faithfully translate image prompts before sending them to FLUX.
async function prepareImagePrompt(originalPrompt) {
  if (!ai) return { prompt: originalPrompt, translated: false };
  try {
    const response = await ai.models.generateContent({
      model: process.env.GEMINI_TEXT_MODEL || "gemini-3.5-flash-lite",
      contents: "Translate this image description into clear English. Preserve the exact subject, action, location and objects. Never replace or invent anything. Return only the translation:\n\n" + originalPrompt
    });
    const translated = String(response.text || "").trim();
    if (!translated || translated.length > 12000)
      return { prompt: originalPrompt, translated: false };
    return {
      prompt: translated + "\nFollow the description literally. Do not change the subject, action or location.",
      translated: true
    };
  } catch (e) {
    console.warn("Prompt translation unavailable:", e.message);
    return { prompt: originalPrompt, translated: false };
  }
}

// Generate images through the deployed Cloudflare Workers AI FLUX Worker.
// The Android app continues calling this same /v1/generate-image endpoint.
const FLUX_WORKER_URL = (
  process.env.FLUX_WORKER_URL ||
  "https://sol-cinema-studio-flux.mo943790.workers.dev"
).replace(/\/+$/, "");

app.post("/v1/generate-image", async (req, res) => {
  try {
    const originalPrompt = String(req.body?.prompt ?? "").trim();
    if (!originalPrompt) return res.status(400).json({ error: "prompt is required" });
    if (originalPrompt.length > 12000) return res.status(413).json({ error: "prompt is too long" });

    const prepared = await prepareImagePrompt(originalPrompt);

    // The Worker accepts POST / with { prompt }.
    const workerResponse = await fetch(FLUX_WORKER_URL + "/", {
      method: "POST",
      headers: {
        "Content-Type": "application/json",
        "Accept": "application/json"
      },
      body: JSON.stringify({ prompt: prepared.prompt }),
      signal: AbortSignal.timeout(180000)
    });

    const raw = await workerResponse.text();
    let payload;
    try {
      payload = JSON.parse(raw);
    } catch {
      console.error("FLUX Worker returned non-JSON:", workerResponse.status, raw.slice(0, 400));
      return res.status(502).json({
        error: "FLUX image service returned an unreadable response.",
        providerStatus: workerResponse.status
      });
    }

    if (!workerResponse.ok || payload?.success === false || payload?.error) {
      const detail = String(payload?.error || payload?.message || `HTTP ${workerResponse.status}`);
      console.error("FLUX Worker error:", workerResponse.status, detail);
      return res.status(502).json({
        error: "FLUX image generation failed.",
        details: detail
      });
    }

    // Worker versions used by this project returned either image or dataURI.
    let encoded = payload?.imageBase64 || payload?.image ||
      payload?.dataURI || payload?.dataUri || "";
    if (typeof encoded !== "string" || !encoded.trim()) {
      console.error("FLUX Worker response has no image data. Keys:", Object.keys(payload || {}));
      return res.status(502).json({ error: "FLUX service did not return image data." });
    }

    let mimeType = payload?.mimeType || payload?.mime_type || "image/jpeg";
    const dataUriMatch = encoded.match(/^data:(image\/[a-zA-Z0-9.+-]+);base64,(.*)$/s);
    if (dataUriMatch) {
      mimeType = dataUriMatch[1];
      encoded = dataUriMatch[2];
    }

    // Android reads the plain Base64 value from imageBase64.
    return res.json({
      success: true,
      imageBase64: encoded,
      mimeType,
      promptTranslated: prepared.translated,
      model: payload?.model || "@cf/black-forest-labs/flux-1-schnell"
    });
  } catch (error) {
    console.error("FLUX image generation error:", error);
    const details = error?.name === "TimeoutError"
      ? "FLUX image service timed out."
      : (error?.message || "Unknown provider connection error.");
    return res.status(502).json({
      error: "FLUX image generation failed.",
      details
    });
  }
});

const port = Number(process.env.PORT || 8080);
app.listen(port, "0.0.0.0", () => console.log(`SOL backend listening on ${port}`));
