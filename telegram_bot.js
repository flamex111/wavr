require('dotenv').config();
const { Bot } = require('node-telegram-bot-api');
const path = require('path');
const fs = require('fs');
const https = require('https');
const express = require('express');

const TOKEN = "8865807198:AAFrCFnvaOiakOLcLfoKrEFgTWXexf932tE";
const ADMIN_IDS = new Set([
  '6624927068', // ๖ۣۜFTGAMER
  '7911024464', // FlameX11
]);
const isAdmin = userId => ADMIN_IDS.has(String(userId));

const bot = new Bot(TOKEN);

bot.sendMessage = (chatId, text, options = {}) => bot.api.sendMessage({ chat_id: chatId, text, ...options });
bot.getChat = chatId => bot.api.getChat({ chat_id: chatId });
bot.getChatMember = (chatId, userId) => bot.api.getChatMember({ chat_id: chatId, user_id: userId });
bot.answerCallbackQuery = (queryId, options = {}) => bot.api.answerCallbackQuery({ callback_query_id: queryId, ...options });

const RICH_SUPPORTED = typeof bot.api.sendRichMessage === 'function';

async function sendRichMessage(chatId, html, options = {}) {
  if (RICH_SUPPORTED) {
    return bot.api.sendRichMessage({ chat_id: chatId, rich_message: { html }, ...options });
  }
  return bot.api.sendMessage({ chat_id: chatId, text: html, parse_mode: 'HTML', ...options });
}

function safeErrorText(error) {
  const message = String(error && error.message ? error.message : error);
  return message.split(TOKEN).join('[REDACTED]');
}

bot.catch((err) => {
  console.error('Bot handler error:', safeErrorText(err));
});

const PREMIUM_EMOJI_IDS = {
  gateLock: '5258476306152038031',
  welcome: '6287305455274301148',
  verify: '5213395028038132311',
  lynxOfficial: '6100129320225741245',
  flameXosint: '6219792052599660507',
  premium: '5463349398677254406',
  profile: '6280368657889501500',
  help: '6280818246476111911'
};

const FORCE_CHANNELS = [
  {
    id: process.env.LYNX_OFFICIAL_CHANNEL_ID || '-1003776329352',
    label: '𝐋𝐘𝐍𝐗 𝐎𝐅𝐅𝐈𝐂𝐈𝐀𝐋',
    url: process.env.LYNX_OFFICIAL_CHANNEL_URL || 'https://t.me/lynx_api',
    buttonStyle: 'success',
    emojiId: PREMIUM_EMOJI_IDS.lynxOfficial
  },
  {
    id: process.env.FLAMEXOSINT_CHANNEL_ID || '-1003900301174',
    label: '𝙁𝙡𝙖𝙢𝙚𝙓𝙊𝙨𝙞𝙣𝙩',
    url: process.env.FLAMEXOSINT_CHANNEL_URL || 'https://t.me/numbertooinfo',
    buttonStyle: 'primary',
    emojiId: PREMIUM_EMOJI_IDS.flameXosint
  }
];

const FONT_STYLES = {
  boldSans: { upper: 0x1D5D4, lower: 0x1D5EE, digit: 0x1D7EC },
  boldSerif: { upper: 0x1D400, lower: 0x1D41A, digit: 0x1D7CE },
  boldItalicSans: { upper: 0x1D63C, lower: 0x1D656, digit: 0x1D7EC },
  boldItalicSerif: { upper: 0x1D468, lower: 0x1D482, digit: 0x1D7CE },
  boldScript: { upper: 0x1D4D0, lower: 0x1D4EA, digit: 0x1D7CE },
  boldFraktur: { upper: 0x1D56C, lower: 0x1D586, digit: 0x1D7CE }
};

function stylize(text, font = 'boldSans') {
  const style = FONT_STYLES[font] || FONT_STYLES.boldSans;
  return [...String(text)].map((char) => {
    const code = char.codePointAt(0);
    if (code >= 65 && code <= 90) return String.fromCodePoint(style.upper + code - 65);
    if (code >= 97 && code <= 122) return String.fromCodePoint(style.lower + code - 97);
    if (code >= 48 && code <= 57) return String.fromCodePoint(style.digit + code - 48);
    return char;
  }).join('');
}

function customEmojiOption(id) {
  return /^\d{5,}$/.test(String(id || '').trim()) ? { icon_custom_emoji_id: String(id).trim() } : {};
}

function makeInlineButton(text, callbackData, style, emojiId) {
  return { text, callback_data: callbackData, style, ...customEmojiOption(emojiId) };
}

function setBrandedBotName() {
  if (typeof bot.api.setMyName !== 'function') return;
  try {
    const result = bot.api.setMyName({ name: stylize('Lxinsta', 'boldScript') });
    if (result && typeof result.catch === 'function') {
      result.catch(() => console.warn('Could not update the bot display name; set it in BotFather if needed.'));
    }
  } catch {
    console.warn('Could not update the bot display name; set it in BotFather if needed.');
  }
}

setBrandedBotName();

function premiumEmojiTag(id, fallback) {
  const emojiId = String(id || '').trim();
  return /^\d{5,}$/.test(emojiId) ? `<tg-emoji emoji-id="${emojiId}">${fallback}</tg-emoji>` : fallback;
}

function escapeHtml(text) {
  return String(text).replace(/[&<>"']/g, char => ({
    '&': '&amp;', '<': '&lt;', '>': '&gt;', '"': '&quot;', "'": '&#39;'
  })[char]);
}

function tableMarkup(rows, { header = false } = {}) {
  if (RICH_SUPPORTED) {
    const headRow = header ? `<tr>${rows[0].map(cell => `<th>${escapeHtml(cell)}</th>`).join('')}</tr>` : '';
    const bodyRows = header ? rows.slice(1) : rows;
    const body = bodyRows.map(row => `<tr>${row.map(cell => `<td>${escapeHtml(cell)}</td>`).join('')}</tr>`).join('');
    return `<table bordered striped>${headRow}${body}</table>`;
  }
  const labelWidth = Math.max(5, ...rows.map(([label]) => String(label).length));
  const body = rows.map(([label, value]) => `${String(label).padEnd(labelWidth)} │ ${String(value)}`).join('\n');
  return `<pre>${escapeHtml(body)}</pre>`;
}

const DATA_DIR = path.join(__dirname, 'data');
if (!fs.existsSync(DATA_DIR)) fs.mkdirSync(DATA_DIR, { recursive: true });
const USERS_FILE = path.join(DATA_DIR, 'users.json');
const LOGS_FILE = path.join(DATA_DIR, 'logs.json');
const SETTINGS_FILE = path.join(DATA_DIR, 'settings.json');

const PLANS = {
  free: { name: 'Free', features: ['Official privacy settings guide'] },
  silver: { name: 'Silver', features: ['Privacy guide', 'Standard support'] },
  gold: { name: 'Gold', features: ['Privacy guide', 'Priority support'] }
};

const broadcastState = new Map();
const givePremiumState = new Map();
const banState = new Map();
const profileState = new Map(); // chatId -> { step: 'session' | 'username', sessionId, expires }
const reportState = new Map(); // chatId -> { step: 'session' | 'username' | 'confirm', sessionId, targetId, targetUsername, expires }
const userLookupState = new Map();
const SESSION_TIMEOUT_MS = 15 * 60 * 1000;
const MAINTENANCE_FILE = path.join(DATA_DIR, 'maintenance.json');

const START_TIME = Date.now();

function getMaintenance() { return readJSON(MAINTENANCE_FILE, { enabled: false }).enabled === true; }
function setMaintenance(enabled) { writeJSON(MAINTENANCE_FILE, { enabled: Boolean(enabled) }); }

function formatUptime() {
  const ms = Date.now() - START_TIME;
  const mins = Math.floor(ms / 60000) % 60;
  const hours = Math.floor(ms / 3600000) % 24;
  const days = Math.floor(ms / 86400000);
  return `${days}d ${hours}h ${mins}m`;
}

