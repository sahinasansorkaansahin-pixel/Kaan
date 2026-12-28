import fs from "node:fs";
import path from "node:path";
import { fileURLToPath } from "node:url";
import express from "express";
import type { Request, Response, NextFunction } from "express";
import { GoogleGenAI } from "@google/genai";

const __filename = fileURLToPath(import.meta.url);
const __dirname = path.dirname(__filename);

const PORT = Number(process.env.PORT) || 3000;
const HOST = "0.0.0.0";
const MODEL_NAME = "gemini-helium";

const MAX_CODE_LENGTH = 200_000;
const MAX_CONTEXT_LENGTH = 2_000;
const MAX_PROMPT_LENGTH = 2_000;
const MAX_FILES_SUMMARY = 100;
const MAX_FILE_PATH_LENGTH = 300;

let cachedAiClient: GoogleGenAI | null = null;
let cachedApiKey: string | undefined;

function getAIClient(): GoogleGenAI | null {
  const apiKey = process.env.GEMINI_API_KEY?.trim();
  if (!apiKey) {
    return null;
  }
  if (!cachedAiClient || cachedApiKey !== apiKey) {
    cachedAiClient = new GoogleGenAI({
      apiKey,
      httpOptions: {
        headers: {
          "User-Agent": "aistudio-build",
        },
      },
    });
    cachedApiKey = apiKey;
  }
  return cachedAiClient;
}

function parseJsonResponse<T>(rawText: string | undefined): T {
  if (!rawText || !rawText.trim()) {
    throw new Error("No response text received from AI model.");
  }
  const trimmed = rawText.trim();
  const withoutFences = trimmed
    .replace(/^```(?:json)?\s*/i, "")
    .replace(/\s*```$/i, "")
    .trim();
  return JSON.parse(withoutFences) as T;
}

function mapGeminiError(error: unknown): { status: number; message: string } {
  const errObj = error as { status?: number; statusCode?: number; message?: string; code?: string | number };
  const rawMessage = errObj?.message || "Unexpected error while contacting Gemini API.";
  const statusHint = errObj?.status ?? errObj?.statusCode;

  if (
    statusHint === 403 ||
    /PERMISSION_DENIED/i.test(rawMessage)
  ) {
    return {
      status: 403,
      message: "Gemini API permission denied. Please check your GEMINI_API_KEY in Settings > Secrets.",
    };
  }
  if (
    statusHint === 400 && /API_KEY_INVALID|invalid api key/i.test(rawMessage)
  ) {
    return {
      status: 400,
      message: "Invalid Gemini API key. Please verify your GEMINI_API_KEY in Settings > Secrets.",
    };
  }
  if (
    statusHint === 429 ||
    /RESOURCE_EXHAUSTED|quota/i.test(rawMessage)
  ) {
    return {
      status: 429,
      message: "Gemini API rate limit or quota exceeded. Please try again shortly or review your plan in Settings > Secrets.",
    };
  }
  if (statusHint === 404 || /NOT_FOUND/i.test(rawMessage)) {
    return {
      status: 404,
      message: "Requested Gemini model was not found.",
    };
  }
  return {
    status: 502,
    message: "Failed to process Gemini API request. Please try again.",
  };
}

function isPlainObject(value: unknown): value is Record<string, unknown> {
  return typeof value === "object" && value !== null && !Array.isArray(value);
}

const app = express();
app.disable("x-powered-by");
app.use(express.json({ limit: "512kb" }));

app.use("/api", (_req: Request, res: Response, next: NextFunction) => {
  res.setHeader("X-Content-Type-Options", "nosniff");
  next();
});

