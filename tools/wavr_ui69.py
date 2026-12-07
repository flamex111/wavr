import sys, glob
root = sys.argv[1] if len(sys.argv) > 1 else "."
n = 0

# ---- 1) app/build.gradle.kts: our relay is the shipped default, the old
#         host becomes an overridable fallback constant.
F = root + "/app/build.gradle.kts"
s = open(F).read()
a = '''        ?: "https://bitchord-listen-together.onrender.com"
    ).trim().trimEnd('/')'''
b = '''        ?: "https://wavr-party.onrender.com"
    ).trim().trimEnd('/')

// The previous Listen Together host, kept only as the health-checked fallback
// when our own relay is down (free tier sleeps, outages). Overridable per build.
val listenTogetherFallbackServer: String = (
    localProps.getProperty("LISTEN_TOGETHER_FALLBACK_SERVER")
        ?: System.getenv("LISTEN_TOGETHER_FALLBACK_SERVER")
        ?: "https://bitchord-listen-together.onrender.com"
    ).trim().trimEnd('/')'''
if a not in s: print("gradle anchor missing", F)
else: s = s.replace(a, b, 1); n += 1
a2 = '''        buildConfigField(
            "String",
            "LISTEN_TOGETHER_SERVER",
            "\\"${listenTogetherServer.replace("\\\\", "\\\\\\\\").replace("\\"", "\\\\\\"")}\\"",
        )'''
b2 = a2 + '''
        buildConfigField(
            "String",
            "LISTEN_TOGETHER_FALLBACK_SERVER",
            "\\"${listenTogetherFallbackServer.replace("\\\\", "\\\\\\\\").replace("\\"", "\\\\\\"")}\\"",
        )'''
if a2 not in s: print("gradle field anchor missing", F)
else: s = s.replace(a2, b2, 1); n += 1
open(F, "w").write(s); print("ui69 gradle done")

