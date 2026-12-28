import React, { useMemo } from 'react';

interface HexViewerProps {
  data: Uint8Array;
}

export const HexViewer: React.FC<HexViewerProps> = ({ data }) => {
  
  const chunks = useMemo(() => {
    const result = [];
    const chunkSize = 16;
    // Limit to first 16KB for performance in this view
    const limit = Math.min(data.length, 16384); 
    
    for (let i = 0; i < limit; i += chunkSize) {
      const chunk = data.subarray(i, i + chunkSize);
      const offset = i.toString(16).padStart(8, '0');
      
      const bytes = [];
      const ascii = [];
      
      for (let j = 0; j < chunkSize; j++) {
        if (j < chunk.length) {
          const byte = chunk[j];
          bytes.push(byte.toString(16).padStart(2, '0'));
          // Printable ASCII range
          ascii.push(byte >= 32 && byte <= 126 ? String.fromCharCode(byte) : '.');
        } else {
          bytes.push('  ');
          ascii.push(' ');
        }
      }
      
      result.push({ offset, bytes: bytes.join(' '), ascii: ascii.join('') });
    }
    return result;
  }, [data]);

  const isTruncated = data.length > 16384;

  return (
    <div className="h-full bg-[#111] font-mono text-sm flex flex-col">
       <div className="bg-[#1a1a1a] px-4 py-2 border-b border-gray-800 flex justify-between items-center">
         <span className="text-orange-400 font-bold text-xs">BINARY / HEX VIEW</span>
         <span className="text-gray-500 text-xs">{data.length.toLocaleString()} bytes {isTruncated && '(Showing first 16KB)'}</span>
       </div>
       <div className="flex-1 overflow-y-auto p-4 select-none cursor-default">
          <div className="grid grid-cols-[auto_1fr_auto] gap-x-6 gap-y-1 text-xs md:text-sm font-mono">
              {chunks.map((row, idx) => (
                  <React.Fragment key={idx}>
                      <div className="text-blue-500/70 select-all">{row.offset}</div>
                      <div className="text-gray-400 hover:text-white transition-colors cursor-crosshair whitespace-pre">{row.bytes}</div>
                      <div className="text-green-600/70 border-l border-gray-800 pl-4 whitespace-pre">{row.ascii}</div>
                  </React.Fragment>
              ))}
          </div>
          {isTruncated && (
            <div className="mt-4 text-center text-gray-500 italic py-4">
              --- Large file truncated for performance ---
            </div>
          )}
      </div>
    </div>
  );
};
