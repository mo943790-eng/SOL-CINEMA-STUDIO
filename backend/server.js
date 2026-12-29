import "dotenv/config";
import express from "express";
import cors from "cors";
import { GoogleGenAI } from "@google/genai";

const app = express();
app.use(cors());
app.use(express.json({ limit: "10mb" }));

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


app.post("/v1/generate-image", async (req, res) => {
  try {
    if (!ai) return res.status(503).json({error:"AI service is not configured"});
    const prompt = String(req.body?.prompt || "").trim();
    if (!prompt) return res.status(400).json({error:"prompt is required"});

    const response = await ai.models.generateContent({
      model: process.env.GEMINI_IMAGE_MODEL || "gemini-2.5-flash-image",
      contents: prompt,
      config: { responseModalities: ["IMAGE"] }
    });

    const parts = response.candidates?.[0]?.content?.parts || [];
    const image = parts.find(p => p.inlineData?.data);

    if (!image) return res.status(502).json({error:"No image returned"});

    res.json({
      imageBase64: image.inlineData.data,
      mimeType: image.inlineData.mimeType || "image/png"
    });
  } catch (error) {
    console.error("Image error:", error);
    res.status(502).json({error:"Image generation failed"});
  }
});

const port = Number(process.env.PORT || 8080);
app.listen(port, "0.0.0.0", () => console.log(`SOL backend listening on ${port}`));
