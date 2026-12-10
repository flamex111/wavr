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
    # The version-name guard matters: a build whose VERSION_CODE does not
    # carry its run number (the workflow sed that stamped it anchored on a
    # literal the branch had moved past) would otherwise be offered the
    # very release it was built from, forever. Same name = already on it.
    s=s.replace(c,"if ((buildOf(release) ?: 0) > BuildConfig.VERSION_CODE && latest != BuildConfig.VERSION_NAME) {",1)
    e="""            } else if (manual) {
                _status.value = CheckStatus.UpToDate(BuildConfig.VERSION_NAME)
            }"""
    print("else anchor",e in s)
    s=s.replace(e,"""            } else {
                // Nothing newer: drop any update an earlier check in this
                // process surfaced, so a stale offer cannot outlive the
                // install that satisfied it.
                _available.value = null
                if (manual) _status.value = CheckStatus.UpToDate(BuildConfig.VERSION_NAME)
            }""",1)
    n='val notes = release["body"]?.jsonPrimitive?.contentOrNull'
    print("notes anchor",n in s)
    s=s.replace(n,n+'?.replace(Regex("<!--\\\\s*wavr-build:[^>]*-->"), "")?.trim()',1)
    open(F,"w").write(s); print("patched")