# ---- 2) ListenTogether.kt: probe the legacy server when the default is down.
for F in glob.glob(root + "/app/src/main/java/com/music/bitchord/data/listentogether/ListenTogether.kt"):
    s = open(F).read()
    a = '''    private val _customServer = MutableStateFlow("")'''
    b = '''    /**
     * The legacy party server, probed only when the default relay is down, so
     * parties keep working while our relay sleeps or is out.
     */
    val legacyFallbackServer: String = when (val res = parseAndNormalizeServerUrl(BuildConfig.LISTEN_TOGETHER_FALLBACK_SERVER)) {
        is ServerUrlValidationResult.Valid -> res.normalizedUrl
        is ServerUrlValidationResult.Invalid -> ""
    }

    private val _customServer = MutableStateFlow("")'''
    if a not in s: print("lt anchor1 missing", F)
    elif "legacyFallbackServer" in s: print("lt already patched", F)
    else: s = s.replace(a, b, 1); n += 1

    a = '''    suspend fun resolveServerConnection(
        customServer: String,
        defaultServer: String,
        probeCustom: suspend () -> ProbeResult,
        probeDefault: suspend () -> ProbeResult,
    ): Pair<String, ServerConnectionState> {'''
    b = '''    suspend fun resolveServerConnection(
        customServer: String,
        defaultServer: String,
        legacyServer: String,
        probeCustom: suspend () -> ProbeResult,
        probeDefault: suspend () -> ProbeResult,
        probeLegacy: suspend () -> ProbeResult,
    ): Pair<String, ServerConnectionState> {'''
    if a not in s: print("lt anchor2 missing", F)
    else: s = s.replace(a, b, 1); n += 1

    a = '''        return if (hasCustom) {
            val customProbe = probeCustom()
            if (customProbe.isOnline) {
                normCustom to ServerConnectionState.CustomOnline(customProbe.latencyMs)
            } else {
                val defaultProbe = probeDefault()
                if (defaultProbe.isOnline) {
                    // Invariant: CustomFallback latency is strictly the default server's latency
                    defaultServer to ServerConnectionState.CustomFallback(defaultProbe.latencyMs)
                } else {
                    defaultServer to ServerConnectionState.Offline
                }
            }
        } else {
            val defaultProbe = probeDefault()
            if (defaultProbe.isOnline) {
                defaultServer to ServerConnectionState.DefaultOnline(defaultProbe.latencyMs)
            } else {
                defaultServer to ServerConnectionState.Offline
            }
        }
    }'''
    b = '''        if (hasCustom) {
            val customProbe = probeCustom()
            if (customProbe.isOnline) {
                return normCustom to ServerConnectionState.CustomOnline(customProbe.latencyMs)
            }
            val defaultProbe = probeDefault()
            if (defaultProbe.isOnline) {
                // Invariant: CustomFallback latency is strictly the default server's latency
                return defaultServer to ServerConnectionState.CustomFallback(defaultProbe.latencyMs)
            }
        } else {
            val defaultProbe = probeDefault()
            if (defaultProbe.isOnline) {
                return defaultServer to ServerConnectionState.DefaultOnline(defaultProbe.latencyMs)
            }
        }
        // Default (and custom, when set) are down: try the legacy server once.
        if (legacyServer.isNotBlank() && legacyServer != defaultServer) {
            val legacyProbe = probeLegacy()
            if (legacyProbe.isOnline) {
                return legacyServer to ServerConnectionState.CustomFallback(legacyProbe.latencyMs)
            }
        }
        return defaultServer to ServerConnectionState.Offline
    }'''
    if a not in s: print("lt anchor3 missing", F)
    else: s = s.replace(a, b, 1); n += 1

    a = '''        val (effectiveServer, state) = resolveServerConnection(
            customServer = custom,
            defaultServer = defaultServer,
            probeCustom = { probeHealthWithLatency(custom, CUSTOM_SERVER_TIMEOUT_MS) },
            probeDefault = { probeHealthWithLatency(defaultServer, DEFAULT_SERVER_TIMEOUT_MS) },
        )'''
    b = '''        val (effectiveServer, state) = resolveServerConnection(
            customServer = custom,
            defaultServer = defaultServer,
            legacyServer = legacyFallbackServer,
            probeCustom = { probeHealthWithLatency(custom, CUSTOM_SERVER_TIMEOUT_MS) },
            probeDefault = { probeHealthWithLatency(defaultServer, DEFAULT_SERVER_TIMEOUT_MS) },
            probeLegacy = { probeHealthWithLatency(legacyFallbackServer, DEFAULT_SERVER_TIMEOUT_MS) },
        )'''
    if a not in s: print("lt anchor4 missing", F)
    else: s = s.replace(a, b, 1); n += 1

    a = '''        } else {
            if (probeDefault()) {
                HealthResolution(resolvedServer = defaultServer, health = Health.ONLINE, isFallback = false)
            } else {
                HealthResolution(resolvedServer = defaultServer, health = Health.OFFLINE, isFallback = false)
            }
        }
    }'''
    b = '''        } else {
            if (probeDefault()) {
                HealthResolution(resolvedServer = defaultServer, health = Health.ONLINE, isFallback = false)
            } else if (legacyFallbackServer.isNotBlank() && legacyFallbackServer != defaultServer &&
                probeHealthWithLatency(legacyFallbackServer, DEFAULT_SERVER_TIMEOUT_MS).isOnline
            ) {
                HealthResolution(resolvedServer = legacyFallbackServer, health = Health.ONLINE, isFallback = true)
            } else {
                HealthResolution(resolvedServer = defaultServer, health = Health.OFFLINE, isFallback = false)
            }
        }
    }'''
    if a not in s: print("lt anchor5 missing", F)
    else: s = s.replace(a, b, 1); n += 1
    open(F, "w").write(s); print("ui69 listentogether done", F)

