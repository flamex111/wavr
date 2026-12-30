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
p=shared/'player/PlayerLyrics.kt'
s=p.read_text().replace('UNSUNG_ALPHA = 0.45f','UNSUNG_ALPHA = 0.55f').replace('GLOW_ALPHA = 0.62f','GLOW_ALPHA = 0.38f').replace('lineHeight = 41.sp','lineHeight = 44.sp').replace('lineHeight = 38.sp','lineHeight = 40.sp')
p.write_text(s)
p=shared/'player/NowPlayingScreen.kt'
s=p.read_text().replace('val corner = 8.dp * (1f - sleeveShown())','val corner = 21.dp * (1f - sleeveShown())').replace('ART_TITLE_GAP = 20.dp','ART_TITLE_GAP = 24.dp').replace('TileShape = RoundedCornerShape(8.dp)','TileShape = RoundedCornerShape(14.dp)')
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
s=s.replace('    LaunchedEffect(updateNotice) {','''    val previewPackage = androidx.compose.ui.platform.LocalContext.current.packageName == "com.music.wavr.spectrumtest"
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

# Home: data-driven cover stories. The entire card routes through the same
# shelf handler as the original track, album, playlist or artist.
p=shared/'screens/HomeScreen.kt'
s=p.read_text().replace('HomeTitle(title, replayYear,','HomeTitle(listenerName.orEmpty(), replayYear,')
s=s.replace('private val HOME_TITLE_LIFT = 20.dp','private val HOME_TITLE_LIFT = 0.dp')
s=cut(s,'        Text(\n            text = "Your sound. Your universe."', '        if (rememberDotMatrixTheme())', '''        if (title.isNotBlank()) {
            val part = when (java.time.LocalTime.now().hour) {
                in 5..11 -> "Good morning"
                in 12..17 -> "Good afternoon"
                else -> "Good evening"
            }
            Text("$part, ${title.trim().substringBefore(' ')}", style = MaterialTheme.typography.headlineSmall,
                fontWeight = FontWeight.Bold, color = MaterialTheme.colorScheme.onBackground,
                maxLines = 1, overflow = TextOverflow.Ellipsis, modifier = Modifier.padding(top = 10.dp))
        }
''')
s=s.replace('    state: UiState<List<HomeShelf>>,','    state: UiState<List<HomeShelf>>,\n    openDiscovery: (() -> Unit)? = null,',1)
s=s.replace('            item(key = "home-sections") {','''            if (homeSection == "All") {
                item(key = "current-highlights") {
                    val stories = remember(state) {
                        (state as? UiState.Success<List<HomeShelf>>)?.data.orEmpty().mapNotNull { shelf ->
                            shelf.items.firstOrNull {
                                !it.thumbnailUrl.isNullOrBlank() && (it.videoId != null || it.browseId != null)
                            }?.let { it to shelf.title }
                        }.distinctBy { it.first.thumbnailUrl }.take(6)
                    }
                    if (stories.isNotEmpty()) {
                        val pager = androidx.compose.foundation.pager.rememberPagerState(pageCount = { stories.size })
                        androidx.compose.foundation.pager.HorizontalPager(state = pager,
                            contentPadding = PaddingValues(horizontal = PAGE_GUTTER), pageSpacing = 12.dp) { index ->
                            val (entry, source) = stories[index]
                            Box(Modifier.fillMaxWidth().aspectRatio(1.24f).clip(RoundedCornerShape(30.dp))
                                .background(Color(0xFF192339))
                                .longPressMenuClickable(onClick = { onItemClick(entry, source) },
                                    onLongClick = onItemLongPress?.let { hold -> { hold(entry) } })) {
                                DotArtworkImage(model = entry.thumbnailUrl.artworkAt(1080), contentDescription = null,
                                    contentScale = ContentScale.Crop, modifier = Modifier.matchParentSize())
                                Box(Modifier.matchParentSize().background(Brush.verticalGradient(
                                    0f to Color(0x66060B17), .33f to Color.Transparent, 1f to Color(0xFA080C19))))
                                Text("${index+1}  /  ${stories.size}", color = Color.White,
                                    style = MaterialTheme.typography.labelMedium, modifier = Modifier.align(Alignment.TopEnd)
                                        .padding(16.dp).background(Color(0x80080910), CircleShape).padding(horizontal=12.dp,vertical=6.dp))
                                Column(Modifier.align(Alignment.BottomStart).padding(20.dp)) {
                                    Text(localizeShelfTitle(source), color = Color(0xFFD2E5FF), maxLines = 1,
                                        overflow = TextOverflow.Ellipsis, style = MaterialTheme.typography.labelLarge)
                                    Text(entry.title, style = MaterialTheme.typography.headlineMedium,
                                        fontWeight = FontWeight.Bold, color = Color.White, maxLines = 2, overflow = TextOverflow.Ellipsis)
                                    if (entry.subtitle.isNotBlank()) Text(entry.subtitle, color = Color(0xFFDDE2EE),
                                        maxLines = 1, overflow = TextOverflow.Ellipsis, style = MaterialTheme.typography.bodyMedium)
                                }
                            }
                        }
                    } else if (state !is UiState.Loading && openDiscovery != null) {
                        Column(Modifier.padding(horizontal=PAGE_GUTTER).fillMaxWidth().clip(RoundedCornerShape(28.dp))
                            .background(Brush.linearGradient(listOf(Color(0xFF354D82),Color(0xFF342445),Color(0xFF121521))))
                            .clickable { openDiscovery() }.padding(22.dp)) {
                            androidx.compose.foundation.Canvas(Modifier.fillMaxWidth().height(74.dp)) {
                                repeat(60) { k ->
                                    val x = size.width * (k + .5f)/60
                                    val h = size.height * (.06f + .39f * kotlin.math.abs(kotlin.math.sin(k*.14f)*kotlin.math.cos(k*.31f)))
                                    drawLine(Color(0xFFCCDCFF), Offset(x,center.y-h), Offset(x,center.y+h), size.width/100f,
                                        cap=androidx.compose.ui.graphics.StrokeCap.Round)
                                }
                            }
                            Text("Find your next track", color=Color.White, style=MaterialTheme.typography.headlineSmall,
                                fontWeight=FontWeight.Bold, modifier=Modifier.padding(top=20.dp))
                            Text("Search music   →", color=Color(0xFFD7E4FF), modifier=Modifier.padding(top=6.dp))
                        }
                    }
                }
            }
            item(key = "home-sections") {''',1)
s=s.replace('Offset(x,center.y','androidx.compose.ui.geometry.Offset(x,center.y')
assert 'openDiscovery:' in s
p.write_text(s)
p=app/'MainActivity.kt'
s=p.read_text().replace('TAB_HOME -> HomeScreen(','''TAB_HOME -> HomeScreen(
                                openDiscovery = { selectedTab = TAB_SEARCH; searchFocusRequested = true },''',1)
p.write_text(s)

# Settings directory, grouped by task. Search still walks the original settings.
p=ui/'screens/SettingsSheet.kt'
s=panel(p.read_text())
s=s.replace('                SettingsCategoryList(onOpen = onOpenSection)','                SettingsDirectory(onOpenSection)')
s=s.replace('            SearchableSettingsGroup(search) {','''            if (!searching) CurrentShortcuts(onOpenSection)
            SearchableSettingsGroup(search) {''',1)
s=s.replace('.heightIn(min = 52.dp)', '.heightIn(min = 58.dp)')
s=s[:s.index('private fun SettingsCategoryList(')]+'''private fun CurrentShortcuts(open: (SettingsCategory) -> Unit) {
    val primary = listOf(SettingsCategory.PLAYBACK, SettingsCategory.APPEARANCE,
        SettingsCategory.DOWNLOADS, SettingsCategory.STORAGE)
    Column(Modifier.fillMaxWidth().padding(horizontal = 16.dp, vertical = 10.dp),
        verticalArrangement = Arrangement.spacedBy(10.dp)) {
        primary.chunked(2).forEach { pair ->
            Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                pair.forEach { category ->
                    Column(Modifier.weight(1f).studioPanel(22.dp).clickable { open(category) }.padding(16.dp)) {
                        Icon(category.icon, null, tint = MaterialTheme.colorScheme.primary, modifier = Modifier.size(25.dp))
                        Spacer(Modifier.height(16.dp))
                        Text(stringResource(category.title), style = MaterialTheme.typography.titleMedium,
                            fontWeight = FontWeight.SemiBold, color = MaterialTheme.colorScheme.onSurface)
                    }
                }
            }
        }
    }
}

@Composable
private fun SettingsDirectory(open: (SettingsCategory) -> Unit) {
    val groups = listOf(
        "Music & discovery" to listOf(SettingsCategory.LOCAL_MUSIC,SettingsCategory.CONTENT_PREFERENCES),
        "Device & display" to listOf(SettingsCategory.LOCK_SCREEN,SettingsCategory.PERFORMANCE,SettingsCategory.LANGUAGE),
        "Privacy & more" to listOf(SettingsCategory.YOUR_DATA,SettingsCategory.MISCELLANEOUS)
    )
    groups.forEach { (title, categories) ->
        SettingsGroup(header = title) {
            categories.forEachIndexed { index, category ->
                if (index > 0) RowDivider()
                SettingsRow(icon = category.icon, title = stringResource(category.title), onClick = { open(category) })
            }
        }
    }
}

'''+s[s.index('/**\n * One of [SettingsChoiceKind]'):]
assert 'if (!searching) CurrentShortcuts' in s
p.write_text(s)

# Portrait sleeves use the existing canvas player, with the user's full-bleed
# switch still authoritative. Align the metadata and split the action clusters.
p=app/'data/settings/AppSettings.kt'
s=p.read_text().replace('fullBleedDetailArtwork = MutableStateFlow(false)','fullBleedDetailArtwork = MutableStateFlow(true)').replace('getBoolean(KEY_FULL_BLEED_DETAIL_ARTWORK, false)','getBoolean(KEY_FULL_BLEED_DETAIL_ARTWORK, true)')
p.write_text(s)
p=ui/'screens/DetailScreen.kt'
s=p.read_text()
i=s.index('        Spacer(Modifier.height(20.dp))',s.index('private fun ReleaseHeader('))
j=s.index('        if (songs.isNotEmpty())',i)
meta=s[i:j].replace('TextAlign.Center','TextAlign.Start').replace('Modifier.padding(horizontal = HEADER_GUTTER)','Modifier.fillMaxWidth().padding(horizontal = HEADER_GUTTER)').replace('modifier = Modifier\n                    .padding(horizontal = HEADER_GUTTER)','modifier = Modifier.fillMaxWidth()\n                    .padding(horizontal = HEADER_GUTTER)')
meta=meta.replace('Spacer(Modifier.height(20.dp))','Spacer(Modifier.height(if (bleed) 4.dp else 20.dp))').replace('maxLines = 1','maxLines = 2')
s=s[:i]+meta+s[j:]
i=s.index('                CircleIconButton(',s.index('return@Row',s.index('private fun ReleaseHeader(')))
j=s.index('                if (library != null)',i)
k=s.index('                } else {',s.index('size = RELEASE_SIDE_BUTTON,',j))
end=s.index('\n            }\n        }\n    }\n}',k)
s=s[:i]+s[j:k]+'''                }
                Spacer(Modifier.weight(1f))
                CircleIconButton(icon = WavrIcons.Shuffle, contentDescription = stringResource(R.string.shuffle),
                    onClick = onShuffle, size = RELEASE_SIDE_BUTTON)
                PlayCircle(onPlay, 62.dp, 0.48f, Color.White)'''+s[end:]
s=s.replace('scaleY = 1f - foldFraction * 0.3f','scaleY = 1f - foldFraction * 0.18f').replace('rotationX = foldFraction * 32f','rotationX = 0f')
p.write_text(s)
p=shared/'screens/HomeScreen.kt'
s=p.read_text().replace('    openDiscovery: (() -> Unit)? = null,','    openDiscovery: (() -> Unit)? = null,\n    preferences: (@Composable () -> Unit)? = null,')
s=s.replace('item { HomeTitle(listenerName.orEmpty(), replayYear,','item { HomeTitle(listenerName.orEmpty(), replayYear, preferences = preferences,')
s=s.replace('private fun HomeTitle(\n    title: String,','private fun HomeTitle(\n    title: String,')
i=s.index('private fun HomeTitle(')
s=s[:i]+s[i:].replace('    modifier: Modifier = Modifier,','    preferences: (@Composable () -> Unit)? = null,\n    modifier: Modifier = Modifier,',1)
s=s.replace('ReplayYearButton(replayYear, height = logoHeight * 0.68f, festive = festive, newYear = newYear)\n            }','''ReplayYearButton(replayYear, height = logoHeight * 0.68f, festive = festive, newYear = newYear)
            }
            Spacer(Modifier.weight(0.08f))
            preferences?.invoke()''',1)
s=s.replace('DesktopBrand(Modifier.weight(1f, fill = false))','DesktopBrand(Modifier.weight(1f))')
p.write_text(s)
p=app/'MainActivity.kt'
s=p.read_text().replace('openDiscovery = { selectedTab = TAB_SEARCH; searchFocusRequested = true },','''openDiscovery = { selectedTab = TAB_SEARCH; searchFocusRequested = true },
                                preferences = {
                                    IconButton(onClick = { navigator.push(AppRoute.Settings) }) {
                                        androidx.compose.material3.Icon(Icons.Rounded.Settings, "Open preferences")
                                    }
                                },''',1)
p.write_text(s)

# Read only the requested artist's own metadata. A related artist in the
# same response must never supply this page's audience or follow state.
p=Path('shared/src/jvmSharedMain/kotlin/com/music/wavr/data/spotify/SpotifyCatalog.kt')
s=p.read_text().replace('val playCounts: Map<String, Long> = emptyMap(),','''val playCounts: Map<String, Long> = emptyMap(),
    val audienceCount: Long? = null,
    val relatedProfiles: List<SpotifyArtist> = emptyList(),
    val followedHere: Boolean? = null,''',1)
s=cut(s,'                val pickNode = findObject(root) {','                val popularReleases = albums.take(6)', '''                val profileNode = root.obj("data")?.obj("artistUnion") ?: root.obj("artistUnion")
                    ?: findObject(root) { it.str("uri") == "spotify:artist:$artistId" && it.obj("stats") != null }
                val pickNode = profileNode?.obj("goods")?.obj("pinnedItem")
                    ?: profileNode?.obj("artistPick") ?: profileNode?.obj("pinnedItem")
                val artistPick = collect(pickNode).albums.values.firstOrNull()
''')
s=s.replace('                    artistPick = artistPick,','''                    artistPick = artistPick,
                    audienceCount = profileNode?.obj("stats")?.long("monthlyListeners")?.takeIf { it >= 0 },
                    followedHere = profileNode?.obj("saved")?.bool("following") ?: profileNode?.bool("following"),
                    relatedProfiles = collect(profileNode?.obj("relatedContent")?.obj("relatedArtists")
                        ?: profileNode?.obj("relatedArtists")).artists.values.filter { it.id != artistId }.take(12),''',1)
i=s.index('    suspend fun setArtistFollowed(')
j=s.index('\n    }',i)
s=s[:j]+''' 
        shelfCache.remove("artistPage:$artistId")'''+s[j:]
p.write_text(s)

p=ui/'MainViewModel.kt'
s=p.read_text()
s=s.replace('fun toggleSubscription(browseId: String) {\n        if (!requireSignIn()) return','''fun toggleSubscription(browseId: String) {
        val spotifyArtist = browseId.startsWith(SPOTIFY_ARTIST_PREFIX)
        if (!spotifyArtist && !requireSignIn()) return''')
s=s.replace('if (YtMusicRepository.setSubscribed(current.channelId, target).isSuccess) {','''val applied = if (spotifyArtist) runCatching {
                SpotifyCatalog.setArtistFollowed(browseId.removePrefix(SPOTIFY_ARTIST_PREFIX), target)
            }.isSuccess else YtMusicRepository.setSubscribed(current.channelId, target).isSuccess
            if (applied) {''')
s=cut(s,'                        val popularShelf = page.topTracks.takeIf','                        val albumShelves = listOfNotNull(','''                        val audience = page.audienceCount?.let { count ->
                            when {
                                count >= 1_000_000 -> "%.1fM".format(count / 1_000_000.0)
                                count >= 1_000 -> "%.1fK".format(count / 1_000.0)
                                else -> count.toString()
                            }
                        }
                        _detailStack.value = _detailStack.value.map { detail ->
                            if (detail.browseId != browseId) detail else detail.copy(
                                monthlyListenerCount = audience,
                                description = page.about?.let { android.text.Html.fromHtml(it, android.text.Html.FROM_HTML_MODE_COMPACT).toString().trim() },
                                subscription = page.followedHere?.let { SubscriptionState(artistId, it) }
                            )
                        }
''')
s=s.replace('                            popularShelf,\n','')
s=cut(s,'                            page.about?.takeIf { it.isNotBlank() }?.let { about ->','                        val albumShelf = albumShelves.firstOrNull()', '''                            page.relatedProfiles.takeIf { it.isNotEmpty() }?.let { artists ->
                                HomeShelf("Similar artists", artists.map { other ->
                                    ShelfItem(other.name, "Artist", other.imageUrl, null, SPOTIFY_ARTIST_PREFIX + other.id)
                                })
                            },
                        )
''')
p.write_text(s)
p=app/'MainActivity.kt'
s=p.read_text().replace('onToggleSubscription = if (signedIn) {','onToggleSubscription = if (signedIn || (page.browseId.startsWith("spotify:artist:") && spotifySpdcToken.isNotBlank())) {')
i=s.index('onSectionItemClick = { item ->')
s=s[:i]+s[i:].replace('type = BrowseType.ALBUM,','''type = when {
                                                    id.startsWith("UC") || id.startsWith("spotify:artist:") -> BrowseType.ARTIST
                                                    id.startsWith("spotify:playlist:") -> BrowseType.PLAYLIST
                                                    else -> BrowseType.ALBUM
                                                },''',1)
p.write_text(s)
p=ui/'screens/DetailScreen.kt'
s=p.read_text().replace('val topRelease = if (isArtist) page.sections.topRelease() else null','''val pickShelf = page.sections.firstOrNull { it.title == "Artist Pick" }
            val topRelease = if (isArtist) pickShelf?.items?.firstOrNull() ?: page.sections.topRelease() else null''')
s=s.replace('title = "Artist Pick",','title = if (pickShelf != null) "Artist Pick" else "Latest release",')
s=s.replace('items(page.sections) { shelf ->','items(page.sections.filterNot { isArtist && it == pickShelf }) { shelf ->')
s=s.replace('val following = subscription?.subscribed == true\n        Row(', 'val following = subscription?.subscribed == true\n        if (subscription != null && onToggleSubscription != null) Row(')
s=s.replace('                .height(40.dp)\n                .clip(CircleShape)','                .height(48.dp)\n                .clip(CircleShape)')
p.write_text(s)

# Player touch targets remain unchanged. The disc sits behind the animated
# play glyph and scrubber stays on the original playback clock.
p=shared/'player/PlayerControls.kt'
s=p.read_text().replace('val playSize = if (compact) 58.dp else 74.dp','val playSize = if (compact) 44.dp else 54.dp')
s=s.replace('''        if (isLoading) {
            // Same footprint''','''        Box(Modifier.size(playTouch).clip(CircleShape)
            .background(Brush.linearGradient(listOf(Color(0x49FFFFFF),Color(0x12FFFFFF))))
            .border(1.dp, Color(0x5AFFFFFF), CircleShape), contentAlignment = Alignment.Center) {
        if (isLoading) {
            // Same footprint''').replace('''                playPauseMotion = playPauseMotion,
            )
        }
        TransportGlyph(''','''                playPauseMotion = playPauseMotion,
            )
        }
        }
        TransportGlyph(''').replace('idleHeight: Dp = 7.dp','idleHeight: Dp = 5.dp')
p.write_text(s)
p=shared/'screens/SearchScreen.kt'
s=panel(p.read_text()).replace('.wavrGlass(RoundedCornerShape(24.dp))','.studioPanel(26.dp)').replace('RoundedCornerShape(8.dp)','RoundedCornerShape(12.dp)')
s=s.replace('trackArtSize(72.dp, song.isVideo)','trackArtSize(82.dp, song.isVideo)')
p.write_text(s)

p=ui/'screens/SettingsSheet.kt'
s=p.read_text().replace('if (!searching) CurrentShortcuts(onOpenSection)','''if (!searching) {
                val spotifyUser by com.music.wavr.data.spotify.SpotifyProfile.displayName.collectAsStateWithLifecycle()
                val spotifyImage by com.music.wavr.data.spotify.SpotifyProfile.avatarUrl.collectAsStateWithLifecycle()
                val name = spotifyUser?.takeIf { spotifyConnected.isNotBlank() && it.isNotBlank() }
                    ?: account?.name?.takeIf { it.isNotBlank() }
                if (name != null) {
                    Row(Modifier.fillMaxWidth().padding(horizontal = 16.dp, vertical = 6.dp)
                        .studioPanel(24.dp).clickable { onAccountScrobbling() }.padding(16.dp),
                        verticalAlignment = Alignment.CenterVertically) {
                        if (spotifyConnected.isNotBlank() && !spotifyImage.isNullOrBlank()) {
                            coil3.compose.AsyncImage(model = spotifyImage, contentDescription = null,
                                contentScale = androidx.compose.ui.layout.ContentScale.Crop,
                                modifier = Modifier.size(52.dp).clip(androidx.compose.foundation.shape.CircleShape))
                        } else Icon(SfIcons.Person, null, modifier = Modifier.size(36.dp))
                        Column(Modifier.weight(1f).padding(horizontal = 14.dp)) {
                            Text(name, style = MaterialTheme.typography.titleLarge, maxLines = 1, overflow = TextOverflow.Ellipsis)
                            Text(stringResource(R.string.account_integrations), color = MaterialTheme.colorScheme.onSurfaceVariant,
                                style = MaterialTheme.typography.bodyMedium)
                        }
                        Chevron()
                    }
                }
                CurrentShortcuts(onOpenSection)
            }''')
p.write_text(s)
p=app/'MainActivity.kt'
s=p.read_text().replace('listenerName = account?.name,','listenerName = SpotifyProfile.displayName.collectAsStateWithLifecycle().value?.takeIf { spotifySpdcToken.isNotBlank() && it.isNotBlank() } ?: account?.name,')
p.write_text(s)

# Keep daily destinations available even when a provider returns an empty feed.
p=shared/'screens/HomeScreen.kt'
s=panel(p.read_text()).replace('    openDiscovery: (() -> Unit)? = null,','''    shortcuts: List<Triple<String, androidx.compose.ui.graphics.vector.ImageVector, () -> Unit>> = emptyList(),
    openDiscovery: (() -> Unit)? = null,''',1)
s=s.replace('            if (onTopicChipTap != null) {','''            if (homeSection == "All" && shortcuts.isNotEmpty()) {
                item(key = "current-shortcuts") {
                    Row(Modifier.fillMaxWidth().padding(horizontal = PAGE_GUTTER, vertical = 6.dp),
                        horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                        shortcuts.forEach { (label, glyph, action) ->
                            Column(Modifier.weight(1f).studioPanel(18.dp).clickable { action() }.padding(vertical = 13.dp),
                                horizontalAlignment = Alignment.CenterHorizontally) {
                                Icon(glyph, null, tint = MaterialTheme.colorScheme.primary, modifier = Modifier.size(22.dp))
                                Text(label, style = MaterialTheme.typography.labelMedium, maxLines = 1,
                                    overflow = TextOverflow.Ellipsis, modifier = Modifier.padding(top = 6.dp))
                            }
                        }
                    }
                }
            }
            if (onTopicChipTap != null) {''',1)
p.write_text(s)
p=app/'MainActivity.kt'
s=p.read_text().replace('TAB_HOME -> HomeScreen(','''TAB_HOME -> HomeScreen(
                                shortcuts = listOf(
                                    Triple("History", Icons.Rounded.History, { navigator.push(AppRoute.History); viewModel.loadHistory(); Unit }),
                                    Triple("Downloads", Icons.Rounded.Download, { navigator.push(AppRoute.Downloads); Unit }),
                                    Triple("Library", Icons.Rounded.LibraryMusic, { selectedTab = TAB_LIBRARY; Unit })
                                ),''',1)
p.write_text(s)

# Use explicit theme foregrounds at the root of panes, where LocalContentColor
# may be Android's dark default even when the panel is dark.
p=shared/'screens/HomeScreen.kt'
s=p.read_text().replace('Text(label, style = MaterialTheme.typography.labelMedium, maxLines = 1,','Text(label, color = MaterialTheme.colorScheme.onSurface, style = MaterialTheme.typography.labelMedium, maxLines = 1,')
s=s.replace('WavrSignChip(onSignIn)', '''Row(Modifier.padding(horizontal = PAGE_GUTTER, vertical = 10.dp)
                        .fillMaxWidth().studioPanel(22.dp).clickable { onSignIn() }.padding(18.dp),
                        verticalAlignment = Alignment.CenterVertically) {
                        Column(Modifier.weight(1f)) {
                            Text("Connect Spotify", fontWeight = FontWeight.SemiBold,
                                style = MaterialTheme.typography.titleMedium, color = MaterialTheme.colorScheme.onSurface)
                            Text("Get your playlists and recommendations", style = MaterialTheme.typography.bodyMedium,
                                color = MaterialTheme.colorScheme.onSurfaceVariant)
                        }
                        Text("→", color = MaterialTheme.colorScheme.primary, style = MaterialTheme.typography.headlineSmall)
                    }''')
s=s.replace('Color(0xFF354D82),Color(0xFF342445),Color(0xFF121521)','Color(0xFF294C77),Color(0xFF392953),Color(0xFF131624)')
s=s.replace('drawLine(Color(0xFFCCDCFF), androidx.compose.ui.geometry.Offset(x,center.y-h)', '''drawLine(Brush.verticalGradient(listOf(Color(0xFF91E3FA), Color(0xFFF2ECFF), Color(0xFFBC90E9))),
                                        androidx.compose.ui.geometry.Offset(x,center.y-h)''')
s=s.replace('val gold = Color(0xFFE8F1F8)','val gold = Color(0xFFD2E4FF)')
p.write_text(s)
p=shared/'screens/LibraryScreen.kt'
s=p.read_text().replace('Text("Your library", style =','Text("Your library", color = MaterialTheme.colorScheme.onSurface, style =')
s=s.replace('Text(tile.title, modifier =','Text(tile.title, color = MaterialTheme.colorScheme.onSurface, modifier =').replace('Text(tile.glyph ?: tile.title.take(1))','Text(tile.glyph ?: tile.title.take(1), color = MaterialTheme.colorScheme.onSurface)')
p.write_text(s)
p=app/'MainActivity.kt'
s=p.read_text().replace('Icon(Icons.Rounded.Settings, "Open preferences")','Icon(Icons.Rounded.Settings, "Open preferences", tint = MaterialTheme.colorScheme.onBackground)')
p.write_text(s)
p=ui/'screens/SettingsSheet.kt'
s=p.read_text().replace('Text(name, style = MaterialTheme.typography.titleLarge, maxLines = 1, overflow = TextOverflow.Ellipsis)','Text(name, color = MaterialTheme.colorScheme.onSurface, style = MaterialTheme.typography.titleLarge, maxLines = 1, overflow = TextOverflow.Ellipsis)')
s=s.replace('else Icon(SfIcons.Person, null, modifier = Modifier.size(36.dp))','else Icon(SfIcons.Person, null, tint = MaterialTheme.colorScheme.onSurface, modifier = Modifier.size(36.dp))')
p.write_text(s)
p=app/'data/settings/AppSettings.kt'
s=p.read_text().replace('winterTheme = MutableStateFlow(true)','winterTheme = MutableStateFlow(false)').replace('getBoolean(KEY_WINTER_THEME, true)','getBoolean(KEY_WINTER_THEME, false)')
p.write_text(s)
p=shared/'screens/HomeScreen.kt'
s=p.read_text().replace('item(key = "empty") {','if (signedIn || onSignIn == null) item(key = "empty") {',1)
p.write_text(s)

# Spectrum. Keep the existing player sheet host, callbacks and queue state.
def once(src, key, value):
    assert key in src,key
    return src.replace(key,value,1)

p=shared/'player/NowPlayingScreen.kt'
s=once(p.read_text(),'fun NowPlayingScreen(\n    song: Song,','fun NowPlayingScreen(\n    song: Song,\n    closeDial: (() -> Unit)? = null,')
i=s.index('            DialPlayer(')
s=s[:i]+once(s[i:],'                actions = playerActions,','''                onQueue = toggleQueue, onRepeat = onCycleRepeat, repeatMode = repeatMode, onOutput = openAudioOutput,
                onArtist = { onOpenArtist(song.artistId, song.artist) }, onClose = closeDial, onShuffle = onToggleShuffle, shuffle = shuffleEnabled,
                volume = { VolumeRow(value = { volume.level.value }, onValueChange = onVolumeChange, onValueChangeFinished = onVolumeChangeFinished) },
                actions = playerActions,''')
p.write_text(s)
p=app/'MainActivity.kt'
s=once(p.read_text(),'NowPlayingScreen(\n            song = displayedSong,','NowPlayingScreen(\n            song = displayedSong,\n            closeDial = dismissPlayer,')
s=once(s,'onRetryPage = viewModel::retrySpotifyDetail,','''onRetryPage = viewModel::retrySpotifyDetail,
                                onDownloadRelease = if (page.type == BrowseType.ALBUM && !page.browseId.startsWith("local:")) {
                                    { tracks -> startDownload(tracks, DownloadTarget(id=page.browseId,title=page.title,
                                        subtitle=page.subtitle,thumbnailUrl=page.thumbnailUrl, playlist=false)) }
                                } else null,''')
p.write_text(s)
p=app/'data/settings/AppSettings.kt'
s=p.read_text().replace('playerTheme = MutableStateFlow(PlayerTheme.LEGACY)','playerTheme = MutableStateFlow(PlayerTheme.DIAL)').replace('else PlayerTheme.LEGACY','else PlayerTheme.DIAL')
p.write_text(s)
p=shared/'theme/ArtworkPalette.kt'
s=original(p).replace('0.20f, maximum = 0.62f','0.34f, maximum = 0.90f').replace('0.18f, maximum = 0.58f','0.32f, maximum = 0.85f').replace('coerceIn(0.14f, 0.24f)','coerceIn(0.17f, 0.29f)').replace('coerceIn(0.62f, 0.78f)','coerceIn(0.73f, 0.84f)')
p.write_text(s)
def glass(src):
    return src.replace('\nimport ', '\nimport com.music.wavr.ui.facet\nimport com.music.wavr.ui.spectrumBackdrop\nimport ',1)
p=ui/'screens/DetailScreen.kt'
s=glass(p.read_text()).replace('onRetryPage: (() -> Unit)? = null,','onRetryPage: (() -> Unit)? = null,\n    onDownloadRelease: ((List<Song>) -> Unit)? = null,')
s=s.replace('onDownloadAll = folder?.onDownload?.let { download -> { download(songs) } },','onDownloadAll = folder?.onDownload?.let { download -> { download(songs) } } ?: onDownloadRelease?.let { download -> { download(displaySongs) } },')
s=s.replace('if (isArtist) palette.wash else palette.background','palette.wash').replace('.background(pageColor))', '.background(Brush.verticalGradient(listOf(pageColor, pageColor, palette.background))))')
s=s.replace('playColor = appleArt?.keyColor?.let { Color(it) },','playColor = palette.accent,').replace('PlayCircle(onPlay, 62.dp, 0.48f, Color.White)','PlayCircle(onPlay, 62.dp, 0.48f, palette.accent)')
i=s.index('private fun ReleaseHeader(')
s=s[:i]+s[i:].replace('letterSpacing = (-0.5).sp,','fontSize = 36.sp, lineHeight = 39.sp, letterSpacing = (-1.2).sp,',1).replace('val (credit, meta) = page.headerLines(songs.size, songs.playtime())','''val (credit, details) = page.headerLines(songs.size, songs.playtime())
    val kind = details.substringBefore(" · ")
    val meta = details.substringAfter(" · ", "")''',1).replace('        if (credit.isNotBlank()) {','''        if (kind.isNotBlank()) {
            Text(kind, modifier = Modifier.padding(start = HEADER_GUTTER, top = 9.dp, bottom = 6.dp)
                .facet(CircleShape, palette.onBackground, .17f).padding(horizontal = 11.dp, vertical = 4.dp),
                style = MaterialTheme.typography.labelMedium, color = palette.onBackground)
        }
        if (credit.isNotBlank()) {''',1)
i=s.index('                if (library != null) {',i)
s=s[:i]+s[i:].replace('                Spacer(Modifier.weight(1f))','''                onDownloadAll?.let {
                    CircleIconButton(icon = Icons.Rounded.Download, contentDescription = stringResource(R.string.download_all),
                        onClick = it, size = RELEASE_SIDE_BUTTON)
                }
                Spacer(Modifier.weight(1f))''',1)
i=s.index('private fun CompactSongRow(')
s=s[:i]+s[i:].replace('.longPressMenuClickable(onClick = onClick, onLongClick = onLongPress)', '''.padding(vertical = 3.dp).facet(RoundedCornerShape(17.dp), MaterialTheme.colorScheme.onSurface, .09f)
            .padding(horizontal = 10.dp)
            .longPressMenuClickable(onClick = onClick, onLongClick = onLongPress)''',1)
p.write_text(s)
p=shared/'components/Common.kt'
s=glass(p.read_text()).replace('.alpha(if (unavailable) 0.45f else 1f)', '''.padding(horizontal = 5.dp, vertical = 2.dp)
            .facet(androidx.compose.foundation.shape.RoundedCornerShape(18.dp),MaterialTheme.colorScheme.onSurface,.085f)
            .alpha(if (unavailable) 0.45f else 1f)''')
p.write_text(s)
p=shared/'components/SearchField.kt'
s=p.read_text().replace('Modifier.fillMaxHeight()', 'Modifier.fillMaxHeight().studioPanel(27.dp)').replace('.wavrGlass(RoundedCornerShape(18.dp))','.studioPanel(27.dp)')
p.write_text(s)
p=shared/'screens/HomeScreen.kt'
s=glass(p.read_text()).replace('.background(MaterialTheme.colorScheme.background),\n            // The heading','.spectrumBackdrop(currentSong?.thumbnailUrl, warm = true),\n            // The heading')
s=cut(s,'                    } else if (state !is UiState.Loading && openDiscovery != null) {','            item(key = "home-sections")','''                    } else if (state !is UiState.Loading && openDiscovery != null) {
                        com.music.wavr.ui.Horizon(openDiscovery)
                    }
                }
            }
''')
s=s.replace('.aspectRatio(1.24f)', '.aspectRatio(.96f)').replace('.background(Color(0x80080910), CircleShape)', '.background(Color(0x66080910), CircleShape).facet(CircleShape, Color.White)').replace('Column(Modifier.align(Alignment.BottomStart).padding(20.dp))','Column(Modifier.align(Alignment.BottomStart).padding(12.dp).fillMaxWidth().facet(RoundedCornerShape(21.dp),Color.White).padding(15.dp))')
p.write_text(s)
p=shared/'screens/LibraryScreen.kt'
s=glass(p.read_text()).replace('modifier = Modifier.fillMaxSize(),','modifier = Modifier.fillMaxSize().spectrumBackdrop(),',1)
p.write_text(s)
p=shared/'screens/SearchScreen.kt'
s=glass(p.read_text()).replace('Column(modifier = modifier.fillMaxSize())','Column(modifier = modifier.fillMaxSize().spectrumBackdrop(currentSong?.thumbnailUrl))',1)
p.write_text(s)
p=ui/'screens/SettingsSheet.kt'
s=glass(p.read_text()).replace('.fillMaxWidth()\n            .verticalScroll(scrollState)', '.fillMaxWidth()\n            .spectrumBackdrop(warm = true)\n            .verticalScroll(scrollState)',1)
i=s.index('internal fun SettingsGroup(')
s=s[:i]+cut(s[i:], '                .clip(GroupShape)\n','\n        ) {\n            content()', '                .studioPanel(24.dp),')
p.write_text(s)
