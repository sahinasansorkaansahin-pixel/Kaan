import React, { useState } from 'react';
import { Zap, Send, Bot, Terminal, CheckCircle, XCircle, Loader2 } from 'lucide-react';
import { ModPlan } from '../types';

interface CruiseModeProps {
  onExecute: (prompt: string) => Promise<void>;
  isProcessing: boolean;
  onClose: () => void;
  logs: string[];
}

export const CruiseMode: React.FC<CruiseModeProps> = ({ onExecute, isProcessing, onClose, logs }) => {
  const [prompt, setPrompt] = useState('');

  const handleSubmit = (e: React.FormEvent) => {
    e.preventDefault();
    if (prompt.trim()) {
      onExecute(prompt);
    }
  };

  return (
    <div className="absolute inset-0 z-50 bg-black/90 backdrop-blur-md flex items-center justify-center p-4">
      <div className="w-full max-w-2xl bg-[#0f0f0f] border border-green-500/30 rounded-2xl shadow-[0_0_50px_rgba(34,197,94,0.1)] overflow-hidden flex flex-col max-h-[80vh]">
        
        {/* Header */}
        <div className="p-6 border-b border-gray-800 bg-[#151515] flex justify-between items-center">
          <div className="flex items-center gap-3">
            <div className="p-2 bg-green-900/20 rounded-lg animate-pulse">
               <Zap className="w-6 h-6 text-green-400" />
            </div>
            <div>
              <h2 className="text-xl font-bold text-white tracking-tight">Seyir Modu <span className="text-xs text-green-500 font-mono ml-2">v1.0 (AI AUTOPILOT)</span></h2>
              <p className="text-xs text-gray-500">Autonomous Modification Engine</p>
            </div>
          </div>
          <button onClick={onClose} className="text-gray-500 hover:text-white transition-colors">
            <XCircle className="w-6 h-6" />
          </button>
        </div>

        {/* Log Output Area */}
        <div className="flex-1 overflow-y-auto p-6 space-y-3 font-mono text-sm bg-black/50 min-h-[300px]">
           {logs.length === 0 && (
             <div className="flex flex-col items-center justify-center h-full text-gray-700 space-y-4">
               <Bot className="w-12 h-12 opacity-20" />
               <p>Waiting for command...</p>
               <div className="flex gap-2 text-xs">
                 <span className="px-2 py-1 bg-[#1a1a1a] rounded border border-gray-800">"Enable Debug Mode"</span>
                 <span className="px-2 py-1 bg-[#1a1a1a] rounded border border-gray-800">"Change App Name to 'Pro'"</span>
               </div>
             </div>
           )}
           {logs.map((log, idx) => (
             <div key={idx} className="flex gap-3 animate-in fade-in slide-in-from-bottom-2 duration-300">
               <span className="text-green-500/50 select-none">{'>'}</span>
               <span className={`${
                 log.includes('ERROR') ? 'text-red-400' : 
                 log.includes('SUCCESS') ? 'text-green-400' : 
                 log.includes('PLAN') ? 'text-blue-400' : 'text-gray-300'
               }`}>
                 {log}
               </span>
             </div>
           ))}
           {isProcessing && (
             <div className="flex items-center gap-2 text-green-500/70">
               <Loader2 className="w-4 h-4 animate-spin" />
               <span>Processing neural instructions...</span>
             </div>
           )}
        </div>

        {/* Input Area */}
        <div className="p-4 bg-[#151515] border-t border-gray-800">
          <form onSubmit={handleSubmit} className="relative">
            <input 
              type="text" 
              value={prompt}
              onChange={(e) => setPrompt(e.target.value)}
              placeholder="Describe your mod... (e.g., 'Make the app debuggable and change package name')"
              className="w-full bg-[#0a0a0a] text-white border border-gray-700 rounded-xl py-4 pl-5 pr-14 focus:outline-none focus:border-green-500 transition-colors font-mono shadow-inner"
              disabled={isProcessing}
              autoFocus
            />
            <button 
              type="submit" 
              disabled={isProcessing || !prompt.trim()}
              className="absolute right-2 top-2 bottom-2 aspect-square bg-green-600 hover:bg-green-500 text-white rounded-lg flex items-center justify-center transition-all disabled:opacity-50 disabled:cursor-not-allowed"
            >
              {isProcessing ? <Loader2 className="w-5 h-5 animate-spin" /> : <Send className="w-5 h-5" />}
            </button>
          </form>
          <div className="mt-2 flex justify-between text-[10px] text-gray-600 font-mono uppercase">
             <span>Model: Gemini 3 Flash</span>
             <span>Status: Ready</span>
          </div>
        </div>

      </div>
    </div>
  );
};