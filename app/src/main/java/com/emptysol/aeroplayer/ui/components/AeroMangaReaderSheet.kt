package com.emptysol.aeroplayer.ui.components

import android.graphics.Bitmap
import androidx.activity.compose.BackHandler
import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.gestures.detectTapGestures
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.LazyRow
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.lazy.itemsIndexed
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.foundation.pager.HorizontalPager
import androidx.compose.foundation.pager.rememberPagerState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.ArrowBack
import androidx.compose.material.icons.automirrored.filled.MenuBook
import androidx.compose.material.icons.filled.*
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.asImageBitmap
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.compose.ui.window.Dialog
import androidx.compose.ui.window.DialogProperties
import coil.compose.AsyncImage
import coil.request.ImageRequest
import com.emptysol.aeroplayer.manga.*
import kotlinx.coroutines.launch

/**
 * Unified Aero Manga Reader Modal Dialog supporting:
 * 1. Connected Anime/Manga Server collections (/api/v1/manga/ endpoints)
 * 2. Local SAF .cbz / .zip comic archives (zero broad storage permissions)
 * 3. Webtoon Vertical, Paged LTR, and Manga RTL reading modes with page progress persistence
 */
@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun AeroMangaReaderDialog(
    serverMangaEntries: List<AeroMangaEntry>,
    localCbzEntries: List<AeroMangaEntry>,
    selectedManga: AeroMangaEntry?,
    chapters: List<AeroMangaChapter>,
    selectedChapter: AeroMangaChapter?,
    pages: List<AeroMangaPage>,
    isLoading: Boolean,
    errorMessage: String?,
    hasMangaServer: Boolean,
    onRefreshServerManga: () -> Unit,
    onPickLocalCbz: () -> Unit,
    onSelectManga: (AeroMangaEntry) -> Unit,
    onBackToMangaList: () -> Unit,
    onSelectChapter: (AeroMangaChapter) -> Unit,
    onCloseReaderView: () -> Unit,
    onMarkChapterRead: (AeroMangaEntry, AeroMangaChapter) -> Unit,
    onSavePageProgress: (mangaId: String, chapterId: String, pageIndex: Int) -> Unit,
    initialPageIndex: Int = 0,
    onDismiss: () -> Unit
) {
    var readerLayout by remember { mutableStateOf(AeroMangaReaderLayout.WEBTOON_VERTICAL) }
    var isReaderControlsVisible by remember { mutableStateOf(true) }

    Dialog(
        onDismissRequest = onDismiss,
        properties = DialogProperties(usePlatformDefaultWidth = false)
    ) {
        val inActiveReader = selectedManga != null && (pages.isNotEmpty() || selectedChapter != null)
        BackHandler {
            when {
                inActiveReader -> onCloseReaderView()
                selectedManga != null -> onBackToMangaList()
                else -> onDismiss()
            }
        }

        Surface(
            modifier = Modifier
                .fillMaxSize()
                .testTag("aero_manga_reader_dialog"),
            color = MaterialTheme.colorScheme.background
        ) {
            val activeManga = selectedManga
            when {
                activeManga != null && (pages.isNotEmpty() || selectedChapter != null) -> {
                    AeroActiveMangaPageViewer(
                        manga = activeManga,
                        chapters = chapters,
                        currentChapter = selectedChapter,
                        pages = pages,
                        isLoading = isLoading,
                        layout = readerLayout,
                        controlsVisible = isReaderControlsVisible,
                        initialPageIndex = initialPageIndex,
                        onToggleControls = { isReaderControlsVisible = !isReaderControlsVisible },
                        onChangeLayout = { readerLayout = it },
                        onSelectChapter = onSelectChapter,
                        onMarkChapterRead = {
                            selectedChapter?.let { ch -> onMarkChapterRead(activeManga, ch) }
                        },
                        onSavePageProgress = { pageIdx ->
                            onSavePageProgress(
                                activeManga.id,
                                selectedChapter?.id ?: "local_cbz",
                                pageIdx
                            )
                        },
                        onBack = onCloseReaderView
                    )
                }

                selectedManga != null -> {
                    AeroMangaChaptersListView(
                        manga = selectedManga,
                        chapters = chapters,
                        isLoading = isLoading,
                        errorMessage = errorMessage,
                        onBack = onBackToMangaList,
                        onSelectChapter = onSelectChapter,
                        onDismiss = onDismiss
                    )
                }

                else -> {
                    AeroMangaLibraryBrowserView(
                        serverEntries = serverMangaEntries,
                        localCbzEntries = localCbzEntries,
                        hasMangaServer = hasMangaServer,
                        isLoading = isLoading,
                        errorMessage = errorMessage,
                        onRefresh = onRefreshServerManga,
                        onPickLocalCbz = onPickLocalCbz,
                        onSelectManga = onSelectManga,
                        onDismiss = onDismiss
                    )
                }
            }
        }
    }
}

