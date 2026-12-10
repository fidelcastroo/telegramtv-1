package com.telegramplus.ui.screens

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
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyRow
import androidx.compose.foundation.lazy.itemsIndexed
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.Add
import androidx.compose.material.icons.rounded.Folder
import androidx.compose.material.icons.rounded.PlayArrow
import androidx.compose.material.icons.rounded.School
import androidx.compose.material.icons.rounded.Search
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.LinearProgressIndicator
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.remember
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import coil.compose.AsyncImage
import com.telegramplus.data.local.CourseEntity
import com.telegramplus.data.local.CourseLessonEntity
import com.telegramplus.data.local.CustomPlaylistItemEntity
import com.telegramplus.data.local.MovieEntity
import com.telegramplus.data.local.VirtualEpisodeEntity
import com.telegramplus.insights.PlaylistWithItems
import com.telegramplus.ui.components.HomePlaylistsSection
import com.telegramplus.ui.components.TelegramTvLogo
import com.telegramplus.ui.theme.DisplayFontFamily
import com.telegramplus.ui.theme.HeroPurpleTop
import com.telegramplus.ui.theme.HeroSlateTop
import com.telegramplus.ui.theme.HeroWarmBrownTop
import com.telegramplus.ui.theme.TvBrandBlue
import com.telegramplus.util.Formatters

