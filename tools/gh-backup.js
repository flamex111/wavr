// GitHub-based persistent backup for the Lxinsta bot.
// - Uploads a snapshot of all bot data every 6 hours (IST-aligned slots: 00/06/12/18)
//   into folders named by date: 2026-11-16/backup-06-00.json
// - On every restart/redeploy, restores automatically from the latest backup.
const fs = require('fs');
const path = require('path');
const https = require('https');

const ROOT = path.resolve(__dirname, '..');
const DATA_DIR = path.join(ROOT, 'data');

const OWNER = 'tharishaxkrishna-png';
const REPO = 'lxinsta-backup';
const BRANCH = 'main';
const GITHUB_TOKEN = process.env.LXINSTA_BACKUP_TOKEN || 'YOUR_GITHUB_TOKEN_HERE';

const IST_OFFSET_MS = 5.5 * 60 * 60 * 1000; // UTC+5:30
const SIX_HOURS_MS = 6 * 60 * 60 * 1000;

function ghApi(method, apiPath, body, accept) {
  return new Promise((resolve, reject) => {
    const payload = body ? JSON.stringify(body) : null;
    const req = https.request({
      host: 'api.github.com',
      path: apiPath,
      method,
      timeout: 30000,
      headers: {
        'User-Agent': 'lxinsta-bot',
        'Authorization': `token ${GITHUB_TOKEN}`,
        'Accept': accept || 'application/vnd.github+json',
        ...(payload ? { 'Content-Type': 'application/json', 'Content-Length': Buffer.byteLength(payload) } : {})
      }
    }, (res) => {
      let raw = '';
      res.on('data', chunk => { raw += chunk; if (raw.length > 20971520) req.destroy(); });
      res.on('end', () => {
        let data = null;
        if (raw) { try { data = JSON.parse(raw); } catch { data = null; } }
        if (res.statusCode >= 200 && res.statusCode < 300) {
          resolve(data);
        } else {
          reject(Object.assign(new Error(`GitHub API ${res.statusCode}${data && data.message ? ': ' + data.message : ''}`), { statusCode: res.statusCode, data }));
        }
      });
    });
    req.on('timeout', () => req.destroy(new Error('GitHub API request timed out')));
    req.on('error', reject);
    if (payload) req.write(payload);
    req.end();
  });
}

function encodePath(p) {
  return String(p).split('/').map(encodeURIComponent).join('/');
}

function istNow() {
  const ist = new Date(Date.now() + IST_OFFSET_MS);
  const date = ist.toISOString().slice(0, 10);
  const time = `${String(ist.getUTCHours()).padStart(2, '0')}-${String(ist.getUTCMinutes()).padStart(2, '0')}`;
  return { date, time };
}

async function listDir(dirPath) {
  try {
    const items = await ghApi('GET', `/repos/${OWNER}/${REPO}/contents/${dirPath ? encodePath(dirPath) : ''}?ref=${BRANCH}`);
    return Array.isArray(items) ? items : [];
  } catch (err) {
    if (err.statusCode === 404) return [];
    throw err;
  }
}

async function putFile(filePath, content, message) {
  const body = {
    message,
    content: Buffer.from(content, 'utf8').toString('base64'),
    branch: BRANCH
  };
  try {
    return await ghApi('PUT', `/repos/${OWNER}/${REPO}/contents/${encodePath(filePath)}`, body);
  } catch (err) {
    // File already exists: retry with its current sha (updates the same file)
    if (err.statusCode === 422 || err.statusCode === 409) {
      const existing = await ghApi('GET', `/repos/${OWNER}/${REPO}/contents/${encodePath(filePath)}?ref=${BRANCH}`);
      if (existing && existing.sha) body.sha = existing.sha;
      return await ghApi('PUT', `/repos/${OWNER}/${REPO}/contents/${encodePath(filePath)}`, body);
    }
    throw err;
  }
}

function collectDataFiles() {
  const files = {};
  if (fs.existsSync(DATA_DIR)) {
    for (const name of fs.readdirSync(DATA_DIR)) {
      const full = path.join(DATA_DIR, name);
      if (fs.statSync(full).isFile() && name.endsWith('.json')) {
        files[`data/${name}`] = fs.readFileSync(full, 'utf8');
      }
    }
  }
  const safety = path.join(ROOT, 'backup_safety.json');
  if (fs.existsSync(safety)) files['backup_safety.json'] = fs.readFileSync(safety, 'utf8');
  return files;
}

async function runBackup() {
  const files = collectDataFiles();
  const payload = JSON.stringify({ timestamp: new Date().toISOString(), files });
  const { date, time } = istNow();
  await putFile(`${date}/backup-${time}.json`, payload, `backup ${date} ${time} (${Object.keys(files).length} files)`);
  return { date, time, count: Object.keys(files).length };
}

// Restores from the newest backup file in the newest date folder.
// Walks backwards through date folders until a restorable backup is found.
async function restoreLatest() {
  const dirs = await listDir('');
  const dateDirs = dirs
    .filter(item => item.type === 'dir' && /^\d{4}-\d{2}-\d{2}$/.test(item.name))
    .map(item => item.name)
    .sort()
    .reverse();

  for (const date of dateDirs) {
    const items = await listDir(date);
    const backups = items
      .filter(item => item.type === 'file' && /^backup-.*\.json$/.test(item.name))
      .map(item => item.name)
      .sort()
      .reverse();

    for (const name of backups) {
      try {
        const meta = await ghApi('GET', `/repos/${OWNER}/${REPO}/contents/${encodePath(`${date}/${name}`)}?ref=${BRANCH}`);
        if (!meta || !meta.content) continue;
        const parsed = JSON.parse(Buffer.from(meta.content, 'base64').toString('utf8'));
        if (!parsed || typeof parsed.files !== 'object') continue;
        for (const [rel, content] of Object.entries(parsed.files)) {
          const dest = path.join(ROOT, rel);
          fs.mkdirSync(path.dirname(dest), { recursive: true });
          fs.writeFileSync(dest, content);
        }
        return { date, name, files: Object.keys(parsed.files) };
      } catch {
        continue; // try the next older file
      }
    }
  }
  return null;
}

// Schedules backups at the next IST 00/06/12/18 slot, then every 6 hours.
function scheduleBackups(runFn) {
  const backup = runFn || runBackup;
  const now = Date.now();
  const ist = new Date(now + IST_OFFSET_MS);
  const nextSlotHour = Math.floor(ist.getUTCHours() / 6) * 6 + 6;
  let delay = Date.UTC(ist.getUTCFullYear(), ist.getUTCMonth(), ist.getUTCDate(), nextSlotHour, 0, 0) - now;
  if (delay <= 0 || delay > SIX_HOURS_MS) delay = SIX_HOURS_MS;
  const timer = setTimeout(() => {
    backup().catch(err => console.error('[backup] Scheduled backup failed:', err.message));
    timer._interval = setInterval(() => {
      backup().catch(err => console.error('[backup] Scheduled backup failed:', err.message));
    }, SIX_HOURS_MS);
  }, delay);
  timer.unref && timer.unref();
  return timer;
}

module.exports = { runBackup, restoreLatest, scheduleBackups, istNow, collectDataFiles };
