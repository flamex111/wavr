import sys,os
root=sys.argv[1] if len(sys.argv)>1 else "."
F=root+"/app/src/main/java/com/music/bitchord/playback/smart/AutomixModels.kt"
if not os.path.exists(F): print("no file"); sys.exit(0)
s=open(F).read()
sig="    private fun fetch(model: Model, progress: (Long) -> Unit) {"
u="        val url = RELEASE_URL + model.fileName\n"
c="Http.client.newCall(request).execute()"
print(sig in s, u in s, c in s)
if sig in s and u in s and c in s:
    s=s.replace(sig,'''    /** wavr's own copy first (same files, SHA-256 checked below), then upstream's release. */
    private fun fetch(model: Model, progress: (Long) -> Unit) {
        val urls = listOf(
            "https://raw.githubusercontent.com/flamex111/wavr/main/app/src/main/assets/" + model.fileName,
            RELEASE_URL + model.fileName,
        )
        var last: Exception? = null
        for (url in urls) {
            try {
                fetchFrom(model, url, progress)
                return
            } catch (e: Exception) {
                Log.w(TAG, "Automix model source failed: " + url, e)
                last = e
            }
        }
        throw last ?: IOException("No source for " + model.fileName)
    }

    private fun fetchFrom(model: Model, url: String, progress: (Long) -> Unit) {''',1)
    s=s.replace(u,"",1)
    s=s.replace(c,"Http.client.newBuilder().connectTimeout(30, java.util.concurrent.TimeUnit.SECONDS).readTimeout(90, java.util.concurrent.TimeUnit.SECONDS).build().newCall(request).execute()",1)
    open(F,"w").write(s); print("ui64 ok")
