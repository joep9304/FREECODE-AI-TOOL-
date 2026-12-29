'use strict';

/**
 * Freecode AI — Real Android Gradle APK Build Service
 * Zero external npm dependencies (Node.js built-ins only).
 *
 * Security safeguards:
 * - Optional Bearer token auth via process.env.BUILD_API_TOKEN (timing-safe comparison).
 * - Zero shell execution: all binaries run via spawn(..., { shell: false }).
 * - Strict path traversal confinement with path.resolve + trailing path.sep checks.
 * - Strict file count, payload size, and extension allowlisting.
 * - UUID v4 build IDs + timing-safe per-artifact download tokens.
 * - Verifies output APK magic bytes (PK\x03\x04) and AndroidManifest.xml + classes.dex inside APK.
 * - Concurrency cap and automatic TTL cleanup of temporary build/artifact directories.
 */

const http = require('node:http');
const fs = require('node:fs');
const fsp = require('node:fs/promises');
const path = require('node:path');
const crypto = require('node:crypto');
const { spawn } = require('node:child_process');

const PORT = Number(process.env.PORT || 3000);
const BUILD_API_TOKEN = process.env.BUILD_API_TOKEN || '';
const BUILD_WORK_DIR = path.resolve(process.env.BUILD_WORK_DIR || '/tmp/freecode-builds');
const ARTIFACT_DIR = path.resolve(process.env.ARTIFACT_DIR || '/tmp/freecode-artifacts');
const MAX_BODY_BYTES = 10 * 1024 * 1024; // 10 MB
const MAX_FILE_COUNT = 120;
const MAX_CONCURRENT_BUILDS = Number(process.env.MAX_CONCURRENT_BUILDS || 2);
const BUILD_TIMEOUT_MS = Number(process.env.BUILD_TIMEOUT_MS || 240_000);
const ARTIFACT_TTL_MS = Number(process.env.ARTIFACT_TTL_MS || 30 * 60 * 1000);
const ALLOWED_ORIGINS = (process.env.ALLOWED_ORIGINS || '')
  .split(',')
  .map((s) => s.trim())
  .filter(Boolean);

const ALLOWED_EXTENSIONS = new Set([
  '.kt', '.java', '.kts', '.gradle', '.xml', '.properties', '.pro',
  '.html', '.htm', '.css', '.js', '.json', '.svg', '.txt', '.md', '.yml', '.yaml',
]);
const UUID_V4_REGEX = /^[0-9a-f]{8}-[0-9a-f]{4}-4[0-9a-f]{3}-[89ab][0-9a-f]{3}-[0-9a-f]{12}$/i;

let activeBuilds = 0;
const artifacts = new Map(); // buildId -> { filePath, fileName, token, createdAt }

function ensureDirs() {
  fs.mkdirSync(BUILD_WORK_DIR, { recursive: true });
  fs.mkdirSync(ARTIFACT_DIR, { recursive: true });
}

function timingSafeEquals(a, b) {
  const bufA = Buffer.from(String(a));
  const bufB = Buffer.from(String(b));
  if (bufA.length !== bufB.length) return false;
  return crypto.timingSafeEqual(bufA, bufB);
}

function isAuthorized(req) {
  if (!BUILD_API_TOKEN) return true;
  const auth = String(req.headers.authorization || '');
  if (!auth.startsWith('Bearer ')) return false;
  const provided = auth.slice('Bearer '.length).trim();
  return timingSafeEquals(provided, BUILD_API_TOKEN);
}

function applyCors(req, res) {
  const origin = req.headers.origin;
  if (!origin) return;
  if (ALLOWED_ORIGINS.includes(origin)) {
    res.setHeader('Access-Control-Allow-Origin', origin);
    res.setHeader('Vary', 'Origin');
    res.setHeader('Access-Control-Allow-Headers', 'Content-Type, Authorization, Accept');
    res.setHeader('Access-Control-Allow-Methods', 'GET, POST, OPTIONS');
  }
}

function sendJson(res, statusCode, obj) {
  const body = JSON.stringify(obj);
  res.writeHead(statusCode, {
    'Content-Type': 'application/json; charset=utf-8',
    'Content-Length': Buffer.byteLength(body),
  });
  res.end(body);
}

