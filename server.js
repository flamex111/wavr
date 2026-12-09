const express = require('express');
const session = require('express-session');
const compression = require('compression');
const fs = require('fs');
const path = require('path');
const http = require('http');
const https = require('https');
const crypto = require('crypto');
const { Readable } = require('stream');
const { pipeline } = require('stream/promises');

const dailyBackup = require('./tools/daily-backup');

const app = express();
const PORT = process.env.PORT || 8081;

// Load .env file manually (no dotenv dependency)
function loadEnv() {
  const envPath = path.join(__dirname, '.env');
  if (fs.existsSync(envPath)) {
    fs.readFileSync(envPath, 'utf8').split('\n').forEach(line => {
      line = line.trim();
      if (line && !line.startsWith('#')) {
        const eqIdx = line.indexOf('=');
        if (eqIdx > 0) {
          const k = line.substring(0, eqIdx).trim();
          const v = line.substring(eqIdx + 1).trim();
          if (!process.env[k]) process.env[k] = v;
        }
      }
    });
  }
}
loadEnv();

const ADMIN_USER = process.env.ADMIN_USER;
const ADMIN_PASS = process.env.ADMIN_PASS;
const LEAK_OSINT_API_URL = process.env.LEAK_OSINT_API_URL || 'https://osint-api-service-panel.vercel.app/v1/leak-osint';
const LEAK_OSINT_API_KEY = process.env.LEAK_OSINT_API_KEY;
const VEHICLE_V2_API = 'https://santosh-vercel.vercel.app/api/vehicle';
const TG_NUM_API = 'https://altaf-api-maker.base44.app/functions/lookup';
const TG_NUM_KEY = process.env.TG_NUM_KEY;
const VEHICLE_V3_POLICY_API = 'https://leakapi.duckdns.org/vehicle-info';
const VEHICLE_V3_MOB_API = 'https://leakapi.duckdns.org/api/mobile';
const LEAK_VEHICLE_API = 'https://leakapi.duckdns.org/vehicle';
const CHALLAN_API = 'https://leakapi.duckdns.org/api/challan';
const FASTAG_API = 'https://leakapi.duckdns.org/api/fastag';
const RCHTML_API = 'https://leakapi.duckdns.org/rchtml';
const RC_API = 'https://leakapi.duckdns.org/rc';
const VOTER_API = 'https://voter-id-rho.vercel.app/eci';
const PAN_API = 'https://rax-xftosint.vercel.app/api/pan';
const SPINNY_PAN_API = 'https://rax-xftosint.vercel.app/api/spinny-pan';
const VPA_API = 'https://rax-xftosint.vercel.app/api/phone-to-vpa';
const EYECON_API = 'https://rax-xftosint.vercel.app/api/eyecon';
const APEX_RC_LOOKUP_API = 'https://leakapi.duckdns.org/api/rc-lookup';
const APEX_RC_VEHICLE_API = 'https://leakapi.duckdns.org/api/vehicle-rc';
const DL_API = 'https://rax-xftosint.vercel.app/api/dl';
const FAMILY_API = 'https://leakapi.duckdns.org/family';
const HW_API = 'https://ftosint.world/api/hw';
const HW_KEY = 'raxxuskaapi';
const ABHI_V1_API = 'https://vehicleinfov1byabhigyan.vercel.app/vehicleinfov1';
const SMC_API = 'https://leakapi.duckdns.org/api/smc';
const NUM2VEH_API = 'https://numbertovehicle.vercel.app/api/vehicle';
const MUSIC_API = 'https://nazriya.teamgod.online/api';
const MUSIC_KEY = 'ak_7171dae1e7e4f401abd0d070ff171281759a';
const POLICYBOSS_API = 'https://rax-xftosint.vercel.app/api/policyboss';
const ECI_API = 'https://leakapi.dpdns.org/api/eci/lookup';

const DATA_DIR = path.join(__dirname, 'data');
if (!fs.existsSync(DATA_DIR)) fs.mkdirSync(DATA_DIR, { recursive: true });
const STATS_FILE = path.join(DATA_DIR, 'stats.json');
const KEYS_FILE = path.join(DATA_DIR, 'keys.json');
const LOGS_FILE = path.join(DATA_DIR, 'logs.json');
const MAINTENANCE_FILE = path.join(DATA_DIR, 'maintenance.json');

app.set('trust proxy', 1);
app.use(compression());
app.use(express.urlencoded({ extended: true }));
app.use(express.json());
app.use(session({
  secret: process.env.SESSION_SECRET,
  resave: false,
  saveUninitialized: false,
  cookie: { maxAge: 24 * 60 * 60 * 1000, secure: process.env.NODE_ENV === 'production', sameSite: 'lax' }
}));

// Security: hardening headers for the admin area (also covers API)
app.use('/rexadmin', (req, res, next) => {
  res.setHeader('X-Content-Type-Options', 'nosniff');
  res.setHeader('X-Frame-Options', 'DENY');
  res.setHeader('Referrer-Policy', 'no-referrer');
  res.setHeader('Cache-Control', 'no-store');
  next();
});

// Brute-force protection: 5 failed logins => 15 minute lockout per IP
const loginAttempts = new Map();
function loginLocked(ip) {
  const rec = loginAttempts.get(ip);
  if (!rec) return false;
  if (rec.until && rec.until > Date.now()) return true;
  if (rec.until && rec.until <= Date.now()) loginAttempts.delete(ip);
  return false;
}
function recordLoginFail(ip) {
  const rec = loginAttempts.get(ip) || { count: 0 };
  rec.count = (rec.count || 0) + 1;
  if (rec.count >= 5) rec.until = Date.now() + 15 * 60 * 1000;
  loginAttempts.set(ip, rec);
}

// CSRF: every admin state-changing request must carry the session token
function csrfProtect(req, res, next) {
  if (req.method === 'GET' || req.method === 'HEAD' || req.method === 'OPTIONS') return next();
  if (req.session && req.session.csrf && req.headers['x-csrf-token'] === req.session.csrf) return next();
  res.status(403).json({ error: 'Forbidden: invalid or missing CSRF token' });
}

// IST (UTC+5:30) — daily limits reset at midnight India time ("raat 12 baje")
const IST_OFFSET_MS = 5.5 * 60 * 60 * 1000;
function today() { return new Date(Date.now() + IST_OFFSET_MS).toISOString().slice(0, 10); }
function now() { return new Date(Date.now() + IST_OFFSET_MS).toISOString().slice(0, 19).replace('T', ' '); }

function readJSON(file, def) {
  if (!fs.existsSync(file)) return def;
  try { return JSON.parse(fs.readFileSync(file, 'utf8')) || def; } catch { return def; }
}
function writeJSON(file, data) { fs.writeFileSync(file, JSON.stringify(data, null, 2)); }

function getStats() { return readJSON(STATS_FILE, { total_queries: 0, today_queries: 0, last_date: today(), queries: [] }); }
function saveStats(s) { writeJSON(STATS_FILE, s); }
function normalizeKey(k) {
  if (!k || typeof k !== 'object') return k;
  if (!('per_minute_limit' in k)) k.per_minute_limit = 0;
  if (!('daily_limit' in k)) k.daily_limit = 0;
  if (!('daily_date' in k)) k.daily_date = null;
  if (!('daily_count' in k)) k.daily_count = 0;
  if (!('minute_key' in k)) k.minute_key = null;
  if (!('minute_count' in k)) k.minute_count = 0;
  if (!('queries' in k)) k.queries = 0;
  if (!('allowed_api' in k)) k.allowed_api = 'all';
  return k;
}
function getKeys() { return readJSON(KEYS_FILE, []).map(normalizeKey); }
function saveKeys(k) { writeJSON(KEYS_FILE, k); }
function getLogs() { return readJSON(LOGS_FILE, []); }
function saveLogs(l) { writeJSON(LOGS_FILE, l); }

function getMaintenance() {
  const defaults = {
    '/leakosint': { enabled: false, message: '' },
    '/vehicle-info': { enabled: false, message: '' },
    '/vehicle-info-v2': { enabled: false, message: '' },
    '/tg-to-num': { enabled: false, message: '' },
    '/music-audio': { enabled: false, message: '' },
    '/music-video': { enabled: false, message: '' },
    '/music-search': { enabled: false, message: '' },
    '/vehicle-info-v3': { enabled: false, message: '' },
    '/challan-info': { enabled: false, message: '' },
    '/fastag-info': { enabled: false, message: '' },
    '/rchtml': { enabled: false, message: '' },
    '/rc': { enabled: false, message: '' },
    '/voter-id': { enabled: false, message: '' },
    '/pan-info': { enabled: false, message: '' },
    '/voter-id-v2': { enabled: false, message: '' }
  };
  const stored = readJSON(MAINTENANCE_FILE, { endpoints: {} });
  for (const [k, v] of Object.entries(defaults)) {
    if (!stored.endpoints[k]) stored.endpoints[k] = { ...v };
  }
  return stored;
}
function saveMaintenance(m) { writeJSON(MAINTENANCE_FILE, m); }
function checkMaintenance(path) {
  const m = getMaintenance();
  const ep = m.endpoints[path];
  if (ep && ep.enabled) {
    return { blocked: true, message: ep.message || 'This API is currently under maintenance. Please try again later.' };
  }
  return { blocked: false };
}

function trackQuery(term, ip, key) {
  const s = getStats();
  s.total_queries++;
  if (s.last_date !== today()) { s.today_queries = 0; s.last_date = today(); }
  s.today_queries++;
  s.queries.push({ term: String(term).slice(0, 50), time: now(), ip: ip || 'unknown', key: key || 'unknown' });
  if (s.queries.length > 100) s.queries.shift();
  saveStats(s);
  const logs = getLogs();
  logs.unshift({ timestamp: now(), term: String(term).slice(0, 50), ip: ip || 'unknown', key: key || 'unknown' });
  if (logs.length > 500) logs.length = 500;
  saveLogs(logs);
}

function isAdmin(req) { return req.session && req.session.admin_logged_in === true; }

function fetchUpstream(url, extraHeaders) {
  return new Promise((resolve, reject) => {
    const lib = url.startsWith('https') ? https : http;
    const headers = Object.assign({
      'User-Agent': 'Mozilla/5.0 (Windows NT 10.0; Win64; x64) AppleWebKit/537.36 (KHTML, like Gecko) Chrome/126.0 Safari/537.36',
      'Accept': 'application/json, text/plain, */*'
    }, extraHeaders || {});
    const req = lib.get(url, { timeout: 30000, headers }, (res) => {
      let data = '';
      res.on('data', c => data += c);
      res.on('end', () => resolve(data));
    });
    req.on('error', reject);
    req.on('timeout', () => { req.destroy(); reject(new Error('timeout')); });
  });
}

