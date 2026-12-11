package com.telegramplus.ui.screens

import android.net.Uri
import androidx.activity.compose.BackHandler
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.PickVisualMediaRequest
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.aspectRatio
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.LazyRow
import androidx.compose.foundation.lazy.itemsIndexed
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.rounded.KeyboardArrowLeft
import androidx.compose.material.icons.automirrored.rounded.PlaylistAdd
import androidx.compose.material.icons.rounded.Add
import androidx.compose.material.icons.rounded.BookmarkAdded
import androidx.compose.material.icons.rounded.BookmarkBorder
import androidx.compose.material.icons.rounded.Category
import androidx.compose.material.icons.rounded.Check
import androidx.compose.material.icons.rounded.CheckCircle
import androidx.compose.material.icons.rounded.Cloud
import androidx.compose.material.icons.rounded.ContentCut
import androidx.compose.material.icons.rounded.DeleteOutline
import androidx.compose.material.icons.rounded.Download
import androidx.compose.material.icons.rounded.Edit
import androidx.compose.material.icons.rounded.FolderOpen
import androidx.compose.material.icons.rounded.GridView
import androidx.compose.material.icons.rounded.History
import androidx.compose.material.icons.rounded.Image
import androidx.compose.material.icons.rounded.MoreHoriz
import androidx.compose.material.icons.rounded.MoreVert
import androidx.compose.material.icons.rounded.Movie
import androidx.compose.material.icons.rounded.PlayArrow
import androidx.compose.material.icons.rounded.RadioButtonUnchecked
import androidx.compose.material.icons.rounded.Tune
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.DropdownMenu
import androidx.compose.material3.DropdownMenuItem
import androidx.compose.material3.FilterChip
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.LinearProgressIndicator
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import kotlinx.coroutines.launch
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.drawBehind
import androidx.compose.ui.geometry.CornerRadius
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.graphics.PathEffect
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import coil.compose.AsyncImage
import com.telegramplus.data.local.MovieCategoryEntity
import com.telegramplus.data.local.MovieEntity
import com.telegramplus.data.local.OfflineVaultEntity
import com.telegramplus.data.local.TelegramVfsFileEntity
import com.telegramplus.data.local.TransferTaskEntity
import com.telegramplus.data.local.VirtualEpisodeEntity
import com.telegramplus.data.local.WatchedArchiveEntity
import com.telegramplus.engine.GlobalTransferTelemetry
import com.telegramplus.ui.components.AnimatedTelegramTvBadge
import com.telegramplus.ui.components.OfflineVaultStatusButton
import com.telegramplus.ui.components.TelegramVaultDownloadState
import com.telegramplus.ui.components.TelegramVideoPickerSheet
import com.telegramplus.ui.components.VaultDownloadStage
import com.telegramplus.ui.components.VideoSourcePickerBottomSheet
import com.telegramplus.ui.components.resolveTelegramVaultDownloadState
import com.telegramplus.ui.theme.DisplayFontFamily
import com.telegramplus.ui.theme.HeroSlateTop
import com.telegramplus.ui.theme.MonoFontFamily
import com.telegramplus.ui.theme.TurboEmerald
import com.telegramplus.ui.theme.TvBlue
import com.telegramplus.ui.theme.TvBrandBlue
import com.telegramplus.ui.viewmodel.TelegramVideoPickerState
import com.telegramplus.util.Formatters
import java.io.File
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale

@Composable
fun MoviesScreen(
    categories: List<MovieCategoryEntity>,
    movies: List<MovieEntity>,
    allVirtualEpisodes: List<VirtualEpisodeEntity>,
    watchedArchive: List<WatchedArchiveEntity>,
    hasActiveAudio: Boolean,
    telegramPickerState: TelegramVideoPickerState,
    offlineVaultItems: List<OfflineVaultEntity> = emptyList(),
    transfers: List<TransferTaskEntity> = emptyList(),
    telemetry: GlobalTransferTelemetry = GlobalTransferTelemetry(),
    initialSelectedMovieId: String? = null,
    onConsumeInitialMovie: () -> Unit = {},
    openAddMovieRequest: Boolean = false,
    onConsumeAddMovieRequest: () -> Unit = {},
    onOpenTelegramPicker: () -> Unit,
    onCloseTelegramPicker: () -> Unit,
    onOpenTelegramPickerFolder: (TelegramVfsFileEntity) -> Unit,
    onTelegramPickerBreadcrumb: (Int) -> Unit,
    onCreateCategory: (String) -> Unit,
    onRenameCategory: (String, String) -> Unit,
    onDeleteCategory: (String) -> Unit,
    onAddTelegramMovie: (file: TelegramVfsFileEntity, title: String, overview: String, categoryId: String?, virtualSegmentMinutes: Int?, customPosterUri: String?) -> Unit,
    onAddLocalMovie: (uri: Uri, title: String, overview: String, categoryId: String?, durationMs: Long, posterUri: Uri?, virtualSegmentMinutes: Int?) -> Unit,
    onAssignCategory: (movieId: String, categoryId: String?) -> Unit,
    onUpdateMovieDetails: (movieId: String, title: String, overview: String, posterUri: String?) -> Unit,
    onSplitVirtualEpisodes: (movieId: String, durationMs: Long, segmentMinutes: Int) -> Unit,
    onClearVirtualEpisodes: (movieId: String) -> Unit,
    onUpdateVirtualEpisodeMeta: (episodeId: String, title: String, description: String, coverUri: String?) -> Unit,
    onMarkVirtualEpisodeWatched: (episodeId: String, watched: Boolean) -> Unit,
    onPlayMovie: (MovieEntity, VirtualEpisodeEntity?) -> Unit,
    onDeleteMovie: (movieId: String) -> Unit,
    onAddToWatchedArchive: (MovieEntity, categoryName: String?) -> Unit,
    onAddManualWatchedArchive: (title: String, durationMinutes: Int, overview: String, posterUri: String?) -> Unit,
    onRemoveFromWatchedArchive: (archiveId: String) -> Unit,
    episodeDownloadProgress: Map<String, Float> = emptyMap(),
    episodeDownloadErrors: Map<String, String> = emptyMap(),
    onProbeMovieDuration: suspend (String) -> Long = { 0L },
    onDownloadVirtualEpisode: (MovieEntity, VirtualEpisodeEntity) -> Unit = { _, _ -> },
    onCancelVirtualEpisodeDownload: (String) -> Unit = {},
    onDeleteCachedVirtualEpisode: (String) -> Unit = {},
    onDownloadTelegramFile: (String) -> Unit = {},
    onCancelDownloadFile: (String) -> Unit = {},
    onWatchParty: (MovieEntity) -> Unit = {},
    onAddMovieToPlaylist: (MovieEntity) -> Unit = {}
) {
    val scheme = MaterialTheme.colorScheme
    var subTab by remember { mutableIntStateOf(0) } // 0 = Kütüphane, 1 = İzlenenler
    var selectedMovieId by remember { mutableStateOf<String?>(null) }
    var selectedCategoryFilterId by remember { mutableStateOf<String?>(null) }
    var showCategoryManager by remember { mutableStateOf(false) }
    var showSourceMenuSheet by remember { mutableStateOf(false) }
    var showAddMovieDialog by remember { mutableStateOf(false) }
    var showMovieTelegramPicker by remember { mutableStateOf(false) }
    var addPosterOverride by remember { mutableStateOf<String?>(null) }
    var editPosterOverride by remember { mutableStateOf<Pair<String, String?>?>(null) }
    var pendingTelegramFile by remember { mutableStateOf<TelegramVfsFileEntity?>(null) }
    var pendingLocalUri by remember { mutableStateOf<Uri?>(null) }
    var showManualArchiveDialog by remember { mutableStateOf(false) }

    LaunchedEffect(initialSelectedMovieId) {
        if (!initialSelectedMovieId.isNullOrBlank()) {
            selectedMovieId = initialSelectedMovieId
            onConsumeInitialMovie()
        }
    }

    LaunchedEffect(openAddMovieRequest) {
        if (openAddMovieRequest) {
            selectedMovieId = null
            subTab = 0
            showSourceMenuSheet = true
            onConsumeAddMovieRequest()
        }
    }

    val selectedMovie = remember(movies, selectedMovieId) {
        movies.firstOrNull { it.id == selectedMovieId }
    }

    val visibleMovies = remember(movies, selectedCategoryFilterId) {
        val catId = selectedCategoryFilterId
        if (catId == null) movies else movies.filter { it.categoryId == catId }
    }

    val localMoviePicker = rememberLauncherForActivityResult(
        contract = ActivityResultContracts.OpenDocument()
    ) { uri ->
        if (uri != null) {
            pendingTelegramFile = null
            pendingLocalUri = uri
            addPosterOverride = null
            showAddMovieDialog = true
        }
    }

    BackHandler(enabled = selectedMovie != null) {
        selectedMovieId = null
    }

    Box(
        modifier = Modifier
            .fillMaxSize()
            .background(scheme.background)
    ) {
        if (selectedMovie != null) {
            val episodes = remember(allVirtualEpisodes, selectedMovie.id) {
                allVirtualEpisodes.filter { it.movieId == selectedMovie.id }.sortedBy { it.episodeNumber }
            }
            val catName = categories.firstOrNull { it.id == selectedMovie.categoryId }?.name
            val isArchived = remember(watchedArchive, selectedMovie.title) {
                watchedArchive.any { it.title.equals(selectedMovie.title, ignoreCase = true) }
            }
            MovieDetailScreen(
                movie = selectedMovie,
                categoryName = catName,
                categories = categories,
                episodes = episodes,
                isArchived = isArchived,
                offlineVaultItems = offlineVaultItems,
                transfers = transfers,
                telemetry = telemetry,
                bottomExtraPadding = if (hasActiveAudio) 172.dp else 108.dp,
                externalEditPoster = editPosterOverride?.takeIf { it.first == selectedMovie.id }?.second,
                hasExternalEditPoster = editPosterOverride?.first == selectedMovie.id,
                onConsumeExternalEditPoster = { editPosterOverride = null },
                onBack = { selectedMovieId = null },
                onPlayFullOrResume = {
                    val targetEp = episodes.firstOrNull { !it.isWatched && it.lastPositionMs > it.startMs + 1_500L }
                        ?: episodes.firstOrNull { !it.isWatched }
                        ?: episodes.firstOrNull()
                    onPlayMovie(selectedMovie, targetEp)
                },
                onPlayEpisode = { ep -> onPlayMovie(selectedMovie, ep) },
                onAssignCategory = { cId -> onAssignCategory(selectedMovie.id, cId) },
                onUpdateDetails = { t, o, p -> onUpdateMovieDetails(selectedMovie.id, t, o, p) },
                onSplitEpisodes = { durMs, mins -> onSplitVirtualEpisodes(selectedMovie.id, durMs, mins) },
                onClearEpisodes = { onClearVirtualEpisodes(selectedMovie.id) },
                onUpdateEpisodeMeta = onUpdateVirtualEpisodeMeta,
                onToggleEpisodeWatched = onMarkVirtualEpisodeWatched,
                episodeDownloadProgress = episodeDownloadProgress,
                episodeDownloadErrors = episodeDownloadErrors,
                onProbeMovieDuration = onProbeMovieDuration,
                onDownloadVirtualEpisode = onDownloadVirtualEpisode,
                onCancelVirtualEpisodeDownload = onCancelVirtualEpisodeDownload,
                onDeleteCachedVirtualEpisode = onDeleteCachedVirtualEpisode,
                onArchiveWatched = { onAddToWatchedArchive(selectedMovie, catName) },
                onDeleteMovie = {
                    onDeleteMovie(selectedMovie.id)
                    selectedMovieId = null
                },
                onDownloadTelegramFile = onDownloadTelegramFile,
                onCancelDownloadFile = onCancelDownloadFile,
                onWatchParty = { onWatchParty(selectedMovie) },
                onAddToPlaylist = { onAddMovieToPlaylist(selectedMovie) }
            )
        } else {
            Column(modifier = Modifier.fillMaxSize()) {
                // Header: "Filmler" + Circular Grid/Category Button + Blue Circular "+" Button
                Row(
                    modifier = Modifier
                        .fillMaxWidth()
                        .padding(start = 20.dp, end = 20.dp, top = 14.dp, bottom = 12.dp),
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.SpaceBetween
                ) {
                    Text(
                        text = "Filmler",
                        color = scheme.onBackground,
                        fontFamily = DisplayFontFamily,
                        fontSize = 32.sp,
                        fontWeight = FontWeight.ExtraBold
                    )

                    Row(horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                        IconButton(
                            onClick = { showCategoryManager = true },
                            modifier = Modifier
                                .size(42.dp)
                                .clip(CircleShape)
                                .background(
                                    if (selectedCategoryFilterId != null) TvBrandBlue.copy(alpha = 0.16f)
                                    else scheme.surfaceContainer
                                )
                                .border(
                                    1.dp,
                                    if (selectedCategoryFilterId != null) TvBrandBlue else scheme.outline,
                                    CircleShape
                                )
                                .testTag("manage_movie_categories_button")
                        ) {
                            Icon(
                                imageVector = Icons.Rounded.GridView,
                                contentDescription = "Kategoriler",
                                tint = if (selectedCategoryFilterId != null) TvBrandBlue else scheme.onSurface,
                                modifier = Modifier.size(20.dp)
                            )
                        }

                        IconButton(
                            onClick = {
                                if (subTab == 0) showSourceMenuSheet = true
                                else showManualArchiveDialog = true
                            },
                            modifier = Modifier
                                .size(42.dp)
                                .clip(CircleShape)
                                .background(TvBlue)
                                .testTag("add_movie_fab")
                        ) {
                            Icon(
                                imageVector = Icons.Rounded.Add,
                                contentDescription = if (subTab == 0) "İçerik Ekle" else "Arşive Ekle",
                                tint = Color.White,
                                modifier = Modifier.size(22.dp)
                            )
                        }
                    }
                }

                // 2-Segment Rounded Pill Selector: Kütüphane (X) | İzlenenler (Y)
                Surface(
                    color = scheme.surfaceContainer,
                    shape = RoundedCornerShape(24.dp),
                    border = BorderStroke(1.dp, scheme.outline),
                    modifier = Modifier
                        .fillMaxWidth()
                        .padding(horizontal = 20.dp)
                        .height(46.dp)
                ) {
                    Row(
                        modifier = Modifier
                            .fillMaxSize()
                            .padding(4.dp),
                        horizontalArrangement = Arrangement.spacedBy(4.dp)
                    ) {
                        PillTabOption(
                            label = "Kütüphane (${movies.size})",
                            selected = subTab == 0,
                            onClick = { subTab = 0 },
                            modifier = Modifier
                                .weight(1f)
                                .testTag("movies_tab_library")
                        )
                        PillTabOption(
                            label = "İzlenenler (${watchedArchive.size})",
                            selected = subTab == 1,
                            onClick = { subTab = 1 },
                            modifier = Modifier
                                .weight(1f)
                                .testTag("movies_tab_watched_archive")
                        )
                    }
                }

                Spacer(Modifier.height(14.dp))

                if (subTab == 1) {
                    WatchedArchiveView(
                        archive = watchedArchive,
                        bottomExtraPadding = if (hasActiveAudio) 172.dp else 108.dp,
                        onRemove = onRemoveFromWatchedArchive
                    )
                } else {
                    MovieLibraryView(
                        movies = visibleMovies,
                        episodes = allVirtualEpisodes,
                        bottomExtraPadding = if (hasActiveAudio) 172.dp else 108.dp,
                        onSelectMovie = { selectedMovieId = it.id },
                        onPlayMovie = onPlayMovie,
                        onOpenAddSheet = { showSourceMenuSheet = true },
                        onAddFromTelegram = {
                            showMovieTelegramPicker = true
                            onOpenTelegramPicker()
                        },
                        onAddFromLocal = { localMoviePicker.launch(arrayOf("video/*")) }
                    )
                }
            }
        }
    }

    if (showSourceMenuSheet) {
        VideoSourcePickerBottomSheet(
            title = "Kütüphaneye İçerik Ekle",
            onSelectTelegram = {
                showMovieTelegramPicker = true
                onOpenTelegramPicker()
            },
            onSelectLocal = {
                localMoviePicker.launch(arrayOf("video/*"))
            },
            onDismiss = { showSourceMenuSheet = false }
        )
    }

    if (showMovieTelegramPicker) {
        TelegramVideoPickerSheet(
            state = telegramPickerState,
            title = "TG TV+ Filmini Seç",
            multiSelect = false,
            onOpenFolder = onOpenTelegramPickerFolder,
            onBreadcrumbClick = onTelegramPickerBreadcrumb,
            onConfirmSelection = { picked ->
                val tgFile = picked.firstOrNull()
                showMovieTelegramPicker = false
                onCloseTelegramPicker()
                if (tgFile != null) {
                    pendingTelegramFile = tgFile
                    pendingLocalUri = null
                    addPosterOverride = null
                    showAddMovieDialog = true
                }
            },
            onDismiss = {
                showMovieTelegramPicker = false
                onCloseTelegramPicker()
            }
        )
    }

    if (showAddMovieDialog) {
        val tgFile = pendingTelegramFile
        val localUri = pendingLocalUri
        val defaultTitle = tgFile?.fileName?.substringBeforeLast('.').orEmpty()

        AddMovieConfigDialog(
            initialTitle = defaultTitle,
            initialDurationMs = 0L,
            categories = categories,
            externalPosterUri = addPosterOverride,
            onConsumeExternalPoster = { addPosterOverride = null },
            onConfirm = { title, overview, catId, splitMins, durationMinsInput, posterUriStr ->
                if (tgFile != null) {
                    onAddTelegramMovie(tgFile, title, overview, catId, splitMins, posterUriStr)
                } else if (localUri != null) {
                    onAddLocalMovie(
                        localUri,
                        title,
                        overview,
                        catId,
                        durationMinsInput.coerceAtLeast(0) * 60_000L,
                        posterUriStr?.let { Uri.parse(it) },
                        splitMins
                    )
                }
                showAddMovieDialog = false
                pendingTelegramFile = null
                pendingLocalUri = null
                addPosterOverride = null
            },
            onDismiss = {
                showAddMovieDialog = false
                pendingTelegramFile = null
                pendingLocalUri = null
                addPosterOverride = null
            }
        )
    }

    if (showCategoryManager) {
        CategoryManagerDialog(
            categories = categories,
            selectedFilterId = selectedCategoryFilterId,
            onSelectFilter = { catId ->
                selectedCategoryFilterId = catId
                showCategoryManager = false
            },
            onCreate = onCreateCategory,
            onRename = onRenameCategory,
            onDelete = { id ->
                if (selectedCategoryFilterId == id) selectedCategoryFilterId = null
                onDeleteCategory(id)
            },
            onDismiss = { showCategoryManager = false }
        )
    }

    if (showManualArchiveDialog) {
        AddManualArchiveDialog(
            onConfirm = { t, mins, ov ->
                onAddManualWatchedArchive(t, mins, ov, null)
                showManualArchiveDialog = false
            },
            onDismiss = { showManualArchiveDialog = false }
        )
    }
}

