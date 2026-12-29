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

p=shared/'screens/HomeScreen.kt'
s=p.read_text().replace('HomeTitle(title, replayYear,', 'HomeTitle(listenerName.orEmpty(), replayYear,')
s=s.replace('''        if (rememberDotMatrixTheme()) {
            DotHeading("Music",''','''        if (title.isNotBlank()) {
            val hour = java.time.LocalTime.now().hour
            val greeting = when (hour) {
                in 5..11 -> "Good morning"
                in 12..17 -> "Good afternoon"
                else -> "Good evening"
            }
            Text("$greeting, ${title.trim().substringBefore(' ')}", style = MaterialTheme.typography.headlineSmall,
                color = MaterialTheme.colorScheme.onBackground, maxLines = 1, overflow = TextOverflow.Ellipsis,
                modifier = Modifier.padding(top = 12.dp))
        }
        if (rememberDotMatrixTheme()) {
            DotHeading("Music",''')
s=s.replace('private val HOME_TITLE_LIFT = 20.dp','private val HOME_TITLE_LIFT = 0.dp')
s=s.replace('.background(MaterialTheme.colorScheme.background),\n            // The heading', '''.background(Brush.verticalGradient(listOf(MaterialTheme.colorScheme.primary.copy(alpha = .11f),
                    Color.Transparent), endY = with(LocalDensity.current) { 360.dp.toPx() })),
            // The heading''')
p.write_text(s)
p=ui/'components/GlassNavBar.kt'
s=p.read_text().replace('ACCESSORY_ART_SIZE = 30.4.dp','ACCESSORY_ART_SIZE = 36.dp').replace('ACCESSORY_TITLE_SIZE = 13.sp','ACCESSORY_TITLE_SIZE = 14.sp')
p.write_text(s)
p=ui/'screens/SettingsSheet.kt'
s=p.read_text().replace('internal val ICON_SIZE = 22.dp','internal val ICON_SIZE = 34.dp')
s=s.replace('''internal fun SettingsPageTitle(text: String) {
    Text(''','''internal fun SettingsPageTitle(text: String) {
    Text(''').replace('''style = MaterialTheme.typography.displayLarge,
        color = MaterialTheme.colorScheme.onBackground,
        modifier = Modifier.padding(start = 20.dp''','''style = MaterialTheme.typography.headlineLarge,
        color = MaterialTheme.colorScheme.onBackground,
        modifier = Modifier.padding(start = 20.dp''')
p.write_text(s)
# Avoid using a collaborator's name, stats or verified flag in an artist header.
p=Path('shared/src/jvmSharedMain/kotlin/com/music/wavr/data/spotify/SpotifyCatalog.kt')
s=p.read_text().replace('val monthlyListeners: Long? = null,','''val related: List<SpotifyArtist> = emptyList(),
    val verifiedProfile: Boolean = false,
    val monthlyListeners: Long? = null,''',1)
s=s.replace('monthlyListeners = artist?.obj("stats")','''verifiedProfile = artist?.obj("profile")?.bool("verified") == true,
                    related = collect(artist?.obj("relatedContent")?.obj("relatedArtists") ?: artist?.obj("relatedArtists"))
                        .artists.values.filter { it.id != artistId }.take(12),
                    monthlyListeners = artist?.obj("stats")''',1)
p.write_text(s)
p=ui/'MainViewModel.kt'
s=p.read_text().replace('playlistShelf("Featuring $title", page.featuring),','''playlistShelf("Featuring $title", page.featuring),
                            page.related.takeIf { it.isNotEmpty() }?.let { artists ->
                                HomeShelf("Similar artists", artists.map { related ->
                                    ShelfItem(related.name, "Artist", related.imageUrl, null, SPOTIFY_ARTIST_PREFIX + related.id)
                                })
                            },''')
