"""Apply Studio after the distribution's legacy UI generators, before Gradle."""
from pathlib import Path
import subprocess
import re
app = Path('app/src/main/java/com/music/wavr')
ui = app/'ui'
shared = Path('sharedUi/src/jvmSharedMain/kotlin/com/music/wavr/ui')

def original(path):
    return subprocess.check_output(['git','show','HEAD:'+str(path)],text=True)

def panel(src):
    return src.replace('\nimport ', '\nimport com.music.wavr.ui.studioPanel\nimport ',1)

def cut(src,start,end,replacement):
    i=src.index(start)
    return src[:i]+replacement+src[src.index(end,i):]

p=app/'MainActivity.kt'
s=cut(p.read_text(),'// wavr: solid backdrop','FrostedTopBar(', '')
s=s.replace('DetailScreen(\n                                page = page,','DetailScreen(\n                                page = page,\n                                onRetryPage = viewModel::retrySpotifyDetail,')
s=re.sub(r'Text\(\s*text = "wavr",\s*style = MaterialTheme.typography.headlineMedium,.*?\n                    \)', 'com.music.wavr.ui.DesktopBrand(Modifier.padding(vertical = 16.dp))',s,flags=re.S)
p.write_text(s)

p=ui/'MainViewModel.kt'
s=p.read_text().replace('    private fun openSpotifyPage(browseId: String, title: String, subtitle: String, thumbnailUrl: String?) {\n        _detailStack.value += DetailPage(','''    fun retrySpotifyDetail() {
        val page = _detailStack.value.lastOrNull() ?: return
        if (page.songs !is UiState.Error) return
        _detailStack.value = _detailStack.value.dropLast(1) + page.copy(songs = UiState.Loading)
        openSpotifyPage(page.browseId, page.title, page.subtitle.orEmpty(), page.thumbnailUrl, true)
    }

    private fun openSpotifyPage(browseId: String, title: String, subtitle: String, thumbnailUrl: String?, retry: Boolean = false) {
        if (!retry) _detailStack.value += DetailPage(''')
s=s.replace('if (limited == null) throw failure\n                            val waitMs = limited.retryAfterMs.coerceIn(500L, 8_000L) + 250L','''if (failure is kotlinx.coroutines.CancellationException) throw failure
                            if (limited == null && failure !is java.io.IOException) throw failure
                            if (limited != null && limited.retryAfterMs > 8000L) throw failure
                            val waitMs = (limited?.retryAfterMs ?: 750L).coerceIn(500L, 8000L) + 250L''')
s=s.replace('setSongs(UiState.Error("Spotify did not answer in time. Go back and tap again."))','''if (it is kotlinx.coroutines.CancellationException && it !is kotlinx.coroutines.TimeoutCancellationException) throw it
                val reason = when {
                    it is com.music.wavr.data.spotify.SpotifyRateLimitedException -> "Spotify is busy. Try again in a little while."
                    it is java.net.UnknownHostException -> "Check your internet connection."
                    it is java.net.SocketTimeoutException || it is kotlinx.coroutines.TimeoutCancellationException -> "Spotify took too long to respond."
                    it.message?.contains("401") == true -> "Reconnect Spotify in Account & integrations."
                    else -> "Couldn’t load this page from Spotify."
                }
                setSongs(UiState.Error(reason))''')
assert 'fun retrySpotifyDetail' in s
p.write_text(s)

# Keep the real play, shuffle, save, edit and download callbacks, without the
# generated duplicate rank carousel and transport controls.
p=ui/'screens/DetailScreen.kt'
s=original(p).replace('    page: DetailPage,\n    currentSong:', '    page: DetailPage,\n    onRetryPage: (() -> Unit)? = null,\n    currentSong:',1)
s=s.replace('is UiState.Error -> item { MessageState(state.message) }','''is UiState.Error -> item {
                    Column(Modifier.fillMaxWidth().padding(20.dp), horizontalAlignment = Alignment.CenterHorizontally) {
                        Text(state.message, color = palette.onBackground, textAlign = TextAlign.Center)
                        if (onRetryPage != null && page.browseId.startsWith("spotify")) {
                            androidx.compose.material3.Button(onClick = onRetryPage, modifier = Modifier.padding(top = 14.dp)) { Text("Try again") }
                        }
                    }
                }''')
