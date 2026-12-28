import React from 'react';
import { AppAnalysis } from '../types';
import { Shield, Activity, FileBox, Layers, AlertTriangle } from 'lucide-react';

interface Props {
  data: AppAnalysis;
}

export const AnalysisDashboard: React.FC<Props> = ({ data }) => {
  return (
    <div className="h-full bg-[#111] overflow-y-auto p-8">
      <div className="max-w-4xl mx-auto space-y-6">
        
        {/* Header Stats */}
        <div className="grid grid-cols-1 md:grid-cols-2 gap-4">
          <div className="bg-[#1a1a1a] border border-gray-800 p-6 rounded-xl flex items-start gap-4">
             <div className="p-3 bg-blue-900/30 rounded-lg">
                <FileBox className="w-8 h-8 text-blue-400" />
             </div>
             <div>
               <h3 className="text-gray-400 text-sm font-bold uppercase">Package Info</h3>
               <div className="text-xl font-mono text-white mt-1 break-all">{data.packageName}</div>
               <div className="text-sm text-gray-500 mt-1">
                 Ver: {data.versionName} ({data.versionCode})
               </div>
             </div>
          </div>
          
          <div className="bg-[#1a1a1a] border border-gray-800 p-6 rounded-xl flex items-start gap-4">
             <div className="p-3 bg-purple-900/30 rounded-lg">
                <Layers className="w-8 h-8 text-purple-400" />
             </div>
             <div>
               <h3 className="text-gray-400 text-sm font-bold uppercase">Structure</h3>
               <div className="text-xl font-mono text-white mt-1">{data.totalFiles.toLocaleString()} Files</div>
               <div className="text-sm text-gray-500 mt-1">
                 Manifest Type: <span className={data.isBinary ? "text-yellow-500" : "text-green-500"}>{data.isBinary ? "Binary (AXML)" : "Text (XML)"}</span>
               </div>
             </div>
          </div>
        </div>

        {data.isBinary && (
          <div className="bg-yellow-900/20 border border-yellow-700/50 p-4 rounded-lg flex items-center gap-3">
             <AlertTriangle className="w-5 h-5 text-yellow-500" />
             <span className="text-yellow-200 text-sm">
               This APK uses a compiled Binary AndroidManifest.xml. Deep analysis of permissions and activities is limited in browser mode. 
               Switched to standard binary inspection.
             </span>
          </div>
        )}

        {/* Permissions */}
        <div className="bg-[#1a1a1a] border border-gray-800 rounded-xl overflow-hidden">
           <div className="px-6 py-4 border-b border-gray-800 flex items-center gap-2">
              <Shield className="w-5 h-5 text-green-500" />
              <h3 className="font-bold text-gray-200">Permissions ({data.permissions.length})</h3>
           </div>
           <div className="p-6 grid grid-cols-1 md:grid-cols-2 gap-3">
              {data.permissions.map((perm, idx) => (
                <div key={idx} className="flex items-center gap-2 text-sm text-gray-300 font-mono bg-[#111] p-2 rounded border border-gray-800/50">
                   <div className="w-1.5 h-1.5 rounded-full bg-green-500"></div>
                   {perm.replace('android.permission.', '')}
                </div>
              ))}
           </div>
        </div>

        {/* Activities */}
        <div className="bg-[#1a1a1a] border border-gray-800 rounded-xl overflow-hidden">
           <div className="px-6 py-4 border-b border-gray-800 flex items-center gap-2">
              <Activity className="w-5 h-5 text-orange-500" />
              <h3 className="font-bold text-gray-200">Activities ({data.activities.length})</h3>
           </div>
           <div className="p-6">
              <div className="space-y-2">
                {data.activities.map((act, idx) => (
                  <div key={idx} className="text-sm text-gray-400 font-mono border-b border-gray-800/50 pb-2 last:border-0">
                    {act}
                  </div>
                ))}
                {data.activities.length === 0 && (
                  <div className="text-gray-600 italic">No activities found or manifest is binary.</div>
                )}
              </div>
           </div>
        </div>

      </div>
    </div>
  );
};