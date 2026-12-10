package com.telegramplus.ui.screens

import android.net.Uri
import androidx.activity.compose.BackHandler
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.PickVisualMediaRequest
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.BorderStroke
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
import androidx.compose.foundation.lazy.itemsIndexed
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.rounded.KeyboardArrowLeft
import androidx.compose.material.icons.rounded.Add
import androidx.compose.material.icons.rounded.ArrowDownward
import androidx.compose.material.icons.rounded.ArrowUpward
import androidx.compose.material.icons.rounded.BarChart
import androidx.compose.material.icons.rounded.Check
import androidx.compose.material.icons.rounded.CheckCircle
import androidx.compose.material.icons.rounded.Close
import androidx.compose.material.icons.rounded.DeleteOutline
import androidx.compose.material.icons.rounded.Download
import androidx.compose.material.icons.rounded.Edit
import androidx.compose.material.icons.rounded.GraphicEq
import androidx.compose.material.icons.rounded.Headphones
import androidx.compose.material.icons.rounded.Image
import androidx.compose.material.icons.rounded.MoreHoriz
import androidx.compose.material.icons.rounded.MoreVert
import androidx.compose.material.icons.rounded.PhotoLibrary
import androidx.compose.material.icons.rounded.PlayArrow
import androidx.compose.material.icons.rounded.PlaylistPlay
import androidx.compose.material.icons.rounded.Timer
import androidx.compose.material.icons.rounded.Videocam
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.DropdownMenu
import androidx.compose.material3.DropdownMenuItem
import androidx.compose.material3.FilledTonalButton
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
import androidx.compose.runtime.mutableStateListOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.luminance
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import coil.compose.AsyncImage
import com.telegramplus.data.local.CourseEntity
import com.telegramplus.data.local.CourseLessonEntity
import com.telegramplus.data.local.CourseStatsSummary
import com.telegramplus.data.local.OfflineVaultEntity
import com.telegramplus.data.local.TelegramVfsFileEntity
import com.telegramplus.data.local.TransferDirection
import com.telegramplus.data.local.TransferTaskEntity
import com.telegramplus.data.repository.CourseLessonInput
import com.telegramplus.engine.GlobalTransferTelemetry
import com.telegramplus.service.CourseAudioState
import com.telegramplus.ui.components.AnimatedTelegramTvBadge
import com.telegramplus.ui.components.MiniTelegramTvBadge
import com.telegramplus.ui.components.OfflineVaultStatusButton
import com.telegramplus.ui.components.TelegramVideoPickerSheet
import com.telegramplus.ui.components.VaultDownloadStage
import com.telegramplus.ui.components.VideoSourcePickerBottomSheet
import com.telegramplus.ui.components.resolveTelegramVaultDownloadState
import com.telegramplus.ui.theme.DisplayFontFamily
import com.telegramplus.ui.theme.DownloadViolet
import com.telegramplus.ui.theme.HeroPurpleTop
import com.telegramplus.ui.theme.HeroSlateTop
import com.telegramplus.ui.theme.HeroWarmBrownTop
import com.telegramplus.ui.theme.MonoFontFamily
import com.telegramplus.ui.theme.TurboEmerald
import com.telegramplus.ui.theme.TvBlue
import com.telegramplus.ui.theme.TvBrandBlue
import com.telegramplus.ui.viewmodel.TelegramVideoPickerState
import com.telegramplus.util.Formatters

