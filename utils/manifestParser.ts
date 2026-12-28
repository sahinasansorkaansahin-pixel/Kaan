import { AppAnalysis } from '../types';

// Helper to read strings from AXML String Pool
function parseStringsFromBinary(buffer: Uint8Array): string[] {
  const view = new DataView(buffer.buffer, buffer.byteOffset, buffer.byteLength);
  
  // AXML Header: 0x03000800 (LE) -> 0x00080003
  const magic = view.getUint32(0, true);
  if (magic !== 0x00080003) return [];

  let cursor = 8; // Skip Header (4) + File Size (4)

  // Find String Pool Chunk
  while (cursor < view.byteLength) {
      const chunkType = view.getUint16(cursor, true);
      const chunkSize = view.getUint32(cursor + 4, true);

      if (chunkType === 0x001C) { // RES_STRING_POOL_TYPE
          const stringCount = view.getUint32(cursor + 8, true);
          const styleCount = view.getUint32(cursor + 12, true);
          const flags = view.getUint32(cursor + 16, true);
          const stringPoolOffset = view.getUint32(cursor + 20, true);
          // const stylePoolOffset = view.getUint32(cursor + 24, true);

          const strings: string[] = [];
          const offsetsStart = cursor + 28;
          const stringsStart = cursor + stringPoolOffset;

          const isUtf8 = (flags & 0x0100) !== 0;

          for (let i = 0; i < stringCount; i++) {
              const offset = view.getUint32(offsetsStart + i * 4, true);
              const strAbsStart = stringsStart + offset;
              
              if (strAbsStart >= view.byteLength) break;

              let str = "";
              if (isUtf8) {
                  // UTF-8 logic (simplified, AXML uses length prefixes)
                  // First byte is length, or high-bit logic.
                  // For simplicity in this demo, we assume standard length prefix or null termination scan for robustness
                  let len = view.getUint8(strAbsStart);
                  let dataStart = strAbsStart + 1;
                  if ((len & 0x80) !== 0) {
                      len = ((len & 0x7F) << 8) | view.getUint8(strAbsStart + 1);
                      dataStart++;
                  }
                  // Actual parsing often tricky with AXML UTF8, scanning for null usually safer for pure extraction
                  let k = 0;
                  // Skip the second length field (string length vs byte length) logic often present
                  dataStart++; 
                  
                  while (true) {
                      const charCode = view.getUint8(dataStart + k);
                      if (charCode === 0) break;
                      str += String.fromCharCode(charCode);
                      k++;
                      if (k > 1000) break; // Safety
                  }
              } else {
                  // UTF-16LE
                  // Length is 16-bit
                  let len = view.getUint16(strAbsStart, true);
                  let dataStart = strAbsStart + 2;
                  
                  // Handle large lengths (high bit set)
                  if ((len & 0x8000) !== 0) {
                      // High/Low surrogate logic or extended length
                      // For this robust extractor, just read until null terminator
                      len = ((len & 0x7FFF) << 16) | view.getUint16(strAbsStart + 2, true);
                      dataStart += 2;
                  }

                  // Scan until 0x0000
                  let k = 0;
                  while (true) {
                      if (dataStart + k * 2 + 1 >= view.byteLength) break;
                      const charCode = view.getUint16(dataStart + k * 2, true);
                      if (charCode === 0) break;
                      str += String.fromCharCode(charCode);
                      k++;
                      if (k > 1000) break; // Safety
                  }
              }
              strings.push(str);
          }
          return strings;
      }
      cursor += chunkSize;
  }
  return [];
}

export const parseManifest = (content: string | Uint8Array, totalFiles: number): AppAnalysis => {
  let strings: string[] = [];
  let isBinary = false;

  if (content instanceof Uint8Array) {
    // Check for binary XML header (0x03 0x00 0x08 0x00) which is 0x00080003 in Little Endian
    const view = new DataView(content.buffer, content.byteOffset, content.byteLength);
    const magic = view.getUint32(0, true);
    
    if (magic === 0x00080003) {
      isBinary = true;
      strings = parseStringsFromBinary(content);
    } else {
      // Fallback: try to decode as text
      const textDecoder = new TextDecoder('utf-8');
      content = textDecoder.decode(content);
    }
  }

  if (isBinary) {
     // Heuristic Analysis of Strings
     // Package names: "com.example.app"
     const packageName = strings.find(s => /^[a-z][a-z0-9_]*(\.[a-z][a-z0-9_]*)+$/.test(s) && !s.startsWith('android.') && !s.startsWith('androidx.') && !s.startsWith('com.google.') && !s.startsWith('res/')) || 'com.unknown.binary';
     
     const permissions = strings.filter(s => s.startsWith('android.permission.') || (s.includes('.permission.') && s.includes('.')));
     const activities = strings.filter(s => s.endsWith('Activity') && (s.startsWith('.') || s.includes('.')));

     return {
       packageName,
       versionCode: 'Detected (AXML)',
       versionName: 'Detected (AXML)',
       permissions,
       activities,
       isBinary: true,
       totalFiles
     };
  }

  // Text Parsing (Source Code)
  const textContent = content as string;
  const packageMatch = textContent.match(/package="([^"]+)"/);
  const vCodeMatch = textContent.match(/android:versionCode="([^"]+)"/);
  const vNameMatch = textContent.match(/android:versionName="([^"]+)"/);
  
  const permissions = [...textContent.matchAll(/<uses-permission[^>]*android:name="([^"]+)"/g)].map(m => m[1]);
  const activities = [...textContent.matchAll(/<activity[^>]*android:name="([^"]+)"/g)].map(m => m[1]);

  return {
    packageName: packageMatch ? packageMatch[1] : 'unknown.package',
    versionCode: vCodeMatch ? vCodeMatch[1] : '1',
    versionName: vNameMatch ? vNameMatch[1] : '1.0',
    permissions: permissions.length > 0 ? permissions : ['No permissions found'],
    activities,
    isBinary: false,
    totalFiles
  };
};