@Composable
private fun PillTabOption(
    label: String,
    selected: Boolean,
    onClick: () -> Unit,
    modifier: Modifier = Modifier
) {
    val scheme = MaterialTheme.colorScheme
    Surface(
        color = if (selected) scheme.surfaceContainerHighest else Color.Transparent,
        shape = RoundedCornerShape(20.dp),
        modifier = modifier
            .fillMaxSize()
            .clip(RoundedCornerShape(20.dp))
            .clickable(onClick = onClick)
    ) {
        Box(contentAlignment = Alignment.Center) {
            Text(
                text = label,
                color = if (selected) scheme.onSurface else scheme.onSurfaceVariant,
                fontSize = 13.sp,
                fontWeight = if (selected) FontWeight.SemiBold else FontWeight.Medium,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis
            )
        }
    }
}

@Composable
private fun MovieLibraryView(
    movies: List<MovieEntity>,
    episodes: List<VirtualEpisodeEntity>,
    bottomExtraPadding: Dp,
    onSelectMovie: (MovieEntity) -> Unit,
    onPlayMovie: (MovieEntity, VirtualEpisodeEntity?) -> Unit,
    onOpenAddSheet: () -> Unit,
    onAddFromTelegram: () -> Unit,
    onAddFromLocal: () -> Unit
) {
    val scheme = MaterialTheme.colorScheme
    if (movies.isEmpty()) {
        Box(
            modifier = Modifier
                .fillMaxSize()
                .padding(horizontal = 24.dp, vertical = 24.dp)
                .padding(bottom = bottomExtraPadding),
            contentAlignment = Alignment.Center
        ) {
            Column(
                horizontalAlignment = Alignment.CenterHorizontally,
                verticalArrangement = Arrangement.spacedBy(12.dp)
            ) {
                Icon(
                    imageVector = Icons.Rounded.Movie,
                    contentDescription = null,
                    tint = TvBrandBlue,
                    modifier = Modifier.size(54.dp)
                )
                Text(
                    text = "Film Kütüphaneniz Boş",
                    color = scheme.onBackground,
                    fontSize = 18.sp,
                    fontWeight = FontWeight.Bold
                )
                Text(
                    text = "TG TV+ bulutunuzdan veya cihazınızdan film ekleyip sanal bölümlere ayırabilirsiniz.",
                    color = scheme.onSurfaceVariant,
                    fontSize = 13.sp,
                    textAlign = TextAlign.Center
                )
                Spacer(Modifier.height(4.dp))
                Row(horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                    Button(
                        onClick = onAddFromTelegram,
                        shape = RoundedCornerShape(50),
                        colors = ButtonDefaults.buttonColors(
                            containerColor = scheme.onBackground,
                            contentColor = scheme.background
                        )
                    ) {
                        Icon(Icons.Rounded.Cloud, contentDescription = null, modifier = Modifier.size(16.dp))
                        Spacer(Modifier.width(6.dp))
                        Text("TG TV+", fontWeight = FontWeight.Bold)
                    }
                    OutlinedButton(
                        onClick = onAddFromLocal,
                        shape = RoundedCornerShape(50),
                        border = BorderStroke(1.dp, scheme.outline)
                    ) {
                        Icon(Icons.Rounded.FolderOpen, contentDescription = null, tint = scheme.onSurface, modifier = Modifier.size(16.dp))
                        Spacer(Modifier.width(6.dp))
                        Text("Cihaz", color = scheme.onSurface)
                    }
                }
            }
        }
        return
    }

    val featuredMovie = remember(movies, episodes) {
        movies.firstOrNull { m ->
            m.lastPositionMs >= 3_000L || episodes.any { ep -> ep.movieId == m.id && !ep.isWatched && ep.lastPositionMs > ep.startMs + 1_500L }
        } ?: movies.first()
    }
    val featuredEpisodes = remember(featuredMovie.id, episodes) {
        episodes.filter { it.movieId == featuredMovie.id }.sortedBy { it.episodeNumber }
    }
    val featuredActiveEp = remember(featuredEpisodes) {
        featuredEpisodes.firstOrNull { !it.isWatched && it.lastPositionMs > it.startMs + 1_500L }
            ?: featuredEpisodes.firstOrNull { !it.isWatched }
            ?: featuredEpisodes.firstOrNull()
    }

    // Build grid items: all movies + trailing "+ Film Ekle" dashed card
    val gridRows = remember(movies) {
        val entries: List<MovieEntity?> = movies + null
        entries.chunked(2)
    }

    LazyColumn(
        modifier = Modifier.fillMaxSize(),
        contentPadding = PaddingValues(
            start = 20.dp,
            end = 20.dp,
            top = 4.dp,
            bottom = bottomExtraPadding
        ),
        verticalArrangement = Arrangement.spacedBy(14.dp)
    ) {
        // Featured Hero Card matching screenshot
        item(key = "featured_movie_${featuredMovie.id}") {
            FeaturedMovieCard(
                movie = featuredMovie,
                activeEpisode = featuredActiveEp,
                onClick = { onSelectMovie(featuredMovie) }
            )
        }

        // Section title "Tüm Filmler"
        item(key = "all_movies_header") {
            Text(
                text = "Tüm Filmler",
                color = scheme.onBackground,
                fontSize = 20.sp,
                fontWeight = FontWeight.Bold,
                modifier = Modifier.padding(top = 6.dp)
            )
        }

        // 2-column grid of posters + trailing dashed "+ Film Ekle" card
        itemsIndexed(gridRows, key = { idx, _ -> "grid_row_$idx" }) { _, pair ->
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.spacedBy(14.dp)
            ) {
                pair.forEach { movieOrNull ->
                    if (movieOrNull != null) {
                        val epCount = episodes.count { it.movieId == movieOrNull.id }
                        MovieGridPosterCard(
                            movie = movieOrNull,
                            episodeCount = epCount,
                            onClick = { onSelectMovie(movieOrNull) },
                            modifier = Modifier.weight(1f)
                        )
                    } else {
                        AddMovieDashedCard(
                            onClick = onOpenAddSheet,
                            modifier = Modifier.weight(1f)
                        )
                    }
                }
                if (pair.size == 1) {
                    Spacer(modifier = Modifier.weight(1f))
                }
            }
        }
    }
}