@OptIn(ExperimentalMaterial3Api::class)
@Composable
private fun AeroMangaLibraryBrowserView(
    serverEntries: List<AeroMangaEntry>,
    localCbzEntries: List<AeroMangaEntry>,
    hasMangaServer: Boolean,
    isLoading: Boolean,
    errorMessage: String?,
    onRefresh: () -> Unit,
    onPickLocalCbz: () -> Unit,
    onSelectManga: (AeroMangaEntry) -> Unit,
    onDismiss: () -> Unit
) {
    var filterQuery by remember { mutableStateOf("") }
    val combined = remember(serverEntries, localCbzEntries, filterQuery) {
        val all = (localCbzEntries + serverEntries).distinctBy { it.id }
        val q = filterQuery.trim().lowercase()
        if (q.isBlank()) all else all.filter { it.title.lowercase().contains(q) }
    }

    Scaffold(
        topBar = {
            TopAppBar(
                title = {
                    Column {
                        Text("Aero Manga Reader", fontWeight = FontWeight.ExtraBold)
                        Text(
                            text = if (hasMangaServer) "Server Manga + Local CBZ Archives" else "On-Device CBZ / ZIP Reader",
                            style = MaterialTheme.typography.labelSmall,
                            color = MaterialTheme.colorScheme.onSurfaceVariant
                        )
                    }
                },
                navigationIcon = {
                    IconButton(onClick = onDismiss, modifier = Modifier.size(48.dp)) {
                        Icon(Icons.AutoMirrored.Filled.ArrowBack, contentDescription = "Close Manga Reader")
                    }
                },
                actions = {
                    if (hasMangaServer) {
                        IconButton(onClick = onRefresh, modifier = Modifier.size(48.dp)) {
                            Icon(Icons.Default.Refresh, contentDescription = "Refresh Manga Library")
                        }
                    }
                }
            )
        }
    ) { padding ->
        Column(
            modifier = Modifier
                .fillMaxSize()
                .padding(padding)
                .padding(horizontal = 16.dp),
            verticalArrangement = Arrangement.spacedBy(12.dp)
        ) {
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.spacedBy(8.dp)
            ) {
                Button(
                    onClick = onPickLocalCbz,
                    shape = RoundedCornerShape(14.dp),
                    modifier = Modifier
                        .weight(1f)
                        .heightIn(min = 48.dp)
                        .testTag("aero_manga_open_cbz_btn")
                ) {
                    Icon(Icons.Default.FolderOpen, contentDescription = null, modifier = Modifier.size(18.dp))
                    Spacer(modifier = Modifier.width(8.dp))
                    Text("Open Local CBZ / ZIP", fontWeight = FontWeight.Bold)
                }
            }

            OutlinedTextField(
                value = filterQuery,
                onValueChange = { filterQuery = it },
                placeholder = { Text("Search manga or local CBZ...") },
                leadingIcon = { Icon(Icons.Default.Search, contentDescription = null) },
                singleLine = true,
                shape = RoundedCornerShape(14.dp),
                modifier = Modifier
                    .fillMaxWidth()
                    .testTag("aero_manga_search_input")
            )

            if (isLoading && combined.isEmpty()) {
                Box(modifier = Modifier.fillMaxSize(), contentAlignment = Alignment.Center) {
                    CircularProgressIndicator()
                }
            } else if (!errorMessage.isNullOrBlank() && combined.isEmpty()) {
                Box(modifier = Modifier.fillMaxSize(), contentAlignment = Alignment.Center) {
                    Text(errorMessage, color = MaterialTheme.colorScheme.error)
                }
            } else if (combined.isEmpty()) {
                Box(modifier = Modifier.fillMaxSize(), contentAlignment = Alignment.Center) {
                    Column(
                        horizontalAlignment = Alignment.CenterHorizontally,
                        verticalArrangement = Arrangement.spacedBy(8.dp)
                    ) {
                        Icon(
                            imageVector = Icons.AutoMirrored.Filled.MenuBook,
                            contentDescription = null,
                            tint = MaterialTheme.colorScheme.primary,
                            modifier = Modifier.size(44.dp)
                        )
                        Text(
                            text = "Tap \"Open Local CBZ / ZIP\" or connect a Seanime server to read manga.",
                            style = MaterialTheme.typography.bodyMedium,
                            color = MaterialTheme.colorScheme.onSurfaceVariant
                        )
                    }
                }
            } else {
                LazyColumn(
                    modifier = Modifier.weight(1f),
                    verticalArrangement = Arrangement.spacedBy(10.dp),
                    contentPadding = PaddingValues(bottom = 24.dp)
                ) {
                    items(combined, key = { it.id }) { entry ->
                        Surface(
                            shape = RoundedCornerShape(16.dp),
                            color = MaterialTheme.colorScheme.surfaceContainerHigh,
                            modifier = Modifier
                                .fillMaxWidth()
                                .clip(RoundedCornerShape(16.dp))
                                .clickable { onSelectManga(entry) }
                                .testTag("aero_manga_entry_${entry.id}")
                        ) {
                            Row(
                                modifier = Modifier.padding(12.dp),
                                horizontalArrangement = Arrangement.spacedBy(12.dp),
                                verticalAlignment = Alignment.CenterVertically
                            ) {
                                if (!entry.coverUrl.isNullOrBlank()) {
                                    DiscoverAsyncImage(
                                        imageUrl = entry.coverUrl,
                                        title = entry.title,
                                        categoryLabel = "Manga",
                                        modifier = Modifier
                                            .size(width = 56.dp, height = 80.dp)
                                            .clip(RoundedCornerShape(10.dp))
                                    )
                                } else {
                                    Surface(
                                        shape = RoundedCornerShape(10.dp),
                                        color = MaterialTheme.colorScheme.primaryContainer,
                                        modifier = Modifier.size(width = 56.dp, height = 80.dp)
                                    ) {
                                        Box(contentAlignment = Alignment.Center) {
                                            Icon(
                                                imageVector = Icons.AutoMirrored.Filled.MenuBook,
                                                contentDescription = entry.title,
                                                tint = MaterialTheme.colorScheme.onPrimaryContainer
                                            )
                                        }
                                    }
                                }
                                Column(
                                    modifier = Modifier.weight(1f),
                                    verticalArrangement = Arrangement.spacedBy(4.dp)
                                ) {
                                    Text(
                                        text = entry.title,
                                        style = MaterialTheme.typography.titleSmall,
                                        fontWeight = FontWeight.Bold,
                                        maxLines = 2,
                                        overflow = TextOverflow.Ellipsis
                                    )
                                    Text(
                                        text = buildString {
                                            append(if (entry.sourceMode == AeroMangaSourceMode.LOCAL_CBZ) "Local CBZ" else "Server Manga")
                                            append(" • ${entry.statusLabel}")
                                            if (entry.progressChapter > 0) append(" • Ch ${entry.progressChapter}")
                                        },
                                        style = MaterialTheme.typography.labelSmall,
                                        color = MaterialTheme.colorScheme.primary
                                    )
                                    if (entry.description.isNotBlank()) {
                                        Text(
                                            text = entry.description,
                                            style = MaterialTheme.typography.bodySmall,
                                            color = MaterialTheme.colorScheme.onSurfaceVariant,
                                            maxLines = 2,
                                            overflow = TextOverflow.Ellipsis
                                        )
                                    }
                                }
                                Icon(
                                    imageVector = Icons.Default.ChevronRight,
                                    contentDescription = "Open ${entry.title}",
                                    tint = MaterialTheme.colorScheme.onSurfaceVariant
                                )
                            }
                        }
                    }
                }
            }
        }
    }
}

