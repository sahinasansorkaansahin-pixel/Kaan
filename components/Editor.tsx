import React, { useState } from 'react';
import { Bot, Save, Play, Wand2 } from 'lucide-react';
import { analyzeSmaliCode } from '../services/geminiService';
import { AnalysisResult } from '../types';

interface EditorProps {
  fileName: string;
  content: string;
  onSave: (newContent: string) => void;
}

export const Editor: React.FC<EditorProps> = ({ fileName, content, onSave }) => {
  const [code, setCode] = useState(content);
  const [isAnalyzing, setIsAnalyzing] = useState(false);
  const [analysis, setAnalysis] = useState<AnalysisResult | null>(null);

  const handleAnalyze = async () => {
    setIsAnalyzing(true);
    const result = await analyzeSmaliCode(code, `File: ${fileName}`);
    setAnalysis(result);
    setIsAnalyzing(false);
  };

  const applyPatch = () => {
    if (analysis?.patchSuggestion) {
      // Very naive append for demo purposes, normally would be a precise replace
      const newCode = `${code}\n\n# PATCHED BY AI\n${analysis.patchSuggestion}`;
      setCode(newCode);
    }
  };

  return (
    <div className="flex flex-col h-full bg-[#1e1e1e]">
      {/* Toolbar */}
      <div className="flex items-center justify-between p-2 bg-[#252526] border-b border-gray-700">
        <span className="text-sm text-gray-300 font-mono">{fileName}</span>
        <div className="flex space-x-2">
           <button 
            onClick={handleAnalyze}
            disabled={isAnalyzing}
            className="flex items-center gap-1 px-3 py-1 text-xs bg-indigo-600 hover:bg-indigo-500 text-white rounded transition-colors disabled:opacity-50"
          >
            {isAnalyzing ? <Wand2 className="w-3 h-3 animate-spin" /> : <Bot className="w-3 h-3" />}
            AI Analyze
          </button>
          <button 
            onClick={() => onSave(code)}
            className="flex items-center gap-1 px-3 py-1 text-xs bg-blue-600 hover:bg-blue-500 text-white rounded transition-colors"
          >
            <Save className="w-3 h-3" /> Save
          </button>
        </div>
      </div>

      <div className="flex flex-1 overflow-hidden">
        {/* Editor Area */}
        <textarea
          className="flex-1 w-full h-full bg-[#1e1e1e] text-gray-300 font-mono text-sm p-4 resize-none focus:outline-none leading-relaxed"
          value={code}
          onChange={(e) => setCode(e.target.value)}
          spellCheck={false}
        />

        {/* AI Sidebar Panel */}
        {analysis && (
          <div className="w-80 bg-[#1a1a1a] border-l border-gray-700 flex flex-col overflow-y-auto">
            <div className="p-4 border-b border-gray-700">
              <h3 className="text-sm font-bold text-indigo-400 flex items-center gap-2">
                <Bot className="w-4 h-4" /> AI Analysis
              </h3>
            </div>
            <div className="p-4 space-y-4 text-sm text-gray-300">
              <div>
                <h4 className="font-bold text-gray-400 mb-1 text-xs uppercase">Function Logic</h4>
                <p className="text-gray-400 bg-[#222] p-2 rounded">{analysis.explanation}</p>
              </div>
              
              {analysis.vulnerability && (
                 <div>
                  <h4 className="font-bold text-red-400 mb-1 text-xs uppercase">Potential Vulnerability</h4>
                  <p className="text-red-300/80 bg-red-900/20 p-2 rounded border border-red-900/50">{analysis.vulnerability}</p>
                </div>
              )}

              {analysis.patchSuggestion && (
                <div>
                   <h4 className="font-bold text-green-400 mb-1 text-xs uppercase">Suggested Patch</h4>
                   <pre className="bg-black p-2 rounded text-xs text-green-300 whitespace-pre-wrap overflow-x-auto">
                     {analysis.patchSuggestion}
                   </pre>
                   <button 
                    onClick={applyPatch}
                    className="mt-2 w-full py-1 bg-green-700/50 hover:bg-green-600/50 border border-green-600 text-green-200 rounded text-xs transition-colors"
                   >
                     Apply Patch
                   </button>
                </div>
              )}
            </div>
          </div>
        )}
      </div>
    </div>
  );
};