@Composable
private fun FeaturedMovieCard(
    movie: MovieEntity,
    activeEpisode: VirtualEpisodeEntity?,
    onClick: () -> Unit
) {
    val scheme = MaterialTheme.colorScheme
    val epDur = activeEpisode?.let { (it.endMs - it.startMs).coerceAtLeast(0L) } ?: 0L
    val hasEpResume = activeEpisode != null && !activeEpisode.isWatched && activeEpisode.lastPositionMs > activeEpisode.startMs + 1_500L
    val hasMovieResume = movie.lastPositionMs >= 3_000L && movie.durationMs > 0L

    val progressFraction = when {
        hasEpResume && epDur > 0L ->
            ((activeEpisode!!.lastPositionMs - activeEpisode.startMs).toFloat() / epDur.toFloat()).coerceIn(0.02f, 1f)
        hasMovieResume ->
            (movie.lastPositionMs.toFloat() / movie.durationMs.toFloat()).coerceIn(0.02f, 1f)
        else -> 0f
    }

    val subtitle = when {
        hasEpResume ->
            "${activeEpisode!!.episodeNumber}. Bölüm • Kaldığı yer ${Formatters.formatDurationMillis(activeEpisode.lastPositionMs) ?: "00:00"}"
        movie.lastPositionMs >= 3_000L ->
            "Kaldığı yer ${Formatters.formatDurationMillis(movie.lastPositionMs) ?: "00:00"}"
        else ->
            listOfNotNull(
                formatMovieHoursMinutes(movie.durationMs),
                when (movie.sourceType) {
                    "TELEGRAM" -> "TG TV+"
                    else -> "Cihaz"
                }
            ).joinToString(" • ")
    }

    Box(
        modifier = Modifier
            .fillMaxWidth()
            .height(228.dp)
            .clip(RoundedCornerShape(24.dp))
            .background(
                Brush.verticalGradient(
                    listOf(Color(0xFF395870), Color(0xFF1F3446), Color(0xFF0C151E))
                )
            )
            .border(1.dp, scheme.outline, RoundedCornerShape(24.dp))
            .clickable(onClick = onClick)
            .testTag("featured_movie_card_${movie.id}")
    ) {
        if (!movie.posterUriOrUrl.isNullOrBlank()) {
            AsyncImage(
                model = movie.posterUriOrUrl,
                contentDescription = movie.title,
                contentScale = ContentScale.Crop,
                modifier = Modifier.fillMaxSize()
            )
        } else {
            MountainBackdropCanvas(modifier = Modifier.fillMaxSize())
        }

        Box(
            modifier = Modifier
                .fillMaxSize()
                .background(
                    Brush.verticalGradient(
                        listOf(Color.Transparent, Color(0x55000000), Color(0xE60B1117))
                    )
                )
        )

        Column(
            modifier = Modifier
                .align(Alignment.BottomStart)
                .fillMaxWidth()
                .padding(horizontal = 20.dp, vertical = 18.dp),
            verticalArrangement = Arrangement.spacedBy(4.dp)
        ) {
            Text(
                text = if (hasEpResume || movie.lastPositionMs >= 3_000L) "İZLEMEYE DEVAM ET" else "ÖNE ÇIKAN",
                color = Color(0xFFB4C0CF),
                fontSize = 11.sp,
                fontWeight = FontWeight.Bold,
                letterSpacing = 1.4.sp
            )
            Text(
                text = movie.title,
                color = Color.White,
                fontFamily = DisplayFontFamily,
                fontSize = 26.sp,
                fontWeight = FontWeight.ExtraBold,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis
            )
            if (subtitle.isNotBlank()) {
                Text(
                    text = subtitle,
                    color = Color(0xFFCBD4E1),
                    fontSize = 13.sp,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis
                )
            }
            Spacer(Modifier.height(8.dp))
            // Thin bottom progress bar with thumb dot matching screenshot
            Canvas(
                modifier = Modifier
                    .fillMaxWidth()
                    .height(8.dp)
            ) {
                val trackY = size.height / 2f
                drawLine(
                    color = Color(0x55FFFFFF),
                    start = Offset(0f, trackY),
                    end = Offset(size.width, trackY),
                    strokeWidth = 3.dp.toPx(),
                    cap = StrokeCap.Round
                )
                val fillW = (size.width * progressFraction).coerceAtLeast(if (progressFraction > 0f) 6.dp.toPx() else 0f)
                if (fillW > 0f) {
                    drawLine(
                        color = Color.White,
                        start = Offset(0f, trackY),
                        end = Offset(fillW, trackY),
                        strokeWidth = 3.dp.toPx(),
                        cap = StrokeCap.Round
                    )
                    drawCircle(
                        color = Color.White,
                        radius = 4.dp.toPx(),
                        center = Offset(fillW, trackY)
                    )
                }
            }
        }
    }
}

@Composable
private fun MovieGridPosterCard(
    movie: MovieEntity,
    episodeCount: Int,
    onClick: () -> Unit,
    modifier: Modifier = Modifier
) {
    val scheme = MaterialTheme.colorScheme
    Column(
        modifier = modifier
            .clickable(onClick = onClick)
            .testTag("movie_poster_card_${movie.id}")
    ) {
        Box(
            modifier = Modifier
                .fillMaxWidth()
                .aspectRatio(0.74f)
                .clip(RoundedCornerShape(20.dp))
                .background(
                    Brush.verticalGradient(
                        listOf(Color(0xFF4C718D), Color(0xFF213545), Color(0xFF0A1016))
                    )
                )
                .border(1.dp, scheme.outline, RoundedCornerShape(20.dp))
        ) {
            if (!movie.posterUriOrUrl.isNullOrBlank()) {
                AsyncImage(
                    model = movie.posterUriOrUrl,
                    contentDescription = movie.title,
                    contentScale = ContentScale.Crop,
                    modifier = Modifier.fillMaxSize()
                )
            } else {
                Text(
                    text = movie.title.uppercase(),
                    color = Color.White,
                    fontFamily = DisplayFontFamily,
                    fontSize = 20.sp,
                    fontWeight = FontWeight.ExtraBold,
                    lineHeight = 23.sp,
                    textAlign = TextAlign.Center,
                    maxLines = 3,
                    overflow = TextOverflow.Ellipsis,
                    modifier = Modifier
                        .align(Alignment.BottomCenter)
                        .padding(horizontal = 14.dp, vertical = 22.dp)
                )
            }

            if (episodeCount > 0) {
                Surface(
                    color = Color(0xCC0D1117),
                    shape = RoundedCornerShape(10.dp),
                    modifier = Modifier
                        .align(Alignment.TopEnd)
                        .padding(10.dp)
                ) {
                    Text(
                        text = "$episodeCount Bölüm",
                        color = Color.White,
                        fontSize = 11.sp,
                        fontWeight = FontWeight.Bold,
                        modifier = Modifier.padding(horizontal = 8.dp, vertical = 4.dp)
                    )
                }
            }
        }

        Spacer(Modifier.height(8.dp))
        Text(
            text = movie.title,
            color = scheme.onBackground,
            fontSize = 14.sp,
            fontWeight = FontWeight.SemiBold,
            maxLines = 1,
            overflow = TextOverflow.Ellipsis,
            modifier = Modifier.padding(horizontal = 8.dp)
        )
        val meta = listOfNotNull(
            formatMovieHoursMinutes(movie.durationMs),
            when (movie.sourceType) {
                "TELEGRAM" -> "TG TV+"
                else -> "Cihaz"
            }
        ).joinToString(" • ")
        if (meta.isNotBlank()) {
            Text(
                text = meta,
                color = scheme.onSurfaceVariant,
                fontSize = 12.sp,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis,
                modifier = Modifier.padding(horizontal = 8.dp)
            )
        }
    }
}

@Composable
private fun AddMovieDashedCard(
    onClick: () -> Unit,
    modifier: Modifier = Modifier
) {
    val scheme = MaterialTheme.colorScheme
    Column(modifier = modifier) {
        Box(
            modifier = Modifier
                .fillMaxWidth()
                .aspectRatio(0.74f)
                .clip(RoundedCornerShape(20.dp))
                .background(scheme.surfaceContainerLowest)
                .drawBehind {
                    val stroke = Stroke(
                        width = 1.4.dp.toPx(),
                        pathEffect = PathEffect.dashPathEffect(floatArrayOf(14f, 12f), 0f)
                    )
                    drawRoundRect(
                        color = scheme.outline,
                        cornerRadius = CornerRadius(20.dp.toPx(), 20.dp.toPx()),
                        style = stroke
                    )
                }
                .clickable(onClick = onClick)
                .testTag("add_movie_dashed_card"),
            contentAlignment = Alignment.Center
        ) {
            Column(
                horizontalAlignment = Alignment.CenterHorizontally,
                verticalArrangement = Arrangement.spacedBy(8.dp)
            ) {
                Icon(
                    imageVector = Icons.Rounded.Add,
                    contentDescription = "İçerik Ekle",
                    tint = scheme.onSurfaceVariant,
                    modifier = Modifier.size(26.dp)
                )
                Text(
                    text = "İçerik Ekle",
                    color = scheme.onSurfaceVariant,
                    fontSize = 14.sp,
                    fontWeight = FontWeight.Medium
                )
            }
        }
    }
}

@Composable
private fun MountainBackdropCanvas(modifier: Modifier = Modifier) {
    Canvas(modifier = modifier) {
        val w = size.width
        val h = size.height
        val mainPeak = Path().apply {
            moveTo(0f, h)
            lineTo(w * 0.49f, h * 0.38f)
            lineTo(w * 0.88f, h)
            close()
        }
        val sidePeak = Path().apply {
            moveTo(w * 0.45f, h)
            lineTo(w * 0.77f, h * 0.56f)
            lineTo(w, h * 0.88f)
            lineTo(w, h)
            close()
        }
        drawPath(mainPeak, color = Color(0xFF10202E).copy(alpha = 0.72f))
        drawPath(sidePeak, color = Color(0xFF142738).copy(alpha = 0.65f))
    }
}