s=s.replace('monthlyListenerCount = audience,','monthlyListenerCount = if (page.verifiedProfile) listOfNotNull("Verified artist", audience).joinToString(" · ") else audience,',1)
p.write_text(s)
p=app/'MainActivity.kt'
s=p.read_text()
i=s.index('onSectionItemClick = { item ->')
s=s[:i]+s[i:].replace('type = BrowseType.ALBUM,','''type = when {
                                                    id.startsWith("UC") || id.startsWith("spotify:artist:") -> BrowseType.ARTIST
                                                    id.startsWith("spotify:playlist:") -> BrowseType.PLAYLIST
                                                    else -> BrowseType.ALBUM
                                                },''',1)
p.write_text(s)
p=ui/'screens/DetailScreen.kt'
s=p.read_text().replace('SLEEVE_SHAPE = RoundedCornerShape(12.dp)','SLEEVE_SHAPE = RoundedCornerShape(22.dp)')
s=s.replace('0.54f to Color.Transparent','0.59f to Color.Transparent')
p.write_text(s)
for p in res.parent.glob('layout/widget_media*.xml'):
    s=p.read_text().replace('@drawable/wavr_widget_logo','@drawable/ic_launcher_silver_foreground')
    s=re.sub(r'(@\+id/widget_logo"\s+android:layout_width=")[^"]+("\s+android:layout_height=")[^"]+',r'\g<1>26dp\g<2>20dp',s)
    p.write_text(s)

# Restore live personalised shelves suppressed by an older distribution patch.
p=shared/'screens/HomeScreen.kt'
s=p.read_text().replace('onTopPickClick != null && false &&', 'onTopPickClick != null &&')
s=s.replace('index == 1 && onMoodClick != null && false', 'index == 1 && onMoodClick != null')
s=s.replace('displayTitle.uppercase()', 'displayTitle').replace('MaterialTheme.typography.labelLarge.copy(letterSpacing = 1.4.sp)', 'MaterialTheme.typography.titleLarge')
s=s.replace('0xFFD6C39A','0xFFD7E1EC').replace('0xFF1B1812','0xFF191C22')
p.write_text(s)
p=shared/'screens/LibraryScreen.kt'
s=p.read_text()
i=s.index('item(key = "wavr-grid") { WavrTileGrid(shown, wavrCols) }')
s=s[:i]+'''item(key = "studio-layout") {
                    Row(Modifier.padding(horizontal = PAGE_GUTTER).fillMaxWidth(),
                        verticalAlignment = Alignment.CenterVertically) {
                        Text("Your library", style = MaterialTheme.typography.titleLarge, modifier = Modifier.weight(1f))
                        androidx.compose.material3.TextButton(onClick = { studioList.value = !studioList.value }) {
                            Text(if (studioList.value) "Show grid" else "Show list")
                        }
                    }
                }
                if (studioList.value) {
                    items(shown) { tile ->
                        Row(Modifier.fillMaxWidth().padding(horizontal = PAGE_GUTTER, vertical = 4.dp)
                            .studioPanel(18.dp).clickable { tile.onClick() }.padding(10.dp),
                            verticalAlignment = Alignment.CenterVertically) {
                            Box(Modifier.size(54.dp).studioPanel(12.dp), contentAlignment = Alignment.Center) {
                                if (tile.art != null) coil3.compose.AsyncImage(model = tile.art, contentDescription = null,
                                    contentScale = androidx.compose.ui.layout.ContentScale.Crop, modifier = Modifier.fillMaxSize())
                                else if (tile.icon != null) androidx.compose.material3.Icon(tile.icon, null, tint = MaterialTheme.colorScheme.primary)
                                else Text(tile.glyph ?: tile.title.take(1))
                            }
                            Text(tile.title, modifier = Modifier.weight(1f).padding(horizontal = 14.dp),
                                style = MaterialTheme.typography.titleMedium, maxLines = 2, overflow = TextOverflow.Ellipsis)
                        }
                    }
                } else {
                    items(shown.chunked(wavrCols)) { chunk -> WavrTileGrid(chunk, wavrCols) }
                }
                '''+s[i+len('item(key = "wavr-grid") { WavrTileGrid(shown, wavrCols) }'):]
