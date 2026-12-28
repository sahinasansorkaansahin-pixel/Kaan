import { AnalysisResult, ModPlan } from '../types';

async function readErrorMessage(response: Response, fallback: string): Promise<string> {
  try {
    const data = await response.json();
    if (data && typeof data.error === 'string' && data.error.trim()) {
      return data.error;
    }
  } catch {
    // Ignore JSON parsing failure and return fallback message
  }
  return fallback;
}

export const analyzeSmaliCode = async (code: string, context: string): Promise<AnalysisResult> => {
  try {
    const response = await fetch('/api/gemini/analyze', {
      method: 'POST',
      headers: {
        'Content-Type': 'application/json',
      },
      body: JSON.stringify({ code, context }),
    });

    if (!response.ok) {
      const message = await readErrorMessage(
        response,
        'Failed to analyze code. Please try again.'
      );
      return {
        explanation: message,
        vulnerability: 'Unknown',
        patchSuggestion: 'N/A',
      };
    }

    const data = await response.json();
    return data as AnalysisResult;
  } catch (error) {
    console.error('AI Analysis Failed:', error);
    return {
      explanation: 'Failed to analyze code. Check network logs.',
      patchSuggestion: 'N/A',
    };
  }
};

export const generateModPlan = async (
  userPrompt: string,
  fileStructureSummary: string[]
): Promise<ModPlan> => {
  try {
    const response = await fetch('/api/gemini/mod-plan', {
      method: 'POST',
      headers: {
        'Content-Type': 'application/json',
      },
      body: JSON.stringify({ userPrompt, fileStructureSummary }),
    });

    if (!response.ok) {
      const message = await readErrorMessage(
        response,
        'Failed to generate modification plan.'
      );
      throw new Error(message);
    }

    const data = await response.json();
    return data as ModPlan;
  } catch (error) {
    console.error('Seyir Modu Planning Failed:', error);
    throw error;
  }
};