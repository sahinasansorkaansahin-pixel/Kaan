import React, { useEffect, useRef } from 'react';
import { LogEntry } from '../types';

interface TerminalProps {
  logs: LogEntry[];
}

export const Terminal: React.FC<TerminalProps> = ({ logs }) => {
  const scrollRef = useRef<HTMLDivElement>(null);

  useEffect(() => {
    if (scrollRef.current) {
      scrollRef.current.scrollTop = scrollRef.current.scrollHeight;
    }
  }, [logs]);

  return (
    <div className="flex flex-col h-full bg-[#0a0a0a] border-t border-gray-800 font-mono text-xs">
      <div className="flex items-center justify-between px-4 py-1 bg-[#1a1a1a] border-b border-gray-800">
        <span className="text-gray-400">CONSOLE OUTPUT</span>
        <div className="flex space-x-2">
           <div className="w-2 h-2 rounded-full bg-red-500"></div>
           <div className="w-2 h-2 rounded-full bg-yellow-500"></div>
           <div className="w-2 h-2 rounded-full bg-green-500"></div>
        </div>
      </div>
      <div className="flex-1 overflow-y-auto p-2 space-y-1" ref={scrollRef}>
        {logs.map((log) => (
          <div key={log.id} className="flex">
            <span className="text-gray-500 min-w-[80px]">{log.timestamp}</span>
            <span className={`min-w-[80px] font-bold ${
              log.tool === 'Apktool' ? 'text-blue-400' :
              log.tool === 'Baksmali' ? 'text-purple-400' :
              log.tool === 'Ghidra' ? 'text-orange-400' :
              log.tool === 'System' ? 'text-gray-300' : 'text-green-400'
            }`}>
              [{log.tool}]
            </span>
            <span className={`${
              log.level === 'ERROR' ? 'text-red-500' :
              log.level === 'WARN' ? 'text-yellow-500' :
              log.level === 'SUCCESS' ? 'text-green-500' :
              'text-gray-300'
            }`}>
              {log.message}
            </span>
          </div>
        ))}
      </div>
    </div>
  );
};