function runCommand(cmd, args, cwd, timeoutMs = 15_000, onLine = null) {
  return new Promise((resolve) => {
    let stdout = '';
    let stderr = '';
    let timedOut = false;

    let proc;
    try {
      proc = spawn(cmd, args, { cwd, shell: false });
    } catch (err) {
      resolve({ code: -1, stdout: '', stderr: err.message, timedOut: false });
      return;
    }

    const timer = setTimeout(() => {
      timedOut = true;
      proc.kill('SIGKILL');
    }, timeoutMs);

    let lineBuf = '';
    const handleChunk = (chunk, isErr) => {
      const text = chunk.toString('utf8');
      if (isErr) stderr += text;
      else stdout += text;

      if (onLine) {
        lineBuf += text;
        const lines = lineBuf.split(/\r?\n/);
        lineBuf = lines.pop() || '';
        for (const l of lines) {
          if (l.trim()) onLine(l.trim());
        }
      }
    };

    proc.stdout.on('data', (c) => handleChunk(c, false));
    proc.stderr.on('data', (c) => handleChunk(c, true));

    proc.on('error', (err) => {
      clearTimeout(timer);
      resolve({ code: -1, stdout, stderr: err.message, timedOut: false });
    });

    proc.on('close', (code) => {
      clearTimeout(timer);
      if (onLine && lineBuf.trim()) onLine(lineBuf.trim());
      resolve({ code: code ?? -1, stdout, stderr, timedOut });
    });
  });
}

async function detectToolchain() {
  const androidHome = process.env.ANDROID_HOME || process.env.ANDROID_SDK_ROOT || '';
  const hasPlatformsDir = Boolean(androidHome && fs.existsSync(path.join(androidHome, 'platforms')));
  const hasBuildToolsDir = Boolean(androidHome && fs.existsSync(path.join(androidHome, 'build-tools')));
  const hasCmdlineTools = Boolean(
    androidHome && (
      fs.existsSync(path.join(androidHome, 'cmdline-tools')) ||
      fs.existsSync(path.join(androidHome, 'platform-tools'))
    )
  );
  const gradleRes = await runCommand('gradle', ['--version'], process.cwd(), 10_000);
  const javaRes = await runCommand('java', ['-version'], process.cwd(), 10_000);

  const gradleMatch = (gradleRes.stdout || '').match(/Gradle\s+([0-9.]+)/i);
  const javaMatch = (`${javaRes.stderr}\n${javaRes.stdout}`).match(/version\s+"([^"]+)"/i);

  const gradleAvailable = gradleRes.code === 0;
  const javaAvailable = javaRes.code === 0;

  return {
    androidSdkAvailable: hasPlatformsDir && hasBuildToolsDir && gradleAvailable && javaAvailable,
    gradleVersion: gradleMatch ? gradleMatch[1] : null,
    javaVersion: javaMatch ? javaMatch[1] : null,
    hasCmdlineTools,
    missing: [
      !hasPlatformsDir ? 'ANDROID_SDK_ROOT/platforms' : null,
      !hasBuildToolsDir ? 'ANDROID_SDK_ROOT/build-tools' : null,
      !gradleAvailable ? 'Gradle' : null,
      !javaAvailable ? 'Java JDK 17+' : null,
    ].filter(Boolean),
  };
}

function readJsonBody(req) {
  return new Promise((resolve, reject) => {
    let total = 0;
    const chunks = [];
    req.on('data', (chunk) => {
      total += chunk.length;
      if (total > MAX_BODY_BYTES) {
        reject(new Error('Request payload exceeds 10 MB limit.'));
        req.destroy();
        return;
      }
      chunks.push(chunk);
    });
    req.on('end', () => {
      try {
        resolve(JSON.parse(Buffer.concat(chunks).toString('utf8')));
      } catch {
        reject(new Error('Invalid JSON request body.'));
      }
    });
    req.on('error', reject);
  });
}

function slugify(name) {
  return String(name || 'freecode-app')
    .toLowerCase()
    .replace(/[^a-z0-9]+/g, '-')
    .replace(/^-+|-+$/g, '')
    .slice(0, 48) || 'freecode-app';
}

function isAllowedRelativePath(relPath) {
  if (typeof relPath !== 'string' || !relPath.trim()) return false;
  if (relPath.includes('\0') || relPath.startsWith('/') || relPath.startsWith('\\')) return false;
  if (/^[a-zA-Z]:/.test(relPath)) return false;
  const normalized = path.posix.normalize(relPath.replace(/\\/g, '/'));
  if (normalized.startsWith('..') || normalized.includes('/../')) return false;
  if (normalized.startsWith('.github/')) return true;
  const ext = path.extname(normalized).toLowerCase();
  return ALLOWED_EXTENSIONS.has(ext);
}