function clearAdminState(userId) {
  const key = String(userId);
  broadcastState.delete(key);
  givePremiumState.delete(key);
  banState.delete(key);
  userLookupState.delete(key);
}

function readJSON(file, def) {
  try { return JSON.parse(fs.readFileSync(file, 'utf8')); } catch { return def; }
}
function writeJSON(file, data) { fs.writeFileSync(file, JSON.stringify(data, null, 2)); }

function getUsers() { return readJSON(USERS_FILE, {}); }
function saveUsers(users) { writeJSON(USERS_FILE, users); }
function getUser(uid) {
  const users = getUsers();
  if (!users[uid]) {
    users[uid] = { id: uid, name: '', plan: 'free', dailyCount: 0, lastDate: new Date().toISOString().slice(0, 10), banned: false };
    saveUsers(users);
  }
  return users[uid];
}
function saveUser(uid, data) {
  const users = getUsers();
  users[uid] = { ...users[uid], ...data };
  saveUsers(users);
}
function getLogs() { return readJSON(LOGS_FILE, []); }
function addLog(type, detail) {
  const logs = getLogs();
  logs.unshift({ timestamp: new Date().toISOString(), type, detail });
  if (logs.length > 500) logs.length = 500;
  writeJSON(LOGS_FILE, logs);
}

function getSettings() {
  const settings = readJSON(SETTINGS_FILE, {});
  const saved = settings.forceChannels;
  const legacyDefaults = Array.isArray(saved) && saved.length === 2 &&
    saved.every(channel => ['@numbertooinfo', '@lynx_api'].includes(channel));
  if (!Array.isArray(saved) || !saved.length || legacyDefaults) {
    return { ...settings, forceChannels: FORCE_CHANNELS.map(channel => channel.id) };
  }
  return settings;
}
function saveSettings(settings) { writeJSON(SETTINGS_FILE, settings); }

function getForceChannels() {
  const settings = getSettings();
  return (settings.forceChannels || FORCE_CHANNELS.map(channel => channel.id)).map((value) => {
    const id = typeof value === 'object' && value ? String(value.id) : String(value);
    return FORCE_CHANNELS.find(channel => channel.id === id) || {
      id,
      label: id.startsWith('@') ? id : `Channel ${id}`,
      url: id.startsWith('@') ? `https://t.me/${id.slice(1)}` : '',
      buttonStyle: 'primary',
      emojiId: ''
    };
  });
}

async function resolveJoinUrl(channel) {
  if (channel.url) return channel.url;
  try {
    const chat = await bot.getChat(channel.id);
    if (chat.invite_link) return chat.invite_link;
    if (chat.username) return `https://t.me/${chat.username}`;
  } catch {
    console.warn('Could not resolve join link for configured channel:', channel.id);
  }
  return '';
}

async function forceJoinKeyboard() {
  const rows = [];
  for (const channel of getForceChannels()) {
    const url = await resolveJoinUrl(channel);
    if (!url) continue;
    rows.push([{
      text: channel.label,
      url,
      style: channel.buttonStyle || 'primary',
      ...customEmojiOption(channel.emojiId)
    }]);
  }
  rows.push([makeInlineButton(stylize('Verify Join', 'boldSans'), 'verify_join', 'success', PREMIUM_EMOJI_IDS.verify)]);
  return { reply_markup: { inline_keyboard: rows } };
}

async function sendJoinPrompt(chatId) {
  const text = `${premiumEmojiTag(PREMIUM_EMOJI_IDS.gateLock, '🔒')} <b>${stylize('Join first to open the bot', 'boldSans')}</b>\n\n` +
    `${stylize('Join both channels below, then tap Verify.', 'boldItalicSerif')}`;
  await sendRichMessage(chatId, text, await forceJoinKeyboard());
}

function welcomeMessage(name) {
  return `${premiumEmojiTag(PREMIUM_EMOJI_IDS.welcome, '🥰')} <b>${stylize('Welcome', 'boldSerif')}, ${escapeHtml(name || 'User')}!</b>\n\n` +
    `<blockquote>${stylize('Hide or show your Instagram followers list in one tap.', 'boldItalicSans')}</blockquote>\n\n` +
    `${stylize('Choose an option below to continue.', 'boldItalicSans')}`;
}

async function checkForceJoin(chatId) {
  for (const channel of getForceChannels()) {
    try {
      const member = await bot.getChatMember(channel.id, chatId);
      const status = member.status;
      const isMember = status === 'member' || status === 'administrator' || status === 'creator' ||
        (status === 'restricted' && member.is_member === true);
      if (!isMember) return false;
    } catch (err) {
      return false;
    }
  }
  return true;
}