@Composable
private fun MovieDetailScreen(
    movie: MovieEntity,
    categoryName: String?,
    categories: List<MovieCategoryEntity>,
    episodes: List<VirtualEpisodeEntity>,
    isArchived: Boolean,
    offlineVaultItems: List<OfflineVaultEntity>,
    transfers: List<TransferTaskEntity>,
    telemetry: GlobalTransferTelemetry,
    bottomExtraPadding: Dp,
    externalEditPoster: String?,
    hasExternalEditPoster: Boolean,
    onConsumeExternalEditPoster: () -> Unit,
    onBack: () -> Unit,
    onPlayFullOrResume: () -> Unit,
    onPlayEpisode: (VirtualEpisodeEntity) -> Unit,
    onAssignCategory: (String?) -> Unit,
    onUpdateDetails: (String, String, String?) -> Unit,
    onSplitEpisodes: (durationMs: Long, segmentMinutes: Int) -> Unit,
    onClearEpisodes: () -> Unit,
    onUpdateEpisodeMeta: (episodeId: String, title: String, description: String, coverUri: String?) -> Unit,
    onToggleEpisodeWatched: (episodeId: String, watched: Boolean) -> Unit,
    episodeDownloadProgress: Map<String, Float>,
    episodeDownloadErrors: Map<String, String>,
    onProbeMovieDuration: suspend (String) -> Long,
    onDownloadVirtualEpisode: (MovieEntity, VirtualEpisodeEntity) -> Unit,
    onCancelVirtualEpisodeDownload: (String) -> Unit,
    onDeleteCachedVirtualEpisode: (String) -> Unit,
    onArchiveWatched: () -> Unit,
    onDeleteMovie: () -> Unit,
    onDownloadTelegramFile: (String) -> Unit,
    onCancelDownloadFile: (String) -> Unit,
    onWatchParty: () -> Unit,
    onAddToPlaylist: () -> Unit = {}
) {
    val scheme = MaterialTheme.colorScheme
    val context = LocalContext.current
    var showOverflowMenu by remember { mutableStateOf(false) }
    var showSettingsSheetDialog by remember { mutableStateOf(false) }
    var showSplitDialog by remember { mutableStateOf(false) }
    var showCategoryAssignDialog by remember { mutableStateOf(false) }
    var editingEpisode by remember { mutableStateOf<VirtualEpisodeEntity?>(null) }
    var deleteCachedEpisodeCandidate by remember { mutableStateOf<VirtualEpisodeEntity?>(null) }
    var localCacheRevision by remember { mutableIntStateOf(0) }
    var editingMovie by remember { mutableStateOf(false) }
    var confirmDelete by remember { mutableStateOf(false) }

    val primaryEp = remember(episodes) {
        episodes.firstOrNull { !it.isWatched && it.lastPositionMs > it.startMs + 1_500L }
            ?: episodes.firstOrNull { !it.isWatched }
            ?: episodes.firstOrNull()
    }

    val resumePositionLabel = remember(movie.lastPositionMs, primaryEp) {
        when {
            primaryEp != null && !primaryEp.isWatched && primaryEp.lastPositionMs > primaryEp.startMs + 1_500L ->
                Formatters.formatDurationMillis(primaryEp.lastPositionMs)
            movie.lastPositionMs >= 3_000L ->
                Formatters.formatDurationMillis(movie.lastPositionMs)
            else -> null
        }
    }

    val telegramFileId = movie.driveFileId?.takeIf { movie.sourceType == "TELEGRAM" && it.isNotBlank() }
    val movieVaultState = remember(telegramFileId, offlineVaultItems, transfers, telemetry) {
        resolveTelegramVaultDownloadState(
            fileId = telegramFileId,
            offlineVaultItems = offlineVaultItems,
            transfers = transfers,
            telemetry = telemetry
        )
    }

    LazyColumn(
        modifier = Modifier
            .fillMaxSize()
            .background(scheme.background),
        contentPadding = PaddingValues(bottom = bottomExtraPadding),
        verticalArrangement = Arrangement.spacedBy(12.dp)
    ) {
        // Full-Width Hero Backdrop matching telegram-tv-film-indirme
        item(key = "movie_detail_hero") {
            Box(
                modifier = Modifier
                    .fillMaxWidth()
                    .background(
                        Brush.verticalGradient(
                            listOf(HeroSlateTop, Color(0xFF0E1B28), scheme.background)
                        )
                    )
            ) {
                if (!movie.posterUriOrUrl.isNullOrBlank()) {
                    AsyncImage(
                        model = movie.posterUriOrUrl,
                        contentDescription = movie.title,
                        contentScale = ContentScale.Crop,
                        modifier = Modifier.matchParentSize()
                    )
                } else {
                    MountainBackdropCanvas(modifier = Modifier.matchParentSize())
                }

                Box(
                    modifier = Modifier
                        .matchParentSize()
                        .background(
                            Brush.verticalGradient(
                                listOf(Color(0x55000000), Color(0xAA070E14), scheme.background)
                            )
                        )
                )

                Column(modifier = Modifier.fillMaxWidth()) {
                    Row(
                        modifier = Modifier
                            .fillMaxWidth()
                            .padding(horizontal = 16.dp, vertical = 14.dp),
                        horizontalArrangement = Arrangement.SpaceBetween,
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        IconButton(
                            onClick = onBack,
                            modifier = Modifier
                                .size(42.dp)
                                .clip(CircleShape)
                                .background(Color(0x66000000))
                                .border(1.dp, Color(0x33FFFFFF), CircleShape)
                        ) {
                            Icon(
                                imageVector = Icons.AutoMirrored.Rounded.KeyboardArrowLeft,
                                contentDescription = "Geri",
                                tint = Color.White,
                                modifier = Modifier.size(24.dp)
                            )
                        }

                        Box {
                            IconButton(
                                onClick = { showOverflowMenu = true },
                                modifier = Modifier
                                    .size(42.dp)
                                    .clip(CircleShape)
                                    .background(Color(0x66000000))
                                    .border(1.dp, Color(0x33FFFFFF), CircleShape)
                            ) {
                                Icon(
                                    imageVector = Icons.Rounded.MoreHoriz,
                                    contentDescription = "Seçenekler",
                                    tint = Color.White
                                )
                            }

                            DropdownMenu(
                                expanded = showOverflowMenu,
                                onDismissRequest = { showOverflowMenu = false },
                                containerColor = scheme.surfaceContainer
                            ) {
                                DropdownMenuItem(
                                    text = { Text("Bilgileri Düzenle", color = scheme.onSurface) },
                                    leadingIcon = { Icon(Icons.Rounded.Edit, contentDescription = null, tint = scheme.onSurface) },
                                    onClick = {
                                        showOverflowMenu = false
                                        editingMovie = true
                                    }
                                )
                                DropdownMenuItem(
                                    text = { Text("Sanal Bölümlere Ayır", color = scheme.onSurface) },
                                    leadingIcon = { Icon(Icons.Rounded.ContentCut, contentDescription = null, tint = scheme.onSurface) },
                                    onClick = {
                                        showOverflowMenu = false
                                        showSplitDialog = true
                                    }
                                )
                                if (categories.isNotEmpty()) {
                                    DropdownMenuItem(
                                        text = { Text("Kategori Ata (${categoryName ?: "Yok"})", color = scheme.onSurface) },
                                        leadingIcon = { Icon(Icons.Rounded.Category, contentDescription = null, tint = scheme.onSurface) },
                                        onClick = {
                                            showOverflowMenu = false
                                            showCategoryAssignDialog = true
                                        }
                                    )
                                }
                                DropdownMenuItem(
                                    text = { Text("Oynatma Listesine Ekle", color = scheme.onSurface) },
                                    leadingIcon = {
                                        Icon(
                                            Icons.AutoMirrored.Rounded.PlaylistAdd,
                                            contentDescription = null,
                                            tint = TvBrandBlue
                                        )
                                    },
                                    onClick = {
                                        showOverflowMenu = false
                                        onAddToPlaylist()
                                    }
                                )
                                DropdownMenuItem(
                                    text = { Text("Kütüphaneden Kaldır", color = scheme.error) },
                                    leadingIcon = { Icon(Icons.Rounded.DeleteOutline, contentDescription = null, tint = scheme.error) },
                                    onClick = {
                                        showOverflowMenu = false
                                        confirmDelete = true
                                    }
                                )
                            }
                        }
                    }

                    Spacer(Modifier.height(54.dp))

                    Column(
                        modifier = Modifier
                            .fillMaxWidth()
                            .padding(horizontal = 20.dp),
                        horizontalAlignment = Alignment.CenterHorizontally
                    ) {
                        AnimatedTelegramTvBadge(
                            key = movie.id,
                            fontSize = 20.sp
                        )
                        Spacer(Modifier.height(6.dp))
                        Text(
                            text = movie.title,
                            color = Color.White,
                            fontFamily = DisplayFontFamily,
                            fontSize = 32.sp,
                            fontWeight = FontWeight.ExtraBold,
                            textAlign = TextAlign.Center,
                            maxLines = 2,
                            overflow = TextOverflow.Ellipsis
                        )
                        Spacer(Modifier.height(6.dp))

                        val meta = listOfNotNull(
                            formatMovieHoursMinutes(movie.durationMs),
                            when (movie.sourceType) {
                                "TELEGRAM" -> "TG TV+"
                                else -> "Cihaz"
                            },
                            if (!movie.subtitleVttContent.isNullOrBlank() || !movie.subtitle2VttContent.isNullOrBlank()) "Türkçe Altyazılı" else null
                        ).joinToString(" • ")

                        if (meta.isNotBlank()) {
                            Text(
                                text = meta,
                                color = Color(0xFFC8D2E0),
                                fontSize = 13.sp,
                                maxLines = 1,
                                overflow = TextOverflow.Ellipsis
                            )
                        }

                        Spacer(Modifier.height(20.dp))

                        Button(
                            onClick = onPlayFullOrResume,
                            shape = RoundedCornerShape(50),
                            colors = ButtonDefaults.buttonColors(
                                containerColor = Color.White,
                                contentColor = Color.Black
                            ),
                            contentPadding = PaddingValues(vertical = 13.dp),
                            modifier = Modifier
                                .fillMaxWidth()
                                .height(50.dp)
                                .testTag("movie_play_button")
                        ) {
                            Icon(Icons.Rounded.PlayArrow, contentDescription = null, modifier = Modifier.size(22.dp))
                            Spacer(Modifier.width(6.dp))
                            val playLabel = if (resumePositionLabel != null) {
                                "Devam Et • $resumePositionLabel"
                            } else {
                                "Oynat"
                            }
                            Text(
                                text = playLabel,
                                fontSize = 15.sp,
                                fontWeight = FontWeight.Bold,
                                maxLines = 1,
                                overflow = TextOverflow.Ellipsis
                            )
                        }

                        Spacer(Modifier.height(12.dp))

                        // 3 Equal-Width Rounded Action Cards: Tümünü İndir | Listeme Ekle | Ayarlar
                        Row(
                            modifier = Modifier.fillMaxWidth(),
                            horizontalArrangement = Arrangement.spacedBy(10.dp)
                        ) {
                            Surface(
                                color = scheme.surfaceContainerLow,
                                shape = RoundedCornerShape(18.dp),
                                border = BorderStroke(1.dp, scheme.outline),
                                modifier = Modifier
                                    .weight(1f)
                                    .height(74.dp)
                                    .clip(RoundedCornerShape(18.dp))
                                    .clickable {
                                        if (telegramFileId != null) {
                                            when (movieVaultState.stage) {
                                                VaultDownloadStage.NOT_CACHED,
                                                VaultDownloadStage.FAILED -> onDownloadTelegramFile(telegramFileId)
                                                VaultDownloadStage.DOWNLOADING -> onCancelDownloadFile(telegramFileId)
                                                VaultDownloadStage.CACHED -> Unit
                                            }
                                        }
                                    }
                                    .testTag("movie_download_all_card")
                            ) {
                                Column(
                                    modifier = Modifier
                                        .fillMaxSize()
                                        .padding(horizontal = 6.dp, vertical = 10.dp),
                                    horizontalAlignment = Alignment.CenterHorizontally,
                                    verticalArrangement = Arrangement.Center
                                ) {
                                    when {
                                        telegramFileId == null -> {
                                            Icon(
                                                imageVector = Icons.Rounded.CheckCircle,
                                                contentDescription = null,
                                                tint = scheme.onSurfaceVariant,
                                                modifier = Modifier.size(22.dp)
                                            )
                                            Spacer(Modifier.height(6.dp))
                                            Text(
                                                text = "Cihazda",
                                                color = scheme.onSurface,
                                                fontSize = 12.sp,
                                                fontWeight = FontWeight.SemiBold,
                                                maxLines = 1
                                            )
                                        }
                                        movieVaultState.stage == VaultDownloadStage.CACHED -> {
                                            Icon(
                                                imageVector = Icons.Rounded.CheckCircle,
                                                contentDescription = null,
                                                tint = TvBrandBlue,
                                                modifier = Modifier.size(22.dp)
                                            )
                                            Spacer(Modifier.height(6.dp))
                                            Text(
                                                text = "İndirildi",
                                                color = scheme.onSurface,
                                                fontSize = 12.sp,
                                                fontWeight = FontWeight.SemiBold,
                                                maxLines = 1
                                            )
                                        }
                                        movieVaultState.stage == VaultDownloadStage.DOWNLOADING -> {
                                            CircularProgressIndicator(
                                                progress = { movieVaultState.progress },
                                                color = TvBrandBlue,
                                                trackColor = scheme.surfaceContainerHighest,
                                                strokeWidth = 2.5.dp,
                                                modifier = Modifier.size(22.dp)
                                            )
                                            Spacer(Modifier.height(6.dp))
                                            Text(
                                                text = "İptal Et",
                                                color = TvBrandBlue,
                                                fontSize = 12.sp,
                                                fontWeight = FontWeight.SemiBold,
                                                maxLines = 1
                                            )
                                        }
                                        else -> {
                                            Icon(
                                                imageVector = Icons.Rounded.Download,
                                                contentDescription = null,
                                                tint = scheme.onSurface,
                                                modifier = Modifier.size(22.dp)
                                            )
                                            Spacer(Modifier.height(6.dp))
                                            Text(
                                                text = "Tümünü İndir",
                                                color = scheme.onSurface,
                                                fontSize = 12.sp,
                                                fontWeight = FontWeight.SemiBold,
                                                maxLines = 1,
                                                overflow = TextOverflow.Ellipsis
                                            )
                                        }
                                    }
                                }
                            }

                            Surface(
                                color = scheme.surfaceContainerLow,
                                shape = RoundedCornerShape(18.dp),
                                border = BorderStroke(1.dp, scheme.outline),
                                modifier = Modifier
                                    .weight(1f)
                                    .height(74.dp)
                                    .clip(RoundedCornerShape(18.dp))
                                    .clickable(onClick = onArchiveWatched)
                                    .testTag("movie_add_watched_archive_button")
                            ) {
                                Column(
                                    modifier = Modifier
                                        .fillMaxSize()
                                        .padding(horizontal = 6.dp, vertical = 10.dp),
                                    horizontalAlignment = Alignment.CenterHorizontally,
                                    verticalArrangement = Arrangement.Center
                                ) {
                                    Icon(
                                        imageVector = if (isArchived) Icons.Rounded.BookmarkAdded else Icons.Rounded.BookmarkBorder,
                                        contentDescription = null,
                                        tint = if (isArchived) TurboEmerald else scheme.onSurface,
                                        modifier = Modifier.size(22.dp)
                                    )
                                    Spacer(Modifier.height(6.dp))
                                    Text(
                                        text = if (isArchived) "Listemde" else "Listeme Ekle",
                                        color = scheme.onSurface,
                                        fontSize = 12.sp,
                                        fontWeight = FontWeight.SemiBold,
                                        maxLines = 1,
                                        overflow = TextOverflow.Ellipsis
                                    )
                                }
                            }

                            Surface(
                                color = scheme.surfaceContainerLow,
                                shape = RoundedCornerShape(18.dp),
                                border = BorderStroke(1.dp, scheme.outline),
                                modifier = Modifier
                                    .weight(1f)
                                    .height(74.dp)
                                    .clip(RoundedCornerShape(18.dp))
                                    .clickable { showSettingsSheetDialog = true }
                                    .testTag("open_virtual_split_dialog_button")
                            ) {
                                Column(
                                    modifier = Modifier
                                        .fillMaxSize()
                                        .padding(horizontal = 6.dp, vertical = 10.dp),
                                    horizontalAlignment = Alignment.CenterHorizontally,
                                    verticalArrangement = Arrangement.Center
                                ) {
                                    Icon(
                                        imageVector = Icons.Rounded.Tune,
                                        contentDescription = null,
                                        tint = scheme.onSurface,
                                        modifier = Modifier.size(22.dp)
                                    )
                                    Spacer(Modifier.height(6.dp))
                                    Text(
                                        text = "Ayarlar",
                                        color = scheme.onSurface,
                                        fontSize = 12.sp,
                                        fontWeight = FontWeight.SemiBold,
                                        maxLines = 1
                                    )
                                }
                            }

                            Surface(
                                color = scheme.surfaceContainerLow,
                                shape = RoundedCornerShape(18.dp),
                                border = BorderStroke(1.dp, TvBrandBlue),
                                modifier = Modifier
                                    .weight(1f)
                                    .height(74.dp)
                                    .clip(RoundedCornerShape(18.dp))
                                    .clickable { onWatchParty() }
                                    .testTag("movie_watch_party_button")
                            ) {
                                Column(
                                    modifier = Modifier
                                        .fillMaxSize()
                                        .padding(horizontal = 6.dp, vertical = 10.dp),
                                    horizontalAlignment = Alignment.CenterHorizontally,
                                    verticalArrangement = Arrangement.Center
                                ) {
                                    Icon(
                                        imageVector = Icons.Rounded.PlayArrow,
                                        contentDescription = null,
                                        tint = TvBrandBlue,
                                        modifier = Modifier.size(22.dp)
                                    )
                                    Spacer(Modifier.height(6.dp))
                                    Text(
                                        text = "Birlikte İzle",
                                        color = scheme.onSurface,
                                        fontSize = 12.sp,
                                        fontWeight = FontWeight.SemiBold,
                                        maxLines = 1
                                    )
                                }
                            }
                        }

                        Spacer(Modifier.height(10.dp))

                        OutlinedButton(
                            onClick = { showSplitDialog = true },
                            shape = RoundedCornerShape(16.dp),
                            border = BorderStroke(1.dp, TvBrandBlue.copy(alpha = 0.6f)),
                            modifier = Modifier
                                .fillMaxWidth()
                                .height(48.dp)
                                .testTag("movie_detail_virtual_split_button")
                        ) {
                            Icon(
                                imageVector = Icons.Rounded.ContentCut,
                                contentDescription = null,
                                tint = TvBrandBlue,
                                modifier = Modifier.size(18.dp)
                            )
                            Spacer(Modifier.width(8.dp))
                            Text(
                                text = if (episodes.isEmpty()) "Sanal Bölümlere Ayır" else "Sanal Bölümleri Düzenle (${episodes.size} Bölüm)",
                                color = scheme.onSurface,
                                fontSize = 14.sp,
                                fontWeight = FontWeight.SemiBold
                            )
                        }
                    }
                }
            }
        }

        // Episodes Section Header + Cards
        if (episodes.isNotEmpty()) {
            item(key = "episodes_header") {
                Row(
                    modifier = Modifier
                        .fillMaxWidth()
                        .padding(start = 20.dp, end = 20.dp, top = 8.dp),
                    horizontalArrangement = Arrangement.SpaceBetween,
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    Text(
                        text = "Bölümler",
                        color = scheme.onBackground,
                        fontSize = 20.sp,
                        fontWeight = FontWeight.Bold
                    )
                    Text(
                        text = "${episodes.count { it.isWatched }}/${episodes.size} izlendi",
                        color = scheme.onSurfaceVariant,
                        fontSize = 13.sp,
                        fontWeight = FontWeight.Medium
                    )
                }
            }

            itemsIndexed(episodes, key = { index, ep -> "movie_ep_${ep.id}_$index" }) { _, ep ->
                var epMenuExpanded by remember { mutableStateOf(false) }
                val epDurationMs = (ep.endMs - ep.startMs).coerceAtLeast(0L)
                val hasResume = !ep.isWatched && ep.lastPositionMs > (ep.startMs + 1_500L) && ep.lastPositionMs < (ep.endMs - 2_000L)
                val isPrimaryActive = primaryEp?.id == ep.id

                Surface(
                    color = scheme.surfaceContainerLow,
                    shape = RoundedCornerShape(18.dp),
                    border = BorderStroke(
                        width = if (isPrimaryActive || hasResume) 1.5.dp else 1.dp,
                        color = if (isPrimaryActive || hasResume) TvBrandBlue else scheme.outline
                    ),
                    modifier = Modifier
                        .fillMaxWidth()
                        .padding(horizontal = 20.dp)
                        .clip(RoundedCornerShape(18.dp))
                        .clickable { onPlayEpisode(ep) }
                        .testTag("virtual_episode_card_${ep.episodeNumber}")
                ) {
                    Row(
                        modifier = Modifier
                            .fillMaxWidth()
                            .padding(horizontal = 14.dp, vertical = 14.dp),
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        Box(
                            modifier = Modifier
                                .size(width = 50.dp, height = 46.dp)
                                .clip(RoundedCornerShape(12.dp))
                                .background(Color(0xFF13263A)),
                            contentAlignment = Alignment.Center
                        ) {
                            Text(
                                text = "${ep.episodeNumber}",
                                color = Color.White,
                                fontSize = 16.sp,
                                fontWeight = FontWeight.Bold
                            )
                        }

                        Spacer(Modifier.width(14.dp))

                        val epProg = episodeDownloadProgress[ep.id]
                        val epErr = episodeDownloadErrors[ep.id]
                        val isEpCached = remember(ep.id, offlineVaultItems, epProg, localCacheRevision) {
                            val epFile = File(File(context.filesDir, "offline_episodes"), "ep_${ep.id}.mp4")
                            (epFile.exists() && epFile.length() > 100_000L) ||
                                offlineVaultItems.any { it.sourceFileId == "ep_${ep.id}" || it.sourceFileId == "vep_${ep.id}" }
                        }

                        Column(
                            modifier = Modifier.weight(1f),
                            verticalArrangement = Arrangement.spacedBy(3.dp)
                        ) {
                            Text(
                                text = ep.title,
                                color = scheme.onSurface,
                                fontSize = 15.sp,
                                fontWeight = FontWeight.SemiBold,
                                maxLines = 1,
                                overflow = TextOverflow.Ellipsis
                            )

                            val rangeText = "${Formatters.formatDurationMillis(ep.startMs) ?: "00:00"} – ${Formatters.formatDurationMillis(ep.endMs) ?: "--:--"}"
                            val statusText = when {
                                epProg != null -> {
                                    val pct = (epProg * 100f).toInt().coerceIn(1, 99)
                                    "$rangeText • İndiriliyor %$pct"
                                }
                                hasResume -> "$rangeText • ${Formatters.formatDurationMillis(ep.lastPositionMs) ?: "00:00"}"
                                ep.isWatched -> "$rangeText • İzlendi"
                                else -> rangeText
                            }
                            Text(
                                text = statusText,
                                color = when {
                                    epProg != null -> TvBrandBlue
                                    ep.isWatched -> TurboEmerald
                                    else -> scheme.onSurfaceVariant
                                },
                                fontSize = 12.sp,
                                maxLines = 1,
                                overflow = TextOverflow.Ellipsis
                            )
                            if (!epErr.isNullOrBlank() && !isEpCached && epProg == null) {
                                Text(
                                    text = "İndirme hatası: $epErr",
                                    color = scheme.error,
                                    fontSize = 11.sp,
                                    maxLines = 2,
                                    overflow = TextOverflow.Ellipsis
                                )
                            }
                        }

                        Spacer(Modifier.width(6.dp))

                        val epVaultState = remember(ep.id, isEpCached, epProg, epErr) {
                            when {
                                isEpCached ->
                                    TelegramVaultDownloadState(VaultDownloadStage.CACHED, 1f)
                                epProg != null ->
                                    TelegramVaultDownloadState(VaultDownloadStage.DOWNLOADING, epProg.coerceIn(0.01f, 0.99f))
                                !epErr.isNullOrBlank() ->
                                    TelegramVaultDownloadState(VaultDownloadStage.FAILED, 0f, epErr)
                                else ->
                                    TelegramVaultDownloadState(VaultDownloadStage.NOT_CACHED, 0f)
                            }
                        }
                        if (telegramFileId != null || !movie.localUri.isNullOrBlank() || epVaultState.stage != VaultDownloadStage.NOT_CACHED) {
                            OfflineVaultStatusButton(
                                vaultState = epVaultState,
                                onDownload = { onDownloadVirtualEpisode(movie, ep) },
                                onCancel = { onCancelVirtualEpisodeDownload(ep.id) },
                                onDelete = { deleteCachedEpisodeCandidate = ep }
                            )
                        }

                        Box {
                            IconButton(
                                onClick = { epMenuExpanded = true },
                                modifier = Modifier.size(36.dp)
                            ) {
                                Icon(
                                    imageVector = Icons.Rounded.MoreVert,
                                    contentDescription = "Bölüm Seçenekleri",
                                    tint = scheme.onSurfaceVariant,
                                    modifier = Modifier.size(18.dp)
                                )
                            }

                            DropdownMenu(
                                expanded = epMenuExpanded,
                                onDismissRequest = { epMenuExpanded = false },
                                containerColor = scheme.surfaceContainer
                            ) {
                                DropdownMenuItem(
                                    text = { Text("Oynat", color = scheme.onSurface) },
                                    leadingIcon = { Icon(Icons.Rounded.PlayArrow, contentDescription = null, tint = TvBrandBlue) },
                                    onClick = {
                                        epMenuExpanded = false
                                        onPlayEpisode(ep)
                                    }
                                )
                                DropdownMenuItem(
                                    text = { Text(if (ep.isWatched) "İzlenmedi Olarak İşaretle" else "İzlendi İşaretle", color = scheme.onSurface) },
                                    leadingIcon = {
                                        Icon(
                                            if (ep.isWatched) Icons.Rounded.RadioButtonUnchecked else Icons.Rounded.CheckCircle,
                                            contentDescription = null,
                                            tint = if (ep.isWatched) scheme.onSurfaceVariant else TurboEmerald
                                        )
                                    },
                                    onClick = {
                                        epMenuExpanded = false
                                        onToggleEpisodeWatched(ep.id, !ep.isWatched)
                                    }
                                )
                                DropdownMenuItem(
                                    text = { Text("Bölümü Düzenle", color = scheme.onSurface) },
                                    leadingIcon = { Icon(Icons.Rounded.Edit, contentDescription = null, tint = scheme.onSurface) },
                                    onClick = {
                                        epMenuExpanded = false
                                        editingEpisode = ep
                                    }
                                )
                            }
                        }
                    }
                }
            }
        }
    }

    if (showSettingsSheetDialog) {
        AlertDialog(
            onDismissRequest = { showSettingsSheetDialog = false },
            containerColor = scheme.surfaceContainer,
            title = { Text("Film Ayarları", color = scheme.onSurface) },
            text = {
                Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                    OutlinedButton(
                        onClick = {
                            showSettingsSheetDialog = false
                            showSplitDialog = true
                        },
                        modifier = Modifier.fillMaxWidth()
                    ) {
                        Icon(Icons.Rounded.ContentCut, contentDescription = null, modifier = Modifier.size(18.dp))
                        Spacer(Modifier.width(8.dp))
                        Text("Sanal Bölümlere Ayır", modifier = Modifier.weight(1f))
                    }
                    OutlinedButton(
                        onClick = {
                            showSettingsSheetDialog = false
                            editingMovie = true
                        },
                        modifier = Modifier.fillMaxWidth()
                    ) {
                        Icon(Icons.Rounded.Edit, contentDescription = null, modifier = Modifier.size(18.dp))
                        Spacer(Modifier.width(8.dp))
                        Text("Bilgileri & Afişi Düzenle", modifier = Modifier.weight(1f))
                    }
                    if (categories.isNotEmpty()) {
                        OutlinedButton(
                            onClick = {
                                showSettingsSheetDialog = false
                                showCategoryAssignDialog = true
                            },
                            modifier = Modifier.fillMaxWidth()
                        ) {
                            Icon(Icons.Rounded.Category, contentDescription = null, modifier = Modifier.size(18.dp))
                            Spacer(Modifier.width(8.dp))
                            Text("Kategori Ata (${categoryName ?: "Yok"})", modifier = Modifier.weight(1f))
                        }
                    }
                    OutlinedButton(
                        onClick = {
                            showSettingsSheetDialog = false
                            onAddToPlaylist()
                        },
                        modifier = Modifier.fillMaxWidth()
                    ) {
                        Icon(Icons.AutoMirrored.Rounded.PlaylistAdd, contentDescription = null, modifier = Modifier.size(18.dp))
                        Spacer(Modifier.width(8.dp))
                        Text("Oynatma Listesine Ekle", modifier = Modifier.weight(1f))
                    }
                }
            },
            confirmButton = {
                TextButton(onClick = { showSettingsSheetDialog = false }) { Text("Kapat") }
            }
        )
    }

    if (showSplitDialog) {
        VirtualSplitConfigDialog(
            movieId = movie.id,
            currentDurationMs = movie.durationMs,
            hasExistingEpisodes = episodes.isNotEmpty(),
            onProbeMovieDuration = onProbeMovieDuration,
            onConfirm = { totalDurMs, segmentMins ->
                onSplitEpisodes(totalDurMs, segmentMins)
                showSplitDialog = false
            },
            onClear = {
                onClearEpisodes()
                showSplitDialog = false
            },
            onDismiss = { showSplitDialog = false }
        )
    }

    if (showCategoryAssignDialog) {
        AlertDialog(
            onDismissRequest = { showCategoryAssignDialog = false },
            containerColor = scheme.surfaceContainer,
            title = { Text("Kategori Ata", color = scheme.onSurface) },
            text = {
                Column(verticalArrangement = Arrangement.spacedBy(6.dp)) {
                    FilterChip(
                        selected = movie.categoryId == null,
                        onClick = {
                            onAssignCategory(null)
                            showCategoryAssignDialog = false
                        },
                        label = { Text("Kategorisiz") }
                    )
                    categories.forEach { cat ->
                        FilterChip(
                            selected = movie.categoryId == cat.id,
                            onClick = {
                                onAssignCategory(cat.id)
                                showCategoryAssignDialog = false
                            },
                            label = { Text(cat.name) }
                        )
                    }
                }
            },
            confirmButton = {
                TextButton(onClick = { showCategoryAssignDialog = false }) { Text("Kapat") }
            }
        )
    }

    editingEpisode?.let { ep ->
        EditVirtualEpisodeDialog(
            episode = ep,
            onConfirm = { t, d, cover ->
                onUpdateEpisodeMeta(ep.id, t, d, cover)
                editingEpisode = null
            },
            onDismiss = { editingEpisode = null }
        )
    }

    if (editingMovie) {
        EditMovieDetailsDialog(
            movie = movie,
            externalPosterUri = externalEditPoster,
            hasExternalPoster = hasExternalEditPoster,
            onConsumeExternalPoster = onConsumeExternalEditPoster,
            onConfirm = { t, o, p ->
                onUpdateDetails(t, o, p)
                editingMovie = false
            },
            onDismiss = { editingMovie = false }
        )
    }

    deleteCachedEpisodeCandidate?.let { epToDelete ->
        AlertDialog(
            onDismissRequest = { deleteCachedEpisodeCandidate = null },
            containerColor = scheme.surfaceContainer,
            title = { Text("İndirilen Bölümü Sil", color = scheme.onSurface) },
            text = {
                Text(
                    "\"${epToDelete.episodeNumber}. Bölüm\" cihazdaki çevrimdışı önbellekten silinsin mi? İsterseniz daha sonra tekrar indirebilirsiniz.",
                    color = scheme.onSurfaceVariant
                )
            },
            confirmButton = {
                Button(
                    onClick = {
                        onDeleteCachedVirtualEpisode(epToDelete.id)
                        localCacheRevision++
                        deleteCachedEpisodeCandidate = null
                    },
                    colors = ButtonDefaults.buttonColors(
                        containerColor = scheme.error,
                        contentColor = scheme.onError
                    ),
                    modifier = Modifier.testTag("confirm_delete_cached_episode_button")
                ) { Text("Sil") }
            },
            dismissButton = {
                TextButton(onClick = { deleteCachedEpisodeCandidate = null }) { Text("İptal") }
            }
        )
    }

    if (confirmDelete) {
        AlertDialog(
            onDismissRequest = { confirmDelete = false },
            containerColor = scheme.surfaceContainer,
            title = { Text("Filmi Kütüphaneden Kaldır", color = scheme.onSurface) },
            text = {
                Text(
                    "\"${movie.title}\" kütüphaneden kaldırılacak. Eğer İzlenenler listesine eklediyseniz arşiv kaydınız kalıcı olarak korunur.",
                    color = scheme.onSurfaceVariant
                )
            },
            confirmButton = {
                Button(onClick = {
                    confirmDelete = false
                    onDeleteMovie()
                }) { Text("Kaldır") }
            },
            dismissButton = { TextButton(onClick = { confirmDelete = false }) { Text("İptal") } }
        )
    }
}