s=s.replace('    var wavrSort by','    val studioList = androidx.compose.runtime.saveable.rememberSaveable { androidx.compose.runtime.mutableStateOf(false) }\n    var wavrSort by',1)
s=s.replace('0xFFD6C39A','0xFFD7E1EC').replace('0xFF1B1812','0xFF191C22').replace('RoundedCornerShape(6.dp)','RoundedCornerShape(16.dp)')
s=s.replace('if (t.art == null) Box(', 'Box(').replace('if (t.art == null) Text(', 'Text(').replace('startY = 120f,','startY = 0f,')
assert 'val studioList =' in s
p.write_text(s)

# A public build can never be installed over this test package. Keep manual
# checks and the notice icon, but don't interrupt onboarding with a release.
p=app/'MainActivity.kt'
s=p.read_text().replace('if (updateNotice != null && !updateDialogShown) {','if (updateNotice != null && !updateDialogShown && !previewPackage) {')
s=s.replace('    LaunchedEffect(updateNotice) {','''    val previewPackage = androidx.compose.ui.platform.LocalContext.current.packageName == "com.music.wavr.glasspreview"
    LaunchedEffect(updateNotice) {''',1)
s=s.replace('''if (index == TAB_SEARCH) {
                        viewModel.onQueryChange("")
                        searchFocusRequested = true''','''if (index == TAB_SEARCH) {
                        searchFocusRequested = query.isBlank()''')
s=s.replace('title = { Text("New") },','''shape = androidx.compose.foundation.shape.RoundedCornerShape(30.dp),
                        containerColor = MaterialTheme.colorScheme.surface,
                        title = { Text("Create", style = MaterialTheme.typography.headlineSmall) },''')
p.write_text(s)
p=ui/'screens/SettingsSheet.kt'
s=p.read_text().replace('SettingsPageTitle(stringResource(section?.title ?: R.string.settings))','''if (section == null && !searching) {
            com.music.wavr.ui.DesktopBrand(Modifier.padding(horizontal = 20.dp, vertical = 8.dp))
        }
        SettingsPageTitle(stringResource(section?.title ?: R.string.settings))''')
p.write_text(s)

# The glass backdrop is a visual layer. Put the whole interactive dock ahead
# of the page tap guard, without lifting it over the player or modal sheets.
p=app/'MainActivity.kt'
s=p.read_text()
if 'import androidx.compose.ui.zIndex\n' not in s:
    s=s.replace('\nimport ', '\nimport androidx.compose.ui.zIndex\nimport ',1)
s=s.replace('''if (glassActive && !dotMatrixActive) Column(
                    modifier = Modifier''','''if (glassActive && !dotMatrixActive) Column(
                    modifier = Modifier.zIndex(1f)''')
s=s.replace('WavrOpening(onFinished = { openingDone = true })','StudioOpening(onFinished = { openingDone = true })')
s+="""

@androidx.compose.runtime.Composable
private fun StudioOpening(onFinished: () -> Unit) {
    val progress = androidx.compose.runtime.remember { androidx.compose.animation.core.Animatable(0f) }
    val done = androidx.compose.runtime.rememberUpdatedState(onFinished)
    androidx.compose.runtime.LaunchedEffect(Unit) {
        progress.animateTo(1f, androidx.compose.animation.core.tween(520))
        done.value()
    }
    Box(Modifier.fillMaxSize().background(MaterialTheme.colorScheme.background)
        .clickable { done.value() }, contentAlignment = Alignment.Center) {
        com.music.wavr.ui.DesktopBrand(Modifier.graphicsLayer {
            alpha = progress.value
            scaleX = .86f + progress.value * .14f
            scaleY = scaleX
        })
    }
}
"""
p.write_text(s)
p=ui/'components/GlassNavBar.kt'
s=p.read_text().replace('Column(Modifier.weight(1f).clip(wavrRound).background(fill.value)','Column(Modifier.weight(1f).background(fill.value, wavrRound)')
p.write_text(s)