@OptIn(ExperimentalMaterial3Api::class)
@Composable
private fun AeroMangaChaptersListView(
    manga: AeroMangaEntry,
    chapters: List<AeroMangaChapter>,
    isLoading: Boolean,
    errorMessage: String?,
    onBack: () -> Unit,
    onSelectChapter: (AeroMangaChapter) -> Unit,
    onDismiss: () -> Unit
) {
    Scaffold(
        topBar = {
            TopAppBar(
                title = {
                    Text(
                        text = manga.title,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis,
                        fontWeight = FontWeight.ExtraBold
                    )
                },
                navigationIcon = {
                    IconButton(onClick = onBack, modifier = Modifier.size(48.dp)) {
                        Icon(Icons.AutoMirrored.Filled.ArrowBack, contentDescription = "Back to Manga Library")
                    }
                },
                actions = {
                    IconButton(onClick = onDismiss, modifier = Modifier.size(48.dp)) {
                        Icon(Icons.Default.Close, contentDescription = "Close Manga Reader")
                    }
                }
            )
        }
    ) { padding ->
        Column(
            modifier = Modifier
                .fillMaxSize()
                .padding(padding)
                .padding(horizontal = 16.dp),
            verticalArrangement = Arrangement.spacedBy(10.dp)
        ) {
            when {
                isLoading -> {
                    Box(modifier = Modifier.fillMaxSize(), contentAlignment = Alignment.Center) {
                        CircularProgressIndicator()
                    }
                }
                !errorMessage.isNullOrBlank() -> {
                    Box(modifier = Modifier.fillMaxSize(), contentAlignment = Alignment.Center) {
                        Text(errorMessage, color = MaterialTheme.colorScheme.error)
                    }
                }
                chapters.isEmpty() -> {
                    Box(modifier = Modifier.fillMaxSize(), contentAlignment = Alignment.Center) {
                        Text("No chapters found for ${manga.title}.", color = MaterialTheme.colorScheme.onSurfaceVariant)
                    }
                }
                else -> {
                    LazyColumn(
                        verticalArrangement = Arrangement.spacedBy(8.dp),
                        contentPadding = PaddingValues(bottom = 24.dp)
                    ) {
                        items(chapters, key = { it.id }) { ch ->
                            val isRead = ch.chapterNumber <= manga.progressChapter
                            Surface(
                                shape = RoundedCornerShape(14.dp),
                                color = if (isRead) MaterialTheme.colorScheme.surfaceContainerLow
                                else MaterialTheme.colorScheme.surfaceContainerHigh,
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .clip(RoundedCornerShape(14.dp))
                                    .clickable { onSelectChapter(ch) }
                                    .testTag("aero_manga_chapter_${ch.id}")
                            ) {
                                Row(
                                    modifier = Modifier.padding(14.dp),
                                    verticalAlignment = Alignment.CenterVertically,
                                    horizontalArrangement = Arrangement.SpaceBetween
                                ) {
                                    Column(modifier = Modifier.weight(1f)) {
                                        Text(
                                            text = ch.title,
                                            style = MaterialTheme.typography.titleSmall,
                                            fontWeight = FontWeight.Bold,
                                            maxLines = 1,
                                            overflow = TextOverflow.Ellipsis
                                        )
                                        Text(
                                            text = "Chapter ${ch.numberLabel}" +
                                                (ch.providerId.takeIf { it.isNotBlank() }?.let { " • $it" } ?: ""),
                                            style = MaterialTheme.typography.labelSmall,
                                            color = MaterialTheme.colorScheme.onSurfaceVariant
                                        )
                                    }
                                    if (isRead) {
                                        Icon(
                                            imageVector = Icons.Default.CheckCircle,
                                            contentDescription = "Read",
                                            tint = MaterialTheme.colorScheme.primary,
                                            modifier = Modifier.size(18.dp)
                                        )
                                    }
                                }
                            }
                        }
                    }
                }
            }
        }
    }
}