# ---- 3) JamInviteLink.kt: invites point at our site; legacy domain still parses.
for F in glob.glob(root + "/app/src/main/java/com/music/bitchord/data/listentogether/JamInviteLink.kt"):
    s = open(F).read()
    a = '''    const val ORIGIN = "https://bitchord.kushagrasingh.in"'''
    b = '''    const val ORIGIN = "https://flamex111.github.io/wavr"'''
    if a not in s: print("jam anchor1 missing", F)
    else: s = s.replace(a, b, 1); n += 1

    a = '''    private const val HOST = "bitchord.kushagrasingh.in"'''
    b = '''    private const val HOST = "flamex111.github.io"
    private const val LEGACY_HOST = "bitchord.kushagrasingh.in"'''
    if a not in s: print("jam anchor2 missing", F)
    else: s = s.replace(a, b, 1); n += 1

    a = '''        // 2. Official web domain: https://bitchord.kushagrasingh.in/invite/<CODE>
        if (scheme == "https" && host == HOST) {
            val match = INVITE_PATH.matchEntire(uri.path.orEmpty()) ?: return null
            val code = match.groupValues[1].uppercase()
            return ParsedJamInvite(code = code, serverUrl = server)
        }

        return null'''
    b = '''        // 2. wavr site: https://flamex111.github.io/wavr/invite/<CODE>
        //    or https://flamex111.github.io/wavr/invite/?code=<CODE> (what url() builds:
        //    Pages serves one static file, so the code rides the query).
        if (scheme == "https" && host == HOST) {
            WAVR_INVITE_PATH.matchEntire(uri.path.orEmpty())?.let { match ->
                return ParsedJamInvite(code = match.groupValues[1].uppercase(), serverUrl = server)
            }
            if (uri.path.orEmpty().trimEnd('/').equals("/wavr/invite", ignoreCase = true)) {
                val code = cleanCode(extractQueryParam(query, "code") ?: return null) ?: return null
                return ParsedJamInvite(code = code, serverUrl = server)
            }
            return null
        }

        // 3. Legacy BitChord domain invites keep working.
        if (scheme == "https" && host == LEGACY_HOST) {
            val match = INVITE_PATH.matchEntire(uri.path.orEmpty()) ?: return null
            val code = match.groupValues[1].uppercase()
            return ParsedJamInvite(code = code, serverUrl = server)
        }

        return null'''
    if a not in s: print("jam anchor3 missing", F)
    else: s = s.replace(a, b, 1); n += 1

    a = '''        return if (!base.isNullOrBlank() && !base.equals(ORIGIN, ignoreCase = true)) {
            "$base/invite/${code.uppercase()}"
        } else {
            "$ORIGIN/invite/${code.uppercase()}"
        }'''
    b = '''        return if (!base.isNullOrBlank() && !base.equals(ORIGIN, ignoreCase = true)) {
            "$base/invite/${code.uppercase()}"
        } else {
            "$ORIGIN/invite/?code=${code.uppercase()}"
        }'''
    if a not in s: print("jam anchor4 missing", F)
    else: s = s.replace(a, b, 1); n += 1

    a = '''    private val INVITE_PATH = Regex("""/invite/([A-Za-z0-9]{${ListenTogether.CODE_LENGTH}})""")'''
    b = '''    private val INVITE_PATH = Regex("""/invite/([A-Za-z0-9]{${ListenTogether.CODE_LENGTH}})""")
    private val WAVR_INVITE_PATH = Regex("""/wavr/invite/([A-Za-z0-9]{${ListenTogether.CODE_LENGTH}})""")'''
    if a not in s: print("jam anchor5 missing", F)
    else: s = s.replace(a, b, 1); n += 1
    open(F, "w").write(s); print("ui69 jaminvite done", F)

# ---- 4) AndroidManifest.xml: our site opens party invites too.
F = root + "/app/src/main/AndroidManifest.xml"
s = open(F).read()
a = '''                    android:host="bitchord.kushagrasingh.in"
                    android:pathPattern="/invite/......" />
            </intent-filter>'''
b = '''                    android:host="bitchord.kushagrasingh.in"
                    android:pathPattern="/invite/......" />
            </intent-filter>

            <!-- wavr's own invite page on GitHub Pages. -->
            <intent-filter android:autoVerify="true">
                <action android:name="android.intent.action.VIEW" />
                <category android:name="android.intent.category.DEFAULT" />
                <category android:name="android.intent.category.BROWSABLE" />
                <data
                    android:scheme="https"
                    android:host="flamex111.github.io"
                    android:pathPrefix="/wavr/invite" />
            </intent-filter>'''
if a not in s: print("manifest anchor missing", F)
elif "flamex111.github.io" in s: print("manifest already patched", F)
else: s = s.replace(a, b, 1); n += 1
open(F, "w").write(s); print("ui69 manifest done")

print("edits", n)