@Composable
private fun WatchedArchiveView(
    archive: List<WatchedArchiveEntity>,
    bottomExtraPadding: Dp,
    onRemove: (String) -> Unit
) {
    val scheme = MaterialTheme.colorScheme
    if (archive.isEmpty()) {
        Box(
            modifier = Modifier
                .fillMaxSize()
                .padding(28.dp)
                .padding(bottom = bottomExtraPadding),
            contentAlignment = Alignment.Center
        ) {
            Column(
                horizontalAlignment = Alignment.CenterHorizontally,
                verticalArrangement = Arrangement.spacedBy(10.dp)
            ) {
                Icon(
                    imageVector = Icons.Rounded.History,
                    contentDescription = null,
                    tint = TvBrandBlue,
                    modifier = Modifier.size(54.dp)
                )
                Text("İzlenenler Arşivi Boş", color = scheme.onBackground, style = MaterialTheme.typography.titleMedium)
                Text(
                    "Bir filmi \"İzlenenlere Ekle\" dediğinizde buraya kalıcı olarak kaydedilir.",
                    style = MaterialTheme.typography.bodyMedium,
                    color = scheme.onSurfaceVariant,
                    textAlign = TextAlign.Center
                )
            }
        }
        return
    }

    val dateFormatter = remember { SimpleDateFormat("dd MMM yyyy", Locale("tr", "TR")) }

    LazyColumn(
        modifier = Modifier.fillMaxSize(),
        contentPadding = PaddingValues(start = 20.dp, end = 20.dp, top = 4.dp, bottom = bottomExtraPadding),
        verticalArrangement = Arrangement.spacedBy(12.dp)
    ) {
        itemsIndexed(archive, key = { index, entry -> "archive_${entry.id}_$index" }) { _, entry ->
            Surface(
                color = scheme.surfaceContainerLow,
                shape = RoundedCornerShape(18.dp),
                border = BorderStroke(1.dp, scheme.outline),
                modifier = Modifier
                    .fillMaxWidth()
                    .testTag("watched_archive_card_${entry.id}")
            ) {
                Row(
                    modifier = Modifier.padding(12.dp),
                    verticalAlignment = Alignment.Top
                ) {
                    Box(
                        modifier = Modifier
                            .size(width = 78.dp, height = 110.dp)
                            .clip(RoundedCornerShape(12.dp))
                            .background(scheme.surfaceContainerHighest),
                        contentAlignment = Alignment.Center
                    ) {
                        if (!entry.posterUriOrUrl.isNullOrBlank()) {
                            AsyncImage(
                                model = entry.posterUriOrUrl,
                                contentDescription = entry.title,
                                contentScale = ContentScale.Crop,
                                modifier = Modifier.fillMaxSize()
                            )
                        } else {
                            Icon(Icons.Rounded.BookmarkAdded, contentDescription = null, tint = TvBrandBlue)
                        }
                    }
                    Spacer(Modifier.width(12.dp))
                    Column(
                        modifier = Modifier.weight(1f),
                        verticalArrangement = Arrangement.spacedBy(4.dp)
                    ) {
                        Text(
                            text = entry.title,
                            color = scheme.onSurface,
                            style = MaterialTheme.typography.titleMedium.copy(fontWeight = FontWeight.Bold)
                        )
                        val meta = buildList {
                            if (entry.durationMinutes > 0) add("${entry.durationMinutes} dk")
                            if (!entry.categoryName.isNullOrBlank()) add(entry.categoryName)
                            add("İzlendi: ${dateFormatter.format(Date(entry.watchedAt))}")
                        }.joinToString(" • ")
                        Text(
                            text = meta,
                            style = MaterialTheme.typography.labelSmall.copy(fontFamily = MonoFontFamily),
                            color = TurboEmerald
                        )
                        if (entry.overview.isNotBlank()) {
                            Text(
                                text = entry.overview,
                                style = MaterialTheme.typography.bodySmall,
                                color = scheme.onSurfaceVariant,
                                maxLines = 3,
                                overflow = TextOverflow.Ellipsis
                            )
                        }
                        TextButton(
                            onClick = { onRemove(entry.id) },
                            contentPadding = PaddingValues(horizontal = 6.dp, vertical = 0.dp),
                            modifier = Modifier.testTag("remove_watched_archive_${entry.id}")
                        ) {
                            Icon(
                                Icons.Rounded.DeleteOutline,
                                contentDescription = null,
                                tint = scheme.error,
                                modifier = Modifier.size(16.dp)
                            )
                            Spacer(Modifier.width(4.dp))
                            Text("Kaldır", color = scheme.error, style = MaterialTheme.typography.labelMedium)
                        }
                    }
                }
            }
        }
    }
}