function detectGradleRootPrefix(files) {
  const candidates = ['', 'android-studio/', 'android/'];
  for (const prefix of candidates) {
    if (files[`${prefix}settings.gradle.kts`] && files[`${prefix}app/build.gradle.kts`]) {
      return prefix;
    }
    if (files[`${prefix}settings.gradle`] && files[`${prefix}app/build.gradle`]) {
      return prefix;
    }
  }
  return null;
}

function findAapt2Binary() {
  const androidHome = process.env.ANDROID_HOME || process.env.ANDROID_SDK_ROOT || '';
  const buildToolsRoot = path.join(androidHome, 'build-tools');
  if (!androidHome || !fs.existsSync(buildToolsRoot)) return null;
  try {
    const versions = fs.readdirSync(buildToolsRoot).sort().reverse();
    for (const version of versions) {
      const candidate = path.join(buildToolsRoot, version, 'aapt2');
      if (fs.existsSync(candidate)) return candidate;
    }
  } catch {
    return null;
  }
  return null;
}

async function verifyRealApk(apkPath) {
  const stat = await fsp.stat(apkPath);
  if (stat.size < 1024) {
    throw new Error('Compiled APK file is unexpectedly small or empty.');
  }
  const fd = await fsp.open(apkPath, 'r');
  try {
    const header = Buffer.alloc(4);
    await fd.read(header, 0, 4, 0);
    // Valid APK/ZIP magic header: 0x50 0x4B 0x03 0x04
    if (header[0] !== 0x50 || header[1] !== 0x4b || header[2] !== 0x03 || header[3] !== 0x04) {
      throw new Error('Output artifact is not a valid Android APK archive.');
    }
  } finally {
    await fd.close();
  }
  const listRes = await runCommand('unzip', ['-Z1', apkPath], path.dirname(apkPath), 10_000);
  if (listRes.code !== 0) {
    throw new Error('Failed to inspect APK contents.');
  }
  const entries = listRes.stdout.split(/\r?\n/);
  if (!entries.includes('AndroidManifest.xml') || !entries.some((e) => e.endsWith('.dex'))) {
    throw new Error('Archive is missing AndroidManifest.xml or compiled DEX bytecode.');
  }
  const aapt2 = findAapt2Binary();
  if (aapt2) {
    const badgingRes = await runCommand(aapt2, ['dump', 'badging', apkPath], path.dirname(apkPath), 10_000);
    if (badgingRes.code !== 0 || !badgingRes.stdout.includes('package:')) {
      throw new Error('APK failed aapt2 package manifest verification.');
    }
  }
  return stat.size;
}

function classifyGradleStage(line, currentStage) {
  if (/Downloading|Resolve|checkDebugAarMetadata|mergeDebugAssets|processDebugResources/i.test(line)) {
    return currentStage === 'preparing' || currentStage === 'dependencies' ? 'dependencies' : currentStage;
  }
  if (/compileDebugKotlin|compileDebugJava|dexBuilderDebug|mergeExtDexDebug|mergeDexDebug/i.test(line)) {
    return 'compiling';
  }
  if (/validateSigningDebug|packageDebug|signDebug|zipalign|apksigner/i.test(line)) {
    return 'signing';
  }
  return currentStage;
}

function cleanupExpiredArtifacts() {
  const now = Date.now();
  for (const [buildId, entry] of artifacts.entries()) {
    if (now - entry.createdAt > ARTIFACT_TTL_MS) {
      fsp.rm(path.dirname(entry.filePath), { recursive: true, force: true }).catch(() => {});
      artifacts.delete(buildId);
    }
  }
}

setInterval(cleanupExpiredArtifacts, 5 * 60 * 1000).unref();

