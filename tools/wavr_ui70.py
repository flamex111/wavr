import sys, glob
root = sys.argv[1] if len(sys.argv) > 1 else "."
n = 0
for F in glob.glob(root + "/shared/src/**/kizzy/rpc/ExternalAssets.kt", recursive=True):
    s = open(F).read()
    a = "import io.ktor.client.request.setBody\n"
    b = "import io.ktor.client.request.setBody\nimport io.ktor.http.isSuccess\n"
    if "import io.ktor.http.isSuccess" not in s:
        if a not in s: print("import anchor missing", F)
        else: s = s.replace(a, b, 1); n += 1
    a = '''    return runCatching {
        val response = client.post(api) {
            header("Authorization", token)
            header("User-Agent", userAgent ?: "Discord-Android/314013;RNA")
            if (superPropertiesBase64 != null) header("X-Super-Properties", superPropertiesBase64)
            header("Content-Type", "application/json")
            setBody("{\\"urls\\":[\\"$imageUrl\\"]}")
        }
        val text = response.body<String>()
        val json = Json { ignoreUnknownKeys = true }
        val list = json.decodeFromString<List<ExternalAssetResponse>>(text)
        list.firstOrNull()?.externalAssetPath?.let { "mp:$it" }
    }.getOrNull()
}'''
    b = '''    suspend fun attempt(withSuperProperties: Boolean): String? = runCatching {
        val response = client.post(api) {
            header("Authorization", token)
            header("User-Agent", userAgent ?: "Discord-Android/314013;RNA")
            if (withSuperProperties && superPropertiesBase64 != null) header("X-Super-Properties", superPropertiesBase64)
            header("Content-Type", "application/json")
            setBody("{\\"urls\\":[\\"$imageUrl\\"]}")
        }
        if (!response.status.isSuccess()) {
            // Logged so a stale client fingerprint (Discord answering 401) is
            // visible in logcat instead of silently dropping the cover art.
            println("wavr discord external-assets failed: ${response.status} superProperties=$withSuperProperties")
            return@runCatching null
        }
        val text = response.body<String>()
        val json = Json { ignoreUnknownKeys = true }
        val list = json.decodeFromString<List<ExternalAssetResponse>>(text)
        list.firstOrNull()?.externalAssetPath?.let { "mp:$it" }
    }.getOrNull()

    // A stale super-properties fingerprint makes Discord 401 this endpoint;
    // retrying once without that header recovers the cover art in that case.
    return attempt(withSuperProperties = true) ?: attempt(withSuperProperties = false)
}'''
    if a not in s:
        if "suspend fun attempt(withSuperProperties" in s: print("externalassets already patched", F)
        else: print("body anchor missing", F)
    else:
        s = s.replace(a, b, 1); n += 1
    open(F, "w").write(s); print("ui70 done", F)
print("edits", n)
