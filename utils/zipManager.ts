import JSZip from 'jszip';
import { FileNode, FileType } from '../types';

export const processApkFile = async (file: File): Promise<{ zip: JSZip, tree: FileNode[] }> => {
  const zip = await JSZip.loadAsync(file);
  const tree: FileNode[] = [];
  
  // Helper to find or create folder path
  const findOrCreateFolder = (nodes: FileNode[], name: string): FileNode => {
    let node = nodes.find(n => n.name === name && n.type === FileType.FOLDER);
    if (!node) {
      node = {
        id: Math.random().toString(36).substr(2, 9),
        name,
        type: FileType.FOLDER,
        children: [],
        isOpen: false
      };
      nodes.push(node);
      // Sort: Folders first, then files
      nodes.sort((a, b) => {
        if (a.type === b.type) return a.name.localeCompare(b.name);
        return a.type === FileType.FOLDER ? -1 : 1;
      });
    }
    return node;
  };

  zip.forEach((relativePath, zipEntry) => {
    const parts = relativePath.split('/');
    let currentLevel = tree;

    // Remove empty strings from trailing slashes in folder paths
    const cleanParts = parts.filter(p => p.length > 0);

    cleanParts.forEach((part, index) => {
      const isLast = index === cleanParts.length - 1;
      
      if (isLast && !zipEntry.dir) {
        // It's a file
        let type = FileType.UNKNOWN;
        if (part.endsWith('.smali')) type = FileType.SMALI;
        else if (part.endsWith('.xml')) type = FileType.XML;
        else if (part.endsWith('.png') || part.endsWith('.jpg')) type = FileType.PNG;
        
        currentLevel.push({
          id: relativePath, // Use path as ID for easy lookup
          name: part,
          type,
          path: relativePath // Store full path
        });
      } else {
        // It's a folder (or a folder segment of a file path)
        const folderNode = findOrCreateFolder(currentLevel, part);
        if (!folderNode.children) folderNode.children = [];
        currentLevel = folderNode.children;
      }
    });
  });

  return { zip, tree };
};

export const getFileContent = async (zip: JSZip, path: string): Promise<string | Uint8Array> => {
  const file = zip.file(path);
  if (!file) throw new Error("File not found in ZIP");

  const name = path.toLowerCase();
  
  // Special handling for Manifest - prefer bytes to check for binary signature first
  if (name === 'androidmanifest.xml') {
     return await file.async('uint8array');
  }

  // Text formats
  if (name.endsWith('.xml') || name.endsWith('.json') || name.endsWith('.txt') || name.endsWith('.properties') || name.endsWith('.smali') || name.endsWith('.yml')) {
    return await file.async('string');
  }
  
  // Everything else binary
  return await file.async('uint8array');
};

export const repackApk = async (zip: JSZip): Promise<Blob> => {
  // Generate as uint8array first to have full control over Blob creation
  const content = await zip.generateAsync({ 
    type: 'uint8array',
    compression: 'DEFLATE',
    compressionOptions: {
        level: 6 // Balanced compression for APKs
    }
  });
  
  // Explicitly set the MIME type to Android Package Archive.
  // This prevents browsers from renaming it to .zip automatically.
  return new Blob([content], { type: 'application/vnd.android.package-archive' });
};