s=s.replace('SLEEVE_FRACTION = 0.76f','SLEEVE_FRACTION = 0.81f').replace('ARTIST_SIDE_BUTTON = 42.dp','ARTIST_SIDE_BUTTON = 48.dp').replace('ARTIST_ACTION_GAP = 17.dp','ARTIST_ACTION_GAP = 13.dp')
s=s.replace('        } else {\n            CircleIconButton(WavrIcons.Shuffle','        }\n        run {\n            CircleIconButton(WavrIcons.Shuffle')
s=s.replace('if (audience != null) Text(', 'Text(').replace('audience, color = palette.onBackgroundVariant','audience.orEmpty(), color = palette.onBackgroundVariant')
p.write_text(s)

p=ui/'components/GlassNavBar.kt'
s=p.read_text().replace('val wavrChamp = Color(0xFFD6C39A)','val wavrChamp = MaterialTheme.colorScheme.primary')
i=s.index('Row(',s.index('val wavrChamp'))
i=s.rindex('Row(',i,s.index('val isPlus',i))
j=s.index('\n        }\n        return',i)
s=s[:i]+'''Row(Modifier.fillMaxWidth().liquidGlass(shape = wavrRound).padding(4.dp),
                verticalAlignment = Alignment.CenterVertically) {
                tabs.forEachIndexed { index, tab ->
                    val plus = tab.icon == com.music.wavr.ui.icons.WavrIcons.TabRadio
                    val selected = index == selectedIndex && !plus
                    val fill = androidx.compose.animation.animateColorAsState(
                        if (selected) wavrChamp.copy(alpha = .18f) else Color.Transparent,
                        label = "tabSelection"
                    )
                    val ink = if (selected) wavrChamp else MaterialTheme.colorScheme.onSurface
                    Column(Modifier.weight(1f).clip(wavrRound).background(fill.value)
                        .clickable {
                            if (selected) onActiveTabTap() else haptics.play(Haptic.Select)
                            currentOnTabSelected(index)
                        }.padding(vertical = 6.dp), horizontalAlignment = Alignment.CenterHorizontally) {
                        Icon(if (plus) androidx.compose.material.icons.Icons.Rounded.Add else tab.icon,
                            contentDescription = null, tint = ink, modifier = Modifier.size(22.dp))
                        Text(if (plus) "Create" else tab.label, color = ink, fontSize = 11.sp,
                            lineHeight = 15.sp, maxLines = 1, overflow = TextOverflow.Ellipsis)
                    }
                }
            }'''+s[j:]
s=cut(s,'    // Settled, brushable','\n    }\n}', '')
s=s.replace('ACCESSORY_ART_CORNER = 5.7.dp','ACCESSORY_ART_CORNER = 11.dp')
p.write_text(s)

p=shared/'screens/HomeScreen.kt'
s=p.read_text()
s=cut(s,'    val capWidth = logoHeight','            if (replayYear != null)', '''    Column(modifier.padding(horizontal = PAGE_GUTTER, vertical = 12.dp)) {
        Row(verticalAlignment = Alignment.CenterVertically) {
            com.music.wavr.ui.DesktopBrand(Modifier.weight(1f, fill = false))
''')
s=s.replace('RoundedCornerShape(12.dp)','RoundedCornerShape(18.dp)').replace('RoundedCornerShape(7.dp)','RoundedCornerShape(11.dp)')
p.write_text(s)