@OptIn(ExperimentalMaterial3Api::class)
@Composable
private fun AeroActiveMangaPageViewer(
    manga: AeroMangaEntry,
    chapters: List<AeroMangaChapter>,
    currentChapter: AeroMangaChapter?,
    pages: List<AeroMangaPage>,
    isLoading: Boolean,
    layout: AeroMangaReaderLayout,
    controlsVisible: Boolean,
    initialPageIndex: Int,
    onToggleControls: () -> Unit,
    onChangeLayout: (AeroMangaReaderLayout) -> Unit,
    onSelectChapter: (AeroMangaChapter) -> Unit,
    onMarkChapterRead: () -> Unit,
    onSavePageProgress: (Int) -> Unit,
    onBack: () -> Unit
) {
    val safeInitial = initialPageIndex.coerceIn(0, (pages.size - 1).coerceAtLeast(0))
    val webtoonListState = rememberLazyListState(initialFirstVisibleItemIndex = safeInitial)
    val pagerState = rememberPagerState(initialPage = safeInitial, pageCount = { pages.size.coerceAtLeast(1) })
    val scope = rememberCoroutineScope()

    val currentPageIndex by remember(layout, webtoonListState, pagerState, pages.size) {
        derivedStateOf {
            when (layout) {
                AeroMangaReaderLayout.WEBTOON_VERTICAL -> webtoonListState.firstVisibleItemIndex
                AeroMangaReaderLayout.PAGED_LTR -> pagerState.currentPage
                AeroMangaReaderLayout.MANGA_RTL -> ((pages.size - 1) - pagerState.currentPage).coerceAtLeast(0)
            }.coerceIn(0, (pages.size - 1).coerceAtLeast(0))
        }
    }

    LaunchedEffect(currentPageIndex) {
        if (pages.isNotEmpty()) {
            onSavePageProgress(currentPageIndex)
        }
    }

    val currentChIdx = remember(chapters, currentChapter) {
        chapters.indexOfFirst { it.id == currentChapter?.id }
    }
    val prevChapter = if (currentChIdx > 0) chapters.getOrNull(currentChIdx - 1) else null
    val nextChapter = if (currentChIdx >= 0 && currentChIdx + 1 < chapters.size) chapters.getOrNull(currentChIdx + 1) else null

    Box(
        modifier = Modifier
            .fillMaxSize()
            .background(MaterialTheme.colorScheme.background)
            .testTag("aero_manga_active_viewer")
    ) {
        when {
            isLoading -> {
                Box(modifier = Modifier.fillMaxSize(), contentAlignment = Alignment.Center) {
                    CircularProgressIndicator()
                }
            }
            pages.isEmpty() -> {
                Box(modifier = Modifier.fillMaxSize(), contentAlignment = Alignment.Center) {
                    Text("No pages available for this chapter.", color = MaterialTheme.colorScheme.onSurfaceVariant)
                }
            }
            layout == AeroMangaReaderLayout.WEBTOON_VERTICAL -> {
                LazyColumn(
                    state = webtoonListState,
                    modifier = Modifier
                        .fillMaxSize()
                        .pointerInput(Unit) {
                            detectTapGestures(onTap = { onToggleControls() })
                        }
                ) {
                    itemsIndexed(pages, key = { idx, p -> "${idx}_${p.localZipEntryName ?: p.imageUrl}" }) { _, page ->
                        AeroMangaSinglePageImage(
                            page = page,
                            contentScale = ContentScale.FillWidth,
                            modifier = Modifier.fillMaxWidth()
                        )
                    }
                }
            }
            else -> {
                val orderedPages = remember(pages, layout) {
                    if (layout == AeroMangaReaderLayout.MANGA_RTL) pages.reversed() else pages
                }
                HorizontalPager(
                    state = pagerState,
                    modifier = Modifier
                        .fillMaxSize()
                        .pointerInput(Unit) {
                            detectTapGestures(onTap = { onToggleControls() })
                        }
                ) { pageIdx ->
                    val page = orderedPages.getOrNull(pageIdx)
                    if (page != null) {
                        Box(
                            modifier = Modifier.fillMaxSize(),
                            contentAlignment = Alignment.Center
                        ) {
                            AeroMangaSinglePageImage(
                                page = page,
                                contentScale = ContentScale.Fit,
                                modifier = Modifier.fillMaxSize()
                            )
                        }
                    }
                }
            }
        }

        if (controlsVisible) {
            TopAppBar(
                colors = TopAppBarDefaults.topAppBarColors(
                    containerColor = MaterialTheme.colorScheme.surface.copy(alpha = 0.92f)
                ),
                title = {
                    Column {
                        Text(
                            text = manga.title,
                            style = MaterialTheme.typography.titleSmall,
                            fontWeight = FontWeight.Bold,
                            maxLines = 1,
                            overflow = TextOverflow.Ellipsis
                        )
                        Text(
                            text = currentChapter?.title ?: "Page ${currentPageIndex + 1} / ${pages.size}",
                            style = MaterialTheme.typography.labelSmall,
                            color = MaterialTheme.colorScheme.onSurfaceVariant
                        )
                    }
                },
                navigationIcon = {
                    IconButton(onClick = onBack, modifier = Modifier.size(48.dp)) {
                        Icon(Icons.AutoMirrored.Filled.ArrowBack, contentDescription = "Back")
                    }
                },
                actions = {
                    if (manga.sourceMode == AeroMangaSourceMode.SERVER_MANGA && currentChapter != null) {
                        TextButton(
                            onClick = onMarkChapterRead,
                            modifier = Modifier.testTag("aero_manga_mark_read_btn")
                        ) {
                            Icon(Icons.Default.DoneAll, contentDescription = null, modifier = Modifier.size(16.dp))
                            Spacer(modifier = Modifier.width(4.dp))
                            Text("Sync Ch", fontWeight = FontWeight.Bold, fontSize = 12.sp)
                        }
                    }
                },
                modifier = Modifier.align(Alignment.TopCenter)
            )

            Surface(
                color = MaterialTheme.colorScheme.surface.copy(alpha = 0.94f),
                shape = RoundedCornerShape(topStart = 20.dp, topEnd = 20.dp),
                modifier = Modifier
                    .align(Alignment.BottomCenter)
                    .fillMaxWidth()
                    .navigationBarsPadding()
            ) {
                Column(
                    modifier = Modifier.padding(horizontal = 14.dp, vertical = 10.dp),
                    verticalArrangement = Arrangement.spacedBy(8.dp)
                ) {
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.SpaceBetween,
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        Text(
                            text = if (pages.isNotEmpty()) "Page ${currentPageIndex + 1} of ${pages.size}" else "Loading...",
                            style = MaterialTheme.typography.labelMedium,
                            fontWeight = FontWeight.Bold
                        )
                        LazyRow(horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                            items(AeroMangaReaderLayout.entries) { mode ->
                                FilterChip(
                                    selected = layout == mode,
                                    onClick = { onChangeLayout(mode) },
                                    label = { Text(mode.label, fontSize = 11.sp) }
                                )
                            }
                        }
                    }
                    if (chapters.size > 1) {
                        Row(
                            modifier = Modifier.fillMaxWidth(),
                            horizontalArrangement = Arrangement.spacedBy(8.dp)
                        ) {
                            OutlinedButton(
                                onClick = { prevChapter?.let(onSelectChapter) },
                                enabled = prevChapter != null,
                                modifier = Modifier.weight(1f).heightIn(min = 44.dp)
                            ) {
                                Text("Prev Chapter", fontSize = 12.sp)
                            }
                            FilledTonalButton(
                                onClick = { nextChapter?.let(onSelectChapter) },
                                enabled = nextChapter != null,
                                modifier = Modifier.weight(1f).heightIn(min = 44.dp)
                            ) {
                                Text("Next Chapter", fontSize = 12.sp, fontWeight = FontWeight.Bold)
                            }
                        }
                    } else if (layout != AeroMangaReaderLayout.WEBTOON_VERTICAL && pages.size > 1) {
                        Slider(
                            value = currentPageIndex.toFloat(),
                            onValueChange = { target ->
                                val idx = target.toInt().coerceIn(0, pages.size - 1)
                                scope.launch {
                                    val pagerTarget = if (layout == AeroMangaReaderLayout.MANGA_RTL) {
                                        (pages.size - 1) - idx
                                    } else {
                                        idx
                                    }
                                    pagerState.scrollToPage(pagerTarget)
                                }
                            },
                            valueRange = 0f..(pages.size - 1).toFloat()
                        )
                    }
                }
            }
        }
    }
}