app.post("/api/gemini/analyze", async (req: Request, res: Response) => {
  try {
    const client = getAIClient();
    if (!client) {
      res.status(500).json({
        error: "GEMINI_API_KEY is not configured on the server. Please set it in Settings > Secrets.",
      });
      return;
    }

    if (!isPlainObject(req.body)) {
      res.status(400).json({ error: "Invalid request payload." });
      return;
    }

    const code = typeof req.body.code === "string" ? req.body.code : "";
    const context = typeof req.body.context === "string" ? req.body.context : "";

    if (!code.trim()) {
      res.status(400).json({ error: "Code snippet is required for analysis." });
      return;
    }
    if (code.length > MAX_CODE_LENGTH) {
      res.status(400).json({ error: "Code snippet exceeds the maximum allowed size." });
      return;
    }
    if (context.length > MAX_CONTEXT_LENGTH) {
      res.status(400).json({ error: "Context exceeds the maximum allowed size." });
      return;
    }

    const prompt = `Analyze the following Smali/Java code snippet.
Context: ${context || "Unknown file"}

Code:
\`\`\`smali
${code}
\`\`\`

Provide a JSON object with:
1. "explanation": A concise summary of what this code does.
2. "vulnerability": Any potential logic flaws (e.g., client-side license checks), or "None identified".
3. "patchSuggestion": Specific Smali instructions to modify the logic, or "N/A".`;

    const interaction = await client.interactions.create({
      model: MODEL_NAME,
      input: prompt,
      system_instruction:
        "You are an expert Android Reverse Engineer and Security Researcher. Respond only with valid JSON matching the requested schema.",
      response_format: {
        type: "text",
        mime_type: "application/json",
        schema: {
          type: "object",
          properties: {
            explanation: {
              type: "string",
              description: "A concise summary of what the code does.",
            },
            vulnerability: {
              type: "string",
              description: "Potential logic flaws identified in the snippet.",
            },
            patchSuggestion: {
              type: "string",
              description: "Specific Smali instructions to modify the logic.",
            },
          },
          required: ["explanation", "vulnerability", "patchSuggestion"],
        },
      },
      store: false,
    });

    const parsed = parseJsonResponse<{
      explanation?: unknown;
      vulnerability?: unknown;
      patchSuggestion?: unknown;
    }>(interaction.output_text);

    if (typeof parsed.explanation !== "string") {
      res.status(502).json({ error: "AI model returned an unexpected response format." });
      return;
    }

    res.json({
      explanation: parsed.explanation,
      vulnerability: typeof parsed.vulnerability === "string" ? parsed.vulnerability : undefined,
      patchSuggestion: typeof parsed.patchSuggestion === "string" ? parsed.patchSuggestion : undefined,
    });
  } catch (error) {
    console.error("Server /api/gemini/analyze error:", error);
    const mapped = mapGeminiError(error);
    res.status(mapped.status).json({ error: mapped.message });
  }
});

