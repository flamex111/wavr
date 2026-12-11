import re,sys
root=sys.argv[1] if len(sys.argv)>1 else "."
A=root+"/app/src/main/java/com/music/bitchord/"
# ---- checker
U=A+"data/AppUpdateChecker.kt"
s=open(U).read()
if "fun checkNow" in s:
    print("checker already")
else:
    m=re.search(r"    suspend fun check\(\) = withContext\(Dispatchers\.IO\) \{.*?\n    \}\n(?=\n    /\*\*\n     \* Wipes)",s,re.S)
    print("check fn found",bool(m))
    new='''    /** Where a manual "Check for updates" stands, for the Settings row. */
    sealed interface CheckStatus {
        data object Idle : CheckStatus
        data object Checking : CheckStatus
        data class UpToDate(val version: String) : CheckStatus
        data class Found(val version: String) : CheckStatus
        data class Failed(val message: String) : CheckStatus
    }

    private val _status = MutableStateFlow<CheckStatus>(CheckStatus.Idle)
    val status = _status.asStateFlow()

    /** Bumped when a manual check finds an update, so the main screen reopens the update sheet. */
    private val _showRequests = MutableStateFlow(0)
    val showRequests = _showRequests.asStateFlow()

    private const val RELEASES_URL =
        "https://api.github.com/repos/flamex111/wavr/releases?per_page=20"

    suspend fun check() {
        checkNow(manual = false)
    }

    /**
     * Reads the release list rather than "latest": the Windows installers live
     * in their own release, and whichever release was published last would
     * otherwise win. The newest release that carries this app's APK is used.
     */
    suspend fun checkNow(manual: Boolean) = withContext(Dispatchers.IO) {
        if (manual) _status.value = CheckStatus.Checking
        runCatching {
            val request = Request.Builder().url(RELEASES_URL).build()
            val body = Http.client.newCall(request).execute().use { response ->
                if (!response.isSuccessful) error("GitHub answered ${response.code}")
                response.body?.string() ?: error("Empty answer from GitHub")
            }
            val abis = Build.SUPPORTED_ABIS.toList()
            val releases = (json.parseToJsonElement(body) as JsonArray)
                .mapNotNull { it as? JsonObject }
                .filter { r ->
                    r["draft"]?.jsonPrimitive?.contentOrNull != "true" &&
                        r["prerelease"]?.jsonPrimitive?.contentOrNull != "true" &&
                        r["tag_name"]?.jsonPrimitive?.contentOrNull != null &&
                        selectUpdateApk(r, abis, BuildConfig.UPDATE_APK_PREFIX) != null
                }
            if (releases.isEmpty()) error("No release with an Android APK found")
            val release = releases.reduce { a, b ->
                val ta = a["tag_name"]!!.jsonPrimitive.content.removePrefix("v")
                val tb = b["tag_name"]!!.jsonPrimitive.content.removePrefix("v")
                if (isNewer(tb, ta)) b else a
            }
            val tag = release["tag_name"]!!.jsonPrimitive.content
            val url = release["html_url"]?.jsonPrimitive?.contentOrNull ?: "https://github.com/flamex111/wavr/releases"
            val asset = selectUpdateApk(release, abis, BuildConfig.UPDATE_APK_PREFIX)
            val notes = release["body"]?.jsonPrimitive?.contentOrNull
            val latest = tag.removePrefix("v")
            if (isNewer(latest, BuildConfig.VERSION_NAME)) {
                _available.value = UpdateInfo(
                    version = latest,
                    releaseUrl = url,
                    apkUrl = asset?.url,
                    apkSha256 = asset?.sha256,
                    apkSize = asset?.size,
                    notes = notes,
                )
                _status.value = CheckStatus.Found(latest)
                if (manual) _showRequests.value = _showRequests.value + 1
            } else if (manual) {
                _status.value = CheckStatus.UpToDate(BuildConfig.VERSION_NAME)
            }
        }.onFailure { e ->
            if (manual) _status.value = CheckStatus.Failed(e.message ?: "Could not check")
        }
        Unit
    }
'''
    if m:
        s=s[:m.start()]+new+s[m.end():]
        if "import kotlinx.serialization.json.JsonArray" not in s:
            s=s.replace("import kotlinx.serialization.json.JsonObject","import kotlinx.serialization.json.JsonArray\nimport kotlinx.serialization.json.JsonObject",1)
        open(U,"w").write(s); print("checker patched")