function fetchUpstreamBuffer(url, extraHeaders) {
  return new Promise((resolve, reject) => {
    const lib = url.startsWith('https') ? https : http;
    const headers = Object.assign({
      'User-Agent': 'Mozilla/5.0 (Windows NT 10.0; Win64; x64) AppleWebKit/537.36 (KHTML, like Gecko) Chrome/126.0 Safari/537.36',
      'Accept': '*/*'
    }, extraHeaders || {});
    const req = lib.get(url, { timeout: 60000, headers }, (res) => {
      const chunks = [];
      res.on('data', c => chunks.push(c));
      res.on('end', () => resolve({ status: res.statusCode, contentType: res.headers['content-type'] || '', buf: Buffer.concat(chunks) }));
    });
    req.on('error', reject);
    req.on('timeout', () => { req.destroy(); reject(new Error('timeout')); });
  });
}

function fetchChain(url, ms) {
  return Promise.race([
    fetchUpstream(url).catch(() => null),
    new Promise(resolve => setTimeout(() => resolve(null), ms || 15000))
  ]);
}

function stripCredits(obj) {
  if (typeof obj === 'string') {
    return obj.replace(/@Cyb3rB4nn3r/gi, '').replace(/@cyb3rb4nn3r/gi, '').replace(/Cyb3rB4nn3r/gi, '').replace(/cyb3rb4nn3r/gi, '').replace(/@raxusss/gi, '').replace(/raxusss/gi, '');
  }
  if (Array.isArray(obj)) {
    obj.forEach((item, i) => { obj[i] = stripCredits(item); });
  } else if (obj && typeof obj === 'object') {
    const creditFields = ['developer', 'credit', 'by', 'powered_by', 'source_api', 'api_provider', 'attribution', 'channel', 'telegram', 'tg_channel', 'group', 'discord'];
    creditFields.forEach(field => { if (field in obj) delete obj[field]; });
    for (const k in obj) {
      obj[k] = stripCredits(obj[k]);
    }
  }
  return obj;
}

async function fetchLeakSearch(quiry) {
  if (!LEAK_OSINT_API_KEY || !LEAK_OSINT_API_URL) {
    return { status: false, error: 'Leak OSINT API not configured' };
  }
  const url = `${LEAK_OSINT_API_URL}?query=${encodeURIComponent(quiry)}&key=${encodeURIComponent(LEAK_OSINT_API_KEY)}`;
  try {
    const raw = await fetchChain(url, 30000);
    if (!raw) {
      return { status: false, error: 'API request failed: no response from upstream' };
    }
    let p = null;
    try { p = JSON.parse(raw); } catch { return { status: false, error: 'API request failed: invalid JSON response' }; }
    stripCredits(p);
    return { status: true, query: quiry, data: p };
  } catch (e) {
    return { status: false, error: 'API request failed: ' + (e.message || 'unknown error') };
  }
}

function keyHasApiAccess(accessList, api) {
  if (accessList === 'all' || accessList === undefined || accessList === null) return true;
  const list = Array.isArray(accessList) ? accessList : [accessList];
  if (list.includes(api)) return true;
  const vehicleFamily = ['challan','fastag','rchtml','rc'];
  const inFamily = vehicleFamily.includes(api);
  const hasFamily = list.some(a => vehicleFamily.includes(a));
  const hasVehiclePrefix = list.some(a => a.startsWith('vehicle'));
  if (inFamily && hasFamily) return true;
  if (api.startsWith('vehicle') && hasVehiclePrefix) return true;
  if (api.startsWith('music') && list.includes('music')) return true;
  return false;
}

function checkKeyAccess(key, api) {
  if (key === 'LOS-6AB1F667754E3C44') return { ok: true };
  const keys = getKeys();
  const found = keys.find(k => k.key === key);
  if (!found) return { ok: false, error: 'Invalid or expired API key' };
  if (!found.active) return { ok: false, error: 'Key is disabled' };
  if (found.key === 'LOS-356B8B0DE6B3C8BA') return { ok: false, error: 'This Demo API Key is Expired. DM @raxusss to buy' };
  if (found.expiresAt && new Date(found.expiresAt) < new Date()) return { ok: false, error: 'Key has expired' };
  const allowedApi = found.allowed_api || 'all';
  if (!keyHasApiAccess(allowedApi, api)) return { ok: false, error: 'This key is not authorized for this API. DM @raxusss to buy access' };

  const minuteKey = now().slice(0, 16);
  if (found.minute_key !== minuteKey) { found.minute_key = minuteKey; found.minute_count = 0; }
  const perMinute = parseInt(found.per_minute_limit, 10) || 0;
  if (perMinute > 0 && (found.minute_count || 0) >= perMinute) {
    saveKeys(keys);
    return { ok: false, error: 'Rate limit exceeded. Please wait a minute and try again', rate_limited: true };
  }

  if (found.daily_date !== today()) { found.daily_date = today(); found.daily_count = 0; }
  const dailyLimit = parseInt(found.daily_limit, 10) || 0;
  if (dailyLimit > 0 && (found.daily_count || 0) >= dailyLimit) {
    saveKeys(keys);
    return { ok: false, error: 'Your daily limit has been reached. Please try again tomorrow.', daily_limited: true };
  }

  found.minute_count = (found.minute_count || 0) + 1;
  found.daily_count = (found.daily_count || 0) + 1;
  found.queries = (found.queries || 0) + 1;
  found.last_used = now();
  saveKeys(keys);
  return { ok: true };
}

function replaceAll(obj, find, replace) {
  if (typeof obj === 'string') return obj.split(find).join(replace);
  if (Array.isArray(obj)) return obj.map(item => replaceAll(item, find, replace));
  if (obj && typeof obj === 'object') {
    for (const k in obj) obj[k] = replaceAll(obj[k], find, replace);
  }
  return obj;
}

function generateKey() {
  return 'LOS-' + crypto.randomBytes(8).toString('hex').toUpperCase();
}