app.post("/api/gemini/mod-plan", async (req: Request, res: Response) => {
  try {
    const client = getAIClient();
    if (!client) {
      res.status(500).json({
        error: "GEMINI_API_KEY is not configured on the server. Please set it in Settings > Secrets.",
      });
      return;
    }

    if (!isPlainObject(req.body)) {
      res.status(400).json({ error: "Invalid request payload." });
      return;
    }

    const userPrompt = typeof req.body.userPrompt === "string" ? req.body.userPrompt.trim() : "";
    const rawFiles = Array.isArray(req.body.fileStructureSummary) ? req.body.fileStructureSummary : [];

    if (!userPrompt) {
      res.status(400).json({ error: "A modification command is required." });
      return;
    }
    if (userPrompt.length > MAX_PROMPT_LENGTH) {
      res.status(400).json({ error: "Modification command exceeds the maximum allowed length." });
      return;
    }

    const fileStructureSummary = rawFiles
      .filter((item): item is string => typeof item === "string")
      .slice(0, MAX_FILES_SUMMARY)
      .map((item) => item.slice(0, MAX_FILE_PATH_LENGTH));

    const prompt = `User Command: "${userPrompt}"

Available Top-Level Files:
${fileStructureSummary.slice(0, 50).join(", ")}... (and typical Android structure)

Convert the user's natural language command into a list of specific FILE OPERATIONS.
Supported Operations: REPLACE (Regex replacement), APPEND (Add to end), DELETE (Remove file).

Rules:
1. For changing app name, usually target 'AndroidManifest.xml' (android:label) or 'res/values/strings.xml' (app_name).
2. For enabling debug, target 'AndroidManifest.xml' (android:debuggable).
3. Return a JSON object matching the ModPlan schema.`;

    const interaction = await client.interactions.create({
      model: MODEL_NAME,
      input: prompt,
      system_instruction:
        "You are an autonomous Android APK Modding Engine (Seyir Modu). Respond only with valid JSON matching the requested schema.",
      response_format: {
        type: "text",
        mime_type: "application/json",
        schema: {
          type: "object",
          properties: {
            summary: {
              type: "string",
              description: "Short summary of the planned modification.",
            },
            actions: {
              type: "array",
              items: {
                type: "object",
                properties: {
                  targetFile: {
                    type: "string",
                    description: "Target file path inside the APK archive.",
                  },
                  operation: {
                    type: "string",
                    enum: ["REPLACE", "APPEND", "DELETE"],
                    description: "File operation to execute.",
                  },
                  searchPattern: {
                    type: "string",
                    description: "Regex pattern for REPLACE operations.",
                  },
                  replacementContent: {
                    type: "string",
                    description: "Replacement or appended text content.",
                  },
                  description: {
                    type: "string",
                    description: "Human-readable description of this action.",
                  },
                },
                required: ["targetFile", "operation", "description"],
              },
            },
          },
          required: ["summary", "actions"],
        },
      },
      store: false,
    });

    const parsed = parseJsonResponse<{
      summary?: unknown;
      actions?: unknown;
    }>(interaction.output_text);

    if (typeof parsed.summary !== "string" || !Array.isArray(parsed.actions)) {
      res.status(502).json({ error: "AI model returned an unexpected mod plan format." });
      return;
    }

    const allowedOps = new Set(["REPLACE", "APPEND", "DELETE"]);
    const actions = parsed.actions
      .filter((action): action is Record<string, unknown> => isPlainObject(action))
      .map((action) => {
        const operation = typeof action.operation === "string" && allowedOps.has(action.operation)
          ? (action.operation as "REPLACE" | "APPEND" | "DELETE")
          : null;
        if (!operation || typeof action.targetFile !== "string" || typeof action.description !== "string") {
          return null;
        }
        return {
          targetFile: action.targetFile,
          operation,
          searchPattern: typeof action.searchPattern === "string" ? action.searchPattern : undefined,
          replacementContent: typeof action.replacementContent === "string" ? action.replacementContent : undefined,
          description: action.description,
        };
      })
      .filter((action): action is NonNullable<typeof action> => action !== null);

    res.json({
      summary: parsed.summary,
      actions,
    });
  } catch (error) {
    console.error("Server /api/gemini/mod-plan error:", error);
    const mapped = mapGeminiError(error);
    res.status(mapped.status).json({ error: mapped.message });
  }
});

// Return JSON 404 for unknown API routes
app.use("/api", (_req: Request, res: Response) => {
  res.status(404).json({ error: "API route not found." });
});

async function startServer() {
  const distDir = path.resolve(__dirname, "dist");
  const distIndex = path.join(distDir, "index.html");
  const isProd =
    process.env.NODE_ENV === "production" ||
    (!process.argv.includes("--dev") &&
      process.env.NODE_ENV !== "development" &&
      fs.existsSync(distIndex));

  if (!isProd) {
    const { createServer: createViteServer } = await import("vite");
    const vite = await createViteServer({
      server: {
        middlewareMode: true,
        hmr: false,
      },
      appType: "spa",
    });
    app.use(vite.middlewares);
  } else {
    app.use(express.static(distDir));
    app.use((req: Request, res: Response, next: NextFunction) => {
      if (req.method !== "GET" || req.path.startsWith("/api")) {
        next();
        return;
      }
      if (fs.existsSync(distIndex)) {
        res.sendFile(distIndex);
      } else {
        res.status(503).send("Build artifacts not found. Run npm run build first.");
      }
    });
  }

  app.listen(PORT, HOST, () => {
    console.log(`Server listening on http://${HOST}:${PORT} (${isProd ? "production" : "development"})`);
  });
}

startServer().catch((error) => {
  console.error("Failed to start server:", error);
  process.exit(1);
});