# ---- settings row
S=A+"ui/screens/SettingsSheet.kt"
t=open(S).read()
if "wavrCheckUpdates" in t:
    print("row already")
else:
    a="            SearchableSettingsGroup(search) {\n                val accountTitle = "
    print("row anchor",a in t)
    row='''            SearchableSettingsGroup(search) {
                // wavrCheckUpdates
                row("Check for updates", "update", "version", "download", "new") {
                    val updStatus by com.music.bitchord.data.AppUpdateChecker.status.collectAsStateWithLifecycle()
                    SettingsRow(
                        icon = SfIcons.Download,
                        title = "Check for updates",
                        subtitle = when (val st = updStatus) {
                            is com.music.bitchord.data.AppUpdateChecker.CheckStatus.Checking -> "Checking..."
                            is com.music.bitchord.data.AppUpdateChecker.CheckStatus.UpToDate -> "You are on the latest version (${st.version})"
                            is com.music.bitchord.data.AppUpdateChecker.CheckStatus.Found -> "Version ${st.version} is available"
                            is com.music.bitchord.data.AppUpdateChecker.CheckStatus.Failed -> "Could not check: ${st.message}"
                            else -> "Installed: $version"
                        },
                        onClick = { scrobbleScope.launch { com.music.bitchord.data.AppUpdateChecker.checkNow(true) } },
                    )
                }
                val accountTitle = '''
    t=t.replace(a,row,1)
    open(S,"w").write(t); print("row patched")
# ---- main activity: reopen the sheet after a manual check finds an update
M=A+"MainActivity.kt"
k=open(M).read()
if "updateShowRequests" in k:
    print("main already")
else:
    b="    val updateNotice = updateAvailable\n"
    print("main anchor",b in k)
    k=k.replace(b,b+'''    val updateShowRequests by AppUpdateChecker.showRequests.collectAsStateWithLifecycle()
    LaunchedEffect(updateShowRequests) {
        if (updateShowRequests > 0 && updateAvailable != null) showUpdateDialog = true
    }
''',1)
    open(M,"w").write(k); print("main patched")
import subprocess
subprocess.check_call(["python3", root+"/tools/wavr_ui51.py", root])
subprocess.check_call(["python3", root+"/tools/wavr_ui52.py", root])
subprocess.check_call(["python3", root+"/tools/wavr_ui53.py", root])
subprocess.check_call(["python3", root+"/tools/wavr_ui54.py", root])
subprocess.check_call(["python3", root+"/tools/wavr_ui55.py", root])
subprocess.check_call(["python3", root+"/tools/wavr_ui56.py", root])
subprocess.check_call(["python3", root+"/tools/wavr_ui57.py", root])
subprocess.check_call(["python3", root+"/tools/wavr_ui58.py", root])
subprocess.check_call(["python3", root+"/tools/wavr_ui59.py", root])
subprocess.check_call(["python3", root+"/tools/wavr_ui60.py", root])
subprocess.check_call(["python3", root+"/tools/wavr_ui61.py", root])
subprocess.check_call(["python3", root+"/tools/wavr_ui62.py", root])
subprocess.check_call(["python3", root+"/tools/wavr_ui63.py", root])
subprocess.check_call(["python3", root+"/tools/wavr_ui64.py", root])
subprocess.check_call(["python3", root+"/tools/wavr_ui65.py", root])
subprocess.check_call(["python3", root+"/tools/wavr_ui66.py", root])
subprocess.check_call(["python3", root+"/tools/wavr_ui67.py", root])
subprocess.check_call(["python3", root+"/tools/wavr_ui68.py", root])
subprocess.check_call(["python3", root+"/tools/wavr_ui69.py", root])
subprocess.check_call(["python3", root+"/tools/wavr_ui70.py", root])
subprocess.check_call(["python3", root+"/tools/wavr_ui71.py", root])
subprocess.check_call(["python3", root+"/tools/wavr_ui72.py", root])
subprocess.check_call(["python3", root+"/tools/wavr_ui73.py", root])
subprocess.check_call(["python3", root+"/tools/wavr_ui97.py", root])
subprocess.check_call(["python3", root+"/tools/wavr_ui98.py", root])
subprocess.check_call(["python3", root+"/tools/wavr_ui99.py", root])
subprocess.check_call(["python3", root+"/tools/wavr_ui100.py", root])