p=shared/'screens/LibraryScreen.kt'
s=panel(p.read_text()).replace('Column(Modifier.padding(top = 4.dp, bottom = 22.dp))','Column(Modifier.padding(horizontal = PAGE_GUTTER).padding(top = 8.dp, bottom = 22.dp).studioPanel().padding(vertical = 6.dp))')
s=s.replace('LINK_ICON_SIZE = 24.dp','LINK_ICON_SIZE = 22.dp').replace('min = 54.dp','min = 58.dp')
p.write_text(s)
p=shared/'components/SearchField.kt'
s=panel(p.read_text()).replace('.height(46.dp)', '.height(54.dp)').replace('.background(MaterialTheme.colorScheme.surfaceVariant, RoundedCornerShape(11.dp))','.studioPanel(27.dp)')
p.write_text(s)
p=ui/'screens/SettingsSheet.kt'
s=panel(p.read_text())
s=cut(s,'            .clip(GroupShape)\n','\n    ) {\n        content()', '            .studioPanel(),')
s=s.replace('text = header.uppercase(Locale.ROOT),\n            style = MaterialTheme.typography.labelSmall,','text = header,\n            style = MaterialTheme.typography.titleMedium,')
s=s.replace('.heightIn(min = 52.dp)', '.heightIn(min = 60.dp)').replace('modifier = Modifier.size(ICON_SIZE),','modifier = Modifier.size(34.dp).studioPanel(11.dp).padding(7.dp),')
p.write_text(s)
p=shared/'player/PlayerLyrics.kt'
s=p.read_text().replace('UNSUNG_ALPHA = 0.45f','UNSUNG_ALPHA = 0.55f').replace('GLOW_ALPHA = 0.62f','GLOW_ALPHA = 0.38f').replace('lineHeight = 41.sp','lineHeight = 44.sp').replace('lineHeight = 38.sp','lineHeight = 40.sp')
p.write_text(s)
p=shared/'player/NowPlayingScreen.kt'
s=p.read_text().replace('val corner = 8.dp * (1f - sleeveShown())','val corner = 21.dp * (1f - sleeveShown())').replace('ART_TITLE_GAP = 20.dp','ART_TITLE_GAP = 24.dp').replace('TileShape = RoundedCornerShape(8.dp)','TileShape = RoundedCornerShape(14.dp)')
p.write_text(s)
p=ui/'theme/Theme.kt'
s=p.read_text().replace('    MaterialTheme(\n        colorScheme = if (dotMatrix)','''    MaterialTheme(
        shapes = androidx.compose.material3.Shapes(
            small = androidx.compose.foundation.shape.RoundedCornerShape(12.dp),
            medium = androidx.compose.foundation.shape.RoundedCornerShape(18.dp),
            large = androidx.compose.foundation.shape.RoundedCornerShape(24.dp),
            extraLarge = androidx.compose.foundation.shape.RoundedCornerShape(30.dp),
        ),
        colorScheme = if (dotMatrix)''')
s=re.sub(r'val WavrIceBright = Color\(0x\w+\)', 'val WavrIceBright = Color(0xFFD7E1EC)',s)
s=re.sub(r'val WavrObsidian = Color\(0x\w+\)', 'val WavrObsidian = Color(0xFF09090B)',s)
p.write_text(s)
if 'import androidx.compose.ui.unit.dp' not in s:
    p.write_text(s.replace('import androidx.compose.ui.unit.sp', 'import androidx.compose.ui.unit.sp\nimport androidx.compose.ui.unit.dp'))

# Android adaptive icon and splash foreground
res=Path('app/src/main/res/drawable')
mark = """<vector xmlns:android="http://schemas.android.com/apk/res/android" xmlns:aapt="http://schemas.android.com/aapt"
 android:width="108dp" android:height="108dp" android:viewportWidth="108" android:viewportHeight="108">
 <group android:translateX="1" android:translateY="4">
 <path android:pathData="M86 28.9 L55.5 55.4 L49.5 44.5 L36.6 60.2 L30.4 48.6 L45.1 38 L20.1 44.6 L34.4 71.7 L47.9 56.9 L54.2 68.5 Z">
 <aapt:attr name="android:fillColor"><gradient android:startX="20" android:startY="30" android:endX="86" android:endY="72">
 <item android:offset="0" android:color="#FFFFFF"/><item android:offset="0.52" android:color="#D7E1EC"/><item android:offset="1" android:color="#98AEC4"/>
 </gradient></aapt:attr></path></group></vector>"""
(res/'ic_launcher_foreground.xml').write_text(mark)
(res/'ic_launcher_silver_foreground.xml').write_text(mark)
(res/'ic_wavr_wordmark.xml').write_text(mark)