@Composable
private fun VirtualSplitConfigDialog(
    movieId: String,
    currentDurationMs: Long,
    hasExistingEpisodes: Boolean,
    onProbeMovieDuration: suspend (String) -> Long,
    onConfirm: (totalDurationMs: Long, segmentMinutes: Int) -> Unit,
    onClear: () -> Unit,
    onDismiss: () -> Unit
) {
    val scheme = MaterialTheme.colorScheme
    val scope = rememberCoroutineScope()
    var detectedDurMs by remember(movieId, currentDurationMs) { mutableStateOf(currentDurationMs.coerceAtLeast(0L)) }
    var isProbing by remember(movieId) { mutableStateOf(false) }
    var probeFailed by remember(movieId) { mutableStateOf(false) }
    var manualTotalMinutesStr by remember(movieId) { mutableStateOf("") }
    var segmentMinutesStr by remember { mutableStateOf("25") }

    suspend fun runProbe() {
        isProbing = true
        probeFailed = false
        val probed = onProbeMovieDuration(movieId)
        if (probed > 0L) {
            detectedDurMs = probed
        } else {
            probeFailed = true
        }
        isProbing = false
    }

    LaunchedEffect(movieId) {
        if (detectedDurMs <= 0L) {
            runProbe()
        }
    }

    val manualTotalDurMs = (manualTotalMinutesStr.toLongOrNull() ?: 0L).coerceAtLeast(0L) * 60_000L
    val effectiveTotalDurMs = if (detectedDurMs > 0L) detectedDurMs else manualTotalDurMs
    val segMins = segmentMinutesStr.toIntOrNull()?.coerceIn(1, 600) ?: 25
    val previewBreakdown = remember(effectiveTotalDurMs, segMins) {
        if (effectiveTotalDurMs <= 0L) null
        else {
            val stepMs = segMins.toLong() * 60_000L
            val fullCount = (effectiveTotalDurMs / stepMs).toInt()
            val remMs = effectiveTotalDurMs % stepMs
            val remMins = ((remMs + 30_000L) / 60_000L).toInt().coerceAtLeast(if (remMs > 0L) 1 else 0)
            val totalParts = fullCount + if (remMs > 0L) 1 else 0
            when {
                remMs > 0L && fullCount > 0 ->
                    "$totalParts bölüm (${fullCount}×$segMins dk + son bölüm $remMins dk)"
                fullCount > 0 ->
                    "$totalParts bölüm (${fullCount}×$segMins dk)"
                else ->
                    "1 bölüm ($remMins dk)"
            }
        }
    }

    AlertDialog(
        onDismissRequest = onDismiss,
        containerColor = scheme.surfaceContainer,
        title = { Text("Sanal Bölümlere Ayır", color = scheme.onSurface) },
        text = {
            Column(verticalArrangement = Arrangement.spacedBy(10.dp)) {
                Text(
                    "Dosya fiziksel olarak kesilmeden süre bilgisine göre zaman aralıklarına bölünür.",
                    style = MaterialTheme.typography.bodySmall,
                    color = scheme.onSurfaceVariant
                )
                Surface(
                    color = scheme.surfaceContainerLow,
                    shape = RoundedCornerShape(12.dp),
                    border = BorderStroke(1.dp, scheme.outline),
                    modifier = Modifier.fillMaxWidth()
                ) {
                    Row(
                        modifier = Modifier
                            .fillMaxWidth()
                            .padding(horizontal = 12.dp, vertical = 10.dp),
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(10.dp)
                    ) {
                        when {
                            isProbing -> {
                                CircularProgressIndicator(
                                    modifier = Modifier.size(16.dp),
                                    color = TvBrandBlue,
                                    strokeWidth = 2.dp
                                )
                                Text(
                                    text = "Video süresi metadata’dan algılanıyor...",
                                    color = scheme.onSurfaceVariant,
                                    fontSize = 12.sp
                                )
                            }
                            detectedDurMs > 0L -> {
                                val minsTotal = (detectedDurMs / 60_000L).toInt().coerceAtLeast(1)
                                val durFormatted = Formatters.formatDurationMillis(detectedDurMs) ?: "$minsTotal dk"
                                Column(verticalArrangement = Arrangement.spacedBy(2.dp)) {
                                    Text(
                                        text = "Algılanan Toplam Süre: $minsTotal dk ($durFormatted)",
                                        color = TurboEmerald,
                                        fontSize = 12.sp,
                                        fontWeight = FontWeight.SemiBold
                                    )
                                    if (previewBreakdown != null) {
                                        Text(
                                            text = "Bölüm Planı: $previewBreakdown",
                                            color = TvBrandBlue,
                                            fontSize = 12.sp
                                        )
                                    }
                                }
                            }
                            else -> {
                                Column(
                                    modifier = Modifier.weight(1f),
                                    verticalArrangement = Arrangement.spacedBy(4.dp)
                                ) {
                                    Text(
                                        text = if (probeFailed) {
                                            "Süre otomatik okunamadı. Aşağıya toplam süreyi dakika olarak girebilir veya yeniden tarayabilirsiniz."
                                        } else {
                                            "Toplam süre bulunamadı. Aşağıdan dakika cinsinden girebilirsiniz."
                                        },
                                        color = scheme.onSurfaceVariant,
                                        fontSize = 12.sp
                                    )
                                    if (previewBreakdown != null) {
                                        Text(
                                            text = "Bölüm Planı: $previewBreakdown",
                                            color = TvBrandBlue,
                                            fontSize = 12.sp
                                        )
                                    }
                                    TextButton(
                                        onClick = { scope.launch { runProbe() } },
                                        contentPadding = PaddingValues(horizontal = 4.dp, vertical = 0.dp)
                                    ) {
                                        Text("Süreyi Yeniden Tara", fontSize = 12.sp)
                                    }
                                }
                            }
                        }
                    }
                }
                if (!isProbing && detectedDurMs <= 0L) {
                    OutlinedTextField(
                        value = manualTotalMinutesStr,
                        onValueChange = { manualTotalMinutesStr = it.filter(Char::isDigit) },
                        label = { Text("Toplam Video Süresi (Dakika)") },
                        placeholder = { Text("Örn: 120") },
                        keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Number),
                        singleLine = true,
                        modifier = Modifier
                            .fillMaxWidth()
                            .testTag("virtual_split_manual_total_minutes_input")
                    )
                }
                LazyRow(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    itemsIndexed(listOf(20, 25, 30, 45)) { _, preset ->
                        FilterChip(
                            selected = segmentMinutesStr == preset.toString(),
                            onClick = { segmentMinutesStr = preset.toString() },
                            label = { Text("$preset dk") }
                        )
                    }
                }
                OutlinedTextField(
                    value = segmentMinutesStr,
                    onValueChange = { segmentMinutesStr = it.filter(Char::isDigit) },
                    label = { Text("Bölüm Uzunluğu (Dakika)") },
                    keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Number),
                    singleLine = true,
                    modifier = Modifier
                        .fillMaxWidth()
                        .testTag("virtual_split_minutes_input")
                )
            }
        },
        confirmButton = {
            Button(
                onClick = {
                    onConfirm(effectiveTotalDurMs, segMins)
                },
                enabled = !isProbing && effectiveTotalDurMs > 0L,
                modifier = Modifier.testTag("confirm_virtual_split_button")
            ) {
                Text("Bölümleri Oluştur")
            }
        },
        dismissButton = {
            Row {
                if (hasExistingEpisodes) {
                    TextButton(onClick = onClear) {
                        Text("Kaldır", color = scheme.error)
                    }
                }
                TextButton(onClick = onDismiss) { Text("İptal") }
            }
        }
    )
}