@Composable
private fun AeroMangaSinglePageImage(
    page: AeroMangaPage,
    contentScale: ContentScale,
    modifier: Modifier = Modifier
) {
    val context = LocalContext.current
    var zoomed by remember(page.index, page.localZipEntryName, page.imageUrl) { mutableStateOf(false) }

    val zoomModifier = modifier.graphicsLayer(
        scaleX = if (zoomed) 1.75f else 1f,
        scaleY = if (zoomed) 1.75f else 1f
    ).pointerInput(page.index) {
        detectTapGestures(onDoubleTap = { zoomed = !zoomed })
    }

    if (!page.localArchiveUri.isNullOrBlank() && !page.localZipEntryName.isNullOrBlank()) {
        var bitmap by remember(page.localArchiveUri, page.localZipEntryName) { mutableStateOf<Bitmap?>(null) }
        LaunchedEffect(page.localArchiveUri, page.localZipEntryName) {
            bitmap = LocalCbzReaderEngine.decodeLocalCbzPageBitmap(
                context = context,
                uriString = page.localArchiveUri,
                entryName = page.localZipEntryName
            )
        }
        val currentBmp = bitmap
        if (currentBmp != null) {
            Image(
                bitmap = currentBmp.asImageBitmap(),
                contentDescription = "Manga Page ${page.index + 1}",
                contentScale = contentScale,
                modifier = zoomModifier.heightIn(min = 240.dp)
            )
        } else {
            Box(
                modifier = modifier
                    .fillMaxWidth()
                    .height(340.dp),
                contentAlignment = Alignment.Center
            ) {
                CircularProgressIndicator(modifier = Modifier.size(24.dp))
            }
        }
    } else if (!page.imageUrl.isNullOrBlank()) {
        val request = remember(page.imageUrl, page.httpHeaders) {
            ImageRequest.Builder(context)
                .data(page.imageUrl)
                .apply {
                    page.httpHeaders.forEach { (k, v) -> addHeader(k, v) }
                }
                .crossfade(true)
                .build()
        }
        AsyncImage(
            model = request,
            contentDescription = "Manga Page ${page.index + 1}",
            contentScale = contentScale,
            modifier = zoomModifier.heightIn(min = 240.dp)
        )
    }
}
