import dotenv from 'dotenv';
import express from 'express';
import fs from 'fs';
import path from 'path';
import JSZip from 'jszip';
import {fileURLToPath} from 'url';
import {createServer as createViteServer} from 'vite';

dotenv.config();

const __filename = fileURLToPath(import.meta.url);
const __dirname = path.dirname(__filename);
const ANDROID_ROOT = path.resolve(__dirname, 'android');
const DIST_DIR = path.resolve(__dirname, 'dist');
const PORT = Number(process.env.PORT || 3000);

const TEXT_EXTENSIONS = new Set([
  '.kt', '.kts', '.go', '.mod', '.xml', '.pro', '.properties',
  '.toml', '.sh', '.yml', '.yaml', '.md', '.txt', '.json'
]);

interface FileMeta {
  path: string;
  name: string;
  module: string;
  size: number;
  ext: string;
  isBinary: boolean;
}

function resolveModule(relPath: string): string {
  const first = relPath.split('/')[0];
  if (!relPath.includes('/')) return 'root';
  if (first === '.github') return 'ci-cd';
  if (first === 'gradle') return 'gradle';
  return first;
}

function walkAndroidDir(dir: string, base: string, acc: FileMeta[] = []): FileMeta[] {
  if (!fs.existsSync(dir)) return acc;
  const entries = fs.readdirSync(dir, {withFileTypes: true});
  for (const entry of entries) {
    const full = path.join(dir, entry.name);
    const rel = path.relative(base, full).replace(/\\/g, '/');
    if (entry.isDirectory()) {
      walkAndroidDir(full, base, acc);
    } else if (entry.isFile()) {
      const stat = fs.statSync(full);
      const ext = path.extname(entry.name).toLowerCase();
      const isText =
        TEXT_EXTENSIONS.has(ext) ||
        entry.name === 'LICENSE' ||
        entry.name === '.gitignore';
      acc.push({
        path: rel,
        name: entry.name,
        module: resolveModule(rel),
        size: stat.size,
        ext: ext || 'text',
        isBinary: !isText,
      });
    }
  }
  return acc.sort((a, b) => a.path.localeCompare(b.path));
}

function safeResolveAndroidPath(requested: string): string | null {
  if (!requested || requested.includes('\0')) return null;
  const normalized = path.posix.normalize(requested).replace(/^\/+/, '');
  const resolved = path.resolve(ANDROID_ROOT, normalized);
  if (!resolved.startsWith(ANDROID_ROOT + path.sep)) return null;
  return resolved;
}

async function addDirToZip(zip: JSZip, dir: string, base: string): Promise<void> {
  const entries = fs.readdirSync(dir, {withFileTypes: true});
  for (const entry of entries) {
    const full = path.join(dir, entry.name);
    const rel = path.relative(base, full).replace(/\\/g, '/');
    if (entry.isDirectory()) {
      await addDirToZip(zip, full, base);
    } else if (entry.isFile()) {
      const data = fs.readFileSync(full);
      const ext = path.extname(entry.name).toLowerCase();
      const isExec = ext === '.sh' || entry.name === 'gradlew';
      zip.file(rel, data, isExec ? {unixPermissions: '755'} : undefined);
    }
  }
}

async function startServer() {
  const app = express();
  app.use(express.json());

  app.get('/api/android-files', (_req, res) => {
    try {
      const files = walkAndroidDir(ANDROID_ROOT, ANDROID_ROOT);
      const modules = Array.from(new Set(files.map((f) => f.module))).sort();
      const totalBytes = files.reduce((sum, f) => sum + f.size, 0);
      res.json({files, modules, totalFiles: files.length, totalBytes});
    } catch (err) {
      res.status(500).json({error: 'Failed to enumerate Android project files.'});
    }
  });

  app.get('/api/android-file', (req, res) => {
    const relPath = String(req.query.path || '');
    const fullPath = safeResolveAndroidPath(relPath);
    if (!fullPath || !fs.existsSync(fullPath) || !fs.statSync(fullPath).isFile()) {
      res.status(404).json({error: 'File not found.'});
      return;
    }
    const ext = path.extname(fullPath).toLowerCase();
    const baseName = path.basename(fullPath);
    const isText =
      TEXT_EXTENSIONS.has(ext) ||
      baseName === 'LICENSE' ||
      baseName === '.gitignore';
    if (!isText) {
      res.status(415).json({error: 'Binary asset cannot be displayed as text.', isBinary: true});
      return;
    }
    const content = fs.readFileSync(fullPath, 'utf-8');
    res.json({path: relPath, content});
  });

  app.get('/api/download-android-project', async (_req, res) => {
    try {
      if (!fs.existsSync(ANDROID_ROOT)) {
        res.status(404).json({error: 'Android project directory not found.'});
        return;
      }
      const zip = new JSZip();
      await addDirToZip(zip, ANDROID_ROOT, ANDROID_ROOT);
      const buffer = await zip.generateAsync({
        type: 'nodebuffer',
        compression: 'DEFLATE',
        compressionOptions: {level: 6},
        platform: 'UNIX',
      });
      res.setHeader('Content-Type', 'application/zip');
      res.setHeader('Content-Disposition', 'attachment; filename="avatarping-android-project.zip"');
      res.setHeader('Content-Length', buffer.length);
      res.send(buffer);
    } catch (err) {
      res.status(500).json({error: 'Failed to package Android project archive.'});
    }
  });

  const isProd = process.env.NODE_ENV === 'production' || (fs.existsSync(DIST_DIR) && process.env.npm_lifecycle_event === 'start');
  if (!isProd) {
    const vite = await createViteServer({
      server: {middlewareMode: true},
      appType: 'spa',
    });
    app.use(vite.middlewares);
  } else {
    app.use(express.static(DIST_DIR));
    app.get('*', (_req, res) => {
      res.sendFile(path.join(DIST_DIR, 'index.html'));
    });
  }

  app.listen(PORT, '0.0.0.0', () => {
    console.log(`AvatarPing Repository Studio running on http://localhost:${PORT}`);
  });
}

startServer().catch((err) => {
  console.error('Server failed to start:', err);
  process.exit(1);
});