@Composable
private fun EditVirtualEpisodeDialog(
    episode: VirtualEpisodeEntity,
    onConfirm: (title: String, description: String, coverUri: String?) -> Unit,
    onDismiss: () -> Unit
) {
    val scheme = MaterialTheme.colorScheme
    var title by remember(episode.id) { mutableStateOf(episode.title) }
    var description by remember(episode.id) { mutableStateOf(episode.description) }
    var coverUri by remember(episode.id) { mutableStateOf(episode.coverUriOrUrl) }

    val coverPicker = rememberLauncherForActivityResult(
        contract = ActivityResultContracts.PickVisualMedia()
    ) { uri ->
        if (uri != null) coverUri = uri.toString()
    }

    AlertDialog(
        onDismissRequest = onDismiss,
        containerColor = scheme.surfaceContainer,
        title = { Text("${episode.episodeNumber}. Bölümü Düzenle", color = scheme.onSurface) },
        text = {
            Column(verticalArrangement = Arrangement.spacedBy(10.dp)) {
                OutlinedTextField(value = title, onValueChange = { title = it }, label = { Text("Bölüm Adı") }, singleLine = true)
                OutlinedTextField(value = description, onValueChange = { description = it }, label = { Text("Bölüm Açıklaması") }, maxLines = 3)
                OutlinedButton(
                    onClick = {
                        coverPicker.launch(PickVisualMediaRequest(ActivityResultContracts.PickVisualMedia.ImageOnly))
                    },
                    modifier = Modifier.fillMaxWidth()
                ) {
                    Icon(Icons.Rounded.Image, contentDescription = null, modifier = Modifier.size(18.dp))
                    Spacer(Modifier.width(6.dp))
                    Text(if (coverUri != null) "Kapak Görseli Değiştir" else "Bölüm Kapağı Seç")
                }
            }
        },
        confirmButton = {
            Button(onClick = { onConfirm(title, description, coverUri) }) { Text("Kaydet") }
        },
        dismissButton = { TextButton(onClick = onDismiss) { Text("İptal") } }
    )
}

