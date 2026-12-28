export enum AppState {
  IDLE = 'IDLE',
  UPLOADING = 'UPLOADING',
  PROCESSING = 'PROCESSING',
  WORKSPACE = 'WORKSPACE',
  RUNNING = 'RUNNING'
}

export enum FileType {
  FOLDER = 'FOLDER',
  SMALI = 'SMALI',
  XML = 'XML',
  PNG = 'PNG',
  UNKNOWN = 'UNKNOWN'
}

export interface FileNode {
  id: string; // This will now be the ZIP path for files
  name: string;
  type: FileType;
  path?: string; // Full path in zip
  children?: FileNode[];
  isOpen?: boolean;
  content?: string;
}

export interface LogEntry {
  id: string;
  timestamp: string;
  level: 'INFO' | 'WARN' | 'ERROR' | 'SUCCESS';
  message: string;
  tool: 'System' | 'Apktool' | 'Baksmali' | 'Ghidra' | 'Signer' | 'ZipEngine' | 'SeyirModu';
}

export interface Tab {
  id: string;
  title: string;
  type: 'EDITOR' | 'HEX' | 'ANALYSIS';
  path: string;
}

export interface AnalysisResult {
  explanation: string;
  vulnerability?: string;
  patchSuggestion?: string;
}

export interface AppAnalysis {
  packageName: string;
  versionCode: string;
  versionName: string;
  permissions: string[];
  activities: string[];
  isBinary: boolean;
  totalFiles: number;
}

export interface SigningConfig {
  v1: boolean;
  v2: boolean;
  v3: boolean;
  keystorePass: string;
  keyAlias: string;
}

// Cruise Mode / Seyir Modu Types
export interface ModAction {
  targetFile: string; // e.g., "AndroidManifest.xml" or regex like "res/values/strings.xml"
  operation: 'REPLACE' | 'APPEND' | 'DELETE';
  searchPattern?: string; // Regex string for finding text
  replacementContent?: string; // Text to insert
  description: string;
}

export interface ModPlan {
  actions: ModAction[];
  summary: string;
}