@Composable
fun CoursesScreen(
    courses: List<CourseEntity>,
    allLessons: List<CourseLessonEntity>,
    stats: CourseStatsSummary,
    hasActiveAudio: Boolean,
    courseAudioState: CourseAudioState = CourseAudioState(),
    telegramPickerState: TelegramVideoPickerState,
    offlineVaultItems: List<OfflineVaultEntity> = emptyList(),
    transfers: List<TransferTaskEntity> = emptyList(),
    telemetry: GlobalTransferTelemetry = GlobalTransferTelemetry(),
    initialSelectedCourseId: String? = null,
    onConsumeInitialCourse: () -> Unit = {},
    openCreateCourseRequest: Boolean = false,
    onConsumeCreateCourseRequest: () -> Unit = {},
    onOpenTelegramPicker: () -> Unit,
    onCloseTelegramPicker: () -> Unit,
    onOpenTelegramPickerFolder: (TelegramVfsFileEntity) -> Unit,
    onTelegramPickerBreadcrumb: (Int) -> Unit,
    onResolveLocalInputs: (List<Uri>) -> List<CourseLessonInput>,
    onTelegramFilesToInputs: (List<TelegramVfsFileEntity>) -> List<CourseLessonInput>,
    onCreateCourse: (title: String, description: String, coverUriOrUrl: String?, lessons: List<CourseLessonInput>) -> Unit,
    onAddLessonsToCourse: (courseId: String, lessons: List<CourseLessonInput>) -> Unit,
    onUpdateCourseDetails: (courseId: String, title: String, description: String, coverUriOrUrl: String?) -> Unit,
    onRenameLesson: (lessonId: String, title: String) -> Unit,
    onMoveLesson: (courseId: String, lessonId: String, moveUp: Boolean) -> Unit,
    onDeleteLesson: (courseId: String, lessonId: String) -> Unit,
    onDeleteCourse: (courseId: String) -> Unit,
    onPlayLessonVideo: (CourseEntity, CourseLessonEntity) -> Unit,
    onPlayLessonAudio: (courseId: String, lessonId: String) -> Unit,
    onExpandAudioPlayer: () -> Unit = {},
    onDownloadTelegramFile: (String) -> Unit = {},
    onDownloadTelegramBatch: (List<String>) -> Unit = {},
    onCancelDownloadFile: (String) -> Unit = {}
) {
    val scheme = MaterialTheme.colorScheme
    var selectedCourseId by remember { mutableStateOf<String?>(null) }
    var showCreateDialog by remember { mutableStateOf(false) }
    var showStatsDialog by remember { mutableStateOf(false) }
    var showSourceMenuSheet by remember { mutableStateOf(false) }
    var pickingForCourseId by remember { mutableStateOf<String?>(null) }
    var createCoverUri by remember { mutableStateOf<String?>(null) }
    var editCoverOverride by remember { mutableStateOf<Pair<String, String?>?>(null) }
    val pendingDraftLessons = remember { mutableStateListOf<CourseLessonInput>() }
    var showCourseTelegramPicker by remember { mutableStateOf(false) }

    LaunchedEffect(initialSelectedCourseId) {
        if (!initialSelectedCourseId.isNullOrBlank()) {
            selectedCourseId = initialSelectedCourseId
            onConsumeInitialCourse()
        }
    }

    LaunchedEffect(openCreateCourseRequest) {
        if (openCreateCourseRequest) {
            selectedCourseId = null
            pendingDraftLessons.clear()
            pickingForCourseId = null
            createCoverUri = null
            showCreateDialog = true
            onConsumeCreateCourseRequest()
        }
    }

    val selectedCourse = remember(courses, selectedCourseId) {
        courses.firstOrNull { it.id == selectedCourseId }
    }

    val localMultiLauncher = rememberLauncherForActivityResult(
        contract = ActivityResultContracts.OpenMultipleDocuments()
    ) { uris ->
        if (uris.isNotEmpty()) {
            val resolved = onResolveLocalInputs(uris)
            val appendId = pickingForCourseId
            if (appendId != null) {
                onAddLessonsToCourse(appendId, resolved)
                pickingForCourseId = null
            } else {
                pendingDraftLessons.addAll(resolved)
            }
        }
    }

    BackHandler(enabled = selectedCourse != null) {
        selectedCourseId = null
    }

    val bottomScrollPadding = if (hasActiveAudio) 172.dp else 108.dp

    Box(
        modifier = Modifier
            .fillMaxSize()
            .background(scheme.background)
    ) {
        if (selectedCourse != null) {
            val lessons = remember(allLessons, selectedCourse.id) {
                allLessons.filter { it.courseId == selectedCourse.id }.sortedBy { it.sortOrder }
            }
            val courseIndex = remember(courses, selectedCourse.id) {
                courses.indexOfFirst { it.id == selectedCourse.id }.coerceAtLeast(0)
            }
            CourseDetailView(
                course = selectedCourse,
                courseColorIndex = courseIndex,
                lessons = lessons,
                courseAudioState = courseAudioState,
                offlineVaultItems = offlineVaultItems,
                transfers = transfers,
                telemetry = telemetry,
                bottomExtraPadding = bottomScrollPadding,
                externalEditCover = editCoverOverride?.takeIf { it.first == selectedCourse.id }?.second,
                hasExternalEditCover = editCoverOverride?.first == selectedCourse.id,
                onConsumeExternalEditCover = { editCoverOverride = null },
                onBack = { selectedCourseId = null },
                onAddLessonsClick = {
                    pickingForCourseId = selectedCourse.id
                    showSourceMenuSheet = true
                },
                onUpdateCourseDetails = { t, d, cov -> onUpdateCourseDetails(selectedCourse.id, t, d, cov) },
                onRenameLesson = onRenameLesson,
                onMoveLesson = { lId, up -> onMoveLesson(selectedCourse.id, lId, up) },
                onDeleteLesson = { lId -> onDeleteLesson(selectedCourse.id, lId) },
                onDeleteCourse = {
                    onDeleteCourse(selectedCourse.id)
                    selectedCourseId = null
                },
                onPlayVideo = { lesson -> onPlayLessonVideo(selectedCourse, lesson) },
                onPlayAudio = { lesson -> onPlayLessonAudio(selectedCourse.id, lesson.id) },
                onExpandAudioPlayer = onExpandAudioPlayer,
                onDownloadTelegramFile = onDownloadTelegramFile,
                onDownloadTelegramBatch = onDownloadTelegramBatch,
                onCancelDownloadFile = onCancelDownloadFile
            )
        } else {
            Column(modifier = Modifier.fillMaxSize()) {
                // Header: "Kurslar" + Stats Circular Button + Blue "+" Circular Button
                Row(
                    modifier = Modifier
                        .fillMaxWidth()
                        .padding(start = 20.dp, end = 20.dp, top = 14.dp, bottom = 14.dp),
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.SpaceBetween
                ) {
                    Text(
                        text = "Kurslar",
                        color = scheme.onBackground,
                        fontFamily = DisplayFontFamily,
                        fontSize = 32.sp,
                        fontWeight = FontWeight.ExtraBold
                    )

                    Row(horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                        IconButton(
                            onClick = { showStatsDialog = true },
                            modifier = Modifier
                                .size(42.dp)
                                .clip(CircleShape)
                                .background(scheme.surfaceContainer)
                                .border(1.dp, scheme.outline, CircleShape)
                                .testTag("courses_tab_stats")
                        ) {
                            Icon(
                                imageVector = Icons.Rounded.BarChart,
                                contentDescription = "Çalışma İstatistikleri",
                                tint = scheme.onSurface,
                                modifier = Modifier.size(20.dp)
                            )
                        }
                        IconButton(
                            onClick = {
                                pendingDraftLessons.clear()
                                pickingForCourseId = null
                                createCoverUri = null
                                showCreateDialog = true
                            },
                            modifier = Modifier
                                .size(42.dp)
                                .clip(CircleShape)
                                .background(TvBlue)
                                .testTag("create_course_button")
                        ) {
                            Icon(
                                imageVector = Icons.Rounded.Add,
                                contentDescription = "Yeni Kurs",
                                tint = Color.White,
                                modifier = Modifier.size(22.dp)
                            )
                        }
                    }
                }

                if (courses.isEmpty()) {
                    Box(
                        modifier = Modifier
                            .fillMaxSize()
                            .padding(horizontal = 24.dp, vertical = 24.dp)
                            .padding(bottom = bottomScrollPadding),
                        contentAlignment = Alignment.Center
                    ) {
                        Column(
                            horizontalAlignment = Alignment.CenterHorizontally,
                            verticalArrangement = Arrangement.spacedBy(12.dp)
                        ) {
                            Icon(
                                imageVector = Icons.Rounded.PlaylistPlay,
                                contentDescription = null,
                                tint = TvBrandBlue,
                                modifier = Modifier.size(56.dp)
                            )
                            Text(
                                text = "Henüz Kursunuz Yok",
                                color = scheme.onBackground,
                                fontSize = 18.sp,
                                fontWeight = FontWeight.Bold
                            )
                            Text(
                                text = "TG TV+ bulutunuzdan veya cihazınızdan eğitim videoları ve ses dosyaları ekleyip kurs oluşturun.",
                                color = scheme.onSurfaceVariant,
                                fontSize = 13.sp,
                                textAlign = TextAlign.Center
                            )
                            Spacer(Modifier.height(4.dp))
                            Button(
                                onClick = {
                                    pendingDraftLessons.clear()
                                    pickingForCourseId = null
                                    createCoverUri = null
                                    showCreateDialog = true
                                },
                                shape = RoundedCornerShape(50),
                                colors = ButtonDefaults.buttonColors(
                                    containerColor = scheme.onBackground,
                                    contentColor = scheme.background
                                )
                            ) {
                                Icon(Icons.Rounded.Add, contentDescription = null, modifier = Modifier.size(18.dp))
                                Spacer(Modifier.width(6.dp))
                                Text("İlk Kursu Oluştur", fontWeight = FontWeight.Bold)
                            }
                        }
                    }
                } else {
                    val accentPalettes = remember {
                        listOf(
                            listOf(HeroPurpleTop, Color(0xFF120820)),
                            listOf(HeroWarmBrownTop, Color(0xFF1B0E07)),
                            listOf(HeroSlateTop, Color(0xFF0A141E))
                        )
                    }
                    LazyColumn(
                        modifier = Modifier.fillMaxSize(),
                        contentPadding = PaddingValues(start = 20.dp, end = 20.dp, top = 4.dp, bottom = bottomScrollPadding),
                        verticalArrangement = Arrangement.spacedBy(14.dp)
                    ) {
                        itemsIndexed(courses, key = { idx, c -> "course_${c.id}_$idx" }) { idx, course ->
                            val lessons = allLessons.filter { it.courseId == course.id }.sortedBy { it.sortOrder }
                            val doneCount = lessons.count { it.isCompleted }
                            val totalCount = lessons.size
                            val pct = if (totalCount > 0) doneCount.toFloat() / totalCount.toFloat() else 0f
                            val palette = accentPalettes[idx % accentPalettes.size]
                            val resumeTarget = lessons.firstOrNull { !it.isCompleted } ?: lessons.firstOrNull()

                            Surface(
                                color = scheme.surfaceContainerLow,
                                shape = RoundedCornerShape(22.dp),
                                border = BorderStroke(
                                    1.dp,
                                    if (course.isCompleted) TurboEmerald.copy(alpha = 0.6f) else scheme.outline
                                ),
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .clip(RoundedCornerShape(22.dp))
                                    .clickable { selectedCourseId = course.id }
                                    .testTag("course_card_${course.id}")
                            ) {
                                Column {
                                    Box(
                                        modifier = Modifier
                                            .fillMaxWidth()
                                            .height(124.dp)
                                            .background(Brush.linearGradient(palette))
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

                                        Surface(
                                            color = if (course.isCompleted) TurboEmerald else Color(0xB8000000),
                                            shape = RoundedCornerShape(999.dp),
                                            modifier = Modifier
                                                .align(Alignment.TopEnd)
                                                .padding(12.dp)
                                        ) {
                                            Row(
                                                modifier = Modifier.padding(horizontal = 10.dp, vertical = 4.dp),
                                                verticalAlignment = Alignment.CenterVertically,
                                                horizontalArrangement = Arrangement.spacedBy(4.dp)
                                            ) {
                                                if (course.isCompleted) {
                                                    Icon(Icons.Rounded.CheckCircle, contentDescription = null, tint = Color.Black, modifier = Modifier.size(14.dp))
                                                }
                                                Text(
                                                    text = if (course.isCompleted) "Tamamlandı" else "$doneCount/$totalCount Ders",
                                                    color = if (course.isCompleted) Color.Black else Color.White,
                                                    fontSize = 11.sp,
                                                    fontWeight = FontWeight.Bold
                                                )
                                            }
                                        }

                                        Text(
                                            text = course.title,
                                            color = Color.White,
                                            fontFamily = DisplayFontFamily,
                                            fontSize = 20.sp,
                                            fontWeight = FontWeight.ExtraBold,
                                            maxLines = 2,
                                            overflow = TextOverflow.Ellipsis,
                                            modifier = Modifier
                                                .align(Alignment.BottomStart)
                                                .padding(16.dp)
                                        )
                                    }

                                    Column(
                                        modifier = Modifier.padding(16.dp),
                                        verticalArrangement = Arrangement.spacedBy(10.dp)
                                    ) {
                                        LinearProgressIndicator(
                                            progress = { pct },
                                            color = if (course.isCompleted) TurboEmerald else scheme.onSurface,
                                            trackColor = scheme.surfaceContainerHighest,
                                            modifier = Modifier
                                                .fillMaxWidth()
                                                .height(5.dp)
                                                .clip(RoundedCornerShape(999.dp))
                                        )

                                        Row(
                                            modifier = Modifier.fillMaxWidth(),
                                            horizontalArrangement = Arrangement.SpaceBetween,
                                            verticalAlignment = Alignment.CenterVertically
                                        ) {
                                            Text(
                                                text = "%${(pct * 100).toInt()} tamamlandı",
                                                color = scheme.onSurfaceVariant,
                                                fontSize = 12.sp
                                            )
                                            if (resumeTarget != null) {
                                                Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                                                    IconButton(
                                                        onClick = { onPlayLessonAudio(course.id, resumeTarget.id) },
                                                        modifier = Modifier
                                                            .size(38.dp)
                                                            .clip(CircleShape)
                                                            .background(scheme.surfaceContainer)
                                                            .border(1.dp, scheme.outline, CircleShape)
                                                    ) {
                                                        Icon(
                                                            Icons.Rounded.Headphones,
                                                            contentDescription = "Ses Modu",
                                                            tint = scheme.onSurface,
                                                            modifier = Modifier.size(18.dp)
                                                        )
                                                    }
                                                    Button(
                                                        onClick = { onPlayLessonVideo(course, resumeTarget) },
                                                        shape = RoundedCornerShape(50),
                                                        colors = ButtonDefaults.buttonColors(
                                                            containerColor = scheme.onSurface,
                                                            contentColor = scheme.surface
                                                        ),
                                                        contentPadding = PaddingValues(horizontal = 14.dp, vertical = 6.dp),
                                                        modifier = Modifier.height(38.dp)
                                                    ) {
                                                        Icon(Icons.Rounded.PlayArrow, contentDescription = null, modifier = Modifier.size(18.dp))
                                                        Spacer(Modifier.width(4.dp))
                                                        Text("Devam Et", fontSize = 13.sp, fontWeight = FontWeight.Bold)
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
            }
        }
    }

    if (showStatsDialog) {
        AlertDialog(
            onDismissRequest = { showStatsDialog = false },
            containerColor = scheme.surfaceContainer,
            title = { Text("Çalışma İstatistikleri", color = scheme.onSurface) },
            text = { CourseStatsDashboard(stats = stats) },
            confirmButton = {
                TextButton(onClick = { showStatsDialog = false }) { Text("Kapat") }
            }
        )
    }

    if (showCreateDialog) {
        CreateCourseDialog(
            draftLessons = pendingDraftLessons,
            selectedCoverUri = createCoverUri,
            onUpdateCoverUri = { createCoverUri = it },
            onOpenSourceSheet = {
                pickingForCourseId = null
                showSourceMenuSheet = true
            },
            onPickFromTelegram = {
                pickingForCourseId = null
                showCourseTelegramPicker = true
                onOpenTelegramPicker()
            },
            onPickFromLocal = {
                pickingForCourseId = null
                localMultiLauncher.launch(arrayOf("video/*", "audio/*"))
            },
            onUpdateLessonTitle = { idx, newTitle ->
                if (idx in pendingDraftLessons.indices) {
                    pendingDraftLessons[idx] = pendingDraftLessons[idx].copy(title = newTitle)
                }
            },
            onRemoveDraftLesson = { idx ->
                if (idx in pendingDraftLessons.indices) pendingDraftLessons.removeAt(idx)
            },
            onConfirm = { title, desc ->
                onCreateCourse(title, desc, createCoverUri, pendingDraftLessons.toList())
                pendingDraftLessons.clear()
                createCoverUri = null
                showCreateDialog = false
            },
            onDismiss = {
                pendingDraftLessons.clear()
                createCoverUri = null
                showCreateDialog = false
            }
        )
    }

    if (showSourceMenuSheet) {
        VideoSourcePickerBottomSheet(
            title = "Kursa Video / Ses Ekle",
            onSelectTelegram = {
                showCourseTelegramPicker = true
                onOpenTelegramPicker()
            },
            onSelectLocal = {
                localMultiLauncher.launch(arrayOf("video/*", "audio/*"))
            },
            onDismiss = { showSourceMenuSheet = false }
        )
    }

    if (showCourseTelegramPicker) {
        TelegramVideoPickerSheet(
            state = telegramPickerState,
            title = "TG TV+ Derslerini Seç",
            multiSelect = true,
            onOpenFolder = onOpenTelegramPickerFolder,
            onBreadcrumbClick = onTelegramPickerBreadcrumb,
            onConfirmSelection = { tgFiles ->
                val inputs = onTelegramFilesToInputs(tgFiles)
                val appendId = pickingForCourseId
                if (appendId != null) {
                    onAddLessonsToCourse(appendId, inputs)
                    pickingForCourseId = null
                } else {
                    pendingDraftLessons.addAll(inputs)
                }
                showCourseTelegramPicker = false
                onCloseTelegramPicker()
            },
            onDismiss = {
                showCourseTelegramPicker = false
                onCloseTelegramPicker()
            }
        )
    }
}

@Composable
private fun CourseDetailView(
    course: CourseEntity,
    courseColorIndex: Int,
    lessons: List<CourseLessonEntity>,
    courseAudioState: CourseAudioState,
    offlineVaultItems: List<OfflineVaultEntity>,
    transfers: List<TransferTaskEntity>,
    telemetry: GlobalTransferTelemetry,
    bottomExtraPadding: Dp,
    externalEditCover: String?,
    hasExternalEditCover: Boolean,
    onConsumeExternalEditCover: () -> Unit,
    onBack: () -> Unit,
    onAddLessonsClick: () -> Unit,
    onUpdateCourseDetails: (String, String, String?) -> Unit,
    onRenameLesson: (String, String) -> Unit,
    onMoveLesson: (String, Boolean) -> Unit,
    onDeleteLesson: (String) -> Unit,
    onDeleteCourse: () -> Unit,
    onPlayVideo: (CourseLessonEntity) -> Unit,
    onPlayAudio: (CourseLessonEntity) -> Unit,
    onExpandAudioPlayer: () -> Unit,
    onDownloadTelegramFile: (String) -> Unit,
    onDownloadTelegramBatch: (List<String>) -> Unit,
    onCancelDownloadFile: (String) -> Unit
) {
    val scheme = MaterialTheme.colorScheme
    val isDarkTheme = scheme.background.luminance() < 0.5f
    val hasCover = !course.coverUriOrUrl.isNullOrBlank()
    val darkHeader = isDarkTheme || hasCover

    var showOverflowMenu by remember { mutableStateOf(false) }
    var editingCourse by remember { mutableStateOf(false) }
    var editingLesson by remember { mutableStateOf<CourseLessonEntity?>(null) }
    var confirmDeleteCourse by remember { mutableStateOf(false) }

    val doneCount = lessons.count { it.isCompleted }
    val pct = if (lessons.isNotEmpty()) (doneCount * 100) / lessons.size else 0
    val progressFrac = if (lessons.isNotEmpty()) doneCount.toFloat() / lessons.size.toFloat() else 0f

    val resumeIdx = remember(lessons) {
        val idx = lessons.indexOfFirst { !it.isCompleted }
        if (idx >= 0) idx else 0
    }
    val resumeLesson = lessons.getOrNull(resumeIdx)

    val tgLessonIds = remember(lessons) {
        lessons.filter { it.sourceType == "TELEGRAM" && !it.driveFileId.isNullOrBlank() }
            .mapNotNull { it.driveFileId }
            .distinct()
    }
    val tgStates = tgLessonIds.map { id ->
        id to resolveTelegramVaultDownloadState(id, offlineVaultItems, transfers, telemetry)
    }
    val allTgCached = tgLessonIds.isNotEmpty() && tgStates.all { it.second.stage == VaultDownloadStage.CACHED }
    val downloadingTgStates = tgStates.filter { it.second.stage == VaultDownloadStage.DOWNLOADING }
    val isAnyTgDownloading = downloadingTgStates.isNotEmpty()
    val batchProgress = if (downloadingTgStates.isNotEmpty()) {
        downloadingTgStates.map { it.second.progress }.average().toFloat().coerceIn(0.06f, 0.99f)
    } else 0f

    val topAccent = when (courseColorIndex % 3) {
        0 -> HeroPurpleTop
        1 -> HeroWarmBrownTop
        else -> HeroSlateTop
    }
    val badgeTint = when (courseColorIndex % 3) {
        0 -> Color(0xFF28223C)
        1 -> Color(0xFF422316)
        else -> Color(0xFF13263A)
    }

    LazyColumn(
        modifier = Modifier
            .fillMaxSize()
            .background(scheme.background),
        contentPadding = PaddingValues(bottom = bottomExtraPadding),
        verticalArrangement = Arrangement.spacedBy(10.dp)
    ) {
        // Full-Width Tinted Gradient Header matching telegram-tv-bolumler-indirme
        item(key = "course_detail_header") {
            Box(
                modifier = Modifier
                    .fillMaxWidth()
                    .background(
                        Brush.verticalGradient(
                            colors = if (isDarkTheme) {
                                listOf(topAccent, topAccent.copy(alpha = 0.45f), scheme.background)
                            } else {
                                listOf(topAccent.copy(alpha = 0.20f), scheme.background)
                            }
                        )
                    )
            ) {
                if (hasCover) {
                    AsyncImage(
                        model = course.coverUriOrUrl,
                        contentDescription = course.title,
                        contentScale = ContentScale.Crop,
                        modifier = Modifier.matchParentSize()
                    )
                    Box(
                        modifier = Modifier
                            .matchParentSize()
                            .background(
                                Brush.verticalGradient(
                                    listOf(Color(0x66000000), Color(0xBB000000), scheme.background)
                                )
                            )
                    )
                }

                Column(
                    modifier = Modifier
                        .fillMaxWidth()
                        .padding(horizontal = 20.dp, vertical = 14.dp)
                ) {
                    // Top Nav Row: Circular Back (<) + Circular Overflow (...)
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.SpaceBetween,
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        IconButton(
                            onClick = onBack,
                            modifier = Modifier
                                .size(42.dp)
                                .clip(CircleShape)
                                .background(if (darkHeader) Color(0x66000000) else scheme.surfaceContainer.copy(alpha = 0.9f))
                                .border(1.dp, if (darkHeader) Color(0x33FFFFFF) else scheme.outline, CircleShape)
                        ) {
                            Icon(
                                imageVector = Icons.AutoMirrored.Rounded.KeyboardArrowLeft,
                                contentDescription = "Geri",
                                tint = if (darkHeader) Color.White else scheme.onSurface,
                                modifier = Modifier.size(24.dp)
                            )
                        }

                        Box {
                            IconButton(
                                onClick = { showOverflowMenu = true },
                                modifier = Modifier
                                    .size(42.dp)
                                    .clip(CircleShape)
                                    .background(if (darkHeader) Color(0x66000000) else scheme.surfaceContainer.copy(alpha = 0.9f))
                                    .border(1.dp, if (darkHeader) Color(0x33FFFFFF) else scheme.outline, CircleShape)
                            ) {
                                Icon(
                                    imageVector = Icons.Rounded.MoreHoriz,
                                    contentDescription = "Kurs Seçenekleri",
                                    tint = if (darkHeader) Color.White else scheme.onSurface
                                )
                            }

                            DropdownMenu(
                                expanded = showOverflowMenu,
                                onDismissRequest = { showOverflowMenu = false },
                                containerColor = scheme.surfaceContainer
                            ) {
                                DropdownMenuItem(
                                    text = { Text("Kursu Düzenle", color = scheme.onSurface) },
                                    leadingIcon = { Icon(Icons.Rounded.Edit, contentDescription = null, tint = scheme.onSurface) },
                                    onClick = {
                                        showOverflowMenu = false
                                        editingCourse = true
                                    }
                                )
                                DropdownMenuItem(
                                    text = { Text("Kursu Sil", color = scheme.error) },
                                    leadingIcon = { Icon(Icons.Rounded.DeleteOutline, contentDescription = null, tint = scheme.error) },
                                    onClick = {
                                        showOverflowMenu = false
                                        confirmDeleteCourse = true
                                    }
                                )
                            }
                        }
                    }

                    Spacer(Modifier.height(14.dp))

                    Text(
                        text = course.title,
                        color = if (darkHeader) Color.White else scheme.onBackground,
                        fontFamily = DisplayFontFamily,
                        fontSize = 28.sp,
                        fontWeight = FontWeight.ExtraBold,
                        maxLines = 2,
                        overflow = TextOverflow.Ellipsis
                    )

                    Spacer(Modifier.height(8.dp))

                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.SpaceBetween,
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        if (lessons.any { it.sourceType == "TELEGRAM" }) {
                            AnimatedTelegramTvBadge(
                                key = course.id,
                                fontSize = 18.sp
                            )
                        } else {
                            Text(
                                text = "Cihaz Kursu",
                                color = if (darkHeader) Color(0xFFD0D6E0) else scheme.onSurfaceVariant,
                                fontSize = 14.sp,
                                fontWeight = FontWeight.SemiBold
                            )
                        }

                        Text(
                            text = "$doneCount/${lessons.size} ders • %$pct",
                            color = if (darkHeader) Color(0xFFD0D6E0) else scheme.onSurfaceVariant,
                            fontSize = 14.sp,
                            fontWeight = FontWeight.Medium
                        )
                    }

                    Spacer(Modifier.height(12.dp))

                    LinearProgressIndicator(
                        progress = { progressFrac.coerceIn(0.02f, 1f).takeIf { lessons.isNotEmpty() } ?: 0f },
                        color = if (darkHeader) Color.White else scheme.primary,
                        trackColor = if (darkHeader) Color(0x33FFFFFF) else scheme.surfaceContainerHighest,
                        modifier = Modifier
                            .fillMaxWidth()
                            .height(4.dp)
                            .clip(RoundedCornerShape(999.dp))
                    )

                    if (resumeLesson != null) {
                        Spacer(Modifier.height(18.dp))
                        Row(
                            modifier = Modifier.fillMaxWidth(),
                            horizontalArrangement = Arrangement.spacedBy(10.dp),
                            verticalAlignment = Alignment.CenterVertically
                        ) {
                            Button(
                                onClick = { onPlayVideo(resumeLesson) },
                                shape = RoundedCornerShape(50),
                                colors = ButtonDefaults.buttonColors(
                                    containerColor = if (darkHeader) Color.White else scheme.onBackground,
                                    contentColor = if (darkHeader) Color.Black else scheme.background
                                ),
                                contentPadding = PaddingValues(vertical = 13.dp),
                                modifier = Modifier
                                    .weight(1f)
                                    .height(50.dp)
                            ) {
                                Icon(Icons.Rounded.PlayArrow, contentDescription = null, modifier = Modifier.size(20.dp))
                                Spacer(Modifier.width(6.dp))
                                Text(
                                    text = "${resumeIdx + 1}. Dersten Devam Et",
                                    fontSize = 15.sp,
                                    fontWeight = FontWeight.Bold,
                                    maxLines = 1,
                                    overflow = TextOverflow.Ellipsis
                                )
                            }

                            IconButton(
                                onClick = { onPlayAudio(resumeLesson) },
                                modifier = Modifier
                                    .size(50.dp)
                                    .clip(CircleShape)
                                    .background(if (darkHeader) Color(0x28FFFFFF) else scheme.surfaceContainer)
                                    .border(1.dp, if (darkHeader) Color(0x2EFFFFFF) else scheme.outline, CircleShape)
                            ) {
                                Icon(
                                    imageVector = Icons.Rounded.Headphones,
                                    contentDescription = "Arka Plan Ses Modu",
                                    tint = if (darkHeader) Color.White else scheme.onSurface,
                                    modifier = Modifier.size(22.dp)
                                )
                            }

                            if (tgLessonIds.isNotEmpty()) {
                                IconButton(
                                    onClick = {
                                        when {
                                            isAnyTgDownloading -> downloadingTgStates.forEach { onCancelDownloadFile(it.first) }
                                            !allTgCached -> onDownloadTelegramBatch(tgLessonIds)
                                        }
                                    },
                                    modifier = Modifier
                                        .size(50.dp)
                                        .clip(CircleShape)
                                        .background(if (darkHeader) Color(0x28FFFFFF) else scheme.surfaceContainer)
                                        .border(
                                            width = 1.dp,
                                            color = if (allTgCached || isAnyTgDownloading) TvBrandBlue else if (darkHeader) Color(0x2EFFFFFF) else scheme.outline,
                                            shape = CircleShape
                                        )
                                        .testTag("course_batch_download_button")
                                ) {
                                    when {
                                        allTgCached -> {
                                            Icon(
                                                imageVector = Icons.Rounded.Check,
                                                contentDescription = "Tümü Çevrimdışı Hazır",
                                                tint = TvBrandBlue,
                                                modifier = Modifier.size(22.dp)
                                            )
                                        }
                                        isAnyTgDownloading -> {
                                            Box(contentAlignment = Alignment.Center) {
                                                CircularProgressIndicator(
                                                    progress = { batchProgress },
                                                    color = TvBrandBlue,
                                                    trackColor = scheme.surfaceContainerHighest,
                                                    strokeWidth = 2.6.dp,
                                                    modifier = Modifier.size(24.dp)
                                                )
                                                Surface(
                                                    color = TvBrandBlue,
                                                    shape = RoundedCornerShape(2.dp),
                                                    modifier = Modifier.size(7.dp)
                                                ) {}
                                            }
                                        }
                                        else -> {
                                            Icon(
                                                imageVector = Icons.Rounded.Download,
                                                contentDescription = "Tüm Dersleri İndir",
                                                tint = if (darkHeader) Color.White else scheme.onSurface,
                                                modifier = Modifier.size(22.dp)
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

        // Section Header: "Dersler" + "+ Ders Ekle" dark-blue tinted pill
        item(key = "course_lessons_section_header") {
            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(horizontal = 20.dp, vertical = 4.dp),
                horizontalArrangement = Arrangement.SpaceBetween,
                verticalAlignment = Alignment.CenterVertically
            ) {
                Text(
                    text = "Dersler",
                    color = scheme.onBackground,
                    fontSize = 20.sp,
                    fontWeight = FontWeight.Bold
                )

                Surface(
                    color = scheme.primaryContainer,
                    shape = RoundedCornerShape(50),
                    modifier = Modifier
                        .clip(RoundedCornerShape(50))
                        .clickable { onAddLessonsClick() }
                        .testTag("course_add_lessons_sheet_button")
                ) {
                    Text(
                        text = "+ Ders Ekle",
                        color = if (isDarkTheme) TvBrandBlue else scheme.onPrimaryContainer,
                        fontSize = 13.sp,
                        fontWeight = FontWeight.SemiBold,
                        modifier = Modifier.padding(horizontal = 16.dp, vertical = 8.dp)
                    )
                }
            }
        }

        // Lesson Rows matching telegram-tv-bolumler-indirme 100%
        itemsIndexed(lessons, key = { index, item -> "lesson_${item.id}_$index" }) { index, lesson ->
            var lessonMenuExpanded by remember { mutableStateOf(false) }

            val isSelectedAudio = courseAudioState.isActive &&
                courseAudioState.courseId == course.id &&
                courseAudioState.currentLessonId == lesson.id
            val isPlayingAudio = isSelectedAudio && courseAudioState.isPlaying && !courseAudioState.isEnded
            val isAudioEnded = isSelectedAudio && courseAudioState.isEnded
            val isEffectivelyCompleted = lesson.isCompleted || isAudioEnded
            val isPausedAudio = isSelectedAudio && !courseAudioState.isPlaying && !isAudioEnded && !isEffectivelyCompleted

            val isResumed = !isPlayingAudio &&
                !isPausedAudio &&
                !isEffectivelyCompleted &&
                lesson.lastPositionMs > 1_500L &&
                (lesson.durationMs <= 0L || lesson.lastPositionMs < lesson.durationMs - 2_000L)

            val isHighlighted = isPlayingAudio || isPausedAudio || isResumed || lesson.id == resumeLesson?.id

            val resumeFraction = if (isResumed && lesson.durationMs > 0L) {
                (lesson.lastPositionMs.toFloat() / lesson.durationMs.toFloat()).coerceIn(0.03f, 1f)
            } else {
                0f
            }

            val lessonFileId = lesson.driveFileId?.takeIf { lesson.sourceType == "TELEGRAM" && it.isNotBlank() }
            val lessonVaultState = remember(lessonFileId, offlineVaultItems, transfers, telemetry) {
                resolveTelegramVaultDownloadState(
                    fileId = lessonFileId,
                    offlineVaultItems = offlineVaultItems,
                    transfers = transfers,
                    telemetry = telemetry
                )
            }

            Surface(
                color = scheme.surfaceContainerLow,
                shape = RoundedCornerShape(18.dp),
                border = BorderStroke(
                    width = if (isHighlighted) 1.5.dp else 1.dp,
                    color = when {
                        isPlayingAudio || isPausedAudio -> DownloadViolet
                        isHighlighted -> TvBrandBlue
                        else -> scheme.outline
                    }
                ),
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(horizontal = 20.dp)
                    .clip(RoundedCornerShape(18.dp))
                    .clickable {
                        if (isSelectedAudio && !isAudioEnded) onExpandAudioPlayer() else onPlayVideo(lesson)
                    }
                    .testTag("course_lesson_card_${lesson.id}")
            ) {
                Row(
                    modifier = Modifier
                        .fillMaxWidth()
                        .padding(start = 14.dp, end = 6.dp, top = 14.dp, bottom = 14.dp),
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    Box(
                        modifier = Modifier
                            .size(width = 50.dp, height = 46.dp)
                            .clip(RoundedCornerShape(12.dp))
                            .background(
                                if (isPlayingAudio) {
                                    Brush.linearGradient(listOf(Color(0xFF6B46C1), Color(0xFF43207D)))
                                } else {
                                    Brush.linearGradient(listOf(badgeTint, badgeTint))
                                }
                            ),
                        contentAlignment = Alignment.Center
                    ) {
                        if (isPlayingAudio) {
                            Icon(
                                imageVector = Icons.Rounded.GraphicEq,
                                contentDescription = "Şimdi Çalıyor",
                                tint = Color.White,
                                modifier = Modifier.size(22.dp)
                            )
                        } else {
                            Text(
                                text = "${index + 1}",
                                color = Color.White,
                                fontSize = 16.sp,
                                fontWeight = FontWeight.Bold
                            )
                        }
                    }

                    Spacer(Modifier.width(12.dp))

                    Column(
                        modifier = Modifier.weight(1f),
                        verticalArrangement = Arrangement.spacedBy(4.dp)
                    ) {
                        Text(
                            text = lesson.title,
                            color = scheme.onSurface,
                            fontSize = 15.sp,
                            fontWeight = FontWeight.SemiBold,
                            maxLines = 1,
                            overflow = TextOverflow.Ellipsis
                        )

                        val effectiveDurMs = lesson.durationMs.takeIf { it > 0L }
                            ?: if (isSelectedAudio) courseAudioState.durationMs else 0L
                        val durLabel = Formatters.formatDurationMillis(effectiveDurMs)
                            ?: if (lesson.sourceType == "TELEGRAM") "TG TV+" else "Cihaz"

                        Row(
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.spacedBy(6.dp)
                        ) {
                            if (lesson.sourceType == "TELEGRAM") {
                                MiniTelegramTvBadge()
                            } else {
                                Text(
                                    text = "Cihaz",
                                    color = scheme.onSurfaceVariant,
                                    fontSize = 11.sp,
                                    fontWeight = FontWeight.SemiBold
                                )
                            }

                            when {
                                isPlayingAudio -> {
                                    Text(
                                        text = "Şimdi çalıyor • $durLabel",
                                        color = DownloadViolet,
                                        fontSize = 12.sp,
                                        fontWeight = FontWeight.Medium,
                                        maxLines = 1,
                                        overflow = TextOverflow.Ellipsis
                                    )
                                }
                                isEffectivelyCompleted -> {
                                    Text(
                                        text = "$durLabel • Tamamlandı",
                                        color = TurboEmerald,
                                        fontSize = 12.sp,
                                        fontWeight = FontWeight.Medium,
                                        maxLines = 1,
                                        overflow = TextOverflow.Ellipsis
                                    )
                                }
                                isPausedAudio -> {
                                    val posLabel = Formatters.formatDurationMillis(courseAudioState.positionMs) ?: "00:00"
                                    Text(
                                        text = "Duraklatıldı • $posLabel / $durLabel",
                                        color = DownloadViolet,
                                        fontSize = 12.sp,
                                        fontWeight = FontWeight.Medium,
                                        maxLines = 1,
                                        overflow = TextOverflow.Ellipsis
                                    )
                                }
                                isResumed -> {
                                    val posLabel = Formatters.formatDurationMillis(lesson.lastPositionMs) ?: "00:00"
                                    Text(
                                        text = "$durLabel • $posLabel",
                                        color = scheme.onSurfaceVariant,
                                        fontSize = 12.sp,
                                        maxLines = 1,
                                        overflow = TextOverflow.Ellipsis
                                    )
                                }
                                else -> {
                                    Text(
                                        text = durLabel,
                                        color = scheme.onSurfaceVariant,
                                        fontSize = 12.sp,
                                        maxLines = 1,
                                        overflow = TextOverflow.Ellipsis
                                    )
                                }
                            }
                        }

                        if (isResumed && resumeFraction > 0f) {
                            LinearProgressIndicator(
                                progress = { resumeFraction },
                                color = TvBrandBlue,
                                trackColor = scheme.surfaceContainerHighest,
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .height(3.dp)
                                    .clip(RoundedCornerShape(999.dp))
                            )
                        }
                    }

                    if (lessonFileId != null) {
                        OfflineVaultStatusButton(
                            vaultState = lessonVaultState,
                            onDownload = { onDownloadTelegramFile(lessonFileId) },
                            onCancel = { onCancelDownloadFile(lessonFileId) }
                        )
                    } else if (isEffectivelyCompleted) {
                        Spacer(Modifier.width(4.dp))
                        Icon(
                            imageVector = Icons.Rounded.Check,
                            contentDescription = "Tamamlandı",
                            tint = TurboEmerald,
                            modifier = Modifier
                                .size(20.dp)
                                .testTag("lesson_status_badge_${lesson.id}")
                        )
                    }

                    Box {
                        IconButton(
                            onClick = { lessonMenuExpanded = true },
                            modifier = Modifier.size(36.dp)
                        ) {
                            Icon(
                                imageVector = Icons.Rounded.MoreVert,
                                contentDescription = "Ders Seçenekleri",
                                tint = scheme.onSurfaceVariant,
                                modifier = Modifier.size(18.dp)
                            )
                        }

                        DropdownMenu(
                            expanded = lessonMenuExpanded,
                            onDismissRequest = { lessonMenuExpanded = false },
                            containerColor = scheme.surfaceContainer
                        ) {
                            DropdownMenuItem(
                                text = { Text("Video Olarak Oynat", color = scheme.onSurface) },
                                leadingIcon = { Icon(Icons.Rounded.Videocam, contentDescription = null, tint = TvBrandBlue) },
                                onClick = {
                                    lessonMenuExpanded = false
                                    onPlayVideo(lesson)
                                }
                            )
                            DropdownMenuItem(
                                text = { Text("Ses (Arka Plan)", color = scheme.onSurface) },
                                leadingIcon = { Icon(Icons.Rounded.Headphones, contentDescription = null, tint = DownloadViolet) },
                                onClick = {
                                    lessonMenuExpanded = false
                                    onPlayAudio(lesson)
                                }
                            )
                            if (index > 0) {
                                DropdownMenuItem(
                                    text = { Text("Yukarı Taşı", color = scheme.onSurface) },
                                    leadingIcon = { Icon(Icons.Rounded.ArrowUpward, contentDescription = null, tint = scheme.onSurface) },
                                    onClick = {
                                        lessonMenuExpanded = false
                                        onMoveLesson(lesson.id, true)
                                    }
                                )
                            }
                            if (index < lessons.lastIndex) {
                                DropdownMenuItem(
                                    text = { Text("Aşağı Taşı", color = scheme.onSurface) },
                                    leadingIcon = { Icon(Icons.Rounded.ArrowDownward, contentDescription = null, tint = scheme.onSurface) },
                                    onClick = {
                                        lessonMenuExpanded = false
                                        onMoveLesson(lesson.id, false)
                                    }
                                )
                            }
                            DropdownMenuItem(
                                text = { Text("Yeniden Adlandır", color = scheme.onSurface) },
                                leadingIcon = { Icon(Icons.Rounded.Edit, contentDescription = null, tint = scheme.onSurface) },
                                onClick = {
                                    lessonMenuExpanded = false
                                    editingLesson = lesson
                                }
                            )
                            DropdownMenuItem(
                                text = { Text("Bölümü Sil", color = scheme.error) },
                                leadingIcon = { Icon(Icons.Rounded.DeleteOutline, contentDescription = null, tint = scheme.error) },
                                onClick = {
                                    lessonMenuExpanded = false
                                    onDeleteLesson(lesson.id)
                                }
                            )
                        }
                    }
                }
            }
        }
    }

    if (editingCourse) {
        var tDraft by remember(course.id) { mutableStateOf(course.title) }
        var dDraft by remember(course.id) { mutableStateOf(course.description) }
        var covDraft by remember(course.id) { mutableStateOf(course.coverUriOrUrl) }
        if (hasExternalEditCover) {
            covDraft = externalEditCover
            onConsumeExternalEditCover()
        }
        val galleryCoverPicker = rememberLauncherForActivityResult(
            contract = ActivityResultContracts.PickVisualMedia()
        ) { uri ->
            if (uri != null) covDraft = uri.toString()
        }

        AlertDialog(
            onDismissRequest = { editingCourse = false },
            containerColor = scheme.surfaceContainer,
            title = { Text("Kursu Düzenle", color = scheme.onSurface) },
            text = {
                Column(
                    modifier = Modifier.verticalScroll(rememberScrollState()),
                    verticalArrangement = Arrangement.spacedBy(10.dp)
                ) {
                    OutlinedTextField(value = tDraft, onValueChange = { tDraft = it }, label = { Text("Kurs Adı") }, singleLine = true, modifier = Modifier.fillMaxWidth())
                    OutlinedTextField(value = dDraft, onValueChange = { dDraft = it }, label = { Text("Açıklama") }, maxLines = 3, modifier = Modifier.fillMaxWidth())

                    if (!covDraft.isNullOrBlank()) {
                        Box(
                            modifier = Modifier
                                .fillMaxWidth()
                                .aspectRatio(16f / 9f)
                                .clip(RoundedCornerShape(12.dp))
                                .background(scheme.surfaceContainerHighest)
                        ) {
                            AsyncImage(
                                model = covDraft,
                                contentDescription = "Kurs kapağı",
                                contentScale = ContentScale.Crop,
                                modifier = Modifier.fillMaxSize()
                            )
                        }
                    }

                    OutlinedButton(
                        onClick = {
                            galleryCoverPicker.launch(PickVisualMediaRequest(ActivityResultContracts.PickVisualMedia.ImageOnly))
                        },
                        modifier = Modifier.fillMaxWidth()
                    ) {
                        Icon(Icons.Rounded.PhotoLibrary, contentDescription = null, modifier = Modifier.size(16.dp))
                        Spacer(Modifier.width(6.dp))
                        Text("Galeriden Kapak Seç", maxLines = 1)
                    }
                    if (!covDraft.isNullOrBlank()) {
                        TextButton(onClick = { covDraft = null }) {
                            Text("Özel Kapağı Kaldır", color = scheme.error)
                        }
                    }
                }
            },
            confirmButton = {
                Button(onClick = {
                    onUpdateCourseDetails(tDraft, dDraft, covDraft)
                    editingCourse = false
                }) { Text("Kaydet") }
            },
            dismissButton = { TextButton(onClick = { editingCourse = false }) { Text("İptal") } }
        )
    }

    editingLesson?.let { l ->
        var nameDraft by remember(l.id) { mutableStateOf(l.title) }
        AlertDialog(
            onDismissRequest = { editingLesson = null },
            containerColor = scheme.surfaceContainer,
            title = { Text("Bölüm Adını Düzenle", color = scheme.onSurface) },
            text = {
                OutlinedTextField(
                    value = nameDraft,
                    onValueChange = { nameDraft = it },
                    label = { Text("Ders Başlığı") },
                    singleLine = true,
                    modifier = Modifier.fillMaxWidth()
                )
            },
            confirmButton = {
                Button(onClick = {
                    onRenameLesson(l.id, nameDraft)
                    editingLesson = null
                }) { Text("Kaydet") }
            },
            dismissButton = { TextButton(onClick = { editingLesson = null }) { Text("İptal") } }
        )
    }

    if (confirmDeleteCourse) {
        AlertDialog(
            onDismissRequest = { confirmDeleteCourse = false },
            containerColor = scheme.surfaceContainer,
            title = { Text("Kursu Sil", color = scheme.onSurface) },
            text = {
                Text(
                    "\"${course.title}\" kursu ve bölüm ilerlemeleri silinecek (TG TV+ veya cihaz dosyalarınız silinmez).",
                    color = scheme.onSurfaceVariant
                )
            },
            confirmButton = {
                Button(onClick = {
                    confirmDeleteCourse = false
                    onDeleteCourse()
                }) { Text("Sil") }
            },
            dismissButton = { TextButton(onClick = { confirmDeleteCourse = false }) { Text("Vazgeç") } }
        )
    }
}

@Composable
private fun CourseStatsDashboard(stats: CourseStatsSummary) {
    val scheme = MaterialTheme.colorScheme
    Column(
        modifier = Modifier
            .fillMaxWidth()
            .verticalScroll(rememberScrollState()),
        verticalArrangement = Arrangement.spacedBy(12.dp)
    ) {
        Surface(
            color = scheme.surfaceContainerLow,
            shape = RoundedCornerShape(18.dp),
            border = BorderStroke(1.dp, scheme.outline),
            modifier = Modifier.fillMaxWidth()
        ) {
            Column(
                modifier = Modifier.padding(16.dp),
                verticalArrangement = Arrangement.spacedBy(8.dp)
            ) {
                Row(verticalAlignment = Alignment.CenterVertically) {
                    Icon(Icons.Rounded.Timer, contentDescription = null, tint = TvBrandBlue)
                    Spacer(Modifier.width(8.dp))
                    Text("Toplam Eğitim Süresi", color = scheme.onSurface, style = MaterialTheme.typography.titleSmall)
                }
                Text(
                    text = formatStudyDurationHoursMinutes(stats.totalStudySeconds),
                    style = MaterialTheme.typography.headlineMedium.copy(fontWeight = FontWeight.Bold, fontFamily = MonoFontFamily),
                    color = TvBrandBlue
                )
                LinearProgressIndicator(
                    progress = { stats.overallProgressPercent / 100f },
                    color = TurboEmerald,
                    trackColor = scheme.surfaceContainerHighest,
                    modifier = Modifier
                        .fillMaxWidth()
                        .height(6.dp)
                        .clip(RoundedCornerShape(999.dp))
                )
                Text(
                    text = "Genel İlerleme: %${stats.overallProgressPercent}",
                    style = MaterialTheme.typography.labelMedium,
                    color = TurboEmerald
                )
            }
        }

        Row(
            modifier = Modifier.fillMaxWidth(),
            horizontalArrangement = Arrangement.spacedBy(10.dp)
        ) {
            StatMiniCard("Bugün", formatStudyDurationHoursMinutes(stats.todayStudySeconds), Modifier.weight(1f))
            StatMiniCard("Dersler", "${stats.completedLessonsCount}/${stats.totalLessonsCount}", Modifier.weight(1f))
        }
        Row(
            modifier = Modifier.fillMaxWidth(),
            horizontalArrangement = Arrangement.spacedBy(10.dp)
        ) {
            StatMiniCard("Kurslar", "${stats.completedCoursesCount}/${stats.totalCoursesCount}", Modifier.weight(1f))
            StatMiniCard("Dakika", "${stats.totalStudySeconds / 60L} dk", Modifier.weight(1f))
        }
    }
}

@Composable
private fun StatMiniCard(label: String, value: String, modifier: Modifier = Modifier) {
    val scheme = MaterialTheme.colorScheme
    Surface(
        color = scheme.surfaceContainerLow,
        shape = RoundedCornerShape(16.dp),
        border = BorderStroke(1.dp, scheme.outline),
        modifier = modifier
    ) {
        Column(
            modifier = Modifier.padding(14.dp),
            verticalArrangement = Arrangement.spacedBy(4.dp)
        ) {
            Text(text = label, style = MaterialTheme.typography.labelSmall, color = scheme.onSurfaceVariant)
            Text(
                text = value,
                color = scheme.onSurface,
                style = MaterialTheme.typography.titleMedium.copy(fontWeight = FontWeight.Bold, fontFamily = MonoFontFamily)
            )
        }
    }
}

@Composable
private fun CreateCourseDialog(
    draftLessons: List<CourseLessonInput>,
    selectedCoverUri: String?,
    onUpdateCoverUri: (String?) -> Unit,
    onOpenSourceSheet: () -> Unit,
    onPickFromTelegram: () -> Unit,
    onPickFromLocal: () -> Unit,
    onUpdateLessonTitle: (Int, String) -> Unit,
    onRemoveDraftLesson: (Int) -> Unit,
    onConfirm: (title: String, description: String) -> Unit,
    onDismiss: () -> Unit
) {
    val scheme = MaterialTheme.colorScheme
    var title by remember { mutableStateOf("") }
    var description by remember { mutableStateOf("") }

    val galleryCoverPicker = rememberLauncherForActivityResult(
        contract = ActivityResultContracts.PickVisualMedia()
    ) { uri ->
        if (uri != null) onUpdateCoverUri(uri.toString())
    }

    AlertDialog(
        onDismissRequest = onDismiss,
        containerColor = scheme.surfaceContainer,
        title = { Text("Yeni Kurs Oluştur", color = scheme.onSurface) },
        text = {
            Column(
                modifier = Modifier
                    .fillMaxWidth()
                    .verticalScroll(rememberScrollState()),
                verticalArrangement = Arrangement.spacedBy(10.dp)
            ) {
                OutlinedTextField(
                    value = title,
                    onValueChange = { title = it },
                    label = { Text("Kurs Başlığı") },
                    singleLine = true,
                    modifier = Modifier
                        .fillMaxWidth()
                        .testTag("new_course_title_input")
                )
                OutlinedTextField(
                    value = description,
                    onValueChange = { description = it },
                    label = { Text("Açıklama (İsteğe bağlı)") },
                    maxLines = 2,
                    modifier = Modifier.fillMaxWidth()
                )

                Text("Kurs Kapağı (İsteğe bağlı)", style = MaterialTheme.typography.labelLarge, color = scheme.onSurface)
                if (!selectedCoverUri.isNullOrBlank()) {
                    Box(
                        modifier = Modifier
                            .fillMaxWidth()
                            .aspectRatio(16f / 9f)
                            .clip(RoundedCornerShape(12.dp))
                            .background(scheme.surfaceContainerHighest)
                    ) {
                        AsyncImage(
                            model = selectedCoverUri,
                            contentDescription = "Seçilen kurs kapağı",
                            contentScale = ContentScale.Crop,
                            modifier = Modifier.fillMaxSize()
                        )
                    }
                }
                OutlinedButton(
                    onClick = {
                        galleryCoverPicker.launch(PickVisualMediaRequest(ActivityResultContracts.PickVisualMedia.ImageOnly))
                    },
                    modifier = Modifier.fillMaxWidth()
                ) {
                    Icon(Icons.Rounded.Image, contentDescription = null, modifier = Modifier.size(16.dp))
                    Spacer(Modifier.width(6.dp))
                    Text("Galeriden Kapak Seç", maxLines = 1)
                }
                if (!selectedCoverUri.isNullOrBlank()) {
                    TextButton(onClick = { onUpdateCoverUri(null) }) {
                        Text("Seçili Kapağı Temizle", color = scheme.error)
                    }
                }

                Text("Ders Videoları / Sesleri", style = MaterialTheme.typography.labelLarge, color = scheme.onSurface)
                FilledTonalButton(
                    onClick = onOpenSourceSheet,
                    modifier = Modifier
                        .fillMaxWidth()
                        .testTag("create_course_open_source_sheet")
                ) {
                    Icon(Icons.Rounded.Add, contentDescription = null, modifier = Modifier.size(18.dp))
                    Spacer(Modifier.width(6.dp))
                    Text("Kaynak Seç (TG TV+ / Cihaz)")
                }
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.spacedBy(8.dp)
                ) {
                    OutlinedButton(onClick = onPickFromTelegram, modifier = Modifier.weight(1f)) {
                        Text("TG TV+", maxLines = 1)
                    }
                    OutlinedButton(onClick = onPickFromLocal, modifier = Modifier.weight(1f)) {
                        Text("Cihaz", maxLines = 1)
                    }
                }

                if (draftLessons.isNotEmpty()) {
                    Text(
                        text = "Bölüm İsimleri (${draftLessons.size} seçildi):",
                        style = MaterialTheme.typography.labelLarge,
                        color = scheme.onSurface
                    )
                    draftLessons.forEachIndexed { idx, item ->
                        Row(
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.spacedBy(4.dp)
                        ) {
                            OutlinedTextField(
                                value = item.title,
                                onValueChange = { onUpdateLessonTitle(idx, it) },
                                label = { Text("${idx + 1}. Bölüm") },
                                singleLine = true,
                                modifier = Modifier.weight(1f)
                            )
                            IconButton(onClick = { onRemoveDraftLesson(idx) }) {
                                Icon(Icons.Rounded.Close, contentDescription = "Kaldır", tint = scheme.onSurface)
                            }
                        }
                    }
                }
            }
        },
        confirmButton = {
            Button(
                onClick = { onConfirm(title, description) },
                enabled = title.isNotBlank() && draftLessons.isNotEmpty(),
                modifier = Modifier.testTag("confirm_create_course_button")
            ) {
                Text("Kursu Kaydet")
            }
        },
        dismissButton = {
            TextButton(onClick = onDismiss) { Text("İptal") }
        }
    )
}

private fun formatStudyDurationHoursMinutes(totalSeconds: Long): String {
    val safe = totalSeconds.coerceAtLeast(0L)
    val hours = safe / 3600L
    val mins = (safe % 3600L) / 60L
    val secs = safe % 60L
    return when {
        hours > 0L -> "${hours} sa ${mins} dk"
        mins > 0L -> "${mins} dk ${secs} sn"
        else -> "${secs} sn"
    }
}