@Composable
private fun EditMovieDetailsDialog(
    movie: MovieEntity,
    externalPosterUri: String?,
    hasExternalPoster: Boolean,
    onConsumeExternalPoster: () -> Unit,
    onConfirm: (title: String, overview: String, posterUri: String?) -> Unit,
    onDismiss: () -> Unit
) {
    val scheme = MaterialTheme.colorScheme
    var title by remember(movie.id) { mutableStateOf(movie.title) }
    var overview by remember(movie.id) { mutableStateOf(movie.overview) }
    var posterUri by remember(movie.id) { mutableStateOf(movie.posterUriOrUrl) }
    if (hasExternalPoster) {
        posterUri = externalPosterUri
        onConsumeExternalPoster()
    }

    val posterPicker = rememberLauncherForActivityResult(
        contract = ActivityResultContracts.PickVisualMedia()
    ) { uri ->
        if (uri != null) posterUri = uri.toString()
    }

    AlertDialog(
        onDismissRequest = onDismiss,
        containerColor = scheme.surfaceContainer,
        title = { Text("Film Bilgilerini Düzenle", color = scheme.onSurface) },
        text = {
            Column(
                modifier = Modifier.verticalScroll(rememberScrollState()),
                verticalArrangement = Arrangement.spacedBy(10.dp)
            ) {
                OutlinedTextField(value = title, onValueChange = { title = it }, label = { Text("Film Adı") }, singleLine = true, modifier = Modifier.fillMaxWidth())
                OutlinedTextField(value = overview, onValueChange = { overview = it }, label = { Text("Konu / Açıklama") }, maxLines = 3, modifier = Modifier.fillMaxWidth())
                if (!posterUri.isNullOrBlank()) {
                    Box(
                        modifier = Modifier
                            .fillMaxWidth()
                            .height(140.dp)
                            .clip(RoundedCornerShape(12.dp))
                            .background(scheme.surfaceContainerHighest)
                    ) {
                        AsyncImage(
                            model = posterUri,
                            contentDescription = "Film afişi",
                            contentScale = ContentScale.Crop,
                            modifier = Modifier.fillMaxSize()
                        )
                    }
                }
                OutlinedButton(
                    onClick = {
                        posterPicker.launch(PickVisualMediaRequest(ActivityResultContracts.PickVisualMedia.ImageOnly))
                    },
                    modifier = Modifier.fillMaxWidth()
                ) {
                    Icon(Icons.Rounded.Image, contentDescription = null, modifier = Modifier.size(16.dp))
                    Spacer(Modifier.width(6.dp))
                    Text("Galeriden Afiş Seç", maxLines = 1)
                }
            }
        },
        confirmButton = {
            Button(onClick = { onConfirm(title, overview, posterUri) }) { Text("Kaydet") }
        },
        dismissButton = { TextButton(onClick = onDismiss) { Text("İptal") } }
    )
}

@Composable
internal fun AddMovieConfigDialog(
    initialTitle: String,
    initialDurationMs: Long,
    categories: List<MovieCategoryEntity>,
    externalPosterUri: String?,
    onConsumeExternalPoster: () -> Unit,
    onConfirm: (
        title: String,
        overview: String,
        categoryId: String?,
        splitSegmentMinutes: Int?,
        durationMinsInput: Int,
        posterUri: String?
    ) -> Unit,
    onDismiss: () -> Unit,
    dialogTitle: String = "İçerik Ekle",
    confirmLabel: String = "Kütüphaneye Ekle"
) {
    val scheme = MaterialTheme.colorScheme
    var title by remember { mutableStateOf(initialTitle) }
    var overview by remember { mutableStateOf("") }
    var selectedCatId by remember { mutableStateOf<String?>(null) }
    var enableSplit by remember { mutableStateOf(false) }
    var splitMinsStr by remember { mutableStateOf("25") }
    val autoDurationMins = if (initialDurationMs > 0L) (initialDurationMs / 60_000L).toInt().coerceAtLeast(1) else 0
    var posterUriStr by remember { mutableStateOf<String?>(null) }
    if (externalPosterUri != null) {
        posterUriStr = externalPosterUri
        onConsumeExternalPoster()
    }

    val posterPicker = rememberLauncherForActivityResult(
        contract = ActivityResultContracts.PickVisualMedia()
    ) { uri ->
        if (uri != null) posterUriStr = uri.toString()
    }

    AlertDialog(
        onDismissRequest = onDismiss,
        containerColor = scheme.surfaceContainer,
        title = { Text(dialogTitle, color = scheme.onSurface) },
        text = {
            Column(
                modifier = Modifier.verticalScroll(rememberScrollState()),
                verticalArrangement = Arrangement.spacedBy(10.dp)
            ) {
                OutlinedTextField(
                    value = title,
                    onValueChange = { title = it },
                    label = { Text("Film / Dizi Adı") },
                    singleLine = true,
                    modifier = Modifier.fillMaxWidth()
                )
                OutlinedTextField(
                    value = overview,
                    onValueChange = { overview = it },
                    label = { Text("Açıklama / Konu (İsteğe bağlı)") },
                    maxLines = 2,
                    modifier = Modifier.fillMaxWidth()
                )
                Text("Afiş / Kapak Görseli (İsteğe bağlı)", style = MaterialTheme.typography.labelLarge, color = scheme.onSurface)
                if (!posterUriStr.isNullOrBlank()) {
                    Box(
                        modifier = Modifier
                            .fillMaxWidth()
                            .height(120.dp)
                            .clip(RoundedCornerShape(12.dp))
                            .background(scheme.surfaceContainerHighest)
                    ) {
                        AsyncImage(
                            model = posterUriStr,
                            contentDescription = "Afiş önizleme",
                            contentScale = ContentScale.Crop,
                            modifier = Modifier.fillMaxSize()
                        )
                    }
                }
                OutlinedButton(
                    onClick = {
                        posterPicker.launch(PickVisualMediaRequest(ActivityResultContracts.PickVisualMedia.ImageOnly))
                    },
                    modifier = Modifier.fillMaxWidth()
                ) {
                    Icon(Icons.Rounded.Image, contentDescription = null, modifier = Modifier.size(16.dp))
                    Spacer(Modifier.width(6.dp))
                    Text("Galeriden Afiş Seç", maxLines = 1)
                }

                if (categories.isNotEmpty()) {
                    Text("Kategori", style = MaterialTheme.typography.labelLarge, color = scheme.onSurface)
                    LazyRow(horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                        item {
                            FilterChip(
                                selected = selectedCatId == null,
                                onClick = { selectedCatId = null },
                                label = { Text("Kategorisiz") }
                            )
                        }
                        itemsIndexed(categories, key = { index, cat -> "movie_cat_${cat.id}_$index" }) { _, cat ->
                            FilterChip(
                                selected = selectedCatId == cat.id,
                                onClick = { selectedCatId = cat.id },
                                label = { Text(cat.name) }
                            )
                        }
                    }
                }

                FilterChip(
                    selected = enableSplit,
                    onClick = { enableSplit = !enableSplit },
                    leadingIcon = { Icon(Icons.Rounded.ContentCut, contentDescription = null, modifier = Modifier.size(16.dp)) },
                    label = { Text("Sanal Bölümlere Ayır") }
                )

                if (enableSplit) {
                    OutlinedTextField(
                        value = splitMinsStr,
                        onValueChange = { splitMinsStr = it.filter(Char::isDigit) },
                        label = { Text("Her Bölüm (dk: 20, 25, 30, 45...)") },
                        keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Number),
                        singleLine = true
                    )
                    Text(
                        text = "Toplam süre video metadata’sından otomatik algılanır.",
                        style = MaterialTheme.typography.bodySmall,
                        color = scheme.onSurfaceVariant
                    )
                }
            }
        },
        confirmButton = {
            Button(
                onClick = {
                    val segMins = if (enableSplit) splitMinsStr.toIntOrNull()?.coerceIn(1, 600) ?: 25 else null
                    onConfirm(title, overview, selectedCatId, segMins, autoDurationMins, posterUriStr)
                },
                enabled = title.isNotBlank()
            ) { Text(confirmLabel) }
        },
        dismissButton = { TextButton(onClick = onDismiss) { Text("İptal") } }
    )
}

@Composable
private fun CategoryManagerDialog(
    categories: List<MovieCategoryEntity>,
    selectedFilterId: String?,
    onSelectFilter: (String?) -> Unit,
    onCreate: (String) -> Unit,
    onRename: (String, String) -> Unit,
    onDelete: (String) -> Unit,
    onDismiss: () -> Unit
) {
    val scheme = MaterialTheme.colorScheme
    var newName by remember { mutableStateOf("") }
    var renameTarget by remember { mutableStateOf<MovieCategoryEntity?>(null) }

    AlertDialog(
        onDismissRequest = onDismiss,
        containerColor = scheme.surfaceContainer,
        title = { Text("Kategoriler & Filtre", color = scheme.onSurface) },
        text = {
            Column(
                modifier = Modifier.verticalScroll(rememberScrollState()),
                verticalArrangement = Arrangement.spacedBy(10.dp)
            ) {
                Row(
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(6.dp)
                ) {
                    OutlinedTextField(
                        value = newName,
                        onValueChange = { newName = it },
                        label = { Text("Yeni Kategori") },
                        singleLine = true,
                        modifier = Modifier
                            .weight(1f)
                            .testTag("new_movie_category_input")
                    )
                    Button(
                        onClick = {
                            if (newName.isNotBlank()) {
                                onCreate(newName)
                                newName = ""
                            }
                        },
                        enabled = newName.isNotBlank(),
                        modifier = Modifier.testTag("create_movie_category_button")
                    ) { Text("Ekle") }
                }

                FilterChip(
                    selected = selectedFilterId == null,
                    onClick = { onSelectFilter(null) },
                    label = { Text("Tüm Filmleri Göster") }
                )

                categories.forEach { cat ->
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        FilterChip(
                            selected = selectedFilterId == cat.id,
                            onClick = { onSelectFilter(cat.id) },
                            label = { Text(cat.name) },
                            modifier = Modifier.weight(1f)
                        )
                        IconButton(onClick = { renameTarget = cat }) {
                            Icon(Icons.Rounded.Edit, contentDescription = "Yeniden Adlandır", tint = scheme.onSurface)
                        }
                        IconButton(onClick = { onDelete(cat.id) }) {
                            Icon(Icons.Rounded.DeleteOutline, contentDescription = "Sil", tint = scheme.error)
                        }
                    }
                }
            }
        },
        confirmButton = { TextButton(onClick = onDismiss) { Text("Kapat") } }
    )

    renameTarget?.let { cat ->
        var draft by remember(cat.id) { mutableStateOf(cat.name) }
        AlertDialog(
            onDismissRequest = { renameTarget = null },
            containerColor = scheme.surfaceContainer,
            title = { Text("Kategoriyi Yeniden Adlandır", color = scheme.onSurface) },
            text = { OutlinedTextField(value = draft, onValueChange = { draft = it }, singleLine = true) },
            confirmButton = {
                Button(onClick = {
                    onRename(cat.id, draft)
                    renameTarget = null
                }) { Text("Kaydet") }
            },
            dismissButton = { TextButton(onClick = { renameTarget = null }) { Text("İptal") } }
        )
    }
}

@Composable
private fun AddManualArchiveDialog(
    onConfirm: (title: String, durationMinutes: Int, overview: String) -> Unit,
    onDismiss: () -> Unit
) {
    val scheme = MaterialTheme.colorScheme
    var title by remember { mutableStateOf("") }
    var durationStr by remember { mutableStateOf("120") }
    var overview by remember { mutableStateOf("") }

    AlertDialog(
        onDismissRequest = onDismiss,
        containerColor = scheme.surfaceContainer,
        title = { Text("İzlenenlere Manuel Ekle", color = scheme.onSurface) },
        text = {
            Column(verticalArrangement = Arrangement.spacedBy(10.dp)) {
                OutlinedTextField(value = title, onValueChange = { title = it }, label = { Text("Film / Dizi Adı") }, singleLine = true)
                OutlinedTextField(
                    value = durationStr,
                    onValueChange = { durationStr = it.filter(Char::isDigit) },
                    label = { Text("Süre (dk)") },
                    keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Number),
                    singleLine = true
                )
                OutlinedTextField(value = overview, onValueChange = { overview = it }, label = { Text("Not / Konu") }, maxLines = 3)
            }
        },
        confirmButton = {
            Button(
                onClick = { onConfirm(title, durationStr.toIntOrNull() ?: 0, overview) },
                enabled = title.isNotBlank()
            ) { Text("Arşive Kaydet") }
        },
        dismissButton = { TextButton(onClick = onDismiss) { Text("İptal") } }
    )
}
