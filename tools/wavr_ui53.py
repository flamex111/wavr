import re,sys
root=sys.argv[1] if len(sys.argv)>1 else "."
F=root+"/app/src/main/java/com/music/bitchord/data/AppUpdateChecker.kt"
s=open(F).read()
if "wavr-build" in s:
    print("build-number checker already")
else:
    pat=re.compile(r"            val release = releases\.reduce \{ a, b ->.*?\n            \}\n",re.S)
    new='''            // wavr: releases carry "wavr-build: <versionCode>" in their notes.
            // The newest build number wins, so the public version name can be
            // reset or renamed without breaking updates.
            val buildRe = Regex("wavr-build:\\\\s*(\\\\d+)")
            fun buildOf(r: JsonObject): Int? = buildRe
                .find(r["body"]?.jsonPrimitive?.contentOrNull.orEmpty())
                ?.groupValues?.get(1)?.toIntOrNull()
            val release = releases.filter { buildOf(it) != null }
                .maxByOrNull { buildOf(it) ?: 0 }
            if (release == null) {
                if (manual) _status.value = CheckStatus.UpToDate(BuildConfig.VERSION_NAME)
                return@runCatching
            }
'''
    m=pat.search(s); print("reduce found",bool(m))
    if m: s=s[:m.start()]+new+s[m.end():]
    c="if (isNewer(latest, BuildConfig.VERSION_NAME)) {"
    print("cond found",c in s)
    s=s.replace(c,"if ((buildOf(release) ?: 0) > BuildConfig.VERSION_CODE) {",1)
    n='val notes = release["body"]?.jsonPrimitive?.contentOrNull'
    print("notes anchor",n in s)
    s=s.replace(n,n+'?.replace(Regex("<!--\\\\s*wavr-build:[^>]*-->"), "")?.trim()',1)
    open(F,"w").write(s); print("patched")