function normalizeSessionId(raw) {
  const cleaned = String(raw || '').trim().replace(/^["'`]+|["'`]+$/g, '');
  const match = cleaned.match(/^([1-9][0-9]*)(?::|%3[aA])(.+)$/i);
  if (!match || match[2].length < 20) return null;
  return cleaned;
}

const sessionCancelKeyboard = {
  reply_markup: {
    inline_keyboard: [[makeInlineButton(stylize('Cancel', 'boldSans'), 'cancel_session', 'danger', PREMIUM_EMOJI_IDS.gateLock)]]
  }
};

const backToMenuKeyboard = {
  reply_markup: {
    inline_keyboard: [[makeInlineButton(stylize('Back to Menu', 'boldSans'), 'admin_panel_back', 'primary', PREMIUM_EMOJI_IDS.welcome)]]
  }
};

/* ---------------- Instagram profile fetch ---------------- */

function normalizeSessionId(raw) {
  const cleaned = String(raw || '').trim().replace(/^["'`]+|["'`]+$/g, '');
  const match = cleaned.match(/^([1-9][0-9]*)(?::|%3[aA])(.+)$/i);
  if (!match || match[2].length < 20) return null;
  return cleaned;
}

function fetchIGProfile(sessionId, username) {
  return new Promise((resolve, reject) => {
    const uid = sessionId.split(/%3A|:/i)[0];
    const req = https.request({
      host: 'www.instagram.com',
      path: `/api/v1/users/web_profile_info/?username=${encodeURIComponent(username)}`,
      method: 'GET',
      timeout: 20000,
      headers: {
        'Cookie': `sessionid=${sessionId}; ds_user_id=${uid}`,
        'User-Agent': 'Instagram 321.0.0.42.117 Android (33/13; 420dpi; 1080x2136; samsung; SM-G991B; qcom; en_US; 480763234)',
        'Accept': '*/*',
        'Accept-Language': 'en-US,en;q=0.9',
        'Accept-Encoding': 'gzip, deflate, br',
        'X-IG-App-ID': '936619743392459',
        'X-IG-WWW-Claim': '0',
        'X-Instagram-AJAX': '1',
        'X-Requested-With': 'XMLHttpRequest',
        'Referer': `https://www.instagram.com/${username}/`,
        'Origin': 'https://www.instagram.com',
        'Sec-Fetch-Dest': 'empty',
        'Sec-Fetch-Mode': 'cors',
        'Sec-Fetch-Site': 'same-origin',
        'sec-ch-ua': '"Chromium";v="124", "Android WebView";v="124", "Not-A.Brand";v="99"',
        'sec-ch-ua-mobile': '?1',
        'sec-ch-ua-platform': '"Android"'
      }
    }, (res) => {
      let raw = '';
      res.on('data', chunk => { raw += chunk; if (raw.length > 1048576) req.destroy(); });
      res.on('end', () => {
        if (res.statusCode === 404) {
          return reject(Object.assign(new Error('Profile not found'), { statusCode: 404 }));
        }
        if (res.statusCode === 403 || res.statusCode === 401) {
          return reject(Object.assign(new Error('Session expired or invalid'), { statusCode: res.statusCode }));
        }
        if (res.statusCode >= 400) {
          return reject(Object.assign(new Error(`HTTP ${res.statusCode}`), { statusCode: res.statusCode }));
        }
        try {
          const data = JSON.parse(raw);
          if (data.message === 'Please wait a few minutes before you try again.') {
            return reject(Object.assign(new Error('Rate limited by Instagram'), { statusCode: 429 }));
          }
          const user = data && data.data && data.data.user;
          if (!user) {
            return reject(Object.assign(new Error('Profile not found or session invalid'), { statusCode: 404 }));
          }
          resolve({
            username: user.username || 'N/A',
            pk: user.pk || 'N/A',
            full_name: user.full_name || 'N/A',
            biography: user.biography || 'N/A',
            external_url: user.external_url || 'N/A',
            followers: user.edge_followed_by && user.edge_followed_by.count ? user.edge_followed_by.count : 'N/A',
            following: user.edge_follow && user.edge_follow.count ? user.edge_follow.count : 'N/A',
            posts: user.edge_owner_to_timeline_media && user.edge_owner_to_timeline_media.count ? user.edge_owner_to_timeline_media.count : 'N/A',
            is_private: user.is_private ? 'Yes' : 'No',
            is_verified: user.is_verified ? 'Yes' : 'No',
            is_business: user.is_business_account ? 'Yes' : 'No',
            account_type: user.account_type || 'N/A'
          });
        } catch {
          reject(Object.assign(new Error('Could not read Instagram response'), { statusCode: 200 }));
        }
      });
    });
    req.on('timeout', () => req.destroy(new Error('Request timed out')));
    req.on('error', reject);
    req.end();
  });
}

async function handleProfilePaste(chatId, rawText, messageId) {
  const state = profileState.get(String(chatId));
  const trimmed = rawText.trim();

  if (state.step === 'session') {
    const sessionId = normalizeSessionId(trimmed);
    if (!sessionId) {
      await bot.sendMessage(chatId,
        `${premiumEmojiTag(PREMIUM_EMOJI_IDS.gateLock, '⚠️')} <b>That doesn't look like a session ID.</b>\n\n` +
        `Copy the full <b>sessionid</b> value from Cookie Editor and paste it here, or tap Cancel.`,
        sessionCancelKeyboard);
      return;
    }
    profileState.set(String(chatId), { ...state, step: 'username', sessionId });
    await bot.api.deleteMessage({ chat_id: chatId, message_id: messageId }).catch(() => {});
    await sendRichMessage(chatId,
      `${premiumEmojiTag(PREMIUM_EMOJI_IDS.profile, '👤')} <b>${stylize('Target Username', 'boldSerif')}</b>\n\n` +
      `Send the Instagram username (without @) of the profile you want to look up:`,
      sessionCancelKeyboard);
    return;
  }

  if (state.step === 'username') {
    const username = trimmed.replace(/^@/, '').replace(/\s+/g, '');
    if (!username) {
      await bot.sendMessage(chatId,
        `${premiumEmojiTag(PREMIUM_EMOJI_IDS.gateLock, '⚠️')} <b>Please send a valid username.</b>`,
        sessionCancelKeyboard);
      return;
    }
    await bot.api.deleteMessage({ chat_id: chatId, message_id: messageId }).catch(() => {});
    await bot.api.sendChatAction({ chat_id: chatId, action: 'typing' }).catch(() => {});

    try {
      const info = await fetchIGProfile(state.sessionId, username);
      const text = `${premiumEmojiTag(PREMIUM_EMOJI_IDS.profile, '✅')} <b>${stylize('Profile Info', 'boldSerif')}</b>\n\n` +
        tableMarkup([
          ['Username', `@${info.username}`],
          ['User ID', String(info.pk)],
          ['Full Name', info.full_name],
          ['Biography', info.biography],
          ['External URL', info.external_url],
          ['Followers', String(info.followers)],
          ['Following', String(info.following)],
          ['Posts', String(info.posts)],
          ['Private', info.is_private],
          ['Verified', info.is_verified],
          ['Business', info.is_business],
          ['Account Type', info.account_type]
        ]) +
        '\n<blockquote>' + stylize('Session ID used only for this request and is never stored.', 'boldItalicSans') + '</blockquote>';
      profileState.delete(chatId.toString());
      await sendRichMessage(chatId, text, mainMenuKeyboardFor(chatId));
      addLog('profile_lookup', `User ${chatId} -> @${username}`);
    } catch (err) {
      const statusCode = err.statusCode || 0;
      addLog('profile_failed', `User ${chatId} (HTTP ${statusCode})`);
      if (statusCode === 404) {
        await sendRichMessage(chatId,
          `${premiumEmojiTag(PREMIUM_EMOJI_IDS.gateLock, '⚠️')} <b>Profile not found or session invalid.</b>\n\n` +
          `<blockquote>The username may not exist, or your session ID has expired. Send a fresh session ID to try again.</blockquote>\n\n` +
          `${stylize('Tap the button below and try again.', 'boldItalicSans')}`,
          { reply_markup: { inline_keyboard: [[
            makeInlineButton(stylize('Try Again', 'boldSans'), 'action_profile', 'primary', PREMIUM_EMOJI_IDS.profile),
            makeInlineButton(stylize('Back to Menu', 'boldSans'), 'admin_panel_back', 'primary', PREMIUM_EMOJI_IDS.welcome)
          ]] } });
      } else {
        await sendRichMessage(chatId,
          `${premiumEmojiTag(PREMIUM_EMOJI_IDS.help, '🌐')} <b>Couldn't reach Instagram.</b>\n\n` +
          `${stylize('Please try again in a minute.', 'boldItalicSans')}`,
          { reply_markup: { inline_keyboard: [[
            makeInlineButton(stylize('Try Again', 'boldSans'), 'action_profile', 'primary', PREMIUM_EMOJI_IDS.profile),
            makeInlineButton(stylize('Back to Menu', 'boldSans'), 'admin_panel_back', 'primary', PREMIUM_EMOJI_IDS.welcome)
          ]] } });
      }
    }
    return;
  }
}

/* ---------------- Instagram report loop ---------------- */

const REPORT_URL = 'https://www.instagram.com/api/v1/web/reports/get_frx_prompt/';

const REPORT_TYPES = [
  { kind: 'bullying_done', label: 'BULLYING' },
  { kind: 'drugs_done', label: 'DRUGS' },
  { kind: 'false info', label: 'FALSE INFO' },
  { kind: 'hate and speech', label: 'HATE AND SPEECH' },
  { kind: 'nudity-2', label: 'NUDITY-2' },
  { kind: 'nudity', label: 'NUDITY' },
  { kind: 'scam', label: 'SCAM' },
  { kind: 'spam', label: 'SPAM' },
  { kind: 'sucide', label: 'SUCIDE' },
  { kind: 'weapons', label: 'WEAPONS' }
];

function buildReportPayload(kind, targetId) {
  const ctxObj = {
    tags: ['ig_report_account', 'ig_its_inappropriate', kind.replace('_done', '')],
    ixt_context_from_www: ''
  };
  const context = Buffer.from(JSON.stringify(ctxObj)).toString('base64');
  return `container_module=profilePage&entry_point=1&location=2&object_id=${targetId}&object_type=5&context=${encodeURIComponent(context)}`;
}

function fireReport(sessionId, targetId, kind) {
  return new Promise((resolve, reject) => {
    const uid = sessionId.split(/%3A|:/i)[0];
    const data = buildReportPayload(kind, targetId);
    const req = https.request({
      host: 'www.instagram.com',
      path: '/api/v1/web/reports/get_frx_prompt/',
      method: 'POST',
      timeout: 15000,
      headers: {
        'Cookie': `sessionid=${sessionId}; ds_user_id=${uid}`,
        'User-Agent': 'Mozilla/5.0 (Linux; Android 14; SM-S9180 Build/UQ1A.240205.11021056; wv) AppleWebKit/537.36 (KHTML, like Gecko) Version/4.0 Chrome/124.0.6367.82 Mobile Safari/537.36 InstagramLite 48.1.0.0.65 Android (34/14; 480dpi; 1080x1920; samsung; SM-S9180; graceltexx; qcom; en_US; 156824890)',
        'Accept': '*/*',
        'Accept-Language': 'en-US,en;q=0.9',
        'Content-Type': 'application/x-www-form-urlencoded',
        'X-Requested-With': 'XMLHttpRequest',
        'Origin': 'https://www.instagram.com',
        'Referer': 'https://www.instagram.com/',
        'sec-fetch-site': 'same-origin',
        'sec-fetch-mode': 'cors',
        'sec-fetch-dest': 'empty',
        'x-ig-app-id': '1217981644879628'
      }
    }, (res) => {
      let raw = '';
      res.on('data', chunk => { raw += chunk; });
      res.on('end', () => {
        resolve({ statusCode: res.statusCode, body: raw });
      });
    });
    req.on('error', reject);
    req.on('timeout', () => req.destroy(new Error('Report request timed out')));
    req.write(data);
    req.end();
  });
}

async function startReportLoop(chatId, sessionId, targetId, targetUsername) {
  const existing = reportState.get(String(chatId));
  if (existing && existing.running) {
    return existing;
  }
  let index = 0;
  const intervalId = setInterval(async () => {
    const type = REPORT_TYPES[index % REPORT_TYPES.length];
    index++;
    try {
      const res = await fireReport(sessionId, targetId, type.kind);
      addLog('report_sent', `User ${chatId} -> @${targetUsername} (${type.label}, HTTP ${res.statusCode})`);
    } catch (err) {
      addLog('report_error', `User ${chatId} -> @${targetUsername} (${type.label}): ${err.message}`);
    }
  }, 5000);

  reportState.set(String(chatId), { step: 'running', sessionId, targetId, targetUsername, expires: Date.now() + SESSION_TIMEOUT_MS, running: true, intervalId });
  return reportState.get(String(chatId));
}

function stopReportLoop(chatId) {
  const state = reportState.get(String(chatId));
  if (state && state.intervalId) {
    clearInterval(state.intervalId);
    state.running = false;
    addLog('report_stopped', `User ${chatId} -> @${state.targetUsername}`);
  }
  reportState.delete(String(chatId));
}

async function handleReportPaste(chatId, rawText, messageId) {
  const state = reportState.get(String(chatId));
  const trimmed = rawText.trim();

  if (state.step === 'session') {
    const sessionId = normalizeSessionId(trimmed);
    if (!sessionId) {
      await bot.sendMessage(chatId,
        `${premiumEmojiTag(PREMIUM_EMOJI_IDS.gateLock, '⚠️')} <b>That doesn't look like a session ID.</b>\n\n` +
        `Copy the full <b>sessionid</b> value from Cookie Editor and paste it here, or tap Cancel.`,
        sessionCancelKeyboard);
      return;
    }
    reportState.set(String(chatId), { ...state, step: 'username', sessionId });
    await bot.api.deleteMessage({ chat_id: chatId, message_id: messageId }).catch(() => {});
    await sendRichMessage(chatId,
      `${premiumEmojiTag(PREMIUM_EMOJI_IDS.gateLock, '🚩')} <b>${stylize('Target Username', 'boldSerif')}</b>\n\n` +
      `Send the Instagram username (without @) of the profile you want to report:`,
      sessionCancelKeyboard);
    return;
  }

  if (state.step === 'username') {
    const username = trimmed.replace(/^@/, '').replace(/\s+/g, '');
    if (!username) {
      await bot.sendMessage(chatId,
        `${premiumEmojiTag(PREMIUM_EMOJI_IDS.gateLock, '⚠️')} <b>Please send a valid username.</b>`,
        sessionCancelKeyboard);
      return;
    }
    await bot.api.deleteMessage({ chat_id: chatId, message_id: messageId }).catch(() => {});
    await bot.api.sendChatAction({ chat_id: chatId, action: 'typing' }).catch(() => {});

    try {
      const info = await fetchIGProfile(state.sessionId, username);
      reportState.set(String(chatId), { ...state, step: 'confirm', targetId: String(info.pk), targetUsername: info.username });
      const text = `${premiumEmojiTag(PREMIUM_EMOJI_IDS.gateLock, '🚩')} <b>${stylize('Confirm Target', 'boldSerif')}</b>\n\n` +
        tableMarkup([
          ['Username', `@${info.username}`],
          ['User ID', String(info.pk)],
          ['Full Name', info.full_name],
          ['Followers', String(info.followers)],
          ['Following', String(info.following)],
          ['Posts', String(info.posts)],
          ['Private', info.is_private],
          ['Verified', info.is_verified]
        ]) +
        '\n\n<blockquote>' + stylize('Start mass reporting this profile? Reports will be sent every 5 seconds until you stop.', 'boldItalicSans') + '</blockquote>';
      await sendRichMessage(chatId, text, {
        reply_markup: {
          inline_keyboard: [
            [makeInlineButton(stylize('Start Reporting', 'boldSans'), 'action_report_start', 'danger', PREMIUM_EMOJI_IDS.gateLock)],
            [makeInlineButton(stylize('Cancel', 'boldSans'), 'cancel_session', 'primary', PREMIUM_EMOJI_IDS.welcome)]
          ]
        }
      });
      addLog('report_queued', `User ${chatId} -> @${username}`);
    } catch (err) {
      const statusCode = err.statusCode || 0;
      addLog('report_failed', `User ${chatId} (HTTP ${statusCode})`);
      if (statusCode === 404) {
        await sendRichMessage(chatId,
          `${premiumEmojiTag(PREMIUM_EMOJI_IDS.gateLock, '⚠️')} <b>Profile not found or session invalid.</b>\n\n` +
          `<blockquote>The username may not exist, or your session ID has expired. Send a fresh session ID to try again.</blockquote>\n\n` +
          `${stylize('Tap the button below and try again.', 'boldItalicSans')}`,
          { reply_markup: { inline_keyboard: [[
            makeInlineButton(stylize('Try Again', 'boldSans'), 'action_report', 'primary', PREMIUM_EMOJI_IDS.gateLock),
            makeInlineButton(stylize('Back to Menu', 'boldSans'), 'admin_panel_back', 'primary', PREMIUM_EMOJI_IDS.welcome)
          ]] } });
      } else {
        await sendRichMessage(chatId,
          `${premiumEmojiTag(PREMIUM_EMOJI_IDS.help, '🌐')} <b>Couldn't reach Instagram.</b>\n\n` +
          `${stylize('Please try again in a minute.', 'boldItalicSans')}`,
          { reply_markup: { inline_keyboard: [[
            makeInlineButton(stylize('Try Again', 'boldSans'), 'action_report', 'primary', PREMIUM_EMOJI_IDS.gateLock),
            makeInlineButton(stylize('Back to Menu', 'boldSans'), 'admin_panel_back', 'primary', PREMIUM_EMOJI_IDS.welcome)
          ]] } });
      }
    }
    return;
  }
}

/* ---------------- Shared menus ---------------- */

function mainMenuKeyboardFor(userId) {
  const rows = [
    [makeInlineButton(stylize('Get Profile Info', 'boldSans'), 'action_profile', 'primary', PREMIUM_EMOJI_IDS.profile),
      makeInlineButton(stylize('Report Profile', 'boldFraktur'), 'action_report', 'danger', PREMIUM_EMOJI_IDS.gateLock)],
    [makeInlineButton(stylize('Premium Plans', 'boldFraktur'), 'show_plans', 'primary', PREMIUM_EMOJI_IDS.premium),
      makeInlineButton(stylize('My Profile', 'boldScript'), 'my_profile', 'success', PREMIUM_EMOJI_IDS.profile)],
    [makeInlineButton(stylize('Help & Support', 'boldItalicSerif'), 'help_support', 'primary', PREMIUM_EMOJI_IDS.help)]
  ];
  if (isAdmin(userId)) {
    rows.push([makeInlineButton(stylize('Admin Panel', 'boldSans'), 'admin_panel', 'danger', PREMIUM_EMOJI_IDS.lynxOfficial)]);
  }
  return { reply_markup: { inline_keyboard: rows } };
}

const adminKeyboard = {
  reply_markup: {
    inline_keyboard: [
      [makeInlineButton(stylize('Stats', 'boldSans'), 'admin_stats', 'primary', PREMIUM_EMOJI_IDS.profile),
        makeInlineButton(stylize('User Lookup', 'boldSans'), 'admin_user_lookup', 'primary', PREMIUM_EMOJI_IDS.profile)],
      [makeInlineButton(stylize('Broadcast', 'boldSans'), 'admin_broadcast', 'primary', PREMIUM_EMOJI_IDS.lynxOfficial),
        makeInlineButton(stylize('Give Premium', 'boldSans'), 'admin_give_premium', 'success', PREMIUM_EMOJI_IDS.premium)],
      [makeInlineButton(stylize('Ban / Unban', 'boldSans'), 'admin_ban_unban', 'danger', PREMIUM_EMOJI_IDS.gateLock),
        makeInlineButton(stylize('Banned List', 'boldSans'), 'admin_banned_list', 'danger', PREMIUM_EMOJI_IDS.gateLock)],
      [makeInlineButton(stylize('Force Join', 'boldSans'), 'admin_force_join', 'primary', PREMIUM_EMOJI_IDS.lynxOfficial),
        makeInlineButton(stylize('Maintenance', 'boldSans'), 'admin_maintenance', 'danger', PREMIUM_EMOJI_IDS.gateLock)],
      [makeInlineButton(stylize('Logs', 'boldSans'), 'admin_logs', 'primary', PREMIUM_EMOJI_IDS.help),
        makeInlineButton(stylize('Clear Logs', 'boldSans'), 'admin_clear_logs', 'danger', PREMIUM_EMOJI_IDS.help)],
      [makeInlineButton(stylize('Back to Menu', 'boldSans'), 'admin_panel_back', 'primary', PREMIUM_EMOJI_IDS.welcome)]
    ]
  }
};

const adminCancelKeyboard = {
  reply_markup: {
    inline_keyboard: [[makeInlineButton(stylize('Cancel', 'boldSans'), 'admin_cancel_state', 'danger', PREMIUM_EMOJI_IDS.gateLock)]]
  }
};

function adminPanelMessage() {
  return `${premiumEmojiTag(PREMIUM_EMOJI_IDS.lynxOfficial, '🛡')} <b>${stylize('Admin Panel', 'boldSerif')}</b>\n\n` +
    tableMarkup([
      ['ADMINS', String(ADMIN_IDS.size)],
      ['MAINTENANCE', getMaintenance() ? 'ON' : 'OFF'],
      ['UPTIME', formatUptime()],
      ['TOOLS', 'Stats · Lookup · Broadcast · Moderation · Channels · Logs']
    ]);
}

/* ---------------- Message handler ---------------- */

bot.on('message', async (ctx) => {
  const msg = ctx.message;
  if (!msg || msg.chat.type !== 'private') return;
  try {
    const chatId = msg.chat.id;
    const text = msg.text;
    if (!text) return;

    // Save user info
    if (msg.from) saveUser(chatId.toString(), { name: msg.from.first_name || 'User' });

    // /start command
    if (text === '/start' || text.startsWith('/start ')) {
      if (isAdmin(chatId)) clearAdminState(chatId);
      let isJoined = false;
      try {
        isJoined = await checkForceJoin(chatId);
      } catch (e) {
        console.error('Force join check error:', safeErrorText(e));
      }
      if (!isJoined) {
        await sendJoinPrompt(chatId);
        return;
      }
      await sendRichMessage(chatId, welcomeMessage(msg.from.first_name), mainMenuKeyboardFor(msg.from.id));
      return;
    }

    // /admin command
    if (text === '/admin' || text.startsWith('/admin ')) {
      if (!isAdmin(chatId)) {
        await bot.sendMessage(chatId, '❌ Admins only.');
        return;
      }
      clearAdminState(chatId);
      await sendRichMessage(chatId, adminPanelMessage(), adminKeyboard);
      return;
    }

    // Maintenance gate for non-admins
    if (!isAdmin(chatId) && getMaintenance()) {
      await sendRichMessage(chatId, `${premiumEmojiTag(PREMIUM_EMOJI_IDS.gateLock, '🛠')} <b>Maintenance in progress.</b> Please try again shortly.`);
      return;
    }

    // Active profile lookup flow: the user is pasting session ID or username
    const pendingProfile = profileState.get(chatId.toString());
    if (pendingProfile) {
      if (pendingProfile.expires < Date.now()) {
        profileState.delete(chatId.toString());
      } else {
        await handleProfilePaste(chatId, text, msg.message_id);
        return;
      }
    }

    // Active report flow: the user is pasting session ID or username
    const pendingReport = reportState.get(chatId.toString());
    if (pendingReport) {
      if (pendingReport.expires < Date.now()) {
        reportState.delete(chatId.toString());
      } else {
        await handleReportPaste(chatId, text, msg.message_id);
        return;
      }
    }

    // Admin states: broadcast, give premium, ban/unban, force join settings
    if (isAdmin(chatId)) {
      if (text.trim() === '/cancel') {
        clearAdminState(chatId);
        await bot.sendMessage(chatId, 'Cancelled.');
        return;
      }

      const broadcastJob = broadcastState.get(chatId.toString());
      if (broadcastJob) {
        broadcastState.delete(chatId.toString());
        const scope = broadcastJob.scope || 'all';
        const users = getUsers();
        const targets = Object.keys(users).filter(uid => {
          if (scope === 'all') return true;
          const plan = (users[uid] && users[uid].plan) || 'free';
          return scope === 'premium' ? plan !== 'free' : plan === 'free';
        });
        await bot.sendMessage(chatId, `📡 Broadcast started (${scope}, ${targets.length} users).\nThe bot stays online — you'll get a report when it finishes.`);
        addLog('broadcast_start', `Scope ${scope}, ${targets.length} users`);

        // Non-blocking: run the delivery in the background so the bot keeps
        // responding to other users while the broadcast is in progress.
        (async () => {
          let sent = 0, failed = 0;
          for (const uid of targets) {
            try {
              await bot.sendMessage(uid, `Broadcast\n\n${text}`);
              sent++;
            } catch { failed++; }
            await new Promise(resolve => setTimeout(resolve, 40)); // stay under Telegram rate limits
          }
          await bot.sendMessage(chatId, `✅ Broadcast finished.\nSent: ${sent} · Failed: ${failed}`).catch(() => {});
          addLog('broadcast', `Scope ${scope}: sent ${sent}, failed ${failed}`);
        })();
        return;
      }

      if (userLookupState.has(chatId.toString())) {
        const uid = text.trim();
        if (!/^\d+$/.test(uid)) {
          await bot.sendMessage(chatId, 'User ID must be numbers only. Try again or use /cancel.');
          return;
        }
        userLookupState.delete(chatId.toString());
        const target = getUsers()[uid];
        if (!target) {
          await bot.sendMessage(chatId, `ℹ️ User ${uid} not found (hasn't started the bot yet).`);
          return;
        }
        const plan = PLANS[target.plan] || PLANS.free;
        await sendRichMessage(chatId,
          `${premiumEmojiTag(PREMIUM_EMOJI_IDS.profile, '👤')} <b>User ${escapeHtml(uid)}</b>\n\n` +
          tableMarkup([['NAME', target.name || 'User'], ['PLAN', plan.name], ['STATUS', target.banned ? 'Banned' : 'Active']]),
          { reply_markup: { inline_keyboard: [
            [makeInlineButton(target.banned ? 'Unban User' : 'Ban User', `adm_toggleban_${uid}`, target.banned ? 'success' : 'danger', PREMIUM_EMOJI_IDS.gateLock)],
            [makeInlineButton('Gold', `adm_plan_${uid}_gold`, 'success', PREMIUM_EMOJI_IDS.premium),
              makeInlineButton('Silver', `adm_plan_${uid}_silver`, 'primary', PREMIUM_EMOJI_IDS.premium),
              makeInlineButton('Free', `adm_plan_${uid}_free`, 'danger', PREMIUM_EMOJI_IDS.premium)],
            [makeInlineButton('Admin Panel', 'admin_panel', 'primary', PREMIUM_EMOJI_IDS.welcome)]
          ] } });
        addLog('user_lookup', `User ${uid}`);
        return;
      }

      if (givePremiumState.has(chatId.toString())) {
        const parts = text.split(' ');
        if (parts.length !== 2) {
          await bot.sendMessage(chatId, 'Format: USER_ID PLAN (example: 123456789 gold). Use /cancel to stop.');
          return;
        }
        const [uid, rawPlan] = parts;
        const plan = rawPlan.toLowerCase();
        if (!/^\d+$/.test(uid)) {
          await bot.sendMessage(chatId, 'User ID must be numbers only. Try again or use /cancel.');
          return;
        }
        if (!['free', 'silver', 'gold'].includes(plan)) {
          await bot.sendMessage(chatId, 'Invalid plan. Use free, silver, or gold. Try again or use /cancel.');
          return;
        }
        givePremiumState.delete(chatId.toString());
        saveUser(uid, { plan });
        await bot.sendMessage(chatId, `✅ Plan ${plan} granted to user ${uid}.`);
        addLog('give_premium', `User ${uid} -> ${plan}`);
        return;
      }

      if (banState.has(chatId.toString())) {
        const parts = text.split(' ');
        if (parts.length !== 2) {
          await bot.sendMessage(chatId, 'Format: USER_ID ban / USER_ID unban. Try again or use /cancel.');
          return;
        }
        const [uid, rawAction] = parts;
        const action = rawAction.toLowerCase();
        if (!/^\d+$/.test(uid)) {
          await bot.sendMessage(chatId, 'User ID must be numbers only. Try again or use /cancel.');
          return;
        }
        if (action !== 'ban' && action !== 'unban') {
          await bot.sendMessage(chatId, 'Action must be ban or unban. Try again or use /cancel.');
          return;
        }
        banState.delete(chatId.toString());
        saveUser(uid, { banned: action === 'ban' });
        await bot.sendMessage(chatId, `✅ User ${uid} is now ${action === 'ban' ? 'banned' : 'unbanned'}.`);
        addLog(action, `User ${uid}`);
        return;
      }

      if (text.startsWith('ADD ') || text.startsWith('REMOVE ')) {
        const settings = getSettings();
        const parts = text.trim().split(/\s+/);
        const channel = parts[1];
        const validChannel = channel && (/^@[A-Za-z0-9_]{5,32}$/.test(channel) || /^-100\d{8,}$/.test(channel));
        if (parts.length !== 2 || !validChannel) {
          await bot.sendMessage(chatId, 'Format: ADD @channelname or REMOVE @channelname (a numeric channel ID also works).');
          return;
        }
        if (parts[0] === 'ADD') {
          if (!settings.forceChannels.includes(channel)) settings.forceChannels.push(channel);
          saveSettings(settings);
          await bot.sendMessage(chatId, `✅ Channel ${channel} added.`);
        } else {
          const removeIds = new Set([channel]);
          if (channel.startsWith('@')) {
            FORCE_CHANNELS.filter(item => item.url === `https://t.me/${channel.slice(1)}`).forEach(item => removeIds.add(item.id));
          }
          settings.forceChannels = settings.forceChannels.filter(value => {
            const id = String(typeof value === 'object' && value ? value.id : value);
            return !removeIds.has(id);
          });
          saveSettings(settings);
          await bot.sendMessage(chatId, `✅ Channel ${channel} removed.`);
        }
        addLog('force_join_settings', text);
        return;
      }
    }
  } catch (e) {
    console.error('Message handler error:', safeErrorText(e));
  }
});

/* ---------------- Callback handler ---------------- */

bot.on('callback_query', async (ctx) => {
  const query = ctx.callbackQuery;
  if (!query || !query.message || query.message.chat.type !== 'private') return;
  try {
    const chatId = query.message.chat.id;
    const data = query.data;
    await bot.answerCallbackQuery(query.id);

    // Maintenance gate for non-admins
    if (!isAdmin(chatId) && getMaintenance()) {
      await sendRichMessage(chatId, `${premiumEmojiTag(PREMIUM_EMOJI_IDS.gateLock, '🛠')} <b>Maintenance in progress.</b> Please try again shortly.`);
      return;
    }

    if (data === 'verify_join') {
      const isJoined = await checkForceJoin(chatId);
      if (isJoined) {
        const user = getUser(chatId.toString());
        await sendRichMessage(chatId, welcomeMessage(user.name), mainMenuKeyboardFor(chatId));
      } else {
        await sendRichMessage(chatId, `${premiumEmojiTag(PREMIUM_EMOJI_IDS.gateLock, '⏳')} <b>${stylize('Almost there', 'boldSerif')}</b>\n\n<blockquote>${stylize('Join both channels first, then tap Verify again.', 'boldItalicSerif')}</blockquote>`, await forceJoinKeyboard());
      }
      return;
    }

    if (data === 'action_profile') {
      const isJoined = await checkForceJoin(chatId);
      if (!isJoined) {
        await sendJoinPrompt(chatId);
        return;
      }
      const user = getUser(chatId.toString());
      if (user.banned) {
        await bot.sendMessage(chatId, `${premiumEmojiTag(PREMIUM_EMOJI_IDS.gateLock, '🚫')} <b>Your access is currently restricted.</b> Contact <a href="https://t.me/ftgamer2">@ftgamer2</a> to resolve it.`);
        return;
      }
      profileState.set(chatId.toString(), { step: 'session', expires: Date.now() + SESSION_TIMEOUT_MS });
      await sendRichMessage(chatId,
        `${premiumEmojiTag(PREMIUM_EMOJI_IDS.profile, '👤')} <b>${stylize('Instagram Profile Info', 'boldSerif')}</b>\n\n` +
        `To fetch a profile, I need your Instagram session ID. Get it in under a minute:\n\n` +
        `<blockquote>` +
        `${premiumEmojiTag(PREMIUM_EMOJI_IDS.verify, '1️⃣')} <b>Step 1</b> — Download and install <b>Firefox</b> on your device.<br><br>` +
        `${premiumEmojiTag(PREMIUM_EMOJI_IDS.verify, '2️⃣')} <b>Step 2</b> — In Firefox, open the Extensions section and install <b>Cookie Editor</b>.<br><br>` +
        `${premiumEmojiTag(PREMIUM_EMOJI_IDS.profile, '3️⃣')} <b>Step 3</b> — Log in to your Instagram account, tap the Cookie Editor icon and copy the value of <b>sessionid</b>.<br><br>` +
        `${premiumEmojiTag(PREMIUM_EMOJI_IDS.welcome, '4️⃣')} <b>Step 4</b> — Paste it here in the chat to proceed.` +
        `</blockquote>\n\n` +
        `<i>Your session ID is used only for this request and is never stored.</i>`,
        sessionCancelKeyboard);
      return;
    }

    if (data === 'cancel_session') {
      profileState.delete(chatId.toString());
      reportState.delete(chatId.toString());
      await sendRichMessage(chatId, welcomeMessage(getUser(chatId.toString()).name), mainMenuKeyboardFor(chatId));
      return;
    }

    if (data === 'action_report') {
      const isJoined = await checkForceJoin(chatId);
      if (!isJoined) {
        await sendJoinPrompt(chatId);
        return;
      }
      const user = getUser(chatId.toString());
      if (user.banned) {
        await bot.sendMessage(chatId, `${premiumEmojiTag(PREMIUM_EMOJI_IDS.gateLock, '🚫')} <b>Your access is currently restricted.</b> Contact <a href="https://t.me/ftgamer2">@ftgamer2</a> to resolve it.`);
        return;
      }
      reportState.set(chatId.toString(), { step: 'session', expires: Date.now() + SESSION_TIMEOUT_MS });
      await sendRichMessage(chatId,
        `${premiumEmojiTag(PREMIUM_EMOJI_IDS.gateLock, '🚩')} <b>${stylize('Instagram Report Profile', 'boldSerif')}</b>\n\n` +
        `To start reporting a profile, I need your Instagram session ID. Get it in under a minute:\n\n` +
        `<blockquote>` +
        `${premiumEmojiTag(PREMIUM_EMOJI_IDS.verify, '1️⃣')} <b>Step 1</b> — Download and install <b>Firefox</b> on your device.<br><br>` +
        `${premiumEmojiTag(PREMIUM_EMOJI_IDS.verify, '2️⃣')} <b>Step 2</b> — In Firefox, open the Extensions section and install <b>Cookie Editor</b>.<br><br>` +
        `${premiumEmojiTag(PREMIUM_EMOJI_IDS.profile, '3️⃣')} <b>Step 3</b> — Log in to your Instagram account, tap the Cookie Editor icon and copy the value of <b>sessionid</b>.<br><br>` +
        `${premiumEmojiTag(PREMIUM_EMOJI_IDS.welcome, '4️⃣')} <b>Step 4</b> — Paste it here in the chat to proceed.` +
        `</blockquote>\n\n` +
        `<i>Your session ID is used only for this request and is never stored.</i>`,
        sessionCancelKeyboard);
      return;
    }

    if (data === 'action_report_start') {
      const state = reportState.get(String(chatId));
      if (!state || state.step !== 'confirm') {
        await bot.sendMessage(chatId, 'Report session expired. Start again from the menu.');
        return;
      }
      await startReportLoop(chatId, state.sessionId, state.targetId, state.targetUsername);
      await sendRichMessage(chatId,
        `${premiumEmojiTag(PREMIUM_EMOJI_IDS.gateLock, '🚩')} <b>${stylize('Reporting Started', 'boldSerif')}</b>\n\n` +
        `<blockquote>Target: @${state.targetUsername} (ID: ${state.targetId})<br>Reports: cycling through ${REPORT_TYPES.length} categories every 5 seconds.<br>Tap Stop to halt the loop.</blockquote>\n\n` +
        `${stylize('The bot stays online while reporting runs in the background.', 'boldItalicSans')}`,
        {
          reply_markup: {
            inline_keyboard: [
              [makeInlineButton(stylize('Stop Reporting', 'boldSans'), 'action_stop_report', 'danger', PREMIUM_EMOJI_IDS.gateLock)],
              [makeInlineButton(stylize('Back to Menu', 'boldSans'), 'admin_panel_back', 'primary', PREMIUM_EMOJI_IDS.welcome)]
            ]
          }
        });
      addLog('report_started', `User ${chatId} -> @${state.targetUsername}`);
      return;
    }

    if (data === 'action_stop_report') {
      stopReportLoop(chatId);
      await sendRichMessage(chatId,
        `${premiumEmojiTag(PREMIUM_EMOJI_IDS.gateLock, '🛑')} <b>${stylize('Reporting Stopped', 'boldSerif')}</b>\n\n` +
        `${stylize('The report loop has been halted.', 'boldItalicSans')}`,
        mainMenuKeyboardFor(chatId));
      return;
    }

    if (data === 'show_plans') {
      const plans = `${premiumEmojiTag(PREMIUM_EMOJI_IDS.premium, '💎')} <b>${stylize('Plans', 'boldFraktur')}</b>\n\n` +
        tableMarkup([
          ['PLAN', 'INCLUDED'],
          ['Free', 'Privacy settings guide'],
          ['Silver', 'Guide + standard support'],
          ['Gold', 'Guide + priority support']
        ], { header: true }) +
        '\n\n<blockquote>' + stylize('Plan upgrades are handled by an admin — tap Help & Support.', 'boldItalicSans') + '</blockquote>';
      await sendRichMessage(chatId, plans);
      return;
    }

    if (data === 'my_profile') {
      const user = getUser(chatId.toString());
      const plan = PLANS[user.plan] || PLANS.free;
      const profile = `${premiumEmojiTag(PREMIUM_EMOJI_IDS.profile, '👤')} <b>${stylize('My Profile', 'boldSerif')}</b>\n\n` +
        tableMarkup([['USER ID', chatId], ['NAME', user.name || 'User'], ['PLAN', plan.name], ['STATUS', user.banned ? 'Banned' : 'Active']]);
      await sendRichMessage(chatId, profile);
      return;
    }

    if (data === 'help_support') {
      const help = `${premiumEmojiTag(PREMIUM_EMOJI_IDS.help, '💬')} <b>${stylize('Help & Support', 'boldSerif')}</b>\n\n` +
        `<blockquote>` +
        `${premiumEmojiTag(PREMIUM_EMOJI_IDS.verify, '🔑')} <b>Session ID</b> — the bot explains how to get it step by step.` +
        `</blockquote>\n\n` +
        `For any issue, contact ${premiumEmojiTag(PREMIUM_EMOJI_IDS.lynxOfficial, '🛡')} <a href="https://t.me/ftgamer2">@ftgamer2</a> or <a href="https://t.me/flamex11">@flamex11</a>`;
      await sendRichMessage(chatId, help);
      return;
    }

    if (data === 'admin_panel' || data === 'admin_panel_back') {
      if (!isAdmin(chatId)) {
        await bot.sendMessage(chatId, 'Admins only.');
        return;
      }
      if (data === 'admin_panel_back') {
        clearAdminState(chatId);
        const user = getUser(chatId.toString());
        await sendRichMessage(chatId, welcomeMessage(user.name), mainMenuKeyboardFor(chatId));
      } else {
        await sendRichMessage(chatId, adminPanelMessage(), adminKeyboard);
      }
      return;
    }

    if (!isAdmin(chatId)) return;

    if (data === 'admin_user_lookup') {
      clearAdminState(chatId);
      userLookupState.set(chatId.toString(), true);
      await sendRichMessage(chatId, `${premiumEmojiTag(PREMIUM_EMOJI_IDS.profile, '🔍')} <b>User Lookup</b>\n\n<blockquote>Send the user's ID (numbers only), or type /cancel.</blockquote>`, adminCancelKeyboard);
      return;
    }

    if (data === 'admin_banned_list') {
      const banned = Object.entries(getUsers()).filter(([, u]) => u.banned);
      if (!banned.length) {
        await sendRichMessage(chatId, `${premiumEmojiTag(PREMIUM_EMOJI_IDS.gateLock, '✅')} <b>No banned users</b>`, adminKeyboard);
        return;
      }
      await sendRichMessage(chatId,
        `${premiumEmojiTag(PREMIUM_EMOJI_IDS.gateLock, '🚫')} <b>Banned Users (${banned.length})</b>\n\n` +
        tableMarkup(banned.map(([uid, u]) => [uid, u.name || 'User'])),
        { reply_markup: { inline_keyboard: [
          ...banned.slice(0, 10).map(([uid]) => [makeInlineButton(`Unban ${uid}`, `adm_toggleban_${uid}`, 'success', PREMIUM_EMOJI_IDS.gateLock)]),
          [makeInlineButton('Admin Panel', 'admin_panel', 'primary', PREMIUM_EMOJI_IDS.welcome)]
        ] } });
      return;
    }

    if (data === 'admin_maintenance') {
      const enabled = !getMaintenance();
      setMaintenance(enabled);
      addLog('maintenance', enabled ? 'Enabled' : 'Disabled');
      await sendRichMessage(chatId,
        `${premiumEmojiTag(PREMIUM_EMOJI_IDS.gateLock, enabled ? '🛠' : '✅')} <b>Maintenance ${enabled ? 'enabled' : 'disabled'}</b>\n\n` +
        `<blockquote>${enabled ? 'Non-admin users now see a maintenance notice.' : 'The bot is open to everyone again.'}</blockquote>`,
        adminKeyboard);
      return;
    }

    if (data === 'admin_clear_logs') {
      writeJSON(LOGS_FILE, []);
      await sendRichMessage(chatId, `${premiumEmojiTag(PREMIUM_EMOJI_IDS.help, '🧹')} <b>Logs cleared</b>`, adminKeyboard);
      return;
    }

    if (data.startsWith('adm_toggleban_')) {
      const uid = data.replace('adm_toggleban_', '');
      const users = getUsers();
      const target = users[uid];
      if (!target) {
        await bot.sendMessage(chatId, `User ${uid} not found.`);
        return;
      }
      target.banned = !target.banned;
      saveUsers(users);
      addLog(target.banned ? 'ban' : 'unban', `User ${uid}`);
      await bot.sendMessage(chatId, `✅ User ${uid} is now ${target.banned ? 'banned' : 'unbanned'}.`);
      return;
    }

    if (data.startsWith('adm_plan_')) {
      const [uid, plan] = data.replace('adm_plan_', '').split('_');
      if (!PLANS[plan]) return;
      const users = getUsers();
      if (!users[uid]) {
        await bot.sendMessage(chatId, `User ${uid} not found.`);
        return;
      }
      users[uid].plan = plan;
      saveUsers(users);
      addLog('give_premium', `User ${uid} -> ${plan}`);
      await bot.sendMessage(chatId, `✅ User ${uid} plan set to ${plan}.`);
      return;
    }

    if (data === 'admin_broadcast') {
      clearAdminState(chatId);
      await sendRichMessage(chatId,
        `${premiumEmojiTag(PREMIUM_EMOJI_IDS.lynxOfficial, '📢')} <b>Broadcast</b>\n\n<blockquote>Choose the audience, then send your message.</blockquote>`,
        { reply_markup: { inline_keyboard: [
          [makeInlineButton(stylize('All Users', 'boldSans'), 'broadcast_scope_all', 'primary', PREMIUM_EMOJI_IDS.welcome)],
          [makeInlineButton(stylize('Premium Only', 'boldSans'), 'broadcast_scope_premium', 'success', PREMIUM_EMOJI_IDS.premium),
            makeInlineButton(stylize('Free Only', 'boldSans'), 'broadcast_scope_free', 'primary', PREMIUM_EMOJI_IDS.premium)],
          [makeInlineButton(stylize('Admin Panel', 'boldSans'), 'admin_panel', 'primary', PREMIUM_EMOJI_IDS.welcome)]
        ] } });
      return;
    }

    if (data === 'broadcast_scope_all' || data === 'broadcast_scope_premium' || data === 'broadcast_scope_free') {
      const scope = data.replace('broadcast_scope_', '');
      broadcastState.set(chatId.toString(), { scope });
      const label = scope === 'all' ? 'All Users' : scope === 'premium' ? 'Premium Users' : 'Free Users';
      await sendRichMessage(chatId, `${premiumEmojiTag(PREMIUM_EMOJI_IDS.lynxOfficial, '📢')} <b>Broadcast → ${label}</b>\n\n<blockquote>Send the message now, or type /cancel.</blockquote>`, adminCancelKeyboard);
      return;
    }

    if (data === 'admin_cancel_state') {
      clearAdminState(chatId);
      await sendRichMessage(chatId, `${premiumEmojiTag(PREMIUM_EMOJI_IDS.gateLock, '✅')} <b>Admin action cancelled</b>`, adminKeyboard);
      return;
    }

    if (data === 'admin_stats') {
      const users = getUsers();
      const total = Object.keys(users).length;
      const premium = Object.values(users).filter(u => u.plan !== 'free').length;
      const banned = Object.values(users).filter(u => u.banned).length;
      const active = total - banned;
      const stats = `${premiumEmojiTag(PREMIUM_EMOJI_IDS.profile, '📊')} <b>${stylize('Bot Statistics', 'boldSerif')}</b>\n\n` +
        tableMarkup([['TOTAL USERS', total], ['ACTIVE', active], ['PREMIUM', premium], ['BANNED', banned], ['ADMINS', ADMIN_IDS.size], ['MAINTENANCE', getMaintenance() ? 'ON' : 'OFF'], ['UPTIME', formatUptime()]]);
      await sendRichMessage(chatId, stats, adminKeyboard);
      return;
    }

    if (data === 'admin_give_premium') {
      clearAdminState(chatId);
      givePremiumState.set(chatId.toString(), true);
      await sendRichMessage(chatId, `${premiumEmojiTag(PREMIUM_EMOJI_IDS.premium, '💎')} <b>Grant Plan</b>\n\n<blockquote>Format: USER_ID PLAN<br>Example: 123456789 gold</blockquote>`, adminCancelKeyboard);
      return;
    }

    if (data === 'admin_ban_unban') {
      clearAdminState(chatId);
      banState.set(chatId.toString(), true);
      await sendRichMessage(chatId, `${premiumEmojiTag(PREMIUM_EMOJI_IDS.gateLock, '🚫')} <b>Ban / Unban User</b>\n\n<blockquote>Format: USER_ID ban<br>or: USER_ID unban</blockquote>`, adminCancelKeyboard);
      return;
    }

    if (data === 'admin_force_join') {
      const channelRows = getForceChannels().map((channel, index) => [`CHANNEL ${index + 1}`, `${channel.label} (${channel.id})`]);
      const settings = `${premiumEmojiTag(PREMIUM_EMOJI_IDS.lynxOfficial, '🛡')} <b>Force Join Settings</b>\n\n` +
        tableMarkup(channelRows) + '\n\n<blockquote>Reply ADD @channelname or REMOVE @channelname.</blockquote>';
      await sendRichMessage(chatId, settings, adminKeyboard);
      return;
    }

    if (data === 'admin_logs') {
      const logs = getLogs().slice(0, 20);
      if (logs.length === 0) {
        await sendRichMessage(chatId, `${premiumEmojiTag(PREMIUM_EMOJI_IDS.help, '💬')} <b>No logs yet</b>`, adminKeyboard);
        return;
      }
      const logRows = logs.map(l => [l.timestamp.slice(11, 19), `${l.type}: ${l.detail}`]);
      const text = `${premiumEmojiTag(PREMIUM_EMOJI_IDS.help, '💬')} <b>Recent Logs</b>\n\n${tableMarkup(logRows)}`;
      await sendRichMessage(chatId, text, adminKeyboard);
      return;
    }
  } catch (e) {
    console.error('Callback query error:', safeErrorText(e));
  }
});

/* ---------------- HTTP server for Render port detection ---------------- */

const app = express();
app.get('/', (req, res) => {
  res.send('Bot is running');
});
const PORT = process.env.PORT || 8081;
app.listen(PORT, () => {
  console.log(`HTTP server listening on port ${PORT}`);
});

console.log('Telegram bot starting...');
const ghBackup = require('./tools/gh-backup');
(async () => {
  // Restore data from the latest GitHub backup (survives restarts and redeploys)
  try {
    const restored = await ghBackup.restoreLatest();
    if (restored) {
      console.log(`[backup] Restored ${restored.files.length} files from ${restored.date}/${restored.name}`);
    } else {
      console.log('[backup] No existing backup found; starting with local data');
    }
  } catch (err) {
    console.error('[backup] Restore failed:', safeErrorText(err));
  }

  // Take a fresh snapshot right after startup, then every 6 hours (IST 00/06/12/18)
  try {
    const snapshot = await ghBackup.runBackup();
    console.log(`[backup] Uploaded snapshot: ${snapshot.date}/backup-${snapshot.time}.json (${snapshot.count} files)`);
  } catch (err) {
    console.error('[backup] Initial backup failed:', safeErrorText(err));
  }
  ghBackup.scheduleBackups(() => ghBackup.runBackup());

  try {
    await bot.api.deleteWebhook({ drop_pending_updates: false });
    await bot.startPolling();
  } catch (err) {
    console.error('Telegram polling failed:', safeErrorText(err));
    process.exit(1);
  }
})();
