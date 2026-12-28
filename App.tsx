import React, { useState, useCallback, useRef } from 'react';
import { Upload, FileCode, Play, Terminal as TerminalIcon, Settings, Folder, File, Cpu, Smartphone, ShieldCheck, X, Download, AlertTriangle, Key, Lock, CheckCircle, Zap } from 'lucide-react';
import { AppState, FileNode, FileType, LogEntry, Tab, AppAnalysis, SigningConfig, ModPlan } from './types';
import { Terminal } from './components/Terminal';
import { Editor } from './components/Editor';
import { HexViewer } from './components/HexViewer';
import { AnalysisDashboard } from './components/AnalysisDashboard';
import { CruiseMode } from './components/CruiseMode';
import { processApkFile, getFileContent, repackApk } from './utils/zipManager';
import { parseManifest } from './utils/manifestParser';
import { signApk } from './utils/signingEngine';
import { generateModPlan } from './services/geminiService';
import JSZip from 'jszip';

const App: React.FC = () => {
  const [appState, setAppState] = useState<AppState>(AppState.IDLE);
  const [logs, setLogs] = useState<LogEntry[]>([]);
  const [fileSystem, setFileSystem] = useState<FileNode[]>([]);
  const [openTabs, setOpenTabs] = useState<Tab[]>([]);
  const [activeTabId, setActiveTabId] = useState<string | null>(null);
  const [activeTabData, setActiveTabData] = useState<string | Uint8Array | null>(null);
  const [analysisData, setAnalysisData] = useState<AppAnalysis | null>(null);
  const [originalFileName, setOriginalFileName] = useState<string>('app.apk');
  
  // Build Modal State
  const [showBuildModal, setShowBuildModal] = useState(false);
  const [isBuilding, setIsBuilding] = useState(false);
  const [signingConfig, setSigningConfig] = useState<SigningConfig>({
    v1: true,
    v2: false, // Default off for honesty
    v3: false,
    keystorePass: 'android',
    keyAlias: 'my-key-alias'
  });

  // Seyir Modu State
  const [showCruiseMode, setShowCruiseMode] = useState(false);
  const [cruiseLogs, setCruiseLogs] = useState<string[]>([]);
  const [isCruising, setIsCruising] = useState(false);
  
  const zipRef = useRef<JSZip | null>(null);

  const addLog = useCallback((message: string, level: LogEntry['level'] = 'INFO', tool: LogEntry['tool'] = 'System') => {
    setLogs(prev => [...prev, {
      id: Math.random().toString(36).substr(2, 9),
      timestamp: new Date().toLocaleTimeString(),
      level,
      message,
      tool
    }]);
  }, []);

  const handleFileUpload = async (e: React.ChangeEvent<HTMLInputElement>) => {
    const file = e.target.files?.[0];
    if (!file) return;

    setAppState(AppState.UPLOADING);
    setOriginalFileName(file.name);
    addLog(`Loading: ${file.name} (${(file.size / 1024 / 1024).toFixed(2)} MB)`, 'INFO', 'System');

    try {
      setAppState(AppState.PROCESSING);
      addLog('Reading ZIP directory...', 'INFO', 'ZipEngine');
      
      const { zip, tree } = await processApkFile(file);
      zipRef.current = zip;
      setFileSystem(tree);
      
      addLog(`Parsed ${Object.keys(zip.files).length} files.`, 'SUCCESS', 'ZipEngine');
      
      // Auto Analysis with AXML Support
      const manifestFile = zip.file('AndroidManifest.xml');
      if (manifestFile) {
        addLog('Detected AndroidManifest.xml. Parsing Binary/Text...', 'INFO', 'Apktool');
        const content = await manifestFile.async('uint8array');
        const analysis = parseManifest(content, Object.keys(zip.files).length);
        setAnalysisData(analysis);
        addLog(`Package: ${analysis.packageName} (${analysis.permissions.length} perms)`, 'SUCCESS', 'Apktool');
        
        // Auto-open Analysis Dashboard
        const analysisTab: Tab = { id: 'analysis_dashboard', title: 'APK Analysis', type: 'ANALYSIS', path: '' };
        if (!openTabs.find(t => t.id === 'analysis_dashboard')) {
            setOpenTabs(prev => [analysisTab, ...prev]);
        }
        setActiveTabId('analysis_dashboard');

      } else {
        addLog('AndroidManifest.xml not found! Is this a valid APK?', 'WARN', 'Apktool');
      }
      
      setAppState(AppState.WORKSPACE);

    } catch (error) {
      addLog(`Error parsing APK: ${error}`, 'ERROR', 'System');
      setAppState(AppState.IDLE);
    }
  };

  const loadFileContent = async (node: FileNode) => {
    if (!zipRef.current || !node.path) return;

    try {
      const content = await getFileContent(zipRef.current, node.path);
      const isBinary = content instanceof Uint8Array;
      // Dex and ARSC are typically binary
      const isSpecialBinary = node.name.endsWith('.dex') || node.name.endsWith('.apk') || node.name.endsWith('.arsc');
      
      // If it's AndroidManifest.xml and returned as Uint8Array (binary), open in HEX view by default unless we add a specific AXML viewer later
      const isManifest = node.name.toLowerCase() === 'androidmanifest.xml';

      let type: 'EDITOR' | 'HEX' = 'EDITOR';
      if (isBinary || isSpecialBinary) {
         type = 'HEX';
      }
      
      if (!openTabs.find(t => t.id === node.id)) {
        setOpenTabs(prev => [...prev, {
          id: node.id,
          title: node.name,
          type,
          path: node.path!
        }]);
      }
      
      setActiveTabId(node.id);
      setActiveTabData(content);

    } catch (e) {
      addLog(`Failed to open file: ${e}`, 'ERROR', 'System');
    }
  };

  const handleFileClick = (node: FileNode) => {
    if (node.type === FileType.FOLDER) {
      const toggle = (nodes: FileNode[]): FileNode[] => {
        return nodes.map(n => {
           if (n.id === node.id) return { ...n, isOpen: !n.isOpen };
           if (n.children) return { ...n, children: toggle(n.children) };
           return n;
        });
      };
      setFileSystem(prev => toggle(prev));
    } else {
      loadFileContent(node);
    }
  };

  const handleTabClick = async (tab: Tab) => {
    setActiveTabId(tab.id);
    if (tab.type === 'ANALYSIS') {
      setActiveTabData(null);
      return;
    }
    if (zipRef.current && tab.path) {
        const content = await getFileContent(zipRef.current, tab.path);
        setActiveTabData(content);
    }
  };

  const closeTab = (tabId: string, e: React.MouseEvent) => {
    e.stopPropagation();
    setOpenTabs(prev => prev.filter(t => t.id !== tabId));
    if (activeTabId === tabId) {
      setActiveTabId(null);
      setActiveTabData(null);
    }
  };

  const handleFileSave = async (newContent: string) => {
    const tab = openTabs.find(t => t.id === activeTabId);
    if (tab && zipRef.current) {
        zipRef.current.file(tab.path, newContent);
        addLog(`Updated ${tab.title} in memory.`, 'SUCCESS', 'ZipEngine');
        setActiveTabData(newContent);
    }
  };

  const handleBuildAndSign = async () => {
     if (!zipRef.current) return;
     setIsBuilding(true);
     setLogs([]); // Clear logs for the build process
     addLog("Starting Realtime Build Process...", 'INFO', 'System');
     
     try {
         // 1. Sign (REAL computation)
         await signApk(zipRef.current, signingConfig, (msg) => addLog(msg, 'INFO', 'Signer'));
         
         // 2. Repack
         addLog("Repacking ZIP structure...", 'INFO', 'ZipEngine');
         // We use store (0) or deflate (typical) based on file type in real implementation.
         // JSZip defaults to deflate.
         const blob = await repackApk(zipRef.current);
         addLog(`Build Success! Final APK size: ${(blob.size / 1024 / 1024).toFixed(2)} MB`, 'SUCCESS', 'System');
         
         // 3. Download
         const url = URL.createObjectURL(blob);
         const a = document.createElement('a');
         a.href = url;
         
         // Smart naming based on original file
         const namePart = originalFileName.replace('.apk', '');
         a.download = `${namePart}_MOD.apk`;
         
         document.body.appendChild(a);
         a.click();
         document.body.removeChild(a);
         URL.revokeObjectURL(url);
         
         setShowBuildModal(false);
     } catch (e) {
         addLog(`Build failed: ${e}`, 'ERROR', 'System');
     } finally {
         setIsBuilding(false);
     }
  };

  // --- SEYIR MODU LOGIC ---
  const executeCruiseCommand = async (prompt: string) => {
    if (!zipRef.current) return;
    setIsCruising(true);
    setCruiseLogs(prev => [...prev, `USER: "${prompt}"`, "Analyzing intent..."]);

    try {
      // 1. Get simple file list for AI context
      const fileNames = Object.keys(zipRef.current.files);
      
      // 2. Generate Plan
      const plan = await generateModPlan(prompt, fileNames);
      setCruiseLogs(prev => [...prev, `PLAN: ${plan.summary}`]);
      addLog(`Seyir Modu Plan: ${plan.summary}`, 'INFO', 'SeyirModu');

      // 3. Execute Actions
      for (const action of plan.actions) {
         setCruiseLogs(prev => [...prev, `EXEC: ${action.description} on ${action.targetFile}`]);
         
         // Find actual file path
         let targetPath = action.targetFile;
         if (!zipRef.current.files[targetPath]) {
            const match = fileNames.find(f => f.includes(targetPath));
            if (match) targetPath = match;
            else {
              setCruiseLogs(prev => [...prev, `ERROR: File ${action.targetFile} not found.`]);
              continue;
            }
         }

         const file = zipRef.current.file(targetPath);
         if (!file) continue;

         // Check if file is binary (like Manifest)
         // Seyir Modu simple text replacement is risky for Binary XML.
         // We should convert to text, replace, and warn? 
         // Realistically, we cannot edit AXML with Regex. 
         // We will attempt read as string.
         const content = await file.async('string');
         
         if (action.operation === 'REPLACE' && action.searchPattern && action.replacementContent) {
            try {
               const regex = new RegExp(action.searchPattern, 'g');
               // Basic safety: Don't edit binary files with regex
               if (content.charCodeAt(0) === 0x03 && content.charCodeAt(1) === 0x00) {
                   setCruiseLogs(prev => [...prev, `FAIL: Cannot regex edit Binary XML. Use 'Build' to repack.`]);
                   continue;
               }

               const newContent = content.replace(regex, action.replacementContent);
               
               if (newContent === content) {
                 setCruiseLogs(prev => [...prev, `WARN: Pattern "${action.searchPattern}" not found in file.`]);
               } else {
                 zipRef.current.file(targetPath, newContent);
                 setCruiseLogs(prev => [...prev, `SUCCESS: Modified ${targetPath}`]);
                 addLog(`Modified ${targetPath} via Seyir Modu`, 'SUCCESS', 'SeyirModu');
               }
            } catch (regexErr) {
               setCruiseLogs(prev => [...prev, `ERROR: Invalid Regex ${regexErr}`]);
            }
         } else if (action.operation === 'APPEND' && action.replacementContent) {
            const newContent = content + "\n" + action.replacementContent;
            zipRef.current.file(targetPath, newContent);
            setCruiseLogs(prev => [...prev, `SUCCESS: Appended to ${targetPath}`]);
         }
      }
      
      setCruiseLogs(prev => [...prev, "DONE: All actions completed."]);

    } catch (e) {
      setCruiseLogs(prev => [...prev, `ERROR: ${e}`]);
      addLog(`Seyir Modu Failed: ${e}`, 'ERROR', 'SeyirModu');
    } finally {
      setIsCruising(false);
    }
  };


  // Render Views
  if (appState === AppState.IDLE) {
    return (
      <div className="h-screen bg-black flex items-center justify-center relative overflow-hidden">
        <div className="absolute inset-0 bg-[linear-gradient(to_right,#111_1px,transparent_1px),linear-gradient(to_bottom,#111_1px,transparent_1px)] bg-[size:24px_24px] pointer-events-none"></div>
        <div className="z-10 text-center space-y-8 p-12 border border-gray-800 bg-[#0a0a0a]/90 backdrop-blur-xl rounded-2xl shadow-2xl max-w-2xl w-full">
           <div className="flex justify-center mb-6">
             <div className="w-20 h-20 bg-gradient-to-tr from-green-500 to-emerald-700 rounded-2xl flex items-center justify-center shadow-lg shadow-green-900/50">
               <Cpu className="w-10 h-10 text-white" />
             </div>
           </div>
           <div>
             <h1 className="text-4xl font-bold bg-clip-text text-transparent bg-gradient-to-r from-white to-gray-400 mb-2">APK MODDER PRO</h1>
             <p className="text-gray-500 font-mono text-sm">Direct APK Analysis & Cryptographic Engine</p>
           </div>
           <div className="grid grid-cols-2 gap-4 text-left">
              <div className="p-4 bg-[#111] rounded border border-gray-800">
                <ShieldCheck className="w-6 h-6 text-green-500 mb-2" />
                <h3 className="font-bold text-gray-200">Real Hashing</h3>
                <p className="text-xs text-gray-500 mt-1">Computes actual SHA-1 digests for files.</p>
              </div>
              <div className="p-4 bg-[#111] rounded border border-gray-800">
                <Lock className="w-6 h-6 text-purple-500 mb-2" />
                <h3 className="font-bold text-gray-200">AXML Parser</h3>
                <p className="text-xs text-gray-500 mt-1">Decodes binary manifests to find package name.</p>
              </div>
           </div>
           <label className="block w-full cursor-pointer group">
              <div className="flex items-center justify-center w-full h-32 border-2 border-dashed border-gray-700 rounded-xl hover:border-green-500 hover:bg-green-900/10 transition-all">
                <div className="flex flex-col items-center">
                  <Upload className="w-8 h-8 text-gray-400 group-hover:text-green-500 mb-2 transition-colors" />
                  <span className="text-sm text-gray-400 font-medium">Select .APK file to parse</span>
                </div>
              </div>
              <input type="file" className="hidden" accept=".apk" onChange={handleFileUpload} />
           </label>
           <div className="text-xs text-gray-600 font-mono">
             * Files are processed locally. No server upload.
           </div>
        </div>
      </div>
    );
  }

  if (appState === AppState.UPLOADING || appState === AppState.PROCESSING) {
    return (
      <div className="h-screen bg-black flex flex-col items-center justify-center font-mono">
        <div className="w-96 space-y-4">
          <div className="flex justify-between text-xs text-green-500">
             <span>PROCESSING...</span>
             <span>REALTIME</span>
          </div>
          <div className="h-1 bg-gray-800 w-full overflow-hidden rounded-full">
            <div className="h-full bg-green-500 animate-[pulse_0.5s_ease-in-out_infinite] w-full"></div>
          </div>
          <div className="bg-[#111] p-2 rounded border border-gray-800 h-32 overflow-hidden text-xs text-gray-500">
             {logs.slice(-5).map(l => <div key={l.id}>{`> ${l.message}`}</div>)}
          </div>
        </div>
      </div>
    );
  }

  // WORKSPACE VIEW
  const renderFileTree = (nodes: FileNode[], depth = 0) => {
    return nodes.map(node => (
      <div key={node.id}>
        <div 
          className={`flex items-center py-1 px-2 cursor-pointer hover:bg-gray-800 text-sm ${depth > 0 ? 'ml-4' : ''} ${activeTabId === node.id ? 'bg-gray-800 text-blue-400' : 'text-gray-400'}`}
          onClick={() => handleFileClick(node)}
        >
          {node.type === FileType.FOLDER ? (
             <Folder className={`w-4 h-4 mr-2 ${node.isOpen ? 'text-yellow-500' : 'text-yellow-600'}`} />
          ) : (
             <FileCode className="w-4 h-4 mr-2 text-blue-400" />
          )}
          <span className="truncate">{node.name}</span>
        </div>
        {node.children && node.isOpen && renderFileTree(node.children, depth + 1)}
      </div>
    ));
  };

  return (
    <div className="flex flex-col h-screen bg-[#0e0e0e] text-white overflow-hidden relative">
      
      {/* SEYIR MODU (CRUISE MODE) */}
      {showCruiseMode && (
        <CruiseMode 
          onClose={() => setShowCruiseMode(false)}
          onExecute={executeCruiseCommand}
          isProcessing={isCruising}
          logs={cruiseLogs}
        />
      )}

      {/* Build & Sign Modal */}
      {showBuildModal && (
        <div className="absolute inset-0 bg-black/80 backdrop-blur-sm z-50 flex items-center justify-center">
           <div className="bg-[#1a1a1a] border border-gray-700 w-full max-w-lg rounded-xl shadow-2xl p-6">
              <div className="flex justify-between items-center mb-6">
                 <h2 className="text-xl font-bold flex items-center gap-2">
                   <Key className="w-5 h-5 text-yellow-500" />
                   Build & Sign Configuration
                 </h2>
                 {!isBuilding && <button onClick={() => setShowBuildModal(false)}><X className="w-5 h-5 text-gray-500 hover:text-white" /></button>}
              </div>
              
              <div className="space-y-4 mb-8">
                 <div className="p-4 bg-black/50 rounded-lg border border-gray-800">
                    <label className="text-sm font-bold text-gray-300 mb-2 block flex items-center gap-2">
                        <Lock className="w-4 h-4 text-green-500" /> 
                        Signature Schemes
                    </label>
                    <div className="space-y-3">
                       <label className="flex items-start gap-3 cursor-pointer">
                          <input type="checkbox" checked={signingConfig.v1} onChange={e => setSigningConfig({...signingConfig, v1: e.target.checked})} className="accent-green-500 mt-1" />
                          <div>
                            <span className="text-sm text-white font-medium block">V1 (JAR Signature)</span>
                            <span className="text-xs text-gray-500 block">Computes real SHA-1 hashes of all files. Generates MANIFEST.MF and CERT.SF.</span>
                          </div>
                       </label>
                       <label className="flex items-start gap-3 cursor-pointer opacity-70">
                          <input type="checkbox" checked={signingConfig.v2} onChange={e => setSigningConfig({...signingConfig, v2: e.target.checked})} className="accent-green-500 mt-1" />
                          <div>
                             <span className="text-sm text-white font-medium block">V2 (Full APK Signature)</span>
                             <span className="text-xs text-yellow-600 block">Requires zipalign (binary alignment). Disabled to prevent corrupt APK generation in browser.</span>
                          </div>
                       </label>
                       <label className="flex items-start gap-3 cursor-pointer opacity-70">
                          <input type="checkbox" checked={signingConfig.v3} onChange={e => setSigningConfig({...signingConfig, v3: e.target.checked})} className="accent-green-500 mt-1" />
                          <div>
                             <span className="text-sm text-white font-medium block">V3 (Key Rotation)</span>
                             <span className="text-xs text-yellow-600 block">Requires binary patching of Central Directory.</span>
                          </div>
                       </label>
                    </div>
                 </div>

                 <div className="bg-blue-900/20 border border-blue-800 p-3 rounded flex gap-3 items-start">
                     <CheckCircle className="w-5 h-5 text-blue-400 shrink-0 mt-0.5" />
                     <div className="text-xs text-blue-200">
                         We will generate a fresh 2048-bit RSA Key Pair using your browser's Web Crypto API to sign the digests.
                     </div>
                 </div>
              </div>

              <div className="flex gap-3">
                 <button 
                   onClick={() => setShowBuildModal(false)}
                   disabled={isBuilding}
                   className="flex-1 py-2 rounded-lg bg-gray-800 hover:bg-gray-700 text-gray-300 text-sm font-bold disabled:opacity-50"
                 >
                   Cancel
                 </button>
                 <button 
                   onClick={handleBuildAndSign}
                   disabled={isBuilding}
                   className="flex-1 py-2 rounded-lg bg-green-700 hover:bg-green-600 text-white text-sm font-bold flex items-center justify-center gap-2 disabled:opacity-50 shadow-[0_0_15px_rgba(22,163,74,0.4)]"
                 >
                   {isBuilding ? <span className="animate-spin w-4 h-4 border-2 border-white/30 border-t-white rounded-full"></span> : <Key className="w-4 h-4" />}
                   {isBuilding ? 'Hashing & Signing...' : 'Generate Signed APK'}
                 </button>
              </div>
           </div>
        </div>
      )}

      {/* Header */}
      <header className="h-12 bg-[#181818] border-b border-black flex items-center justify-between px-4">
        <div className="flex items-center gap-2">
          <Cpu className="w-5 h-5 text-green-500" />
          <span className="font-bold text-sm tracking-wider text-gray-200">MODDER PRO <span className="text-xs text-gray-500 font-normal ml-2">Direct Mode</span></span>
        </div>
        <div className="flex items-center gap-4">
           {analysisData && (
              <div className="text-xs text-gray-500 font-mono hidden md:block">
                 PKG: {analysisData.packageName}
              </div>
           )}
           <button 
             onClick={() => setShowCruiseMode(true)}
             className="flex items-center gap-2 px-4 py-1.5 bg-green-900/40 hover:bg-green-800 text-green-400 text-xs font-bold rounded transition-colors border border-green-800"
           >
             <Zap className="w-3 h-3 fill-current" /> SEYİR MODU
           </button>
           <button 
             onClick={() => setShowBuildModal(true)}
             className="flex items-center gap-2 px-4 py-1.5 bg-blue-700 hover:bg-blue-600 text-white text-xs font-bold rounded transition-colors shadow-[0_0_10px_rgba(59,130,246,0.3)]"
           >
             <Download className="w-3 h-3 fill-current" /> BUILD
           </button>
        </div>
      </header>

      <div className="flex flex-1 overflow-hidden">
        {/* Sidebar */}
        <div className="w-64 bg-[#111] border-r border-black flex flex-col">
          <div className="p-2 text-xs font-bold text-gray-500 uppercase tracking-wider bg-[#1a1a1a] flex justify-between">
            <span>Package Explorer</span>
            <span className="text-[10px] text-gray-600 px-1 border border-gray-700 rounded">ZIP</span>
          </div>
          <div className="flex-1 overflow-y-auto font-mono">
             {renderFileTree(fileSystem)}
          </div>
        </div>

        {/* Main Content */}
        <div className="flex-1 flex flex-col min-w-0 bg-[#1e1e1e]">
           {/* Tabs */}
           <div className="flex bg-[#111] border-b border-black overflow-x-auto no-scrollbar h-9">
              {openTabs.map(tab => (
                <div 
                  key={tab.id}
                  onClick={() => handleTabClick(tab)}
                  className={`group flex items-center gap-2 px-4 border-r border-black cursor-pointer select-none min-w-[120px] max-w-[200px] h-full ${
                    activeTabId === tab.id ? 'bg-[#1e1e1e] text-gray-100 border-t-2 border-t-green-500' : 'text-gray-500 hover:bg-[#161616]'
                  }`}
                >
                  <span className="truncate text-xs flex-1 flex items-center gap-1">
                     {tab.type === 'ANALYSIS' && <ShieldCheck className="w-3 h-3 text-green-500" />}
                     {tab.title}
                  </span>
                  <X 
                    className="w-3 h-3 opacity-0 group-hover:opacity-100 hover:text-white" 
                    onClick={(e) => closeTab(tab.id, e)}
                  />
                </div>
              ))}
           </div>

           {/* Editor / Viewer */}
           <div className="flex-1 relative overflow-hidden">
             {activeTabId ? (
                (() => {
                  const activeTab = openTabs.find(t => t.id === activeTabId);
                  
                  if (activeTab?.type === 'ANALYSIS' && analysisData) {
                     return <AnalysisDashboard data={analysisData} />;
                  }

                  if (activeTab?.type === 'HEX' && activeTabData) {
                     return <HexViewer data={activeTabData as Uint8Array} />;
                  }
                  
                  if (activeTab?.type === 'EDITOR' && typeof activeTabData === 'string') {
                    return (
                      <Editor 
                        key={activeTabId} 
                        fileName={activeTab?.title || ''} 
                        content={activeTabData}
                        onSave={handleFileSave}
                      />
                    );
                  }
                  
                  return null;
                })()
             ) : (
                <div className="absolute inset-0 flex items-center justify-center text-gray-700 select-none">
                   <div className="text-center">
                     <AlertTriangle className="w-12 h-12 mx-auto mb-4 opacity-20 text-yellow-500" />
                     <h3 className="text-lg font-bold text-gray-600">No File Selected</h3>
                     <p className="text-sm text-gray-600 mt-2 max-w-md mx-auto">
                       Select a file from the explorer to view its contents.
                     </p>
                   </div>
                </div>
             )}
           </div>

           {/* Terminal Panel */}
           <div className="h-48 border-t border-black">
              <Terminal logs={logs} />
           </div>
        </div>
      </div>
    </div>
  );
};

export default App;