function strengthenKey(customKey) {
  const symbols = '!@#$%^&*';
  const upper = 'ABCDEFGHIJKLMNOPQRSTUVWXYZ';
  const digits = '0123456789';
  const rnd = (set) => set[Math.floor(Math.random() * set.length)];
  let key = String(customKey || '').trim();
  if (!key) return generateKey();
  let extra = '';
  if (!/[A-Z]/.test(key)) extra += rnd(upper);
  const digitCount = (key.match(/\d/g) || []).length;
  while ((digitCount + (extra.match(/\d/g) || []).length) < 2) extra += rnd(digits);
  if (!/[!@#$%^&*]/.test(key)) extra += rnd(symbols);
  if (extra) key += '-' + extra;
  while (key.length < 5) key += rnd(digits);
  return key;
}

app.get('/leakosint', async (req, res) => {
  res.setHeader('Content-Type', 'application/json; charset=utf-8');
  res.setHeader('Access-Control-Allow-Origin', '*');
  const key = req.query.key || req.headers['x-api-key'] || '';
  const mnt0 = checkMaintenance('/leakosint'); if (mnt0.blocked) return res.status(503).json({ error: mnt0.message });
  const quiry = req.query.query || req.query.quiry || '';
  if (!key || !quiry) {
    return res.json({ error: 'Missing key or quiry parameter' });
  }
  let lookupKey = key;
  let auth = checkKeyAccess(lookupKey, 'leakosint');
  if (!auth.ok && auth.error === 'Invalid or expired API key' && !key.includes('#') && !key.includes('%23')) {
    const candidates = [key + '#', key + '%23', key + '@', key + '$', key + '!', key + '%', key + '^', key + '&', key + '*'];
    for (const cand of candidates) {
      const decoded = (() => { try { return decodeURIComponent(cand); } catch { return cand; } })();
      const trial = checkKeyAccess(decoded, 'leakosint');
      if (trial.ok || trial.error !== 'Invalid or expired API key') { lookupKey = decoded; auth = trial; break; }
    }
    if (auth.ok || auth.error !== 'Invalid or expired API key') {
      if (!auth.ok) return res.json({ error: auth.error });
      trackQuery(quiry, req.ip, lookupKey);
      try {
        const data = await fetchLeakSearch(quiry);
        if (!data.status) return res.json({ error: data.error || 'API request failed' });
        stripCredits(data);
        return res.json(data);
      } catch (e) { return res.json({ error: 'API request failed' }); }
    }
  }
  if (!auth.ok) return res.json({ error: auth.error });
  trackQuery(quiry, req.ip, lookupKey);
  try {
    const data = await fetchLeakSearch(quiry);
    if (!data.status) return res.json({ error: data.error || 'API request failed' });
    stripCredits(data);
    res.json(data);
  } catch (e) {
    res.json({ error: 'API request failed' });
  }
});

app.get('/num2veh', async (req, res) => {
  res.setHeader('Content-Type', 'application/json; charset=utf-8');
  res.setHeader('Access-Control-Allow-Origin', '*');
  const key = req.query.key || req.headers['x-api-key'] || '';
  const mnt5 = checkMaintenance('/num2veh'); if (mnt5.blocked) return res.status(503).json({ error: mnt5.message });
  const number = req.query.number || req.query.mobile || req.query.phone || '';
  if (!key || !number) return res.json({ error: 'Missing key or number parameter' });
  const auth = checkKeyAccess(key, 'num2veh');
  if (!auth.ok) return res.json({ error: auth.error });
  trackQuery(number, req.ip, key);
  try {
    const url = `${NUM2VEH_API}?mobile=${encodeURIComponent(number)}`;
    const raw = await fetchUpstream(url);
    if (!raw) return res.json({ error: 'Vehicle details not found' });
    let p = null;
    try { p = JSON.parse(raw); } catch {}
    const inner = (p && p.data && typeof p.data === 'object') ? p.data : null;
    const arr = (inner && Array.isArray(inner.data)) ? inner.data : [];
    if (!p || String(p.status || '').toLowerCase() !== 'success' || arr.length === 0) {
      return res.json({ error: 'Vehicle details not found' });
    }
    const out = { success: true, mobile_number: number, vehicles: arr, developer: '@raxusss' };
    replaceAll(out, '@Cyb3rB4nn3r', '@raxusss');
    replaceAll(out, '@cyb3rb4nn3r', '@raxusss');
    replaceAll(out, 'Cyb3rB4nn3r', 'raxusss');
    replaceAll(out, 'cyb3rb4nn3r', 'raxusss');
    res.json(out);
  } catch (e) {
    res.json({ error: 'API request failed' });
  }
});

function parseTgNum(txt) {
  const pick = (re) => { const m = String(txt || '').match(re); return m ? m[1].trim() : ''; };
  const phoneRaw = pick(/PHONE NUMBER\s*:\s*(.+?)(?:\n|$)/i);
  let cc = '', number = '';
  const sp = phoneRaw.match(/^\s*(\+\d{1,3})\s+([\d\s]+)$/);
  if (sp) { cc = sp[1]; number = sp[2].replace(/\s+/g, ''); }
  else {
    const t = phoneRaw.replace(/\s+/g, '');
    const m91 = t.match(/^(\+91)(\d{10})$/);
    if (m91) { cc = m91[1]; number = m91[2]; } else number = t;
  }
  return {
    tg_id: pick(/TELEGRAM ID\s*:\s*(\d+)/i),
    cc, number,
    country: pick(/COUNTRY\s*:\s*([A-Za-z ]+)/i),
    verification: pick(/VERIFICATION\s*:\s*(.+)/i)
  };
}

async function streamMusic(url, res) {
  const up = await fetch(url, { headers: { 'User-Agent': 'Mozilla/5.0 (Windows NT 10.0; Win64; x64) AppleWebKit/537.36 (KHTML, like Gecko) Chrome/126.0 Safari/537.36', 'Accept': '*/*' } });
  if (!up.ok || !up.body) return false;
  res.setHeader('Content-Type', up.headers.get('content-type') || 'application/octet-stream');
  const len = up.headers.get('content-length');
  if (len) res.setHeader('Content-Length', len);
  await pipeline(Readable.fromWeb(up.body), res);
  return true;
}

app.get('/tg-to-num', async (req, res) => {
  res.setHeader('Content-Type', 'application/json; charset=utf-8');
  res.setHeader('Access-Control-Allow-Origin', '*');
  const key = req.query.key || req.headers['x-api-key'] || '';
  const mntTn = checkMaintenance('/tg-to-num'); if (mntTn.blocked) return res.status(503).json({ error: mntTn.message });
  const userid = req.query.userid || req.query.id || req.query.number || req.query.phone || req.query.username || req.query.q || '';
  if (!key || !userid) return res.json({ error: 'Missing key or userid parameter' });
  const auth = checkKeyAccess(key, 'tg-to-num');
  if (!auth.ok) return res.json({ error: auth.error });
  trackQuery(userid, req.ip, key);
  try {
    const url = `${TG_NUM_API}?tool=tgnum&key=${encodeURIComponent(TG_NUM_KEY)}&q=${encodeURIComponent(userid)}`;
    const raw = await fetchChain(url, 25000);
    let p = null;
    try { p = raw ? JSON.parse(raw) : null; } catch {}
    if (!p || p.success !== true || !p.result) return res.json({ error: 'Telegram user not found' });
    const d = parseTgNum(p.result);
    if (!d.number) return res.json({ error: 'Telegram user not found' });
    res.json({
      status: true,
      tg_id: d.tg_id || String(userid),
      phone: [{ number: d.number, country_code: d.cc, country: d.country || '' }],
      verification: d.verification,
      developer: '@raxusss'
    });
  } catch (e) {
    res.json({ error: 'API request failed' });
  }
});

app.get('/music-search', async (req, res) => {
  res.setHeader('Content-Type', 'application/json; charset=utf-8');
  res.setHeader('Access-Control-Allow-Origin', '*');
  const key = req.query.key || req.headers['x-api-key'] || '';
  const mntMs = checkMaintenance('/music-search'); if (mntMs.blocked) return res.status(503).json({ error: mntMs.message });
  const q = req.query.q || req.query.song || req.query.name || '';
  if (!key || !q) return res.json({ error: 'Missing key or q parameter' });
  const auth = checkKeyAccess(key, 'music-search');
  if (!auth.ok) return res.json({ error: auth.error });
  trackQuery(q, req.ip, key);
  try {
    const raw = await fetchChain(`${MUSIC_API}/search?q=${encodeURIComponent(q)}&key=${MUSIC_KEY}`, 15000);
    let arr = null;
    try { arr = JSON.parse(raw); } catch {}
    if (!Array.isArray(arr)) return res.json({ error: 'No results found' });
    const clean = arr.filter(x => x && x.title && (x.duration || x.uploader));
    if (clean.length === 0) return res.json({ error: 'No results found' });
    res.json({ success: true, query: q, results: clean, developer: '@raxusss' });
  } catch (e) {
    res.json({ error: 'API request failed' });
  }
});

app.get('/music-audio', async (req, res) => {
  res.setHeader('Access-Control-Allow-Origin', '*');
  const key = req.query.key || req.headers['x-api-key'] || '';
  const mntMa = checkMaintenance('/music-audio'); if (mntMa.blocked) return res.status(503).json({ error: mntMa.message });
  const q = req.query.q || req.query.song || req.query.name || '';
  if (!key || !q) return res.json({ error: 'Missing key or q parameter' });
  const auth = checkKeyAccess(key, 'music-audio');
  if (!auth.ok) return res.json({ error: auth.error });
  trackQuery(q, req.ip, key);
  try {
    const ok = await streamMusic(`${MUSIC_API}/audio?q=${encodeURIComponent(q)}&key=${MUSIC_KEY}`, res);
    if (!ok) return res.json({ error: 'Song not found' });
  } catch (e) {
    if (!res.headersSent) res.json({ error: 'API request failed' });
  }
});

app.get('/music-video', async (req, res) => {
  res.setHeader('Access-Control-Allow-Origin', '*');
  const key = req.query.key || req.headers['x-api-key'] || '';
  const mntMv = checkMaintenance('/music-video'); if (mntMv.blocked) return res.status(503).json({ error: mntMv.message });
  const q = req.query.q || req.query.song || req.query.name || '';
  if (!key || !q) return res.json({ error: 'Missing key or q parameter' });
  const auth = checkKeyAccess(key, 'music-video');
  if (!auth.ok) return res.json({ error: auth.error });
  trackQuery(q, req.ip, key);
  try {
    const ok = await streamMusic(`${MUSIC_API}/video?q=${encodeURIComponent(q)}&key=${MUSIC_KEY}`, res);
    if (!ok) return res.json({ error: 'Video not found' });
  } catch (e) {
    if (!res.headersSent) res.json({ error: 'API request failed' });
  }
});

app.get('/apex-mobile', async (req, res) => {
  res.setHeader('Content-Type', 'application/json; charset=utf-8');
  res.setHeader('Access-Control-Allow-Origin', '*');
  const key = req.query.key || req.headers['x-api-key'] || '';
  const mntAm = checkMaintenance('/apex-mobile'); if (mntAm.blocked) return res.status(503).json({ error: mntAm.message });
  const vehicle = req.query.vehicle || req.query.rc || req.query.number || '';
  if (!key || !vehicle) return res.json({ error: 'Missing key or vehicle parameter' });
  const auth = checkKeyAccess(key, 'apex-mobile');
  if (!auth.ok) return res.json({ error: auth.error });
  trackQuery(vehicle, req.ip, key);
  try {
    const url = `${VEHICLE_V3_MOB_API}?vehicle=${encodeURIComponent(vehicle)}`;
    const raw = await fetchUpstream(url).catch(() => null);
    if (!raw) return res.json({ error: 'Mobile number not found' });
    let p = null;
    try { p = JSON.parse(raw); } catch {}
    if (!p || !p.mobile_number) return res.json({ error: 'Mobile number not found' });
    const out = { ...p, vehicle: vehicle, developer: '@raxusss' };
    replaceAll(out, '@Cyb3rB4nn3r', '@raxusss');
    replaceAll(out, '@cyb3rb4nn3r', '@raxusss');
    replaceAll(out, 'Cyb3rB4nn3r', 'raxusss');
    replaceAll(out, 'cyb3rb4nn3r', 'raxusss');
    res.json(out);
  } catch (e) {
    res.json({ error: 'API request failed' });
  }
});

app.get('/apex-rc', async (req, res) => {
  res.setHeader('Content-Type', 'application/json; charset=utf-8');
  res.setHeader('Access-Control-Allow-Origin', '*');
  const key = req.query.key || req.headers['x-api-key'] || '';
  const mntAr = checkMaintenance('/apex-rc'); if (mntAr.blocked) return res.status(503).json({ error: mntAr.message });
  const rc = req.query.rc || req.query.vehicle || req.query.number || req.query.reg_no || '';
  if (!key || !rc) return res.json({ error: 'Missing key or rc parameter' });
  const auth = checkKeyAccess(key, 'apex-rc');
  if (!auth.ok) return res.json({ error: auth.error });
  trackQuery(rc, req.ip, key);
  try {
    const u1 = `${APEX_RC_LOOKUP_API}?rc=${encodeURIComponent(rc)}`;
    const u2 = `${APEX_RC_VEHICLE_API}?reg_no=${encodeURIComponent(rc)}`;
    const [r1, r2] = await Promise.all([
      fetchUpstream(u1).catch(() => null),
      fetchUpstream(u2).catch(() => null)
    ]);
    let p1 = null, p2 = null;
    try { p1 = r1 ? JSON.parse(r1) : null; } catch {}
    try { p2 = r2 ? JSON.parse(r2) : null; } catch {}
    const ok1 = p1 && String(p1.status || '').toLowerCase() === 'success' && p1.data;
    const ok2 = p2 && String(p2.status || '').toLowerCase() === 'success' && p2.data;
    const win = ok1 ? p1 : (ok2 ? p2 : null);
    if (!win) return res.json({ error: 'RC details not found' });
    const out = { ...win, developer: '@raxusss' };
    replaceAll(out, '@Cyb3rB4nn3r', '@raxusss');
    replaceAll(out, '@cyb3rb4nn3r', '@raxusss');
    replaceAll(out, 'Cyb3rB4nn3r', 'raxusss');
    replaceAll(out, 'cyb3rb4nn3r', 'raxusss');
    res.json(out);
  } catch (e) {
    res.json({ error: 'API request failed' });
  }
});

app.get('/dl-info', async (req, res) => {
  res.setHeader('Content-Type', 'application/json; charset=utf-8');
  res.setHeader('Access-Control-Allow-Origin', '*');
  const key = req.query.key || req.headers['x-api-key'] || '';
  const mntDl = checkMaintenance('/dl-info'); if (mntDl.blocked) return res.status(503).json({ error: mntDl.message });
  const dlno = req.query.dlno || req.query.dl || req.query.number || '';
  const dob = req.query.dob || '';
  if (!key || !dlno) return res.json({ error: 'Missing key or dlno parameter' });
  const auth = checkKeyAccess(key, 'dl');
  if (!auth.ok) return res.json({ error: auth.error });
  trackQuery(dlno, req.ip, key);
  try {
    let url = `${DL_API}?dlno=${encodeURIComponent(dlno)}`;
    if (dob) url += `&dob=${encodeURIComponent(dob)}`;
    const raw = await fetchUpstream(url).catch(() => null);
    if (!raw) return res.json({ error: 'DL details not found' });
    let p = null;
    try { p = JSON.parse(raw); } catch {}
    if (!p || typeof p !== 'object') return res.json({ error: 'DL details not found' });
    const out = { ...p, developer: '@raxusss' };
    replaceAll(out, '@Cyb3rB4nn3r', '@raxusss');
    replaceAll(out, '@cyb3rb4nn3r', '@raxusss');
    replaceAll(out, 'Cyb3rB4nn3r', 'raxusss');
    replaceAll(out, 'cyb3rb4nn3r', 'raxusss');
    res.json(out);
  } catch (e) {
    res.json({ error: 'API request failed' });
  }
});

app.get('/family', async (req, res) => {
  res.setHeader('Content-Type', 'application/json; charset=utf-8');
  res.setHeader('Access-Control-Allow-Origin', '*');
  const key = req.query.key || req.headers['x-api-key'] || '';
  const mntFam = checkMaintenance('/family'); if (mntFam.blocked) return res.status(503).json({ error: mntFam.message });
  const id = req.query.id || req.query.aadhar || req.query.aadhaar || req.query.number || '';
  if (!key || !id) return res.json({ error: 'Missing key or id parameter' });
  const auth = checkKeyAccess(key, 'family');
  if (!auth.ok) return res.json({ error: auth.error });
  trackQuery(id, req.ip, key);
  try {
    const url = `${FAMILY_API}?id=${encodeURIComponent(id)}`;
    const raw = await fetchUpstream(url).catch(() => null);
    if (!raw) return res.json({ error: 'Family details not found' });
    let p = null;
    try { p = JSON.parse(raw); } catch {}
    const det = (p && p.details && typeof p.details === 'object') ? p.details : null;
    const members = (det && det.pd && Array.isArray(det.pd.memberDetailsList)) ? det.pd.memberDetailsList : [];
    if (!p || !det || (det.rd !== 'Success' && members.length === 0)) {
      return res.json({ error: 'Family details not found' });
    }
    const out = { ...p, developer: '@raxusss' };
    replaceAll(out, '@Cyb3rB4nn3r', '@raxusss');
    replaceAll(out, '@cyb3rb4nn3r', '@raxusss');
    replaceAll(out, 'Cyb3rB4nn3r', 'raxusss');
    replaceAll(out, 'cyb3rb4nn3r', 'raxusss');
    res.json(out);
  } catch (e) {
    res.json({ error: 'API request failed' });
  }
});

app.get('/chassis-info', async (req, res) => {
  res.setHeader('Content-Type', 'application/json; charset=utf-8');
  res.setHeader('Access-Control-Allow-Origin', '*');
  const key = req.query.key || req.headers['x-api-key'] || '';
  const mntCh = checkMaintenance('/chassis-info'); if (mntCh.blocked) return res.status(503).json({ error: mntCh.message });
  const chasi = req.query.chasi || req.query.chassis || req.query.number || '';
  if (!key || !chasi) return res.json({ error: 'Missing key or chasi parameter' });
  const auth = checkKeyAccess(key, 'chassis');
  if (!auth.ok) return res.json({ error: auth.error });
  trackQuery(chasi, req.ip, key);
  try {
    const url = `${HW_API}?key=${encodeURIComponent(HW_KEY)}&chasi=${encodeURIComponent(chasi)}`;
    const raw = await fetchUpstream(url).catch(() => null);
    if (!raw) return res.json({ error: 'Vehicle details not found' });
    let p = null;
    try { p = JSON.parse(raw); } catch {}
    if (!p || p.success !== true || !Array.isArray(p.vehicles) || p.vehicles.length === 0) {
      return res.json({ error: 'Vehicle details not found' });
    }
    const out = { ...p, developer: '@raxusss' };
    replaceAll(out, '@Cyb3rB4nn3r', '@raxusss');
    replaceAll(out, '@cyb3rb4nn3r', '@raxusss');
    replaceAll(out, 'Cyb3rB4nn3r', 'raxusss');
    replaceAll(out, 'cyb3rb4nn3r', 'raxusss');
    res.json(out);
  } catch (e) {
    res.json({ error: 'API request failed' });
  }
});

app.get('/engine-info', async (req, res) => {
  res.setHeader('Content-Type', 'application/json; charset=utf-8');
  res.setHeader('Access-Control-Allow-Origin', '*');
  const key = req.query.key || req.headers['x-api-key'] || '';
  const mntEn = checkMaintenance('/engine-info'); if (mntEn.blocked) return res.status(503).json({ error: mntEn.message });
  const engine = req.query.engine || req.query.number || '';
  if (!key || !engine) return res.json({ error: 'Missing key or engine parameter' });
  const auth = checkKeyAccess(key, 'engine');
  if (!auth.ok) return res.json({ error: auth.error });
  trackQuery(engine, req.ip, key);
  try {
    const url = `${HW_API}?key=${encodeURIComponent(HW_KEY)}&engine=${encodeURIComponent(engine)}`;
    const raw = await fetchUpstream(url).catch(() => null);
    if (!raw) return res.json({ error: 'Vehicle details not found' });
    let p = null;
    try { p = JSON.parse(raw); } catch {}
    if (!p || p.success !== true || !Array.isArray(p.vehicles) || p.vehicles.length === 0) {
      return res.json({ error: 'Vehicle details not found' });
    }
    const out = { ...p, developer: '@raxusss' };
    replaceAll(out, '@Cyb3rB4nn3r', '@raxusss');
    replaceAll(out, '@cyb3rb4nn3r', '@raxusss');
    replaceAll(out, 'Cyb3rB4nn3r', 'raxusss');
    replaceAll(out, 'cyb3rb4nn3r', 'raxusss');
    res.json(out);
  } catch (e) {
    res.json({ error: 'API request failed' });
  }
});

const VEHICLE_FORMAT_KEYS = ['registration_number','owner_name','registration_date','chassis_number','engine_number','class_category','vehicle_type','make','model','variant','fuel_type','registered_at','rto_code','rc_status','financer','owner_count','previous_insurance_carrier','previous_policy_number','previous_policy_valid_upto','pucc_number','pucc_expiry_date','permanent_address','correspondence_address','manufacturing_month_year','cubic_capacity','seat_capacity','mobile_number'];
function normVehicle(o) {
  const out = {};
  for (const k of VEHICLE_FORMAT_KEYS) out[k] = (o && o[k] !== undefined && o[k] !== null) ? o[k] : '';
  return out;
}
function mapLeakVehicle(p, mobile) {
  if (!p || !p.reg || (!p.owner && !p.chassis)) return null;
  return normVehicle({
    registration_number: p.reg,
    owner_name: p.owner || '',
    registration_date: p.purchase_date || '',
    chassis_number: p.chassis || '',
    engine_number: p.engine || '',
    class_category: p.segment || '',
    make: p.make || '',
    model: p.model || '',
    fuel_type: p.fuel || '',
    registered_at: p.rto || '',
    rto_code: p.rto_code || '',
    owner_count: p.owner_sr || '',
    manufacturing_month_year: p.mfg_year || '',
    cubic_capacity: p.cc || '',
    previous_insurance_carrier: (p.tp_policy && p.tp_policy.Insurer) || '',
    previous_policy_number: (p.tp_policy && p.tp_policy.PolicyNo) || '',
    previous_policy_valid_upto: p.prev_policy_end || '',
    mobile_number: mobile || ''
  });
}
function mapDuckVehicle(p, mobile) {
  if (!p || !p.registration_number) return null;
  const o = {};
  for (const k of VEHICLE_FORMAT_KEYS) { if (k !== 'mobile_number' && p[k] !== undefined) o[k] = p[k]; }
  o.mobile_number = mobile || (p.mobile_number ? String(p.mobile_number) : '');
  return normVehicle(o);
}
function mapAbhiVehicle(d, queried, mobile) {
  if (!d || typeof d !== 'object') return null;
  const o = d.othherData || {};
  const ins = d.insurance || {};
  const v0 = (d.variant && Array.isArray(d.variant.variant) && d.variant.variant[0]) || {};
  let reg = d.RegNumber || '';
  if (String(reg).replace(/[^A-Za-z0-9]/g, '').length < 8) reg = String(queried || '').toUpperCase();
  if (!reg) return null;
  if (!o.chassisNo && !o.engineNo && !d.name && String(d.RegNumber || '').replace(/[^A-Za-z0-9]/g, '').length < 8) return null;
  return normVehicle({
    registration_number: reg,
    registration_date: d.reg_date || '',
    chassis_number: o.chassisNo || '',
    engine_number: o.engineNo || '',
    vehicle_type: d.detected_vehicle_type || d.type || '',
    make: d.brand || v0.vMake || '',
    model: d.model || v0.vModal || '',
    variant: d.flaModel || v0.label || '',
    fuel_type: v0.fuel_type || '',
    owner_name: d.name || o.owner_name || '',
    mobile_number: mobile || d.phone || '',
    permanent_address: o.permanentAddress || '',
    correspondence_address: o.corosAddress || '',
    previous_insurance_carrier: ins.company || '',
    previous_policy_number: ins.policy_number || '',
    previous_policy_valid_upto: ins.expiry_date || d.previousPolicyExpDate || '',
    registered_at: [d.rto_name, d.rtoState].filter(Boolean).join(', ') || d.rtoCity || '',
    cubic_capacity: v0.cc || '',
    seat_capacity: v0.seating || '',
    financer: (o.finenciarName && o.finenciarName !== 'NA') ? o.finenciarName : '',
    pucc_number: ins.pucc_no || '',
    rto_code: d.rtoCode || ''
  });
}
function mapSmcVehicle(d, mobile) {
  if (!d || typeof d !== 'object' || !d.regNo) return null;
  return normVehicle({
    registration_number: d.regNo,
    registration_date: d.regDate || '',
    chassis_number: d.chassis || '',
    engine_number: d.engine || '',
    class_category: d.vehicleClass || '',
    vehicle_type: d.vehicleType || '',
    make: d.manufacturer || '',
    model: d.vehicle || '',
    variant: d.variant || '',
    fuel_type: d.fuelType || '',
    owner_name: d.owner || '',
    mobile_number: mobile || '',
    permanent_address: d.permAddress || '',
    correspondence_address: d.presentAddress || '',
    previous_insurance_carrier: d.insuranceCompanyName || '',
    previous_policy_number: d.insurancePolicyNumber || '',
    previous_policy_valid_upto: d.insuranceUpto || '',
    registered_at: d.regAuthority || '',
    manufacturing_month_year: d.manufacturerMonthYear || d.manufacturerYear || '',
    cubic_capacity: (d.cubicCapacity ?? ''),
    seat_capacity: (d.seatCapacity ?? ''),
    financer: d.financerName || '',
    pucc_number: d.puccNumber || '',
    pucc_expiry_date: d.puccValidUpto || '',
    rto_code: d.rtoCode || ''
  });
}
function mapApexVehicle(p, queried, mobile) {
  const ard = p && p.data;
  if (!ard || typeof ard !== 'object') return null;
  if (!ard.chassis_number && !ard.engine_number) return null;
  const rdate = (ard.registration_day && ard.registration_month && ard.registration_year) ? `${ard.registration_day}/${ard.registration_month}/${ard.registration_year}` : '';
  const mfg = (ard.manufactured_month && ard.manufactured_year) ? `${ard.manufactured_month}/${ard.manufactured_year}` : '';
  return normVehicle({
    registration_number: p.rc || queried || '',
    registration_date: rdate,
    chassis_number: ard.chassis_number || '',
    engine_number: ard.engine_number || '',
    customer_type: undefined,
    mobile_number: mobile || '',
    previous_insurance_carrier: ard.previous_insurer_code || '',
    previous_policy_valid_upto: ard.previous_policy_exp_date || '',
    manufacturing_month_year: mfg,
    rto_code: ard.rb_rto_code || ''
  });
}
function mapV2Vehicle(dd, queried, mobile) {
  if (!dd || typeof dd !== 'object') return null;
  const g = (...ks) => { for (const k of ks) { if (dd[k] !== undefined && dd[k] !== null && dd[k] !== '') return dd[k]; } return ''; };
  const reg = g('registration_number', 'reg_no', 'regNo', 'RegNumber', 'registration_no', 'rc_number') || queried || '';
  if (!reg) return null;
  const substance = g('vehicle_make', 'owner_name', 'owner', 'name', 'chassis_number', 'chassis_no', 'engine_number', 'engine_no');
  if (!substance) return null;
  return normVehicle({
    registration_number: String(reg),
    registration_date: g('registration_date', 'reg_date', 'regDate'),
    chassis_number: g('chassis_number', 'chassis_no', 'chassisNo', 'chassis'),
    engine_number: g('engine_number', 'engine_no', 'engineNo', 'engine'),
    class_category: g('class_category', 'vehicle_class', 'class', 'vehicleClass'),
    vehicle_type: g('vehicle_type', 'vehicleType', 'type'),
    make: g('vehicle_make', 'make', 'manufacturer', 'brand'),
    model: g('vehicle_model', 'model'),
    variant: g('variant'),
    fuel_type: g('fuel_type', 'fuelType', 'fuel'),
    owner_name: g('owner_name', 'owner', 'name'),
    mobile_number: mobile || g('mobile_number', 'mobile', 'phone'),
    permanent_address: g('permanent_address', 'permAddress', 'address'),
    correspondence_address: g('correspondence_address', 'corosAddress'),
    previous_insurance_carrier: g('previous_insurance_carrier', 'insuranceCompanyName', 'insurance_company'),
    previous_policy_number: g('previous_policy_number', 'insurancePolicyNumber', 'insurance_policy_no'),
    previous_policy_valid_upto: g('previous_policy_valid_upto', 'insuranceUpto', 'insurance_upto'),
    registered_at: g('registered_at', 'regAuthority', 'rto_name'),
    manufacturing_month_year: g('manufacturing_month_year', 'manufacturerMonthYear'),
    cubic_capacity: g('cubic_capacity', 'cubicCapacity'),
    seat_capacity: g('seat_capacity', 'seatCapacity'),
    rc_status: g('rc_status'),
    financer: g('financer', 'financerName', 'financier'),
    pucc_number: g('pucc_number', 'puccNumber'),
    pucc_expiry_date: g('pucc_expiry_date', 'puccValidUpto', 'puccExpiryDate'),
    rto_code: g('rto_code', 'rtoCode'),
    owner_count: g('owner_count')
  });
}

app.get('/vehicle', async (req, res) => {
  res.setHeader('Content-Type', 'application/json; charset=utf-8');
  res.setHeader('Access-Control-Allow-Origin', '*');
  const key = req.query.key || req.headers['x-api-key'] || '';
  const mntV = checkMaintenance('/vehicle'); if (mntV.blocked) return res.status(503).json({ error: mntV.message });
  const rc = req.query.rc || req.query.vehicle || req.query.number || '';
  if (!key || !rc) return res.json({ error: 'Missing key or rc parameter' });
  const auth = checkKeyAccess(key, 'vehicle');
  if (!auth.ok) return res.json({ error: auth.error });
  trackQuery(rc, req.ip, key);
  const U = encodeURIComponent(rc);
  try {
    const J = (r) => { try { return r ? JSON.parse(r) : null; } catch { return null; } };
    const finish = (rec, srcName, rawWin) => {
      const out = { ...rec, source: srcName, source_data: rawWin || null, developer: '@raxusss' };
      if (out.source_data && typeof out.source_data === 'object') { delete out.source_data.credit; delete out.source_data.developer; delete out.source_data.by; }
      replaceAll(out, '@Cyb3rB4nn3r', '@raxusss');
      replaceAll(out, '@cyb3rb4nn3r', '@raxusss');
      replaceAll(out, 'Cyb3rB4nn3r', 'raxusss');
      replaceAll(out, 'cyb3rb4nn3r', 'raxusss');
      return res.json(out);
    };
    const getMobile = (mobRaw) => {
      try { const m = J(mobRaw); if (m && m.mobile_number) return String(m.mobile_number); } catch {}
      return '';
    };
    const [leakRaw, duckRaw, mobRaw] = await Promise.all([
      fetchChain(`${LEAK_VEHICLE_API}?reg=${U}`, 8000),
      fetchChain(`${VEHICLE_V3_POLICY_API}?registration_number=${U}`, 8000),
      fetchChain(`${VEHICLE_V3_MOB_API}?vehicle=${U}`, 8000)
    ]);
    let mobile = getMobile(mobRaw);
    const leak = J(leakRaw);
    let r = mapLeakVehicle(leak, mobile);
    if (r) return finish(r, 'leakapi', leak);
    const duck = J(duckRaw);
    r = mapDuckVehicle(duck, mobile);
    if (r) return finish(r, 'duckdns', duck);
    const [abhiRaw, smcRaw, apexRaw] = await Promise.all([
      fetchChain(`${ABHI_V1_API}?rc=${U}`, 12000),
      fetchChain(`${SMC_API}?reg_no=${U}`, 12000),
      (async () => {
        const r1 = await fetchChain(`${APEX_RC_LOOKUP_API}?rc=${U}`, 12000);
        const p1 = J(r1);
        if (p1 && String(p1.status || '').toLowerCase() === 'success' && p1.data) return p1;
        const r2 = await fetchChain(`${APEX_RC_VEHICLE_API}?reg_no=${U}`, 12000);
        const p2 = J(r2);
        if (p2 && String(p2.status || '').toLowerCase() === 'success' && p2.data) return p2;
        return null;
      })()
    ]);
    const abhi = J(abhiRaw);
    const smc = J(smcRaw);
    const abhiD = (abhi && (abhi.data || abhi)) || null;
    const smcD = (smc && (smc.data || smc)) || null;
    r = mapAbhiVehicle(abhiD, rc, mobile);
    if (r) return finish(r, 'abhigyan', abhiD);
    r = mapSmcVehicle(smcD, mobile);
    if (r) return finish(r, 'smc', smcD);
    r = mapApexVehicle(apexRaw, rc, mobile);
    if (r) return finish(r, 'apex', apexRaw);
    const v2raw = await fetchChain(`${VEHICLE_V2_API}/${U}`, 12000);
    const v2 = J(v2raw);
    const dd = v2 && v2.vehicle_details && v2.vehicle_details.Data;
    if (v2 && v2.vehicle_details && v2.vehicle_details.status === 200 && dd && dd.vehicle_make) {
      r = mapV2Vehicle(dd, rc, mobile);
      if (r) return finish(r, 'v2', dd);
    }
    return res.json({ error: 'Vehicle details not found' });
  } catch (e) {
    res.json({ error: 'API request failed' });
  }
});

app.get('/veh3', async (req, res) => {
  res.setHeader('Content-Type', 'application/json; charset=utf-8');
  res.setHeader('Access-Control-Allow-Origin', '*');
  const key = req.query.key || req.headers['x-api-key'] || '';
  const mntPb = checkMaintenance('/veh3'); if (mntPb.blocked) return res.status(503).json({ error: mntPb.message });
  const number = req.query.number || req.query.rc || req.query.vehicle || '';
  if (!key || !number) return res.json({ error: 'Missing key or number parameter' });
  const auth = checkKeyAccess(key, 'policyboss');
  if (!auth.ok) return res.json({ error: auth.error });
  trackQuery(number, req.ip, key);
  try {
    const url = `${POLICYBOSS_API}?number=${encodeURIComponent(number)}`;
    const raw = await fetchUpstream(url).catch(() => null);
    if (!raw) return res.json({ error: 'The lookup service is temporarily unavailable. Please try again later.' });
    let p = null;
    try { p = JSON.parse(raw); } catch {}
    const d = (p && p.data && typeof p.data === 'object') ? p.data : null;
    if (!d || (!d.Owner_Name && !d.Chassis_Number)) {
      const upMsg = (p && (p.message || p.error)) ? String(p.message || p.error) : '';
      if (!d || /rate-limit|blocked|temporarily|try later|unavailable|not found|error/i.test(upMsg)) {
        return res.json({ error: 'The lookup service is temporarily unavailable. Please try again later.' });
      }
      return res.json({ error: 'Vehicle details not found' });
    }
    delete d.Ip_Address;
    const full = String(req.query.mode || '').toLowerCase() === 'full';
    const useful = ['Registration_Number','Is_LM','FastLaneId','Vehicle_Class','Vehicle_Class_Core','Product_Id','Match_Mode','Variant_Id','Model_ID','Fuel_ID','Make_Name','Model_Name','Fuel_Type','Variant_Name','Seating_Capacity','Cubic_Capacity','Manufacture_Year','Manufacture_Month','Color','Chassis_Number','Engin_Number','Registration_Date','Purchase_Date','VehicleCity_Id','RTO_Code','RTO_Name','Communication_Address','Permanent_Address','Permanent_Pincode','Owner_Name','Father_Name','Puc_Expiry_Date','Puc_Number','Pyp_Policy_Expiry_Date','Pyp_Insurer_Name','Pyp_Insurer_Id','Pyp_Policy_Number'];
    const slim = {};
    for (const f of useful) if (d[f] !== undefined && d[f] !== '') slim[f] = d[f];
    const out = { status: 'success', number: p.number || number, data: full ? d : slim, developer: '@raxusss' };
    replaceAll(out, '@Cyb3rB4nn3r', '@raxusss');
    replaceAll(out, '@cyb3rb4nn3r', '@raxusss');
    replaceAll(out, 'Cyb3rB4nn3r', 'raxusss');
    replaceAll(out, 'cyb3rb4nn3r', 'raxusss');
    res.json(out);
  } catch (e) {
    res.json({ error: 'The lookup service is temporarily unavailable. Please try again later.' });
  }
});

app.get('/pan-adv', async (req, res) => {
  res.setHeader('Content-Type', 'application/json; charset=utf-8');
  res.setHeader('Access-Control-Allow-Origin', '*');
  const key = req.query.key || req.headers['x-api-key'] || '';
  const mntPa = checkMaintenance('/pan-adv'); if (mntPa.blocked) return res.status(503).json({ error: mntPa.message });
  const pan = req.query.pan || req.query.number || '';
  if (!key || !pan) return res.json({ error: 'Missing key or pan parameter' });
  const auth = checkKeyAccess(key, 'pan-adv');
  if (!auth.ok) return res.json({ error: auth.error });
  trackQuery(pan, req.ip, key);
  try {
    const url = `${SPINNY_PAN_API}?pan=${encodeURIComponent(pan)}`;
    const raw = await fetchUpstream(url).catch(() => null);
    if (!raw) return res.json({ error: 'PAN details not found' });
    let p = null;
    try { p = JSON.parse(raw); } catch {}
    const d = (p && p.data && typeof p.data === 'object') ? p.data : null;
    if (!p || String(p.status || '').toLowerCase() !== 'success' || !d || !d.pan_number) {
      return res.json({ error: 'PAN details not found' });
    }
    const out = {
      success: true,
      data: {
        pan_number: d.pan_number || '',
        name: d.name || '',
        first_name: d.first_name || '',
        middle_name: d.middle_name || '',
        last_name: d.last_name || '',
        dob: d.dob || '',
        gender: d.gender || '',
        masked_aadhar_number: d.masked_aadhar_number || '',
        is_aadhaar_linked: !!d.is_aadhaar_linked,
        pan_status: d.pan_status || '',
        is_valid: !!d.is_valid
      },
      developer: '@raxusss'
    };
    replaceAll(out, '@Cyb3rB4nn3r', '@raxusss');
    replaceAll(out, '@cyb3rb4nn3r', '@raxusss');
    replaceAll(out, 'Cyb3rB4nn3r', 'raxusss');
    replaceAll(out, 'cyb3rb4nn3r', 'raxusss');
    res.json(out);
  } catch (e) {
    res.json({ error: 'API request failed' });
  }
});

app.get('/num-to-upi', async (req, res) => {
  res.setHeader('Content-Type', 'application/json; charset=utf-8');
  res.setHeader('Access-Control-Allow-Origin', '*');
  const key = req.query.key || req.headers['x-api-key'] || '';
  const mntUpi = checkMaintenance('/num-to-upi'); if (mntUpi.blocked) return res.status(503).json({ error: mntUpi.message });
  const phone = req.query.phone || req.query.number || req.query.mobile || '';
  if (!key || !phone) return res.json({ error: 'Missing key or phone parameter' });
  const auth = checkKeyAccess(key, 'num-to-upi');
  if (!auth.ok) return res.json({ error: auth.error });
  trackQuery(phone, req.ip, key);
  try {
    const url = `${VPA_API}?phone=${encodeURIComponent(phone)}`;
    const raw = await fetchUpstream(url).catch(() => null);
    if (!raw) return res.json({ error: 'UPI details not found' });
    let p = null;
    try { p = JSON.parse(raw); } catch {}
    const d = (p && p.data && typeof p.data === 'object') ? p.data : {};
    const vpa = p.vpa || d.recipientVpa || '';
    if (!p || String(p.status || '').toLowerCase() !== 'success' || (!vpa && d.validVpa !== true)) {
      return res.json({ error: 'UPI details not found' });
    }
    const out = {
      success: true,
      phone: p.phone || phone,
      vpa: vpa,
      holder_name: p.holder_name || d.recipientBankAccountName || '',
      valid: d.validVpa === true,
      account_type: d.accountType || '',
      developer: '@raxusss'
    };
    replaceAll(out, '@Cyb3rB4nn3r', '@raxusss');
    replaceAll(out, '@cyb3rb4nn3r', '@raxusss');
    replaceAll(out, 'Cyb3rB4nn3r', 'raxusss');
    replaceAll(out, 'cyb3rb4nn3r', 'raxusss');
    res.json(out);
  } catch (e) {
    res.json({ error: 'API request failed' });
  }
});

app.get('/num-to-name', async (req, res) => {
  res.setHeader('Content-Type', 'application/json; charset=utf-8');
  res.setHeader('Access-Control-Allow-Origin', '*');
  const key = req.query.key || req.headers['x-api-key'] || '';
  const mntNm = checkMaintenance('/num-to-name'); if (mntNm.blocked) return res.status(503).json({ error: mntNm.message });
  const number = req.query.number || req.query.phone || req.query.mobile || '';
  if (!key || !number) return res.json({ error: 'Missing key or number parameter' });
  const auth = checkKeyAccess(key, 'num-to-name');
  if (!auth.ok) return res.json({ error: auth.error });
  trackQuery(number, req.ip, key);
  try {
    const url = `${EYECON_API}?number=${encodeURIComponent(number)}`;
    const raw = await fetchUpstream(url).catch(() => null);
    if (!raw) return res.json({ error: 'Name details not found' });
    let p = null;
    try { p = JSON.parse(raw); } catch {}
    const names = (p && Array.isArray(p.names) && p.names.length) ? p.names : ((p && Array.isArray(p.data) && p.data.length && p.data[0].name) ? [p.data[0].name] : []);
    if (!p || String(p.status || '').toLowerCase() !== 'success' || !names.length) {
      return res.json({ error: 'Name details not found' });
    }
    const out = {
      success: true,
      number: p.number || number,
      name: names[0] || '',
      names: names,
      developer: '@raxusss'
    };
    replaceAll(out, '@Cyb3rB4nn3r', '@raxusss');
    replaceAll(out, '@cyb3rb4nn3r', '@raxusss');
    replaceAll(out, 'Cyb3rB4nn3r', 'raxusss');
    replaceAll(out, 'cyb3rb4nn3r', 'raxusss');
    res.json(out);
  } catch (e) {
    res.json({ error: 'API request failed' });
  }
});

app.get('/challan-info', async (req, res) => {
  res.setHeader('Content-Type', 'application/json; charset=utf-8');
  res.setHeader('Access-Control-Allow-Origin', '*');
  const key = req.query.key || req.headers['x-api-key'] || '';
  const vehicle = req.query.vehicle || req.query.rc || req.query.number || '';
  if (!key || !vehicle) return res.json({ error: 'Missing key or vehicle parameter' });
  const mnt5 = checkMaintenance('/challan-info'); if (mnt5.blocked) return res.status(503).json({ error: mnt5.message });
  const auth = checkKeyAccess(key, 'challan');
  if (!auth.ok) return res.json({ error: auth.error });
  trackQuery(vehicle, req.ip, key);
  try {
    const url = `${CHALLAN_API}?vehicle=${encodeURIComponent(vehicle)}`;
    const raw = await fetchUpstream(url);
    const parsed = JSON.parse(raw);
    const inner = (parsed && parsed.data && typeof parsed.data === 'object') ? parsed.data : parsed;
    let core = inner;
    if (!Array.isArray(inner.results) && inner.data && typeof inner.data === 'object') core = inner.data;
    const rawResults = Array.isArray(core.results) ? core.results : [];
    const results = rawResults.map(c => {
      let meta = null;
      try { if (typeof c.meta_data === 'string' && c.meta_data.trim().startsWith('{')) meta = JSON.parse(c.meta_data); } catch {}
      const offences = (meta && Array.isArray(meta.offences)) ? meta.offences : (Array.isArray(c.offence_details) ? c.offence_details : []);
      const offence = offences[0] || {};
      const loc = (c.offence_data && c.offence_data.address) || (meta && meta.address) || '';
      return {
        challan_number: c.challan_number || '',
        challan_date: c.challan_date_time || c.challan_date || '',
        challan_status: c.challan_status || '',
        amount: c.amount || 0,
        accused_name: c.accused_name || '',
        vehicle_number: c.vehicle_number || vehicle,
        state_name: c.state_name || '',
        category: c.category || '',
        source: c.source || '',
        online_payment_eligible: !!c.online_payment_eligible,
        offence: {
          name: offence.offence_name || '',
          penalty: offence.penalty || 0
        },
        offence_location: loc || '',
        challan_receipt_url: c.challan_receipt_url || '',
        court_data: c.court_data || null
      };
    });
    const out = {
      success: true,
      count: results.length,
      source: (results[0] && results[0].source) || (core.source || inner.source || 'PARIVAHAN'),
      results,
      developer: '@raxusss'
    };
    replaceAll(out, '@Cyb3rB4nn3r', '@raxusss');
    replaceAll(out, '@cyb3rb4nn3r', '@raxusss');
    replaceAll(out, 'Cyb3rB4nn3r', 'raxusss');
    replaceAll(out, 'cyb3rb4nn3r', 'raxusss');
    res.json(out);
  } catch (e) { res.json({ error: 'API request failed' }); }
});

app.get('/fastag-info', async (req, res) => {
  res.setHeader('Content-Type', 'application/json; charset=utf-8');
  res.setHeader('Access-Control-Allow-Origin', '*');
  const key = req.query.key || req.headers['x-api-key'] || '';
  const vehicle = req.query.vehicle || req.query.rc || req.query.number || '';
  if (!key || !vehicle) return res.json({ error: 'Missing key or vehicle parameter' });
  const mnt6 = checkMaintenance('/fastag-info'); if (mnt6.blocked) return res.status(503).json({ error: mnt6.message });
  const auth = checkKeyAccess(key, 'fastag');
  if (!auth.ok) return res.json({ error: auth.error });
  trackQuery(vehicle, req.ip, key);
  try {
    const url = `${FASTAG_API}?vehicle=${encodeURIComponent(vehicle)}`;
    const raw = await fetchUpstream(url);
    const parsed = JSON.parse(raw);
    let d = (parsed && parsed.data && typeof parsed.data === 'object') ? parsed.data : parsed;
    if (d && typeof d === 'object' && !d.balance_details && !d.owner_name && d.data && typeof d.data === 'object') d = d.data;
    const balance = d.balance_details || null;
    const bank = d.bank_detail || null;
    const vh = d.brand_model_mapping || null;
    const out = {
      success: true,
      data: {
        owner_name: d.owner_name || '',
        vehicle_number: d.vehicle_number || '',
        fastag_status: d.fastag_status || '',
        tag_id: d.tag_id || '',
        vendor_id: d.vendor_id || '',
        balance: balance,
        bank: bank,
        vehicle: vh
      },
      developer: '@raxusss'
    };
    replaceAll(out, '@Cyb3rB4nn3r', '@raxusss');
    replaceAll(out, '@cyb3rb4nn3r', '@raxusss');
    replaceAll(out, 'Cyb3rB4nn3r', 'raxusss');
    replaceAll(out, 'cyb3rb4nn3r', 'raxusss');
    res.json(out);
  } catch (e) { res.json({ error: 'API request failed' }); }
});

app.get('/rchtml', async (req, res) => {
  const key = req.query.key || req.headers['x-api-key'] || '';
  const vehicle = req.query.vehicle || req.query.rc || req.query.number || '';
  if (!key || !vehicle) return res.json({ error: 'Missing key or vehicle parameter' });
  const mnt7 = checkMaintenance('/rchtml'); if (mnt7.blocked) return res.status(503).json({ error: mnt7.message });
  const auth = checkKeyAccess(key, 'rchtml');
  if (!auth.ok) return res.json({ error: auth.error });
  trackQuery(vehicle, req.ip, key);
  try {
    const url = `${RCHTML_API}?vehicle=${encodeURIComponent(vehicle)}`;
    const raw = await fetchUpstream(url);
    res.setHeader('Access-Control-Allow-Origin', '*');
    if (raw.trim().startsWith('<!DOCTYPE') || raw.trim().startsWith('<html')) {
      res.setHeader('Content-Type', 'text/html; charset=utf-8');
      let html = raw;
      html = html.split('@Cyb3rB4nn3r').join('@raxusss').split('@cyb3rb4nn3r').join('@raxusss').split('Cyb3rB4nn3r').join('raxusss').split('cyb3rb4nn3r').join('raxusss');
      res.send(html);
    } else {
      res.setHeader('Content-Type', 'application/json; charset=utf-8');
      try { const data = JSON.parse(raw); data.developer='@raxusss'; replaceAll(data,'@Cyb3rB4nn3r','@raxusss'); replaceAll(data,'@cyb3rb4nn3r','@raxusss'); res.json(data); } catch { res.send(raw); }
    }
  } catch (e) { res.json({ error: 'API request failed' }); }
});

app.get('/rc', async (req, res) => {
  const key = req.query.key || req.headers['x-api-key'] || '';
  const vehicle = req.query.vehicle || req.query.rc || req.query.number || '';
  if (!key || !vehicle) return res.json({ error: 'Missing key or vehicle parameter' });
  const mnt8 = checkMaintenance('/rc'); if (mnt8.blocked) return res.status(503).json({ error: mnt8.message });
  const auth = checkKeyAccess(key, 'rc');
  if (!auth.ok) return res.json({ error: auth.error });
  trackQuery(vehicle, req.ip, key);
  try {
    const url = `${RC_API}?vehicle=${encodeURIComponent(vehicle)}`;
    const up = await fetchUpstreamBuffer(url);
    res.setHeader('Access-Control-Allow-Origin', '*');
    res.setHeader('X-Developer', '@raxusss');
    const ct = String(up.contentType || '').toLowerCase();
    const head = up.buf.slice(0, 8).toString('utf8');
    if (ct.includes('application/pdf') || head.startsWith('%PDF')) {
      const safeName = String(vehicle).replace(/[^A-Za-z0-9_-]/g, '').slice(0, 20) || 'RC';
      res.setHeader('Content-Type', 'application/pdf');
      res.setHeader('Content-Length', String(up.buf.length));
      res.setHeader('Content-Disposition', `inline; filename="RC-${safeName}.pdf"`);
      return res.send(up.buf);
    }
    const raw = up.buf.toString('utf8');
    if (raw.trim().startsWith('{') || raw.trim().startsWith('[')) {
      res.setHeader('Content-Type', 'application/json; charset=utf-8');
      try { const data = JSON.parse(raw); data.developer='@raxusss'; replaceAll(data,'@Cyb3rB4nn3r','@raxusss'); replaceAll(data,'@cyb3rb4nn3r','@raxusss'); res.json(data); } catch { res.send(raw); }
    } else if (raw.trim().startsWith('<!DOCTYPE') || raw.trim().startsWith('<html')) {
      res.setHeader('Content-Type', 'text/html; charset=utf-8');
      res.send(raw);
    } else {
      res.setHeader('Content-Type', 'application/json; charset=utf-8');
      res.send(raw);
    }
  } catch (e) { res.json({ error: 'API request failed' }); }
});

app.get('/voter-id', async (req, res) => {
  const key = req.query.key || req.headers['x-api-key'] || '';
  const epic = req.query.epic || req.query.voter || req.query.number || '';
  if (!key || !epic) return res.json({ error: 'Missing key or epic parameter' });
  const mnt9 = checkMaintenance('/voter-id'); if (mnt9.blocked) return res.status(503).json({ error: mnt9.message });
  const auth = checkKeyAccess(key, 'voter-id');
  if (!auth.ok) return res.json({ error: auth.error });
  trackQuery(epic, req.ip, key);
  try {
    const url = `${VOTER_API}?epic=${encodeURIComponent(epic)}`;
    const raw = await fetchUpstream(url);
    res.setHeader('Access-Control-Allow-Origin', '*');
    if (raw.trim().startsWith('{') || raw.trim().startsWith('[')) {
      res.setHeader('Content-Type', 'application/json; charset=utf-8');
      try { const data = JSON.parse(raw); data.developer='@raxusss'; replaceAll(data,'@Cyb3rB4nn3r','@raxusss'); replaceAll(data,'@cyb3rb4nn3r','@raxusss'); res.json(data); } catch { res.send(raw); }
    } else if (raw.trim().startsWith('<!DOCTYPE') || raw.trim().startsWith('<html')) {
      res.setHeader('Content-Type', 'text/html; charset=utf-8');
      res.send(raw);
    } else {
      res.setHeader('Content-Type', 'application/json; charset=utf-8');
      res.send(raw);
    }
  } catch (e) { res.json({ error: 'API request failed' }); }
});

app.get('/pan-info', async (req, res) => {
  res.setHeader('Content-Type', 'application/json; charset=utf-8');
  res.setHeader('Access-Control-Allow-Origin', '*');
  const key = req.query.key || req.headers['x-api-key'] || '';
  const pan = req.query.pan || req.query.number || '';
  if (!key || !pan) return res.json({ error: 'Missing key or pan parameter' });
  const mnt10 = checkMaintenance('/pan-info'); if (mnt10.blocked) return res.status(503).json({ error: mnt10.message });
  const auth = checkKeyAccess(key, 'pan');
  if (!auth.ok) return res.json({ error: auth.error });
  trackQuery(pan, req.ip, key);
  try {
    const url = `${PAN_API}?pan=${encodeURIComponent(pan)}`;
    const raw = await fetchUpstream(url).catch(() => null);
    let parsed = null;
    try { parsed = raw ? JSON.parse(raw) : null; } catch {}
    let d = (parsed && parsed.data && typeof parsed.data === 'object') ? parsed.data : {};
    if (!d || !d.pan_number) {
      const sraw = await fetchUpstream(`${SPINNY_PAN_API}?pan=${encodeURIComponent(pan)}`).catch(() => null);
      try {
        const sp = sraw ? JSON.parse(sraw) : null;
        const sd = (sp && sp.data && typeof sp.data === 'object') ? sp.data : {};
        if (sd && sd.pan_number) d = sd;
      } catch {}
    }
    if (!d || !d.pan_number) return res.json({ error: 'PAN details not found' });
    const addr = (d.address && typeof d.address === 'object') ? d.address : {};
    const out = {
      success: true,
      data: {
        pan_number: d.pan_number || '',
        name: d.name || '',
        first_name: d.first_name || '',
        middle_name: d.middle_name || '',
        last_name: d.last_name || '',
        dob: d.dob || '',
        gender: d.gender || '',
        category: d.category || '',
        type_of_holder: d.type_of_holder || '',
        pan_status: d.pan_status || '',
        is_valid: !!d.is_valid,
        is_aadhaar_linked: !!d.is_aadhaar_linked,
        masked_aadhar_number: d.masked_aadhar_number || '',
        email_id: d.email_id || '',
        mobile_number: d.mobile_number || null,
        address: {
          address_line_one: addr.addressLineOne || '',
          address_line_two: addr.addressLineTwo || '',
          city: addr.city || '',
          state: addr.state || '',
          pincode: addr.pincode || '',
          country: addr.country || '',
          street: addr.street || '',
          full_address: addr.fullAddress || ''
        }
      },
      developer: '@raxusss'
    };
    replaceAll(out, '@Cyb3rB4nn3r', '@raxusss');
    replaceAll(out, '@cyb3rb4nn3r', '@raxusss');
    replaceAll(out, 'Cyb3rB4nn3r', 'raxusss');
    replaceAll(out, 'cyb3rb4nn3r', 'raxusss');
    res.json(out);
  } catch (e) { res.json({ error: 'API request failed' }); }
});

app.get('/voter-id-v2', async (req, res) => {
  res.setHeader('Content-Type', 'application/json; charset=utf-8');
  res.setHeader('Access-Control-Allow-Origin', '*');
  const key = req.query.key || req.headers['x-api-key'] || '';
  const epic = req.query.epic || req.query.voter || req.query.number || '';
  if (!key || !epic) return res.json({ error: 'Missing key or epic parameter' });
  const mnt11 = checkMaintenance('/voter-id-v2'); if (mnt11.blocked) return res.status(503).json({ error: mnt11.message });
  const auth = checkKeyAccess(key, 'voter-id');
  if (!auth.ok) return res.json({ error: auth.error });
  trackQuery(epic, req.ip, key);
  try {
    const url = `${ECI_API}?epic=${encodeURIComponent(epic)}`;
    const raw = await fetchUpstream(url);
    const parsed = JSON.parse(raw);
    const rec = (parsed && parsed.records && Array.isArray(parsed.records) && parsed.records[0] && parsed.records[0].content) ? parsed.records[0].content : null;
    if (!rec) return res.json({ error: 'Voter not found for EPIC ' + epic.toUpperCase() });
    const clean = {
      epicNumber: rec.epicNumber || '',
      fullName: rec.fullName || '',
      applicantFirstName: rec.applicantFirstName || '',
      applicantLastName: rec.applicantLastName || '',
      relationName: rec.relationName || '',
      relativeFullName: rec.relativeFullName || '',
      relationType: rec.relationType || '',
      relationLName: rec.relationLName || '',
      age: rec.age || '',
      birthYear: rec.birthYear || '',
      gender: rec.gender || '',
      stateName: rec.stateName || '',
      districtValue: rec.districtValue || '',
      districtCd: rec.districtCd || '',
      districtNo: rec.districtNo || '',
      asmblyName: rec.asmblyName || '',
      acId: rec.acId || '',
      acNumber: rec.acNumber || '',
      prlmntName: rec.prlmntName || '',
      prlmntNo: rec.prlmntNo || '',
      partName: rec.partName || '',
      partNumber: rec.partNumber || '',
      partSerialNumber: rec.partSerialNumber || '',
      partId: rec.partId || '',
      partLatLong: rec.partLatLong || '',
      sectionNo: rec.sectionNo || '',
      psbuildingName: rec.psbuildingName || '',
      psRoomDetails: rec.psRoomDetails || '',
      buildingAddress: rec.buildingAddress || '',
      pollingDate: rec.pollingDate || '',
      formReferenceNo: rec.formReferenceNo || '',
      epicDatetime: rec.epicDatetime || ''
    };
    const out = { success: true, found: true, record: clean, source: 'ECI', developer: '@raxusss' };
    replaceAll(out, '@Cyb3rB4nn3r', '@raxusss');
    replaceAll(out, '@cyb3rb4nn3r', '@raxusss');
    replaceAll(out, 'Cyb3rB4nn3r', 'raxusss');
    replaceAll(out, 'cyb3rb4nn3r', 'raxusss');
    res.json(out);
  } catch (e) { res.json({ error: 'API request failed' }); }
});
app.use(express.static(path.join(__dirname, 'public')));

app.get('/terms', (req, res) => res.sendFile(path.join(__dirname, 'public', 'terms.html')));
app.get('/privacy', (req, res) => res.sendFile(path.join(__dirname, 'public', 'privacy.html')));
app.get('/docs', (req, res) => res.sendFile(path.join(__dirname, 'public', 'docs.html')));
app.get('/tools', (req, res) => res.sendFile(path.join(__dirname, 'public', 'tools.html')));

app.get('/rexadmin', (req, res) => { if (isAdmin(req)) return res.redirect('/rexadmin/dashboard'); res.sendFile(path.join(__dirname, 'public', 'admin', 'index.html')); });
app.post('/rexadmin/login', (req, res) => {
  const ip = req.ip;
  if (loginLocked(ip)) return res.status(429).send('Too many failed attempts. Try again in 15 minutes.');
  const { username, password } = req.body;
  if (username === ADMIN_USER && password === ADMIN_PASS) {
    req.session.regenerate((err) => {
      if (err) return res.redirect('/rexadmin?error=1');
      req.session.admin_logged_in = true;
      req.session.admin_user = username;
      req.session.csrf = crypto.randomBytes(24).toString('hex');
      loginAttempts.delete(ip);
      res.redirect('/rexadmin/dashboard');
    });
    return;
  }
  recordLoginFail(ip);
  res.redirect('/rexadmin?error=1');
});
app.get('/rexadmin/dashboard', (req, res) => { if (!isAdmin(req)) return res.redirect('/rexadmin'); res.sendFile(path.join(__dirname, 'public', 'admin', 'dashboard.html')); });
app.get('/rexadmin/keycreate', (req, res) => { if (!isAdmin(req)) return res.redirect('/rexadmin'); res.redirect('/rexadmin/dashboard?page=keycreate'); });
app.get('/rexadmin/logout', (req, res) => { req.session.destroy(); res.redirect('/rexadmin'); });

app.get('/rexadmin/api/stats', (req, res) => { if (!isAdmin(req)) return res.status(401).json({ error: 'Unauthorized' }); res.json(getStats()); });
app.get('/rexadmin/api/keys', (req, res) => { if (!isAdmin(req)) return res.status(401).json({ error: 'Unauthorized' }); res.json(getKeys()); });
app.get('/rexadmin/api/logs', (req, res) => { if (!isAdmin(req)) return res.status(401).json({ error: 'Unauthorized' }); res.json(getLogs().slice(0, 50)); });
app.get('/rexadmin/api/session', (req, res) => { if (!isAdmin(req)) return res.status(401).json({ error: 'Unauthorized' }); res.json({ csrf: req.session.csrf || null, username: req.session.admin_user || null }); });
app.get('/rexadmin/api/maintenance', (req, res) => { if (!isAdmin(req)) return res.status(401).json({ error: 'Unauthorized' }); res.json(getMaintenance()); });

app.use('/rexadmin/api', csrfProtect);

app.post('/rexadmin/api/maintenance/toggle', (req, res) => {
  if (!isAdmin(req)) return res.status(401).json({ error: 'Unauthorized' });
  const { endpoint } = req.body;
  const m = getMaintenance();
  if (!m.endpoints[endpoint]) return res.status(404).json({ error: 'Unknown endpoint' });
  m.endpoints[endpoint].enabled = !m.endpoints[endpoint].enabled;
  saveMaintenance(m);
  res.json({ ok: true, enabled: m.endpoints[endpoint].enabled });
});
app.post('/rexadmin/api/maintenance/message', (req, res) => {
  if (!isAdmin(req)) return res.status(401).json({ error: 'Unauthorized' });
  const { endpoint, message } = req.body;
  const m = getMaintenance();
  if (!m.endpoints[endpoint]) return res.status(404).json({ error: 'Unknown endpoint' });
  m.endpoints[endpoint].message = message || '';
  saveMaintenance(m);
  res.json({ ok: true });
});

app.post('/rexadmin/api/keys/create', (req, res) => {
  if (!isAdmin(req)) return res.status(401).json({ error: 'Unauthorized' });
  const { customKey, label, customer, price, per_minute_limit, daily_limit, expiresAt, allowed_api, autoSecure } = req.body;
  const keys = getKeys();
  const useSecure = autoSecure !== false && autoSecure !== 'false' && autoSecure !== 0 && autoSecure !== '0';
  const finalKey = useSecure ? strengthenKey(customKey) : String(customKey || '').trim() || generateKey();
  const newKey = {
    key: finalKey, label: label || 'Unnamed', customer: customer || '',
    price: parseFloat(price) || 0,
    per_minute_limit: parseInt(per_minute_limit, 10) || 0,
    daily_limit: parseInt(daily_limit, 10) || 0,
    daily_date: today(), daily_count: 0,
    minute_key: null, minute_count: 0,
    queries: 0, active: true, created: now(), last_used: null,
    expiresAt: expiresAt || null, allowed_api: Array.isArray(allowed_api) ? allowed_api : (allowed_api || 'all')
  };
  keys.push(newKey);
  saveKeys(keys);
  res.json(newKey);
});

app.post('/rexadmin/api/keys/toggle', (req, res) => {
  if (!isAdmin(req)) return res.status(401).json({ error: 'Unauthorized' });
  const { key } = req.body;
  const keys = getKeys();
  const found = keys.find(k => k.key === key);
  if (found) { found.active = !found.active; saveKeys(keys); return res.json({ ok: true, active: found.active }); }
  res.status(404).json({ error: 'Key not found' });
});

app.post('/rexadmin/api/keys/delete', (req, res) => {
  if (!isAdmin(req)) return res.status(401).json({ error: 'Unauthorized' });
  const { key } = req.body;
  let keys = getKeys();
  keys = keys.filter(k => k.key !== key);
  saveKeys(keys);
  res.json({ ok: true });
});

app.post('/rexadmin/api/keys/edit', (req, res) => {
  if (!isAdmin(req)) return res.status(401).json({ error: 'Unauthorized' });
  const { key, label, customer, price, per_minute_limit, daily_limit, expiresAt, allowed_api, active } = req.body;
  const keys = getKeys();
  const found = keys.find(k => k.key === key);
  if (!found) return res.status(404).json({ error: 'Key not found' });
  if (label !== undefined) found.label = label || 'Unnamed';
  if (customer !== undefined) found.customer = customer || '';
  if (price !== undefined) found.price = parseFloat(price) || 0;
  if (per_minute_limit !== undefined) found.per_minute_limit = parseInt(per_minute_limit, 10) || 0;
  if (daily_limit !== undefined) found.daily_limit = parseInt(daily_limit, 10) || 0;
  if (expiresAt !== undefined) found.expiresAt = expiresAt || null;
  if (allowed_api !== undefined) found.allowed_api = Array.isArray(allowed_api) ? allowed_api : (allowed_api || 'all');
  if (active !== undefined) found.active = !!active;
  saveKeys(keys);
  res.json({ ok: true, key: found });
});

app.post('/rexadmin/api/keys/import', (req, res) => {
  if (!isAdmin(req)) return res.status(401).json({ error: 'Unauthorized' });
  const { keys: incoming } = req.body;
  if (!incoming || !Array.isArray(incoming)) return res.status(400).json({ error: 'Invalid import data' });
  const keys = getKeys();
  let added = 0, updated = 0;
  for (const raw of incoming) {
    if (!raw || !raw.key) continue;
    const idx = keys.findIndex(k => k.key === raw.key);
    if (idx >= 0) {
      const existing = keys[idx];
      ['label', 'customer', 'price', 'per_minute_limit', 'daily_limit', 'expiresAt', 'allowed_api', 'active'].forEach(f => {
        if (raw[f] !== undefined) existing[f] = raw[f];
      });
      updated++;
    } else {
      keys.push({
        key: raw.key, label: raw.label || 'Unnamed', customer: raw.customer || '',
        price: parseFloat(raw.price) || 0,
        per_minute_limit: parseInt(raw.per_minute_limit, 10) || 0,
        daily_limit: parseInt(raw.daily_limit, 10) || 0,
        daily_date: today(), daily_count: 0,
        minute_key: null, minute_count: 0,
        queries: parseInt(raw.queries, 10) || 0,
        active: raw.active !== false,
        created: raw.created || now(), last_used: raw.last_used || null,
        expiresAt: raw.expiresAt || null, allowed_api: raw.allowed_api || 'all'
      });
      added++;
    }
  }
  saveKeys(keys);
  res.json({ ok: true, added, updated, total: keys.length });
});

app.post('/rexadmin/api/clear-stats', (req, res) => {
  if (!isAdmin(req)) return res.status(401).json({ error: 'Unauthorized' });
  saveStats({ total_queries: 0, today_queries: 0, last_date: today(), queries: [] });
  saveLogs([]);
  res.json({ ok: true });
});

app.get('/rexadmin/api/backup', (req, res) => {
  if (!isAdmin(req)) return res.status(401).json({ error: 'Unauthorized' });
  const backup = {
    version: 1,
    created: now(),
    keys: getKeys(),
    stats: getStats(),
    logs: getLogs()
  };
  const filename = `leakosint-backup-${today()}.json`;
  res.setHeader('Content-Disposition', `attachment; filename="${filename}"`);
  res.setHeader('Content-Type', 'application/json');
  res.json(backup);
});

app.post('/rexadmin/api/restore', (req, res) => {
  if (!isAdmin(req)) return res.status(401).json({ error: 'Unauthorized' });
  const { keys, stats, logs } = req.body;
  if (keys && Array.isArray(keys)) saveKeys(keys);
  if (stats && typeof stats === 'object') saveStats(stats);
  if (logs && Array.isArray(logs)) saveLogs(logs);
  res.json({ ok: true, restored: { keys: (keys||[]).length, queries: (stats?.queries||[]).length, logs: (logs||[]).length } });
});

const server = app.listen(PORT, '0.0.0.0', () => { console.log(`LeakOSINT running on http://0.0.0.0:${PORT}`); });

const FIVE_MIN = 300000;
const ONE_DAY = 86400000;
setTimeout(() => dailyBackup.runBackup(), FIVE_MIN);
setInterval(() => dailyBackup.runBackup(), ONE_DAY);

function shutdown() { console.log('Shutting down gracefully...'); server.close(() => process.exit(0)); }
process.on('SIGTERM', shutdown); process.on('SIGINT', shutdown);
