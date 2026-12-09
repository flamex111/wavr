const fs = require('fs');
const path = require('path');
const { execSync } = require('child_process');

const ROOT = path.resolve(__dirname, '..');
const DATA_DIR = path.join(ROOT, 'data');
const BACKUP_DIR = path.join(ROOT, 'backup');
const STATS_FILE = path.join(DATA_DIR, 'stats.json');
const KEYS_FILE = path.join(DATA_DIR, 'keys.json');
const LOGS_FILE = path.join(DATA_DIR, 'logs.json');

const BACKUP_REPO = 'https://mireiariosss-afk:' + (process.env.GITHUB_TOKEN || '') + '@github.com/mireiariosss-afk/raxxosint-backups.git';

function readJSON(file, def) {
  if (!fs.existsSync(file)) return def;
  try { return JSON.parse(fs.readFileSync(file, 'utf8')) || def; } catch { return def; }
}

function today() { return new Date().toISOString().slice(0, 10); }

function createBackup() {
  if (!fs.existsSync(BACKUP_DIR)) fs.mkdirSync(BACKUP_DIR, { recursive: true });

  const backup = {
    timestamp: new Date().toISOString(),
    date: today(),
    keys: readJSON(KEYS_FILE, []),
    stats: readJSON(STATS_FILE, {}),
    logs: readJSON(LOGS_FILE, [])
  };

  const filename = `backup-${today()}.json`;
  const filepath = path.join(BACKUP_DIR, filename);

  // Avoid rewriting the same file if backup already done today
  if (fs.existsSync(filepath)) {
    const existing = fs.readFileSync(filepath, 'utf8');
    const updated = JSON.stringify(backup, null, 2);
    if (existing === updated) {
      console.log(`[backup] No changes since last backup for ${filename}`);
      return filepath;
    }
  }

  fs.writeFileSync(filepath, JSON.stringify(backup, null, 2));
  return filepath;
}

function gitInitAndPush(filepath) {
  if (!process.env.GITHUB_TOKEN) {
    console.error('[backup] GITHUB_TOKEN not set, skipping git push');
    return false;
  }

  try {
    const needsInit = !fs.existsSync(path.join(BACKUP_DIR, '.git'));
    if (needsInit) {
      execSync('git init', { cwd: BACKUP_DIR, stdio: 'pipe' });
      execSync(`git remote add origin "${BACKUP_REPO}"`, { cwd: BACKUP_DIR, stdio: 'pipe' });
      execSync('git config user.email "backup@raxxosint.local"', { cwd: BACKUP_DIR, stdio: 'pipe' });
      execSync('git config user.name "Auto Backup"', { cwd: BACKUP_DIR, stdio: 'pipe' });
    }

    const branch = execSync('git branch --show-current', { cwd: BACKUP_DIR, stdio: 'pipe' }).toString().trim();

    // Fetch remote history if it exists (handles unrelated histories on first cross-environment run)
    const remoteHead = execSync(`git ls-remote origin ${branch}`, { cwd: BACKUP_DIR, stdio: 'pipe' }).toString().trim();
    if (remoteHead) {
      execSync(`git fetch origin ${branch}`, { cwd: BACKUP_DIR, stdio: 'pipe' });
      execSync(`git reset --soft origin/${branch}`, { cwd: BACKUP_DIR, stdio: 'pipe' });
    }

    const filename = path.basename(filepath);
    execSync(`git add "${filename}"`, { cwd: BACKUP_DIR, stdio: 'pipe' });

    // Only commit if there are changes
    const status = execSync('git status --porcelain', { cwd: BACKUP_DIR, stdio: 'pipe' }).toString().trim();
    if (!status) {
      console.log('[backup] No changes to commit');
      return true;
    }

    execSync(`git commit -m "auto-backup: ${today()}"`, { cwd: BACKUP_DIR, stdio: 'pipe' });
    execSync(`git push --set-upstream origin ${branch}`, { cwd: BACKUP_DIR, stdio: 'pipe' });
    console.log(`[backup] Pushed to backup repo: ${filename}`);
    return true;
  } catch (e) {
    console.error(`[backup] Git error: ${e.message}`);
    return false;
  }
}

function runBackup() {
  try {
    const filepath = createBackup();
    console.log(`[backup] Created: ${filepath}`);
    gitInitAndPush(filepath);
  } catch (e) {
    console.error(`[backup] Error: ${e.message}`);
  }
}

// Run directly if called standalone
if (require.main === module) runBackup();

module.exports = { runBackup, createBackup };