@Composable
fun HomeScreen(
    movies: List<MovieEntity>,
    episodes: List<VirtualEpisodeEntity>,
    courses: List<CourseEntity>,
    lessons: List<CourseLessonEntity>,
    hasActiveAudio: Boolean,
    onOpenFilesManager: () -> Unit,
    onOpenSearch: () -> Unit,
    onSelectMovie: (MovieEntity) -> Unit,
    onPlayMovie: (MovieEntity, VirtualEpisodeEntity?) -> Unit,
    onSelectCourse: (CourseEntity) -> Unit,
    onAddMovie: () -> Unit,
    onAddCourse: () -> Unit,
    playlists: List<PlaylistWithItems> = emptyList(),
    onCreatePlaylist: (String) -> Unit = {},
    onRenamePlaylist: (String, String) -> Unit = { _, _ -> },
    onDeletePlaylist: (String) -> Unit = {},
    onOpenPlaylistItem: (CustomPlaylistItemEntity) -> Unit = {},
    onMovePlaylistItem: (CustomPlaylistItemEntity, String) -> Unit = { _, _ -> },
    onRemovePlaylistItem: (CustomPlaylistItemEntity) -> Unit = {},
    modifier: Modifier = Modifier
) {
    val scheme = MaterialTheme.colorScheme
    val scrollState = rememberScrollState()

    // Select in-progress movie strictly from user's real library with active watch progress
    val heroMovie = remember(movies, episodes) {
        movies.firstOrNull { m ->
            m.lastPositionMs >= 3_000L || episodes.any { ep -> ep.movieId == m.id && !ep.isWatched && ep.lastPositionMs > ep.startMs + 1_500L }
        }
    }

    val heroEpisodes = remember(heroMovie, episodes) {
        heroMovie?.let { m ->
            episodes.filter { it.movieId == m.id }.sortedBy { it.episodeNumber }
        } ?: emptyList()
    }

    val activeHeroEpisode = remember(heroEpisodes) {
        heroEpisodes.firstOrNull { !it.isWatched && it.lastPositionMs > it.startMs + 1_500L }
            ?: heroEpisodes.firstOrNull { !it.isWatched }
            ?: heroEpisodes.firstOrNull()
    }

    val hasActiveHero = heroMovie != null && (heroMovie.lastPositionMs >= 3_000L ||
        (activeHeroEpisode != null && activeHeroEpisode.lastPositionMs > activeHeroEpisode.startMs + 1_500L))

    Column(
        modifier = modifier
            .fillMaxSize()
            .background(scheme.background)
            .verticalScroll(scrollState)
            .padding(bottom = if (hasActiveAudio) 168.dp else 104.dp)
    ) {
        // Top App Bar + Full-Width Cinematic Hero Section
        Box(
            modifier = Modifier
                .fillMaxWidth()
                .background(
                    Brush.verticalGradient(
                        colors = listOf(
                            HeroSlateTop,
                            Color(0xFF0E1D2B),
                            Color(0xFF050A0F),
                            scheme.background
                        )
                    )
                )
        ) {
            if (hasActiveHero && heroMovie != null && !heroMovie.posterUriOrUrl.isNullOrBlank()) {
                AsyncImage(
                    model = heroMovie.posterUriOrUrl,
                    contentDescription = heroMovie.title,
                    contentScale = ContentScale.Crop,
                    modifier = Modifier.matchParentSize()
                )
                Box(
                    modifier = Modifier
                        .matchParentSize()
                        .background(
                            Brush.verticalGradient(
                                colors = listOf(
                                    Color(0x77000000),
                                    Color(0xAA08111A),
                                    Color(0xEE05080C),
                                    scheme.background
                                )
                            )
                        )
                )
            } else if (hasActiveHero) {
                // Subtle cinematic mountain silhouette behind empty/no-poster hero
                Canvas(modifier = Modifier.matchParentSize()) {
                    val w = size.width
                    val h = size.height
                    val path1 = Path().apply {
                        moveTo(0f, h)
                        lineTo(w * 0.48f, h * 0.34f)
                        lineTo(w * 0.85f, h)
                        close()
                    }
                    val path2 = Path().apply {
                        moveTo(w * 0.35f, h)
                        lineTo(w * 0.78f, h * 0.48f)
                        lineTo(w, h * 0.85f)
                        lineTo(w, h)
                        close()
                    }
                    drawPath(path1, color = Color(0xFF0B1622).copy(alpha = 0.75f))
                    drawPath(path2, color = Color(0xFF0D1B29).copy(alpha = 0.7f))
                }
                Box(
                    modifier = Modifier
                        .matchParentSize()
                        .background(
                            Brush.verticalGradient(
                                colors = listOf(
                                    Color.Transparent,
                                    Color(0x88000000),
                                    scheme.background
                                )
                            )
                        )
                )
            }

            Column(modifier = Modifier.fillMaxWidth()) {
                // Top Bar: Telegram [TV] Logo (opens Files Manager) + Circular Search
                Row(
                    modifier = Modifier
                        .fillMaxWidth()
                        .padding(horizontal = 20.dp, vertical = 14.dp),
                    horizontalArrangement = Arrangement.SpaceBetween,
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    TelegramTvLogo(
                        fontSize = 22.sp,
                        onClick = onOpenFilesManager,
                        modifier = Modifier.testTag("home_telegram_tv_logo")
                    )

                    IconButton(
                        onClick = onOpenSearch,
                        modifier = Modifier
                            .size(42.dp)
                            .clip(CircleShape)
                            .background(scheme.surfaceContainer.copy(alpha = 0.85f))
                            .border(1.dp, scheme.outline, CircleShape)
                            .testTag("home_search_button")
                    ) {
                        Icon(
                            imageVector = Icons.Rounded.Search,
                            contentDescription = "Ara",
                            tint = scheme.onSurface,
                            modifier = Modifier.size(20.dp)
                        )
                    }
                }

                if (hasActiveHero) {
                    Spacer(Modifier.height(54.dp))
                }

                // Centered Hero Content
                Column(
                    modifier = Modifier
                        .fillMaxWidth()
                        .padding(horizontal = 24.dp, vertical = 16.dp),
                    horizontalAlignment = Alignment.CenterHorizontally
                ) {
                    if (hasActiveHero && heroMovie != null) {
                        val isResumed = heroMovie.lastPositionMs >= 3_000L ||
                            (activeHeroEpisode != null && activeHeroEpisode.lastPositionMs > activeHeroEpisode.startMs + 1_500L)

                        Text(
                            text = if (isResumed) "İZLEMEYE DEVAM ET" else "ÖNE ÇIKAN",
                            color = TvBrandBlue,
                            fontSize = 11.sp,
                            fontWeight = FontWeight.Bold,
                            letterSpacing = 1.6.sp
                        )
                        Spacer(Modifier.height(8.dp))
                        Text(
                            text = heroMovie.title,
                            color = Color.White,
                            fontFamily = DisplayFontFamily,
                            fontSize = 32.sp,
                            fontWeight = FontWeight.ExtraBold,
                            textAlign = TextAlign.Center,
                            maxLines = 2,
                            overflow = TextOverflow.Ellipsis,
                            modifier = Modifier.clickable { onSelectMovie(heroMovie) }
                        )
                        Spacer(Modifier.height(6.dp))

                        val metaParts = buildList {
                            formatMovieHoursMinutes(heroMovie.durationMs)?.let { add(it) }
                            add(
                                when (heroMovie.sourceType) {
                                    "TELEGRAM" -> "TG TV+"
                                    else -> "Cihaz"
                                }
                            )
                            if (!heroMovie.subtitleVttContent.isNullOrBlank() || !heroMovie.subtitle2VttContent.isNullOrBlank()) {
                                add("Altyazılı")
                            }
                        }
                        Text(
                            text = metaParts.joinToString(" • "),
                            color = Color(0xFFD0D6E0),
                            fontSize = 13.sp,
                            fontWeight = FontWeight.Medium,
                            maxLines = 1,
                            overflow = TextOverflow.Ellipsis
                        )

                        Spacer(Modifier.height(20.dp))

                        Row(
                            modifier = Modifier.fillMaxWidth(),
                            horizontalArrangement = Arrangement.spacedBy(12.dp),
                            verticalAlignment = Alignment.CenterVertically
                        ) {
                            Button(
                                onClick = { onPlayMovie(heroMovie, activeHeroEpisode) },
                                shape = RoundedCornerShape(50),
                                colors = ButtonDefaults.buttonColors(
                                    containerColor = Color.White,
                                    contentColor = Color.Black
                                ),
                                contentPadding = PaddingValues(vertical = 13.dp),
                                modifier = Modifier
                                    .weight(1f)
                                    .height(48.dp)
                                    .testTag("home_hero_play_button")
                            ) {
                                Icon(
                                    imageVector = Icons.Rounded.PlayArrow,
                                    contentDescription = null,
                                    modifier = Modifier.size(22.dp)
                                )
                                Spacer(Modifier.width(6.dp))
                                Text(
                                    text = if (isResumed) "Devam Et" else "Oynat",
                                    fontSize = 15.sp,
                                    fontWeight = FontWeight.Bold
                                )
                            }

                            IconButton(
                                onClick = onAddMovie,
                                modifier = Modifier
                                    .size(48.dp)
                                    .clip(CircleShape)
                                    .background(Color(0xCC1E242E))
                                    .border(1.dp, Color(0x44FFFFFF), CircleShape)
                                    .testTag("home_hero_add_button")
                            ) {
                                Icon(
                                    imageVector = Icons.Rounded.Add,
                                    contentDescription = "Film Ekle",
                                    tint = Color.White,
                                    modifier = Modifier.size(22.dp)
                                )
                            }
                        }
                    }
                }
            }
        }

        Spacer(Modifier.height(18.dp))

        // SECTION 1: Sıradaki Bölümler (or Filmlerim when no virtual episodes exist yet)
        if (heroMovie != null && heroEpisodes.isNotEmpty()) {
            Text(
                text = "Sıradaki Bölümler",
                color = scheme.onBackground,
                fontSize = 19.sp,
                fontWeight = FontWeight.Bold,
                modifier = Modifier.padding(horizontal = 20.dp)
            )
            Spacer(Modifier.height(12.dp))

            LazyRow(
                contentPadding = PaddingValues(horizontal = 20.dp),
                horizontalArrangement = Arrangement.spacedBy(14.dp)
            ) {
                itemsIndexed(heroEpisodes, key = { index, ep -> "hero_ep_${ep.id}_$index" }) { _, ep ->
                    val epDur = (ep.endMs - ep.startMs).coerceAtLeast(0L)
                    val isResumed = !ep.isWatched && ep.lastPositionMs > ep.startMs + 1_500L && ep.lastPositionMs < ep.endMs - 2_000L
                    val progressFrac = when {
                        ep.isWatched -> 1f
                        isResumed && epDur > 0L -> ((ep.lastPositionMs - ep.startMs).toFloat() / epDur.toFloat()).coerceIn(0f, 1f)
                        else -> 0f
                    }
                    val thumb = ep.coverUriOrUrl ?: heroMovie.posterUriOrUrl

                    Column(
                        modifier = Modifier
                            .width(176.dp)
                            .clickable { onPlayMovie(heroMovie, ep) }
                            .testTag("home_next_episode_${ep.episodeNumber}")
                    ) {
                        Box(
                            modifier = Modifier
                                .fillMaxWidth()
                                .height(102.dp)
                                .clip(RoundedCornerShape(16.dp))
                                .background(
                                    Brush.verticalGradient(
                                        listOf(HeroSlateTop, scheme.surfaceContainer)
                                    )
                                )
                                .border(1.dp, scheme.outline, RoundedCornerShape(16.dp))
                        ) {
                            if (!thumb.isNullOrBlank()) {
                                AsyncImage(
                                    model = thumb,
                                    contentDescription = ep.title,
                                    contentScale = ContentScale.Crop,
                                    modifier = Modifier.fillMaxSize()
                                )
                                Box(
                                    modifier = Modifier
                                        .fillMaxSize()
                                        .background(Color(0x44000000))
                                )
                            }
                            if (progressFrac > 0f) {
                                LinearProgressIndicator(
                                    progress = { progressFrac },
                                    modifier = Modifier
                                        .fillMaxWidth()
                                        .height(3.5.dp)
                                        .align(Alignment.BottomCenter),
                                    color = TvBrandBlue,
                                    trackColor = Color(0x55FFFFFF)
                                )
                            }
                        }
                        Spacer(Modifier.height(8.dp))
                        Text(
                            text = ep.title.ifBlank { heroMovie.title.ifBlank { "${ep.episodeNumber}. Bölüm" } },
                            color = scheme.onBackground,
                            fontSize = 14.sp,
                            fontWeight = FontWeight.SemiBold,
                            maxLines = 1,
                            overflow = TextOverflow.Ellipsis,
                            modifier = Modifier.padding(horizontal = 8.dp)
                        )
                        val mins = (epDur / 60_000L).coerceAtLeast(1L)
                        Text(
                            text = when {
                                ep.isWatched -> "İzlendi"
                                isResumed -> "Kaldığı yer ${Formatters.formatDurationMillis(ep.lastPositionMs) ?: "00:00"}"
                                else -> "$mins dk"
                            },
                            color = scheme.onSurfaceVariant,
                            fontSize = 12.sp,
                            maxLines = 1,
                            overflow = TextOverflow.Ellipsis,
                            modifier = Modifier.padding(horizontal = 8.dp)
                        )
                    }
                }
            }
            Spacer(Modifier.height(26.dp))
        }

        // SECTION 2: Kurslarım (Only shown when user actually has courses added)
        if (courses.isNotEmpty()) {
            Text(
                text = "Kurslarım",
                color = scheme.onBackground,
                fontSize = 19.sp,
                fontWeight = FontWeight.Bold,
                modifier = Modifier.padding(horizontal = 20.dp)
            )
            Spacer(Modifier.height(12.dp))

            val courseGradients = listOf(
                listOf(HeroPurpleTop, Color(0xFF130822)),
                listOf(HeroWarmBrownTop, Color(0xFF1F1008)),
                listOf(HeroSlateTop, Color(0xFF09141E))
            )
            LazyRow(
                contentPadding = PaddingValues(horizontal = 20.dp),
                horizontalArrangement = Arrangement.spacedBy(14.dp)
            ) {
                itemsIndexed(courses, key = { idx, c -> "home_course_${c.id}_$idx" }) { idx, course ->
                    val gradient = courseGradients[idx % courseGradients.size]
                    val courseLessons = lessons.filter { it.courseId == course.id }
                    val doneCount = courseLessons.count { it.isCompleted }

                    Box(
                        modifier = Modifier
                            .width(190.dp)
                            .height(106.dp)
                            .clip(RoundedCornerShape(20.dp))
                            .background(Brush.linearGradient(gradient))
                            .border(1.dp, scheme.outline, RoundedCornerShape(20.dp))
                            .clickable { onSelectCourse(course) }
                            .testTag("home_course_card_${course.id}")
                    ) {
                        if (!course.coverUriOrUrl.isNullOrBlank()) {
                            AsyncImage(
                                model = course.coverUriOrUrl,
                                contentDescription = course.title,
                                contentScale = ContentScale.Crop,
                                modifier = Modifier.fillMaxSize()
                            )
                            Box(
                                modifier = Modifier
                                    .fillMaxSize()
                                    .background(
                                        Brush.verticalGradient(
                                            listOf(Color(0x33000000), Color(0xCC000000))
                                        )
                                    )
                            )
                        }
                        Column(
                            modifier = Modifier
                                .align(Alignment.BottomStart)
                                .padding(14.dp),
                            verticalArrangement = Arrangement.spacedBy(2.dp)
                        ) {
                            Text(
                                text = course.title,
                                color = Color.White,
                                fontSize = 15.sp,
                                fontWeight = FontWeight.Bold,
                                maxLines = 2,
                                overflow = TextOverflow.Ellipsis
                            )
                            Text(
                                text = "$doneCount/${courseLessons.size} Ders",
                                color = Color(0xFFC4CAD4),
                                fontSize = 11.sp,
                                fontWeight = FontWeight.Medium
                            )
                        }
                    }
                }
            }
            Spacer(Modifier.height(26.dp))
        }

        // SECTION 3: Custom & Preset Playlists (always visible for quick web/movie organization)
        HomePlaylistsSection(
            playlists = playlists,
            onCreatePlaylist = onCreatePlaylist,
            onRenamePlaylist = onRenamePlaylist,
            onDeletePlaylist = onDeletePlaylist,
            onOpenPlaylistItem = onOpenPlaylistItem,
            onMovePlaylistItem = onMovePlaylistItem,
            onRemovePlaylistItem = onRemovePlaylistItem
        )
    }
}

internal fun formatMovieHoursMinutes(durationMs: Long): String? {
    if (durationMs <= 0L) return null
    val totalMins = (durationMs / 60_000L).coerceAtLeast(1L)
    val hours = totalMins / 60L
    val mins = totalMins % 60L
    return when {
        hours > 0L && mins > 0L -> "$hours sa $mins dk"
        hours > 0L -> "$hours sa"
        else -> "$mins dk"
    }
}
