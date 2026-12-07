import re,sys
root=sys.argv[1] if len(sys.argv)>1 else "."
A=root+"/app/src/main/java/com/music/bitchord/"
F=A+"data/AppUpdateChecker.kt"
s=open(F).read()
if "Waiting for a network connection" in s:
    print("progress already")
else:
    a="data class Downloading(val fraction: Float) : DownloadState"
    print("state",a in s)
    s=s.replace(a,"data class Downloading(val fraction: Float, val note: String? = null) : DownloadState",1)
    DM="android.app.DownloadManager"
    pat=re.compile(r"                \} else if \(total > 0\) \{\n\s*_download\.value = DownloadState\.Downloading\(\(got\.toFloat\(\) / total\)\.coerceIn\(0f, 1f\)\)\n                \}\n")
    new='''                } else {
                    val why = c.getInt(c.getColumnIndexOrThrow(%(D)s.COLUMN_REASON))
                    val size = if (total > 0) total else (info.apkSize ?: 0L)
                    val frac = if (size > 0) (got.toFloat() / size).coerceIn(0f, 1f) else 0f
                    val mb = { b: Long -> "%%.1f".format(java.util.Locale.ROOT, b / 1048576.0) }
                    val note = when (status) {
                        %(D)s.STATUS_PENDING -> "Waiting to start..."
                        %(D)s.STATUS_PAUSED -> when (why) {
                            %(D)s.PAUSED_WAITING_TO_RETRY -> "Paused, waiting to retry"
                            %(D)s.PAUSED_WAITING_FOR_NETWORK -> "Waiting for a network connection"
                            %(D)s.PAUSED_QUEUED_FOR_WIFI -> "Waiting for Wi-Fi"
                            else -> "Paused"
                        }
                        else -> if (size > 0) "${mb(got)} of ${mb(size)} MB (${(frac * 100).toInt()}%%)" else "${mb(got)} MB"
                    }
                    _download.value = DownloadState.Downloading(frac, note)
                }
''' % {"D":DM}
    m=pat.search(s); print("poll",bool(m))
    if m: s=s[:m.start()]+new+s[m.end():]
    f='error("Download failed (code $reason). Tap Try Again.")'
    print("fail",f in s)
    s=s.replace(f,'''val text = when {
                        reason == 1006 -> "Not enough storage space"
                        reason == 1007 -> "No storage found"
                        reason == 1004 || reason == 1005 || reason in 400..599 -> "The download server answered with an error ($reason)"
                        reason == 1008 -> "The download could not resume"
                        else -> "Download failed (code $reason)"
                    }
                    error("$text. Tap Try Again, or use Open releases page.")''',1)
    open(F,"w").write(s); print("checker patched")
D=A+"ui/components/UpdateAvailableDialog.kt"
d=open(D).read()
if "Download in browser" in d:
    print("dialog already")
else:
    anchor="                if (state is AppUpdateChecker.DownloadState.Failed) {\n                    Text(\n                        text = (state as"
    print("note anchor",anchor in d)
    note='''                downloading?.note?.let { n ->
                    Text(
                        text = n,
                        modifier = Modifier.padding(top = 6.dp),
                        style = MaterialTheme.typography.bodySmall.copy(fontSize = 11.sp),
                        color = MaterialTheme.colorScheme.onSurface.copy(alpha = 0.7f),
                        textAlign = TextAlign.Center,
                    )
                }
'''
    d=d.replace(anchor,note+anchor,1)
    c="                    AlertAction(label = stringResource(R.string.cancel), emphasised = false, onClick = onCancelDownload)\n"
    print("cancel anchor",c in d)
    d=d.replace(c,'''                    val wavrUri = androidx.compose.ui.platform.LocalUriHandler.current
                    AlertAction(
                        label = "Download in browser",
                        emphasised = true,
                        onClick = {
                            AppUpdateChecker.available.value?.apkUrl?.let { u -> runCatching { wavrUri.openUri(u) } }
                        },
                    )
                    AlertRule()
'''+c,1)
    open(D,"w").write(d); print("dialog patched")