async function handleBuildRequest(req, res) {
  if (!isAuthorized(req)) {
    sendJson(res, 401, { error: 'Unauthorized: valid BUILD_API_TOKEN bearer token required.' });
    return;
  }

  const toolchain = await detectToolchain();
  if (!toolchain.androidSdkAvailable) {
    sendJson(res, 503, {
      error: `Android build environment is missing: ${toolchain.missing.join(', ')}.`,
      missing: toolchain.missing,
    });
    return;
  }

  if (activeBuilds >= MAX_CONCURRENT_BUILDS) {
    sendJson(res, 429, { error: 'Build runner is busy. Please retry in a few seconds.' });
    return;
  }

  let body;
  try {
    body = await readJsonBody(req);
  } catch (err) {
    sendJson(res, 400, { error: err.message });
    return;
  }

  const files = body && typeof body.files === 'object' ? body.files : null;
  if (!files) {
    sendJson(res, 400, { error: 'Missing required "files" map in request body.' });
    return;
  }

  const entries = Object.entries(files);
  if (entries.length === 0 || entries.length > MAX_FILE_COUNT) {
    sendJson(res, 400, { error: `File count must be between 1 and ${MAX_FILE_COUNT}.` });
    return;
  }

  const gradleRootPrefix = detectGradleRootPrefix(files);
  if (gradleRootPrefix === null) {
    sendJson(res, 400, {
      error: 'Missing Android Gradle project files (settings.gradle.kts and app/build.gradle.kts).',
    });
    return;
  }

  const format = String(body.format || 'apk').toLowerCase() === 'aab' ? 'aab' : 'apk';
  const slug = slugify(body.projectName || body.appName);
  const buildId = crypto.randomUUID();
  const projectDir = path.join(BUILD_WORK_DIR, buildId);
  const artifactSubDir = path.join(ARTIFACT_DIR, buildId);

  res.writeHead(200, {
    'Content-Type': 'text/event-stream; charset=utf-8',
    'Cache-Control': 'no-cache, no-transform',
    Connection: 'keep-alive',
    'X-Accel-Buffering': 'no',
  });

  const emit = (payload) => {
    if (!res.writableEnded) {
      res.write(`data: ${JSON.stringify(payload)}\n\n`);
    }
  };

  activeBuilds += 1;
  let currentStage = 'preparing';

  try {
    emit({
      stage: 'preparing',
      progress: 0.1,
      log: `Preparing Android Studio Gradle project (${entries.length} files)...`,
    });

    await fsp.mkdir(projectDir, { recursive: true });
    for (const [relPath, rawContent] of entries) {
      if (!isAllowedRelativePath(relPath)) {
        throw new Error(`Disallowed project file path: ${relPath}`);
      }
      const target = path.resolve(projectDir, relPath);
      if (!target.startsWith(projectDir + path.sep)) {
        throw new Error(`Unsafe path rejected: ${relPath}`);
      }
      await fsp.mkdir(path.dirname(target), { recursive: true });
      await fsp.writeFile(target, String(rawContent ?? ''), 'utf8');
    }

    const gradleWorkDir = gradleRootPrefix
      ? path.resolve(projectDir, gradleRootPrefix)
      : projectDir;
    if (gradleWorkDir !== projectDir && !gradleWorkDir.startsWith(projectDir + path.sep)) {
      throw new Error('Detected Gradle root escaped build workspace.');
    }

    currentStage = 'dependencies';
    emit({
      stage: 'dependencies',
      progress: 0.25,
      log: `Starting Gradle ${toolchain.gradleVersion || ''} (${format === 'aab' ? 'bundleRelease' : 'assembleDebug'}) in ${gradleRootPrefix || './'}...`,
    });

    const gradleTask = format === 'aab' ? 'bundleRelease' : 'assembleDebug';
    const result = await runCommand(
      'gradle',
      [gradleTask, '--no-daemon', '--console=plain'],
      gradleWorkDir,
      BUILD_TIMEOUT_MS,
      (line) => {
        const nextStage = classifyGradleStage(line, currentStage);
        if (nextStage !== currentStage) {
          currentStage = nextStage;
          const pct = currentStage === 'compiling' ? 0.55 : currentStage === 'signing' ? 0.8 : 0.3;
          emit({ stage: currentStage, progress: pct, log: line });
        } else {
          emit({ stage: currentStage, log: line });
        }
      }
    );

    if (result.timedOut) {
      throw new Error(`Gradle build timed out after ${Math.round(BUILD_TIMEOUT_MS / 1000)}s.`);
    }
    if (result.code !== 0) {
      const failureLines = (`${result.stderr}\n${result.stdout}`)
        .split(/\r?\n/)
        .filter((l) => /error:|FAILED|What went wrong:|Could not/i.test(l))
        .slice(0, 6)
        .join(' | ');
      throw new Error(failureLines || `Gradle exited with code ${result.code}.`);
    }

    emit({
      stage: 'signing',
      progress: 0.88,
      log: `Verifying signed ${format.toUpperCase()} package integrity...`,
    });

    const expectedRel = format === 'aab'
      ? path.join('app', 'build', 'outputs', 'bundle', 'release', 'app-release.aab')
      : path.join('app', 'build', 'outputs', 'apk', 'debug', 'app-debug.apk');
    const outputFile = path.join(gradleWorkDir, expectedRel);
    if (!fs.existsSync(outputFile)) {
      throw new Error(`Gradle finished but output file was not found: ${expectedRel}`);
    }

    let sizeBytes;
    if (format === 'apk') {
      sizeBytes = await verifyRealApk(outputFile);
    } else {
      sizeBytes = (await fsp.stat(outputFile)).size;
      if (sizeBytes < 1024) throw new Error('Generated AAB file is unexpectedly small.');
    }

    await fsp.mkdir(artifactSubDir, { recursive: true });
    const fileName = `${slug}-${format === 'aab' ? 'release.aab' : 'debug.apk'}`;
    const storedPath = path.join(artifactSubDir, fileName);
    await fsp.copyFile(outputFile, storedPath);

    const downloadToken = crypto.randomBytes(24).toString('hex');
    artifacts.set(buildId, {
      filePath: storedPath,
      fileName,
      contentType: format === 'aab'
        ? 'application/octet-stream'
        : 'application/vnd.android.package-archive',
      token: downloadToken,
      createdAt: Date.now(),
    });

    emit({
      stage: 'completed',
      status: 'completed',
      progress: 1.0,
      sizeBytes,
      downloadUrl: `/api/builds/${buildId}/download?token=${downloadToken}`,
      log: `Build completed! Verified ${fileName} (${(sizeBytes / (1024 * 1024)).toFixed(2)} MB).`,
    });
  } catch (err) {
    emit({
      status: 'failed',
      error: err.message || 'Android Gradle build failed.',
      log: `Build failed: ${err.message || 'unknown error'}`,
    });
  } finally {
    activeBuilds = Math.max(0, activeBuilds - 1);
    await fsp.rm(projectDir, { recursive: true, force: true }).catch(() => {});
    if (!res.writableEnded) res.end();
  }
}

