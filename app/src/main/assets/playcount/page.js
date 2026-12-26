/*
 * wavr play-count page script. Mechanism adapted from Spotishit
 * (obeliskbots/spotishit, AGPL-3.0, used with the author's permission via
 * Krishna; behaviour ported, credit in release notes).
 *
 * Runs at document start in the hidden Spotify Web Player page. It:
 *  - keeps page media muted at inaudible volume (0.001) so it never takes
 *    audio focus from wavr;
 *  - intercepts the track-playback device registration to report the page's
 *    device id once Spotify accepts it, and names the device as the web
 *    player the host supplies (not the phone's Connect name, which made
 *    the page device read as the phone in Spotify's device list);
 *  - reports page player state (uri/paused/position/ad) to the host;
 *  - runs pause/resume/seek/lowQuality on the page player on host command.
 * Host -> page: window.__wavrPlayCount.run({cmd, ...})
 * Page -> host: JSON via window.WavrPlayCount.postMessage
 *   {t:"ready"} | {t:"device", id} | {t:"state", ...} | {t:"log", m}
 */
(function () {
  if (window.__wavrPlayCount) return;
  var DEVICE_NAME = "__DEVICE_NAME__";
  var INAUDIBLE = 0.001;
  var shortAds = "__SHORT_ADS__" === "1";
  var AD_RATE = 16;
  // The listener's playback speed (0.5-2). The page plays the track at
  // the same speed so play counting holds at any speed: at 1x under a
  // 2x listener the page fell behind and host alignment seeks cut the
  // counted seconds; under 0.5x it ran on into the next track.
  var desiredRate = 1;
  var seenMedia = [];
  var adNow = false;

  function post(m) {
    try {
      var c = window.WavrPlayCount;
      if (c && typeof c.postMessage === "function") c.postMessage(JSON.stringify(m));
    } catch (e) {}
  }
  function log(s) { post({ t: "log", m: String(s).slice(0, 300) }); }

  // Page is never on screen; tell it it is visible so timers/media are not
  // throttled like a background tab.
  try {
    Object.defineProperty(Document.prototype, "hidden", { configurable: true, get: function () { return false; } });
    Object.defineProperty(Document.prototype, "visibilityState", { configurable: true, get: function () { return "visible"; } });
    document.addEventListener("visibilitychange", function (e) { e.stopImmediatePropagation(); }, true);
  } catch (e) {}

  // Spotishit: disable Web Player service worker so it doesn't download ~260 cached files.
  try {
    if (navigator.serviceWorker) {
      navigator.serviceWorker.getRegistrations().then(function (list) {
        list.forEach(function (registration) { registration.unregister(); });
      }).catch(function () {});
      if (window.caches) {
        caches.keys().then(function (names) { names.forEach(function (name) { caches.delete(name); }); }).catch(function () {});
      }
      delete Navigator.prototype.serviceWorker;
    }
  } catch (e) { log("service worker kept: " + e); }

  // Spotishit: capture the PlayerAPI registry directly and hold React's empty
  // MessageChannel ticks once signed in so the full UI is never built.
  var PLAYER_SYM = Symbol.for("PlayerAPI");
  var directRegistry = null;
  var interfaceHeld = false;
  var booted = false;
  var directService = function (name) {
    var entry = directRegistry && directRegistry.get(Symbol.for(name));
    return (entry && entry.instance) || null;
  };
  var directPlayerReady = function () {
    var player = directService("PlayerAPI");
    return !!player && typeof player.getState === "function";
  };
  var pageSignedIn = function () {
    try {
      return JSON.parse(atob(document.getElementById("appServerConfig").textContent)).isAnonymous === false;
    } catch (e) { return false; }
  };
  try {
    var ownMapSet = Map.prototype.set;
    Map.prototype.set = function (key, value) {
      if (key === PLAYER_SYM) {
        directRegistry = this;
        Map.prototype.set = ownMapSet;
      }
      return ownMapSet.call(this, key, value);
    };
    var OwnChannel = window.MessageChannel;
    var onMsgDesc = Object.getOwnPropertyDescriptor(MessagePort.prototype, "onmessage");
    if (OwnChannel && onMsgDesc) {
      window.MessageChannel = function () {
        var channel = new OwnChannel();
        Object.defineProperty(channel.port1, "onmessage", {
          configurable: true,
          get: function () { return onMsgDesc.get.call(this); },
          set: function (work) {
            onMsgDesc.set.call(this, function (event) {
              if (event.data !== null || !(interfaceHeld || (directPlayerReady() && pageSignedIn()))) {
                work.call(this, event);
              } else if (!interfaceHeld) {
                interfaceHeld = true;
                boot();
              }
            });
          }
        });
        return channel;
      };
    }
  } catch (e) { log("ui hold not installed: " + e); }

  // Adapted from Spotishit 2.2.1's play-count page (lighter hidden page):
  // because the page reports itself visible, Chromium would lay out and
  // animate the Web Player interface at refresh rate on wavr's main
  // thread although nothing is drawn. The document is not rendered,
  // animations are off, and animation-frame callbacks run at most twice
  // a second. Media and timers are unaffected, so counting is unchanged
  // while the mirror stops competing with lossless buffering for CPU.
  try {
    var unrendered = document.createElement("style");
    unrendered.textContent = "html,body{display:none!important}" +
      "*,*::before,*::after{animation:none!important;transition:none!important}";
    (document.head || document.documentElement).appendChild(unrendered);
    window.requestAnimationFrame = function (callback) {
      return window.setTimeout(function () { callback(performance.now()); }, 500);
    };
    window.cancelAnimationFrame = function (id) { window.clearTimeout(id); };
  } catch (e) {}

  // Also from Spotishit 2.2.1: some tracks carry a looping canvas video
  // the Web Player would download and decode beside the audio. This page
  // is never seen, so it declines video codecs; track audio (audio-only
  // streams) is unaffected and the bandwidth stays with the music.
  try {
    var VIDEO_CODEC = /\b(avc[13]|hev1|hvc1|vp0?[89]|av01|dvh[1e])/i;
    var isVideo = function (type) { return VIDEO_CODEC.test(String(type)); };
    var supported = MediaSource.isTypeSupported;
    MediaSource.isTypeSupported = function (type) {
      return isVideo(type) ? false : supported.call(MediaSource, type);
    };
    var addSourceBuffer = MediaSource.prototype.addSourceBuffer;
    MediaSource.prototype.addSourceBuffer = function (type) {
      if (isVideo(type)) throw new DOMException("Video is not played on this page", "NotSupportedError");
      return addSourceBuffer.apply(this, arguments);
    };
    var canPlayType = HTMLMediaElement.prototype.canPlayType;
    HTMLMediaElement.prototype.canPlayType = function (type) {
      return isVideo(type) ? "" : canPlayType.apply(this, arguments);
    };
  } catch (e) { log("video guard not installed: " + e); }

  // Inaudible media guard.
  try {
    var proto = HTMLMediaElement.prototype;
    var volume = Object.getOwnPropertyDescriptor(proto, "volume");
    var muted = Object.getOwnPropertyDescriptor(proto, "muted");
    var play = proto.play;
    var quiet = function (el) {
      try {
        if (!muted.get.call(el)) muted.set.call(el, true);
        if (volume.get.call(el) > INAUDIBLE) volume.set.call(el, INAUDIBLE);
      } catch (e) {}
    };
    var fastIfAd = function (el) {
      try {
        if (!el) return;
        var want = (shortAds && adNow) ? AD_RATE : desiredRate;
        // Spotishit sets the default rate too: loading a new source
        // resets an element's rate to its default, so without this the
        // page fell back to 1x at every track change until the next
        // timeupdate corrected it.
        if (el.defaultPlaybackRate !== want) el.defaultPlaybackRate = want;
        if (el.playbackRate !== want) { el.__wRate = true; el.playbackRate = want; }
      } catch (e) {}
    };
    Object.defineProperty(proto, "volume", {
      configurable: true,
      get: function () { return typeof this.__wAsked === "number" ? this.__wAsked : volume.get.call(this); },
      set: function (v) { this.__wAsked = Number(v); volume.set.call(this, Math.min(Number(v) || 0, INAUDIBLE)); }
    });
    Object.defineProperty(proto, "muted", {
      configurable: true,
      get: function () { return !!this.__wMuted; },
      set: function (v) { this.__wMuted = !!v; quiet(this); }
    });
    proto.play = function () {
      quiet(this);
      if (seenMedia.indexOf(this) < 0) { seenMedia.push(this); if (seenMedia.length > 8) seenMedia.shift(); }
      fastIfAd(this);
      return play.apply(this, arguments);
    };
    document.addEventListener("playing", function (e) { if (e.target instanceof HTMLMediaElement) { quiet(e.target); fastIfAd(e.target); } }, true);
    document.addEventListener("volumechange", function (e) { if (e.target instanceof HTMLMediaElement) quiet(e.target); }, true);
    document.addEventListener("timeupdate", function (e) { if (e.target instanceof HTMLMediaElement) fastIfAd(e.target); }, true);
    window.__wavrRefreshRates = function () {
      seenMedia.concat(Array.prototype.slice.call(document.querySelectorAll("audio,video"))).forEach(function (el) {
        try { fastIfAd(el); } catch (e) {}
      });
    };
  } catch (e) { log("media guard not installed: " + e); }

  // Device registration intercept: report id only after Spotify accepts it.
  var deviceId = "";
  var registering = "";
  function reportDevice(id) {
    if (!id || id === deviceId) return;
    deviceId = id;
    post({ t: "device", id: id, name: DEVICE_NAME });
  }
  function rename(url, body) {
    if (typeof body !== "string" || body.charAt(0) !== "{") return body;
    var path = String(url).split("?")[0];
    if (!/\/track-playback\/v1\/devices$/.test(path)) return body;
    try {
      var json = JSON.parse(body);
      var device = json && json.device;
      if (!device) return body;
      if (device.device_id) registering = device.device_id;
      var changed = false;
      if (typeof device.name === "string" && device.name !== DEVICE_NAME) {
        device.name = DEVICE_NAME;
        changed = true;
      }
      // Registered without volume control (Spotishit's registration): the
      // page is muted, and a Spotify app on the same phone showing this
      // device as playing would otherwise take the phone's volume keys
      // for a volume nobody hears.
      var caps = device.capabilities;
      if (caps && typeof caps === "object" && caps.change_volume !== false) {
        caps.change_volume = false;
        changed = true;
      }
      // Diagnostic only: what Spotify's own page classified this
      // device as, after the desktop UA + client hints the host
      // sets. The type is logged, not forced - if this still reads
      // smartphone with the metadata applied, that log line is the
      // evidence for the next step, and forcing an uninspected
      // payload field could break registration outright.
      log("registering device: name=" + device.name +
        " type=" + (device.device_type || device.type || "?"));
      if (changed) return JSON.stringify(json);
    } catch (e) {}
    return body;
  }
  // Spotishit withoutAds: rewrite track-playback state_machine transitions
  // so song -> ad -> song becomes song -> song directly (adapted from Revera/Spotishit).
  var AD_HINT = /"AD"|spotify:ad:|"is_advertisement"\s*:\s*"?true|"ad_id"\s*:\s*"[^"]/;
  var isAdTrack = function (track) {
    if (!track || typeof track !== "object") return false;
    if (track.content_type === "AD") return true;
    var meta = track.metadata;
    if (!meta || typeof meta !== "object") return false;
    if (String(meta.is_advertisement).toLowerCase() === "true") return true;
    if (typeof meta.uri === "string" && meta.uri.indexOf("spotify:ad:") === 0) return true;
    return typeof meta.ad_id === "string" && meta.ad_id.trim() !== "";
  };
  var withoutAds = function (text) {
    if (!shortAds || typeof text !== "string" || text.indexOf('"state_machine"') < 0 || !AD_HINT.test(text)) return text;
    try {
      var root = JSON.parse(text);
      var machine = root && root.state_machine;
      var tracks = machine && machine.tracks;
      var states = machine && machine.states;
      if (!Array.isArray(tracks) || !Array.isArray(states)) return text;
      var num = function (v) { var n = typeof v === "number" ? v : parseInt(v, 10); return isNaN(n) ? null : n; };
      var isAdState = function (i) {
        var st = i === null ? null : states[i];
        var t = st && num(st.track);
        return t !== null && t !== undefined && isAdTrack(tracks[t]);
      };
      var changed = 0;
      for (var i = 0; i < states.length; i++) {
        var st = states[i];
        if (!st || typeof st !== "object" || isAdState(i)) continue;
        var ways = st.transitions;
        if (!ways || !ways.advance || !ways.skip_next) continue;
        var adv = num(ways.advance.state_index);
        var skip = num(ways.skip_next.state_index);
        if (adv === null || skip === null || !isAdState(adv) || isAdState(skip)) continue;
        ways.advance = ways.skip_next;
        changed++;
      }
      if (!changed) return text;
      log("advertisement item left out of the player's queue (" + changed + ")");
      return JSON.stringify(root);
    } catch (e) {
      return text;
    }
  };
  var replyWithoutAds = function (result) {
    return result.then(function (response) {
      if (!shortAds || !response || !response.ok) return response;
      return response.clone().text().then(function (text) {
        var changed = withoutAds(text);
        if (changed === text) return response;
        var headers = new Headers();
        response.headers.forEach(function (value, name) {
          var key = name.toLowerCase();
          if (key !== "content-length" && key !== "content-encoding") headers.append(name, value);
        });
        return new Response(changed, { status: response.status, statusText: response.statusText, headers: headers });
      }).catch(function () { return response; });
    });
  };
  try {
    var ownFetch = window.fetch;
    window.fetch = function (input, init) {
      var registration = false;
      var url = "";
      try {
        url = typeof input === "string" ? input : (input && input.url) || "";
        var method = (init && init.method) || (input && input.method) || "GET";
        if (init && String(method).toUpperCase() === "POST" && init.body) {
          registering = "";
          var changed = rename(url, init.body);
          registration = registering !== "";
          if (changed !== init.body) init = Object.assign({}, init, { body: changed });
        }
      } catch (e) {}
      var result = ownFetch.call(this, input, init);
      if (/\/track-playback\//.test(String(url))) result = replyWithoutAds(result);
      if (registration) {
        var id = registering;
        result.then(function (r) { if (r && r.ok) reportDevice(id); }).catch(function () {});
      }
      return result;
    };
  } catch (e) { log("fetch wrapper not installed: " + e); }

  // Spotishit: observe dealer WebSocket Connect commands without modifying them.
  try {
    var OwnSocket = window.WebSocket;
    var Watched = function (url, protocols) {
      var socket = protocols === undefined ? new OwnSocket(url) : new OwnSocket(url, protocols);
      if (/dealer/.test(String(url))) {
        socket.addEventListener("message", function (event) {
          var text = event.data;
          if (typeof text === "string" && (text.indexOf("hm://connect-state/v1/player/command") >= 0 ||
              text.indexOf("hm://track-playback/v1/command") >= 0)) {
            post({ t: "command", text: text });
          }
        });
      }
      return socket;
    };
    Watched.prototype = OwnSocket.prototype;
    ["CONNECTING", "OPEN", "CLOSING", "CLOSED"].forEach(function (k) { Watched[k] = OwnSocket[k]; });
    window.WebSocket = Watched;
  } catch (e) { log("socket observer not installed: " + e); }

  // Page player services: prefer direct registry capture (UI-less), fallback to React tree walk.
  var services = null;
  function findRegistry() {
    var root = document.getElementById("main") || document.body;
    if (!root) return null;
    var nodes = [root].concat(Array.prototype.slice.call(root.querySelectorAll("*"), 0, 400));
    for (var i = 0; i < nodes.length; i++) {
      var key = Object.keys(nodes[i]).find(function (k) { return k.indexOf("__reactContainer$") === 0; });
      if (!key) continue;
      var stack = [nodes[i][key]], steps = 0;
      while (stack.length && steps++ < 20000) {
        var fiber = stack.pop();
        var value = fiber && fiber.memoizedProps && fiber.memoizedProps.value;
        if (value && typeof value === "object" && typeof value.getRegistry === "function") return value.getRegistry();
        if (fiber && fiber.sibling) stack.push(fiber.sibling);
        if (fiber && fiber.child) stack.push(fiber.child);
      }
    }
    return null;
  }
  function resolve() {
    if (directPlayerReady()) {
      return {
        player: directService("PlayerAPI"),
        devices: directService("ConnectDevicesAPI"),
        sdk: directService("PlayerSDK")
      };
    }
    var registry = findRegistry();
    if (!registry || !registry._map) return null;
    var keys = {};
    registry._map.forEach(function (_, key) { if (key && key.description) keys[key.description] = key; });
    var get = function (name) { try { return keys[name] ? registry.resolve(keys[name]) : null; } catch (e) { return null; } };
    var player = get("PlayerAPI");
    if (!player || typeof player.getState !== "function") return null;
    return { player: player, devices: get("ConnectDevicesAPI"), sdk: get("PlayerSDK") };
  }
  function isAd(item) {
    return !!item && (item.type === "ad" || /^spotify:ad:/.test(item.uri || "") || item.provider === "ad" ||
      !!(item.metadata && (item.metadata.is_advertisement === "true" || item.metadata.is_advertisement === true)));
  }
  var started = Date.now();
  var localActive = null;
  function readActive() {
    if (!services || !services.devices || typeof services.devices.getDevices !== "function") return Promise.resolve();
    return Promise.resolve(services.devices.getDevices()).then(function (list) {
      var me = (list || []).find(function (d) { return d && d.isLocal; });
      if (!me) return;
      localActive = !!me.isActive;
      if (me.id) reportDevice(me.id);
    }).catch(function () {});
  }
  // Spotishit refresh: state is sent once the active device has been read
  // again, so a report never carries the reading from before a start or a
  // takeover. The stale reading made the host log "landed" while the
  // cluster's active device was still the phone. 400ms fallback.
  function refresh(force) {
    var sent = false;
    var send = function () { if (sent) return; sent = true; pushState(force); };
    readActive().then(send, send);
    setTimeout(send, 400);
  }
  // The player's controls act on the account's ACTIVE device. These
  // commands are for this page only, so they are left out while another
  // device is active (Spotishit here()): an unguarded pause/seek paused
  // or seeked the phone device and killed the Spotify presence/card.
  function here(name, run) {
    return readActive().then(function () {
      if (localActive === false) { log(name + " left out: another device is active"); return null; }
      return run();
    });
  }
  var lastJson = "";
  function pushState(force) {
    if (!services) return;
    var s = null;
    try { s = services.player.getState(); } catch (e) { return; }
    if (!s) return;
    var item = s.item || null;
    var ad = isAd(item);
    if (ad !== adNow) { adNow = ad; if (window.__wavrRefreshRates) window.__wavrRefreshRates(); }
    var state = {
      t: "state", uri: item ? item.uri : null, ad: ad,
      paused: !!s.isPaused, buffering: !!s.isBuffering,
      positionMs: Number(s.positionAsOfTimestamp) || 0,
      timestamp: Number(s.timestamp) || Date.now(),
      durationMs: Number(s.duration) || 0, active: localActive
    };
    var json = JSON.stringify([state.uri, state.ad, state.paused, state.buffering, state.positionMs, state.durationMs, state.active]);
    if (!force && json === lastJson) return;
    lastJson = json;
    post(state);
  }
  var commands = {
    pause: function () { return here("pause", function () { return services.player.pause(); }); },
    resume: function () { return here("resume", function () { return services.player.resume(); }); },
    seek: function (a) { return here("seek", function () { return services.player.seekTo(Number(a.positionMs) || 0); }); },
    lowQuality: function () {
      var harmony = services.sdk && services.sdk.harmony;
      var target = [harmony && harmony._streamer, harmony].find(function (t) { return t && typeof t.setMediaPlaybackQuality === "function"; });
      return target ? target.setMediaPlaybackQuality({ audio: "low" }) : null;
    },
    state: function () { refresh(true); return true; },
    adMode: function (a) { shortAds = !!a.on; if (window.__wavrRefreshRates) window.__wavrRefreshRates(); return true; },
    rate: function (a) {
      var r = Number(a.rate);
      if (isFinite(r) && r >= 0.5 && r <= 2) desiredRate = r;
      if (window.__wavrRefreshRates) window.__wavrRefreshRates();
      return true;
    }
  };
  window.__wavrPlayCount = {
    run: function (a) {
      if (!services || !a || !commands[a.cmd]) return false;
      try {
        Promise.resolve(commands[a.cmd](a))
          .catch(function (e) { log(a.cmd + " failed: " + (e && e.message || e)); })
          .then(function () {
            // Refresh the host's position anchor after a command that
            // moves it, instead of leaving the pre-command anchor for
            // the host to extrapolate from.
            if (a.cmd === "seek" || a.cmd === "resume" || a.cmd === "pause") {
              setTimeout(function () { refresh(true); }, 300);
            }
          });
      } catch (e) { log(a.cmd + " failed: " + e); }
      return true;
    }
  };
  function boot() {
    if (booted) return;
    if (!document.body) { setTimeout(boot, 250); return; }
    services = resolve();
    if (!services) {
      if (Date.now() - started < 90000) setTimeout(boot, 500);
      else post({ t: "error", m: "player services not found" });
      return;
    }
    booted = true;
    try {
      var events = services.player.getEvents && services.player.getEvents();
      if (events && typeof events.addListener === "function") events.addListener("update", function () { refresh(false); });
    } catch (e) {}
    post({ t: "ready" });
    refresh(true);
    // Forced heartbeat (Spotishit 2s): positionAsOfTimestamp is an anchor
    // that does not move while a track plays steadily, so dedupe would
    // swallow interval reports and the host would book ~1s of counted
    // time for a whole song. Each report carries a fresh active reading.
    setInterval(function () { refresh(true); }, 2000);
  }
  if (document.readyState === "loading") document.addEventListener("DOMContentLoaded", boot);
  else boot();
})();