async function handleDownloadRequest(req, res, url) {
  const parts = url.pathname.split('/').filter(Boolean);
  // /api/builds/<buildId>/download
  const buildId = parts[2] || '';
  if (!UUID_V4_REGEX.test(buildId)) {
    sendJson(res, 400, { error: 'Invalid build ID.' });
    return;
  }

  const record = artifacts.get(buildId);
  if (!record || !fs.existsSync(record.filePath)) {
    sendJson(res, 404, { error: 'Artifact not found or expired.' });
    return;
  }

  const providedToken = url.searchParams.get('token') || '';
  if (!timingSafeEquals(providedToken, record.token)) {
    sendJson(res, 403, { error: 'Invalid or missing artifact download token.' });
    return;
  }

  const resolved = path.resolve(record.filePath);
  if (!resolved.startsWith(ARTIFACT_DIR + path.sep)) {
    sendJson(res, 403, { error: 'Artifact path check failed.' });
    return;
  }

  const stat = await fsp.stat(resolved);
  res.writeHead(200, {
    'Content-Type': record.contentType,
    'Content-Length': stat.size,
    'Content-Disposition': `attachment; filename="${record.fileName}"`,
    'Cache-Control': 'private, no-store',
  });
  fs.createReadStream(resolved).pipe(res);
}

ensureDirs();

const server = http.createServer(async (req, res) => {
  applyCors(req, res);

  if (req.method === 'OPTIONS') {
    res.writeHead(204);
    res.end();
    return;
  }

  const url = new URL(req.url || '/', `http://${req.headers.host || '127.0.0.1'}`);

  if (req.method === 'GET' && url.pathname === '/api/health') {
    const toolchain = await detectToolchain();
    sendJson(res, 200, {
      ok: true,
      androidSdkAvailable: toolchain.androidSdkAvailable,
      gradleVersion: toolchain.gradleVersion,
      javaVersion: toolchain.javaVersion,
      missing: toolchain.missing,
      authRequired: Boolean(BUILD_API_TOKEN),
      activeBuilds,
      maxConcurrentBuilds: MAX_CONCURRENT_BUILDS,
    });
    return;
  }

  if (req.method === 'POST' && url.pathname === '/api/builds/android') {
    await handleBuildRequest(req, res);
    return;
  }

  if (req.method === 'GET' && /^\/api\/builds\/[^/]+\/download$/.test(url.pathname)) {
    await handleDownloadRequest(req, res, url);
    return;
  }

  sendJson(res, 404, { error: 'Not found.' });
});

server.listen(PORT, '0.0.0.0', () => {
  console.log(`Freecode APK Build Service listening on port ${PORT}`);
});
