package com.telegramplus

import android.app.Activity
import android.app.PendingIntent
import android.app.PictureInPictureParams
import android.app.RemoteAction
import android.content.BroadcastReceiver
import android.content.Context
import android.content.ContextWrapper
import kotlinx.coroutines.launch
import android.content.Intent
import android.content.IntentFilter
import android.content.pm.PackageManager
import android.content.res.Configuration
import android.graphics.Color as AndroidColor
import android.graphics.drawable.Icon as AndroidIcon
import android.net.Uri
import android.os.Build
import android.os.Bundle
import androidx.activity.ComponentActivity
import androidx.activity.SystemBarStyle
import androidx.activity.compose.BackHandler
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.compose.setContent
import androidx.activity.enableEdgeToEdge
import androidx.activity.result.contract.ActivityResultContracts
import androidx.activity.viewModels
import androidx.compose.animation.core.tween
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.scaleIn
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.navigationBars
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.statusBars
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.windowInsetsPadding
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.itemsIndexed
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.Close
import androidx.compose.material.icons.rounded.Folder
import androidx.compose.material.icons.rounded.Movie
import androidx.compose.material.icons.rounded.School
import androidx.compose.material.icons.rounded.Search
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Scaffold
import androidx.compose.material3.SnackbarHost
import androidx.compose.material3.SnackbarHostState
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.core.content.ContextCompat
import androidx.core.content.FileProvider
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.navigation.NavGraph.Companion.findStartDestination
import androidx.navigation.compose.NavHost
import androidx.navigation.compose.composable
import androidx.navigation.compose.currentBackStackEntryAsState
import androidx.navigation.compose.rememberNavController
import com.telegramplus.data.local.CourseEntity
import com.telegramplus.data.local.MovieEntity
import com.telegramplus.data.local.TelegramVfsFileEntity
import com.telegramplus.data.model.CloudMediaItem
import com.telegramplus.media.ActivePipVideoSession
import com.telegramplus.media.PipPlaybackController
import com.telegramplus.data.local.ProfileEntity
import com.telegramplus.cloud.GoogleAuthUser
import com.telegramplus.cloud.CloudSyncStatus
import com.telegramplus.ui.components.TelegramTvSplashScreen
import com.telegramplus.ui.screens.AuthScreen
import com.telegramplus.ui.screens.ProfileSelectionScreen
import com.telegramplus.ui.components.AddToPlaylistDialog
import com.telegramplus.ui.components.CastToTvDialog
import com.telegramplus.ui.components.CourseAudioFullOverlay
import com.telegramplus.ui.components.CourseMiniAudioBar
import com.telegramplus.ui.components.CourseVideoPlayerOverlay
import com.telegramplus.ui.components.CoverPhotoSheet
import com.telegramplus.ui.components.DeleteConfirmDialog
import com.telegramplus.ui.components.DownloadChoiceDialog
import com.telegramplus.ui.components.LessonCompletionBannerOverlay
import com.telegramplus.ui.components.MovieCinemaPlayerOverlay
import com.telegramplus.ui.components.OnlineSubtitleDialog
import com.telegramplus.ui.components.PhotoGalleryOverlay
import com.telegramplus.ui.components.SetupGuideSheet
import com.telegramplus.ui.components.ShareUploadSheet
import com.telegramplus.ui.components.StandaloneAudioPlayerOverlay
import com.telegramplus.ui.components.SubtitleManagerSheet
import com.telegramplus.ui.components.TelegramTvBottomNav
import com.telegramplus.ui.components.TelegramTvNavRail
import com.telegramplus.ui.components.TelegramTvTab
import com.telegramplus.ui.components.VideoPlayerOverlay
import com.telegramplus.ui.components.WatchPartyDialog
import com.telegramplus.ui.components.WatchPartyDialogTarget
import com.telegramplus.directshare.DirectShareUiEvent
import com.telegramplus.directshare.DirectShareViewModel
import com.telegramplus.ui.screens.CoursesScreen
import com.telegramplus.ui.screens.FilesScreen
import com.telegramplus.ui.screens.HomeScreen
import com.telegramplus.ui.screens.MoviesScreen
import com.telegramplus.ui.screens.SettingsScreen
import com.telegramplus.ui.screens.TransfersScreen
import com.telegramplus.ui.theme.TelegramTvTheme
import com.telegramplus.ui.theme.TvBrandBlue
import com.telegramplus.ui.viewmodel.CourseAndMovieViewModel
import com.telegramplus.ui.viewmodel.TelegramTvUiEvent
import com.telegramplus.ui.viewmodel.TelegramTvViewModel
import com.telegramplus.util.Formatters
import java.io.File

private const val ROUTE_FILES = "files"
private const val ROUTE_TRANSFERS = "transfers"

class MainActivity : ComponentActivity() {

    companion object {
        const val EXTRA_OPEN_TAB = "extra_open_tab"
        const val EXTRA_OPEN_TRANSFERS = "extra_open_transfers"
    }

    private val viewModel: TelegramTvViewModel by viewModels()
    private val mediaViewModel: CourseAndMovieViewModel by viewModels()
    private val directShareViewModel: DirectShareViewModel by viewModels()
    private val requestedRouteState = mutableStateOf<String?>(null)
    private val isInPipModeState = mutableStateOf(false)

    private val pipControlReceiver = object : BroadcastReceiver() {
        override fun onReceive(context: Context?, intent: Intent?) {
            if (intent?.action == PipPlaybackController.ACTION_PIP_CONTROL) {
                val controlType = intent.getIntExtra(
                    PipPlaybackController.EXTRA_CONTROL_TYPE,
                    PipPlaybackController.CONTROL_PLAY_PAUSE
                )
                PipPlaybackController.dispatchControl(controlType)
            }
        }
    }

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        enableEdgeToEdge(
            statusBarStyle = SystemBarStyle.dark(AndroidColor.TRANSPARENT),
            navigationBarStyle = SystemBarStyle.dark(AndroidColor.TRANSPARENT)
        )
        ContextCompat.registerReceiver(
            this,
            pipControlReceiver,
            IntentFilter(PipPlaybackController.ACTION_PIP_CONTROL),
            ContextCompat.RECEIVER_NOT_EXPORTED
        )
        PipPlaybackController.onSessionUpdated = { session ->
            runOnUiThread { updatePipParams(session) }
        }
        handleIncomingIntent(intent)

        setContent {
            val settings by viewModel.settings.collectAsStateWithLifecycle()
            val profiles by viewModel.profiles.collectAsStateWithLifecycle()
            val activeProfile by viewModel.activeProfile.collectAsStateWithLifecycle()
            val googleUser by viewModel.googleUser.collectAsStateWithLifecycle()
            val cloudSyncStatus by viewModel.cloudSyncStatus.collectAsStateWithLifecycle()

            var showSplash by remember { mutableStateOf(true) }

            TelegramTvTheme {
                when {
                    showSplash -> {
                        TelegramTvSplashScreen(
                            onFinished = { showSplash = false }
                        )
                    }
                    googleUser == null -> {
                        AuthScreen(
                            isBusy = cloudSyncStatus.isAuthBusy,
                            isFirebaseAvailable = viewModel.isFirebaseAvailable,
                            authError = cloudSyncStatus.error,
                            onClearError = viewModel::clearAuthError,
                            onSignInWithEmail = viewModel::signInWithEmail,
                            onRegisterWithEmail = viewModel::registerWithEmail,
                            onForgotPassword = viewModel::sendPasswordReset,
                            onContinueWithGoogle = { viewModel.signInWithGoogle(this@MainActivity) }
                        )
                    }
                    activeProfile == null -> {
                        androidx.compose.runtime.key(googleUser!!.uid) {
                            ProfileSelectionScreen(
                                profiles = profiles,
                                onSelectProfile = { prof -> viewModel.selectProfile(prof.id) },
                                onVerifyPinAndSelect = { prof, pin -> viewModel.verifyProfilePin(prof, pin) },
                                onCreateOrUpdateProfile = { existingId, name, colorIdx, faceIdx, pin, isChild, clearPin ->
                                    viewModel.saveProfile(existingId, name, colorIdx, faceIdx, pin, isChild, clearPin)
                                },
                                onDeleteProfile = { profId -> viewModel.deleteProfile(profId) }
                            )
                        }
                    }
                    else -> {
                        androidx.compose.runtime.key(googleUser!!.uid) {
                            TelegramTvRootApp(
                                viewModel = viewModel,
                                mediaViewModel = mediaViewModel,
                                directShareViewModel = directShareViewModel,
                                activeProfile = activeProfile,
                                googleUser = googleUser,
                                cloudSyncStatus = cloudSyncStatus,
                                isInPipMode = isInPipModeState.value,
                                externalRouteRequest = requestedRouteState.value,
                                onConsumeExternalRoute = { requestedRouteState.value = null },
                                onSwitchProfile = { viewModel.clearActiveSessionProfile() },
                                onOpenLocalFile = { file, mimeType -> openFileWithFileProvider(file, mimeType) },
                                onOpenProxyExternalPlayer = { streamUrl, mimeType, fileName, subtitleUrl, subtitleName ->
                                    openProxyStreamInExternalPlayer(streamUrl, mimeType, fileName, subtitleUrl, subtitleName)
                                },
                                onOpenExternalUrl = { rawUrl ->
                                    runCatching {
                                        startActivity(Intent(Intent.ACTION_VIEW, Uri.parse(rawUrl)))
                                    }
                                }
                            )
                        }
                    }
                }
            }
        }
    }

    override fun onDestroy() {
        PipPlaybackController.onSessionUpdated = null
        runCatching { unregisterReceiver(pipControlReceiver) }
        super.onDestroy()
    }

    override fun onUserLeaveHint() {
        super.onUserLeaveHint()
        val session = PipPlaybackController.activeSession.value
        if (session != null &&
            !isInPictureInPictureMode &&
            packageManager.hasSystemFeature(PackageManager.FEATURE_PICTURE_IN_PICTURE)
        ) {
            runCatching {
                enterPictureInPictureMode(buildPipParams(session))
            }
        }
    }

    override fun onPictureInPictureModeChanged(
        isInPictureInPictureMode: Boolean,
        newConfig: Configuration
    ) {
        super.onPictureInPictureModeChanged(isInPictureInPictureMode, newConfig)
        isInPipModeState.value = isInPictureInPictureMode
    }

    private fun updatePipParams(session: ActivePipVideoSession?) {
        if (!packageManager.hasSystemFeature(PackageManager.FEATURE_PICTURE_IN_PICTURE)) return
        runCatching {
            setPictureInPictureParams(buildPipParams(session))
        }
    }

    private fun buildPipParams(session: ActivePipVideoSession?): PictureInPictureParams {
        val ratio = PipPlaybackController.computeClampedAspectRatio(
            session?.videoWidth ?: 16,
            session?.videoHeight ?: 9
        )
        val actions = listOf(
            createPipAction(
                requestCode = PipPlaybackController.CONTROL_REWIND_10S,
                iconRes = android.R.drawable.ic_media_rew,
                title = "10sn Geri"
            ),
            createPipAction(
                requestCode = PipPlaybackController.CONTROL_PLAY_PAUSE,
                iconRes = if (session?.isPlaying == true) {
                    android.R.drawable.ic_media_pause
                } else {
                    android.R.drawable.ic_media_play
                },
                title = if (session?.isPlaying == true) "Duraklat" else "Oynat"
            ),
            createPipAction(
                requestCode = PipPlaybackController.CONTROL_FORWARD_10S,
                iconRes = android.R.drawable.ic_media_ff,
                title = "10sn İleri"
            )
        )
        val builder = PictureInPictureParams.Builder()
            .setAspectRatio(ratio)
            .setActions(actions)
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.S) {
            builder.setAutoEnterEnabled(session != null)
        }
        return builder.build()
    }

    private fun createPipAction(
        requestCode: Int,
        iconRes: Int,
        title: String
    ): RemoteAction {
        val intent = Intent(PipPlaybackController.ACTION_PIP_CONTROL)
            .setPackage(packageName)
            .putExtra(PipPlaybackController.EXTRA_CONTROL_TYPE, requestCode)
        val pendingIntent = PendingIntent.getBroadcast(
            this,
            requestCode,
            intent,
            PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE
        )
        return RemoteAction(
            AndroidIcon.createWithResource(this, iconRes),
            title,
            title,
            pendingIntent
        )
    }

    override fun onNewIntent(intent: Intent) {
        super.onNewIntent(intent)
        setIntent(intent)
        handleIncomingIntent(intent)
    }

    private fun handleIncomingIntent(intent: Intent?) {
        if (intent == null) return

        if (intent.getBooleanExtra(EXTRA_OPEN_TRANSFERS, false)) {
            requestedRouteState.value = ROUTE_TRANSFERS
        } else {
            val tabExtra = intent.getIntExtra(EXTRA_OPEN_TAB, -1)
            if (tabExtra in 0..3) {
                requestedRouteState.value = when (tabExtra) {
                    1 -> TelegramTvTab.MOVIES.route
                    2 -> TelegramTvTab.COURSES.route
                    3 -> TelegramTvTab.SETTINGS.route
                    else -> TelegramTvTab.HOME.route
                }
            }
        }

        val sharedUris = extractSharedUris(intent)
        if (sharedUris.isNotEmpty()) {
            viewModel.handleIncomingShareUris(sharedUris)
        }
    }

    @Suppress("DEPRECATION")
    private fun extractSharedUris(intent: Intent): List<Uri> {
        val result = LinkedHashSet<Uri>()
        when (intent.action) {
            Intent.ACTION_SEND -> {
                val uri = if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU) {
                    intent.getParcelableExtra(Intent.EXTRA_STREAM, Uri::class.java)
                } else {
                    intent.getParcelableExtra(Intent.EXTRA_STREAM)
                }
                if (uri != null) result.add(uri)
            }
            Intent.ACTION_SEND_MULTIPLE -> {
                val list = if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU) {
                    intent.getParcelableArrayListExtra(Intent.EXTRA_STREAM, Uri::class.java)
                } else {
                    intent.getParcelableArrayListExtra(Intent.EXTRA_STREAM)
                }
                if (list != null) result.addAll(list)
            }
        }

        intent.clipData?.let { clip ->
            for (i in 0 until clip.itemCount) {
                clip.getItemAt(i)?.uri?.let { result.add(it) }
            }
        }
        return result.toList()
    }

    private fun openFileWithFileProvider(file: File, mimeType: String) {
        runCatching {
            val contentUri = FileProvider.getUriForFile(
                this,
                "${packageName}.fileprovider",
                file
            )
            val viewIntent = Intent(Intent.ACTION_VIEW).apply {
                setDataAndType(contentUri, mimeType)
                addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION)
            }
            startActivity(Intent.createChooser(viewIntent, "Birlikte Aç"))
        }
    }

    private fun openProxyStreamInExternalPlayer(
        streamUrl: String,
        mimeType: String,
        fileName: String,
        subtitleUrl: String?,
        subtitleName: String?
    ) {
        runCatching {
            val streamUri = Uri.parse(streamUrl)
            val viewIntent = Intent(Intent.ACTION_VIEW).apply {
                setDataAndType(streamUri, mimeType)
                putExtra(Intent.EXTRA_TITLE, fileName)
                putExtra("title", fileName)
                if (!subtitleUrl.isNullOrBlank()) {
                    val subUri = Uri.parse(subtitleUrl)
                    val subTitle = subtitleName ?: "Altyazı"
                    putExtra("subtitles_location", subUri)
                    putExtra("subs", arrayOf(subUri))
                    putExtra("subs.enable", arrayOf(subUri))
                    putExtra("subs.name", arrayOf(subTitle))
                }
            }
            startActivity(Intent.createChooser(viewIntent, "Harici Oynatıcı ile Aç"))
        }
    }
}

@Composable
private fun TelegramTvRootApp(
    viewModel: TelegramTvViewModel,
    mediaViewModel: CourseAndMovieViewModel,
    directShareViewModel: DirectShareViewModel,
    activeProfile: ProfileEntity?,
    googleUser: GoogleAuthUser?,
    cloudSyncStatus: CloudSyncStatus,
    isInPipMode: Boolean,
    externalRouteRequest: String?,
    onConsumeExternalRoute: () -> Unit,
    onSwitchProfile: () -> Unit,
    onOpenLocalFile: (File, String) -> Unit,
    onOpenProxyExternalPlayer: (String, String, String, String?, String?) -> Unit,
    onOpenExternalUrl: (String) -> Unit
) {
    val context = LocalContext.current
    val navController = rememberNavController()
    val scope = rememberCoroutineScope()
    val backStackEntry by navController.currentBackStackEntryAsState()
    val currentRoute = backStackEntry?.destination?.route ?: TelegramTvTab.HOME.route

    val explorer by viewModel.explorer.collectAsStateWithLifecycle()
    val settings by viewModel.settings.collectAsStateWithLifecycle()
    val transfers by viewModel.transfers.collectAsStateWithLifecycle()
    val telemetry by viewModel.telemetry.collectAsStateWithLifecycle()
    val networkStatus by viewModel.networkStatus.collectAsStateWithLifecycle()
    val techLogs by viewModel.techLogs.collectAsStateWithLifecycle()
    val shareSheet by viewModel.shareSheet.collectAsStateWithLifecycle()
    val mediaViewer by viewModel.mediaViewer.collectAsStateWithLifecycle()
    val directShareState by directShareViewModel.uiState.collectAsStateWithLifecycle()
    val telegramSession by viewModel.telegramSession.collectAsStateWithLifecycle()
    val telegramTotalStoredBytes by viewModel.telegramTotalStoredBytes.collectAsStateWithLifecycle()
    val allTelegramFiles by viewModel.allTelegramFiles.collectAsStateWithLifecycle()
    val isTelegramBusy by viewModel.isTelegramBusy.collectAsStateWithLifecycle()
    val isTelegramSyncing by viewModel.isTelegramSyncing.collectAsStateWithLifecycle()
    val telegramError by viewModel.telegramError.collectAsStateWithLifecycle()
    val offlineVaultItems by viewModel.offlineVaultItems.collectAsStateWithLifecycle()
    val pendingDownloadTarget by viewModel.pendingDownloadTarget.collectAsStateWithLifecycle()

    val activeWatchParty by viewModel.activeWatchParty.collectAsStateWithLifecycle()
    val watchPartyMessages by viewModel.watchPartyMessages.collectAsStateWithLifecycle()
    val watchPartyError by viewModel.watchPartyError.collectAsStateWithLifecycle()

    var showWatchPartyDialog by remember { mutableStateOf(false) }
    var activeWatchPartyDialogTarget by remember { mutableStateOf<WatchPartyDialogTarget?>(null) }
    var isWatchPartyBusy by remember { mutableStateOf(false) }

    // Playlists & Cast state
    val playlistsWithItems by mediaViewModel.playlistsWithItems.collectAsStateWithLifecycle()
    val castSessionState by mediaViewModel.castSessionState.collectAsStateWithLifecycle()
    val playlistPickerTarget by mediaViewModel.playlistPickerTarget.collectAsStateWithLifecycle()

    // Course & Movie state
    val courses by mediaViewModel.courses.collectAsStateWithLifecycle()
    val allLessons by mediaViewModel.allLessons.collectAsStateWithLifecycle()
    val courseStats by mediaViewModel.courseStats.collectAsStateWithLifecycle()
    val courseAudioState by mediaViewModel.courseAudioState.collectAsStateWithLifecycle()
    val isAudioPlayerExpanded by mediaViewModel.isAudioPlayerExpanded.collectAsStateWithLifecycle()
    val completionBanner by mediaViewModel.completionBanner.collectAsStateWithLifecycle()
    val movieCategories by mediaViewModel.categories.collectAsStateWithLifecycle()
    val movies by mediaViewModel.movies.collectAsStateWithLifecycle()
    val allVirtualEpisodes by mediaViewModel.allVirtualEpisodes.collectAsStateWithLifecycle()
    val watchedArchive by mediaViewModel.watchedArchive.collectAsStateWithLifecycle()
    val telegramPickerState by mediaViewModel.telegramPicker.collectAsStateWithLifecycle()
    val onlineSubSearch by mediaViewModel.onlineSubSearch.collectAsStateWithLifecycle()
    val activeCourseSession by mediaViewModel.activeCourseSession.collectAsStateWithLifecycle()
    val activeMovieSession by mediaViewModel.activeMovieSession.collectAsStateWithLifecycle()
    val episodeDownloadProgress by mediaViewModel.episodeDownloadProgress.collectAsStateWithLifecycle()
    val episodeDownloadErrors by mediaViewModel.episodeDownloadErrors.collectAsStateWithLifecycle()
    val appContainer = (context.applicationContext as TelegramTvApplication).container

    var showSetupGuide by remember { mutableStateOf(false) }
    var showGlobalSearch by remember { mutableStateOf(false) }
    var deepLinkMovieId by remember { mutableStateOf<String?>(null) }
    var deepLinkCourseId by remember { mutableStateOf<String?>(null) }
    var openAddMovieRequest by remember { mutableStateOf(false) }
    var openCreateCourseRequest by remember { mutableStateOf(false) }
    var coverSheetTarget by remember { mutableStateOf<CloudMediaItem?>(null) }
    var courseCoverTargetId by remember { mutableStateOf<String?>(null) }
    var movieCoverTargetId by remember { mutableStateOf<String?>(null) }
    var subtitleSheetTarget by remember { mutableStateOf<CloudMediaItem?>(null) }
    var galleryDeleteCandidate by remember { mutableStateOf<CloudMediaItem?>(null) }
    var castDialogTarget by remember { mutableStateOf<Pair<String, String>?>(null) }

    val snackbarHostState = remember { SnackbarHostState() }

    val multiFilePickerLauncher = rememberLauncherForActivityResult(
        contract = ActivityResultContracts.OpenMultipleDocuments()
    ) { uris ->
        if (uris.isNotEmpty()) {
            viewModel.requestUploadWithRouting(uris)
        }
    }

    val folderTreePickerLauncher = rememberLauncherForActivityResult(
        contract = ActivityResultContracts.OpenDocumentTree()
    ) { treeUri ->
        if (treeUri != null) {
            viewModel.requestFolderUploadWithRouting(treeUri)
        }
    }

    val directLinkFilePickerLauncher = rememberLauncherForActivityResult(
        contract = ActivityResultContracts.OpenDocument()
    ) { uri ->
        if (uri != null) {
            val folderPath = explorer.currentFolderPath
            directShareViewModel.uploadLocalFileToFolder(uri, folderPath)
        }
    }

    val exportConfigJsonLauncher = rememberLauncherForActivityResult(
        contract = ActivityResultContracts.CreateDocument("application/json")
    ) { uri ->
        if (uri != null) {
            viewModel.exportConfigJson(uri)
        }
    }

    val importConfigJsonLauncher = rememberLauncherForActivityResult(
        contract = ActivityResultContracts.OpenDocument()
    ) { uri ->
        if (uri != null) {
            viewModel.importConfigJson(uri)
        }
    }

    val navigateToTopTab = remember(navController) {
        { route: String ->
            navController.navigate(route) {
                popUpTo(navController.graph.findStartDestination().id) {
                    saveState = true
                }
                launchSingleTop = true
                restoreState = true
            }
        }
    }

    LaunchedEffect(googleUser?.uid) {
        if (googleUser != null) {
            directShareViewModel.refreshCloudSync()
        }
    }

    LaunchedEffect(externalRouteRequest) {
        if (!externalRouteRequest.isNullOrBlank()) {
            if (externalRouteRequest == ROUTE_TRANSFERS ||
                externalRouteRequest == ROUTE_FILES
            ) {
                navController.navigate(externalRouteRequest) { launchSingleTop = true }
            } else {
                navigateToTopTab(externalRouteRequest)
            }
            onConsumeExternalRoute()
        }
    }

    LaunchedEffect(Unit) {
        mediaViewModel.messages.collect { msg ->
            snackbarHostState.showSnackbar(msg)
        }
    }

    LaunchedEffect(Unit) {
        appContainer.autoDeleteToastEvents.collect { msg ->
            snackbarHostState.showSnackbar(msg)
        }
    }

    LaunchedEffect(Unit) {
        directShareViewModel.events.collect { event ->
            when (event) {
                is DirectShareUiEvent.CopyAndNotify -> snackbarHostState.showSnackbar(event.message)
                is DirectShareUiEvent.OpenSystemShare -> {
                    runCatching {
                        val sendIntent = Intent(Intent.ACTION_SEND).apply {
                            type = "text/plain"
                            putExtra(Intent.EXTRA_SUBJECT, event.fileName)
                            putExtra(Intent.EXTRA_TEXT, event.url)
                        }
                        context.startActivity(Intent.createChooser(sendIntent, "Direkt İndirme Linkini Paylaş"))
                    }
                }
                is DirectShareUiEvent.ShowMessage -> snackbarHostState.showSnackbar(event.message)
            }
        }
    }

    LaunchedEffect(Unit) {
        viewModel.events.collect { event ->
            when (event) {
                is TelegramTvUiEvent.ShowMessage -> snackbarHostState.showSnackbar(event.text)
                is TelegramTvUiEvent.OpenLocalFile -> onOpenLocalFile(event.file, event.mimeType)
                is TelegramTvUiEvent.OpenExternalUrl -> onOpenExternalUrl(event.url)
                is TelegramTvUiEvent.OpenProxyExternalPlayer -> onOpenProxyExternalPlayer(
                    event.streamUrl,
                    event.mimeType,
                    event.fileName,
                    event.subtitleUrl,
                    event.subtitleName
                )
                is TelegramTvUiEvent.SwitchRoute -> {
                    if (event.route == ROUTE_FILES || event.route == ROUTE_TRANSFERS) {
                        navController.navigate(event.route) { launchSingleTop = true }
                    } else {
                        navigateToTopTab(event.route)
                    }
                }
            }
        }
    }

    BackHandler(
        enabled = currentRoute == ROUTE_FILES &&
            mediaViewer.activeVideo == null &&
            mediaViewer.activeAudio == null &&
            mediaViewer.photoGallery.isEmpty() &&
            activeCourseSession == null &&
            activeMovieSession == null &&
            !isAudioPlayerExpanded &&
            (explorer.isSelectionMode || explorer.breadcrumbs.size > 1 || explorer.isTrashMode || explorer.searchQuery.isNotBlank())
    ) {
        viewModel.navigateUpFolder()
    }

    val selectedTopTab = remember(currentRoute) {
        TelegramTvTab.entries.firstOrNull { it.route == currentRoute } ?: TelegramTvTab.HOME
    }
    val isMainTabRoute = currentRoute in TelegramTvTab.entries.map { it.route }

    val scheme = MaterialTheme.colorScheme

    Box(
        modifier = Modifier
            .fillMaxSize()
            .background(scheme.background)
    ) {
        BoxWithConstraints(modifier = Modifier.fillMaxSize()) {
            val useNavRail = maxWidth >= 600.dp

            Scaffold(
                containerColor = scheme.background,
                contentWindowInsets = WindowInsets.statusBars,
                snackbarHost = {
                    SnackbarHost(
                        hostState = snackbarHostState,
                        modifier = Modifier.padding(
                            bottom = when {
                                isMainTabRoute && courseAudioState.isActive -> 160.dp
                                isMainTabRoute -> 84.dp
                                else -> 16.dp
                            }
                        )
                    )
                }
            ) { innerPadding ->
                Row(
                    modifier = Modifier
                        .fillMaxSize()
                        .padding(innerPadding)
                ) {
                    if (useNavRail && isMainTabRoute) {
                        TelegramTvNavRail(
                            selectedTab = selectedTopTab,
                            onSelectTab = { tab -> navigateToTopTab(tab.route) },
                            modifier = Modifier.fillMaxHeight()
                        )
                    }

                    Box(
                        modifier = Modifier
                            .weight(1f)
                            .fillMaxHeight()
                    ) {
                        NavHost(
                            navController = navController,
                            startDestination = TelegramTvTab.HOME.route,
                            enterTransition = {
                                fadeIn(animationSpec = tween(150)) +
                                    scaleIn(initialScale = 0.98f, animationSpec = tween(150))
                            },
                            exitTransition = {
                                fadeOut(animationSpec = tween(120))
                            },
                            popEnterTransition = {
                                fadeIn(animationSpec = tween(150)) +
                                    scaleIn(initialScale = 0.98f, animationSpec = tween(150))
                            },
                            popExitTransition = {
                                fadeOut(animationSpec = tween(120))
                            },
                            modifier = Modifier.fillMaxSize()
                        ) {
                            composable(TelegramTvTab.HOME.route) {
                                HomeScreen(
                                    movies = movies,
                                    episodes = allVirtualEpisodes,
                                    courses = courses,
                                    lessons = allLessons,
                                    hasActiveAudio = courseAudioState.isActive,
                                    onOpenFilesManager = {
                                        navController.navigate(ROUTE_FILES) { launchSingleTop = true }
                                    },
                                    onOpenSearch = { showGlobalSearch = true },
                                    onSelectMovie = { movie ->
                                        deepLinkMovieId = movie.id
                                        navigateToTopTab(TelegramTvTab.MOVIES.route)
                                    },
                                    onPlayMovie = mediaViewModel::playMovie,
                                    onSelectCourse = { course ->
                                        deepLinkCourseId = course.id
                                        navigateToTopTab(TelegramTvTab.COURSES.route)
                                    },
                                    onAddMovie = {
                                        openAddMovieRequest = true
                                        navigateToTopTab(TelegramTvTab.MOVIES.route)
                                    },
                                    onAddCourse = {
                                        openCreateCourseRequest = true
                                        navigateToTopTab(TelegramTvTab.COURSES.route)
                                    },
                                    playlists = playlistsWithItems,
                                    onCreatePlaylist = mediaViewModel::createCustomPlaylist,
                                    onRenamePlaylist = mediaViewModel::renameCustomPlaylist,
                                    onDeletePlaylist = mediaViewModel::deleteCustomPlaylist,
                                    onOpenPlaylistItem = mediaViewModel::openPlaylistItem,
                                    onMovePlaylistItem = mediaViewModel::movePlaylistItem,
                                    onRemovePlaylistItem = mediaViewModel::removePlaylistItem
                                )
                            }

                            composable(TelegramTvTab.MOVIES.route) {
                                MoviesScreen(
                                    categories = movieCategories,
                                    movies = movies,
                                    allVirtualEpisodes = allVirtualEpisodes,
                                    watchedArchive = watchedArchive,
                                    hasActiveAudio = courseAudioState.isActive,
                                    telegramPickerState = telegramPickerState,
                                    offlineVaultItems = offlineVaultItems,
                                    transfers = transfers,
                                    telemetry = telemetry,
                                    initialSelectedMovieId = deepLinkMovieId,
                                    onConsumeInitialMovie = { deepLinkMovieId = null },
                                    openAddMovieRequest = openAddMovieRequest,
                                    onConsumeAddMovieRequest = { openAddMovieRequest = false },
                                    onOpenTelegramPicker = mediaViewModel::openTelegramVideoPicker,
                                    onCloseTelegramPicker = mediaViewModel::closeTelegramVideoPicker,
                                    onOpenTelegramPickerFolder = mediaViewModel::openTelegramPickerFolder,
                                    onTelegramPickerBreadcrumb = mediaViewModel::navigateTelegramPickerBreadcrumb,
                                    onCreateCategory = mediaViewModel::createMovieCategory,
                                    onRenameCategory = mediaViewModel::renameMovieCategory,
                                    onDeleteCategory = mediaViewModel::deleteMovieCategory,
                                    onAddTelegramMovie = mediaViewModel::addTelegramMovie,
                                    onAddLocalMovie = mediaViewModel::addLocalMovie,
                                    onAssignCategory = mediaViewModel::assignMovieCategory,
                                    onUpdateMovieDetails = mediaViewModel::updateMovieDetails,
                                    onSplitVirtualEpisodes = mediaViewModel::splitMovieIntoVirtualEpisodes,
                                    onClearVirtualEpisodes = mediaViewModel::clearMovieVirtualEpisodes,
                                    onUpdateVirtualEpisodeMeta = mediaViewModel::updateVirtualEpisodeMeta,
                                    onMarkVirtualEpisodeWatched = mediaViewModel::markVirtualEpisodeWatched,
                                    onPlayMovie = mediaViewModel::playMovie,
                                    onDeleteMovie = mediaViewModel::deleteMovie,
                                    onAddToWatchedArchive = mediaViewModel::addMovieToWatchedArchive,
                                    onAddManualWatchedArchive = mediaViewModel::addManualWatchedArchive,
                                    onRemoveFromWatchedArchive = mediaViewModel::removeFromWatchedArchive,
                                    episodeDownloadProgress = episodeDownloadProgress,
                                    episodeDownloadErrors = episodeDownloadErrors,
                                    onProbeMovieDuration = mediaViewModel::probeAndSaveMovieDuration,
                                    onDownloadVirtualEpisode = mediaViewModel::downloadVirtualEpisode,
                                    onCancelVirtualEpisodeDownload = mediaViewModel::cancelVirtualEpisodeDownload,
                                    onDeleteCachedVirtualEpisode = mediaViewModel::deleteCachedVirtualEpisode,
                                    onDownloadTelegramFile = viewModel::downloadTelegramFileIdToVault,
                                    onCancelDownloadFile = viewModel::cancelActiveDownloadForFile,
                                    onAddMovieToPlaylist = { m -> mediaViewModel.openPlaylistPickerForMovie(m) }
                                )
                            }

                            composable(TelegramTvTab.COURSES.route) {
                                CoursesScreen(
                                    courses = courses,
                                    allLessons = allLessons,
                                    stats = courseStats,
                                    hasActiveAudio = courseAudioState.isActive,
                                    courseAudioState = courseAudioState,
                                    telegramPickerState = telegramPickerState,
                                    offlineVaultItems = offlineVaultItems,
                                    transfers = transfers,
                                    telemetry = telemetry,
                                    initialSelectedCourseId = deepLinkCourseId,
                                    onConsumeInitialCourse = { deepLinkCourseId = null },
                                    openCreateCourseRequest = openCreateCourseRequest,
                                    onConsumeCreateCourseRequest = { openCreateCourseRequest = false },
                                    onOpenTelegramPicker = mediaViewModel::openTelegramVideoPicker,
                                    onCloseTelegramPicker = mediaViewModel::closeTelegramVideoPicker,
                                    onOpenTelegramPickerFolder = mediaViewModel::openTelegramPickerFolder,
                                    onTelegramPickerBreadcrumb = mediaViewModel::navigateTelegramPickerBreadcrumb,
                                    onResolveLocalInputs = mediaViewModel::resolveLocalFileInputs,
                                    onTelegramFilesToInputs = mediaViewModel::telegramFilesToLessonInputs,
                                    onCreateCourse = mediaViewModel::createCourse,
                                    onAddLessonsToCourse = mediaViewModel::addLessonsToCourse,
                                    onUpdateCourseDetails = mediaViewModel::updateCourseDetails,
                                    onRenameLesson = mediaViewModel::renameLesson,
                                    onMoveLesson = mediaViewModel::moveLesson,
                                    onDeleteLesson = mediaViewModel::deleteLesson,
                                    onDeleteCourse = mediaViewModel::deleteCourse,
                                    onPlayLesson = { course, lesson ->
                                        mediaViewModel.playCourseLesson(course, lesson)
                                    },
                                    onExpandAudioPlayer = mediaViewModel::openAudioFullPlayer,
                                    onDownloadTelegramFile = viewModel::downloadTelegramFileIdToVault,
                                    onDownloadTelegramBatch = viewModel::downloadTelegramFilesBatchToVault,
                                    onCancelDownloadFile = viewModel::cancelActiveDownloadForFile
                                )
                            }

                            composable(TelegramTvTab.SETTINGS.route) {
                                SettingsScreen(
                                    settings = settings,
                                    telemetry = telemetry,
                                    techLogs = techLogs,
                                    telegramSession = telegramSession,
                                    telegramTotalStoredBytes = telegramTotalStoredBytes,
                                    isTelegramBusy = isTelegramBusy,
                                    isTelegramSyncing = isTelegramSyncing,
                                    telegramError = telegramError,
                                    onOpenTransfers = {
                                        navController.navigate(ROUTE_TRANSFERS) { launchSingleTop = true }
                                    },
                                    directShareState = directShareState,
                                    onDirectShareTokenChange = directShareViewModel::updateTokenInput,
                                    onDirectShareRepoNameChange = directShareViewModel::updateRepoNameInput,
                                    onPrepareDirectShareRepo = directShareViewModel::prepareRepository,
                                    onMakeDirectShareRepoPrivateNow = directShareViewModel::makePrivateNow,
                                    onDismissDirectShareBanner = directShareViewModel::clearBannerMessages,
                                    onOpenSetupGuide = { showSetupGuide = true },
                                    onSendTelegramCode = viewModel::sendTelegramCode,
                                    onVerifyTelegramCode = viewModel::verifyTelegramCode,
                                    onVerifyTelegramPassword = viewModel::verifyTelegramPassword,
                                    onCancelTelegramCodeStep = viewModel::cancelTelegramCodeStep,
                                    onSyncTelegramIndex = viewModel::syncTelegramVfsIndex,
                                    onRescanTelegramChannel = viewModel::rescanTelegramChannel,
                                    onLogoutTelegram = viewModel::logoutTelegram,
                                    onToggleHttp1Turbo = viewModel::setHttp1TurboMode,
                                    onSetConcurrentUploads = viewModel::setMaxConcurrentUploads,
                                    onSetConcurrentDownloads = viewModel::setMaxConcurrentDownloads,
                                    onExportConfigJson = {
                                        exportConfigJsonLauncher.launch("telegramtv_config_backup.json")
                                    },
                                    onImportConfigJson = {
                                        importConfigJsonLauncher.launch(arrayOf("application/json", "*/*"))
                                    },
                                    onClearLogs = viewModel::clearTechLogs,
                                    activeProfile = activeProfile,
                                    googleUser = googleUser,
                                    cloudSyncStatus = cloudSyncStatus,
                                    onSwitchProfile = onSwitchProfile,
                                    onSignOutGoogle = viewModel::signOutGoogle,
                                    onSyncCloudNow = viewModel::syncCloudNow,
                                    onToggleAutoDeleteCompleted = viewModel::setAutoDeleteCompletedDownloads
                                )
                            }

                            composable(ROUTE_FILES) {
                                FilesScreen(
                                    activeAccount = null,
                                    telegramSession = telegramSession,
                                    telegramTotalStoredBytes = telegramTotalStoredBytes,
                                    explorer = explorer,
                                    settings = settings,
                                    isAuthBusy = isTelegramBusy,
                                    openingFileName = mediaViewer.openingFileName,
                                    onBack = { navController.popBackStack() },
                                    onOpenTelegramSettings = { navigateToTopTab(TelegramTvTab.SETTINGS.route) },
                                    onOpenSetupGuide = { showSetupGuide = true },
                                    onSearchChange = viewModel::updateSearchQuery,
                                    onToggleTrashMode = viewModel::setTrashMode,
                                    onToggleGridView = viewModel::toggleGridView,
                                    onSelectSortOrder = viewModel::setSortOrder,
                                    onRefresh = viewModel::refreshFiles,
                                    onBreadcrumbClick = viewModel::navigateToBreadcrumb,
                                    onFileClick = viewModel::openFileItem,
                                    onEnterSelectionMode = viewModel::enterSelectionMode,
                                    onToggleSelection = viewModel::toggleSelection,
                                    onToggleSelectAll = viewModel::toggleSelectAll,
                                    onClearSelection = viewModel::clearSelection,
                                    onBulkMoveToTrash = viewModel::bulkMoveToTrash,
                                    onBulkRestoreFromTrash = viewModel::bulkRestoreFromTrash,
                                    onBulkDeletePermanently = viewModel::bulkDeletePermanently,
                                    onDownloadFile = viewModel::requestDownloadItem,
                                    onOpenInExternalPlayer = viewModel::openInExternalPlayer,
                                    onOpenRecentFile = viewModel::openRecentFile,
                                    onClearRecentFiles = viewModel::clearRecentFiles,
                                    onCreateFolder = viewModel::createFolder,
                                    onRenameFile = viewModel::renameFile,
                                    onToggleTelegramStar = viewModel::toggleTelegramStar,
                                    onMoveTelegramEntry = viewModel::moveTelegramEntry,
                                    onLoadTelegramFolders = viewModel::listTelegramFoldersForMove,
                                    onMoveToTrash = viewModel::moveToTrash,
                                    onRestoreFromTrash = viewModel::restoreFromTrash,
                                    onDeletePermanently = viewModel::deletePermanently,
                                    onPickFilesToUpload = { multiFilePickerLauncher.launch(arrayOf("*/*")) },
                                    onPickFolderToUpload = { folderTreePickerLauncher.launch(null) },
                                    offlineVaultItems = offlineVaultItems,
                                    onOpenOfflineVaultItem = viewModel::openOfflineVaultItem,
                                    onDeleteOfflineVaultItem = viewModel::deleteOfflineVaultItem,
                                    directShareState = directShareState,
                                    onOpenDirectSharePickFile = { directLinkFilePickerLauncher.launch(arrayOf("*/*")) },
                                    onDirectShareTokenChange = directShareViewModel::updateTokenInput,
                                    onDirectShareRepoNameChange = directShareViewModel::updateRepoNameInput,
                                    onPrepareDirectShareRepo = directShareViewModel::prepareRepository,
                                    onCancelDirectUpload = directShareViewModel::cancelActiveUpload,
                                    onCopyCloudFileDirectLink = { file ->
                                        directShareViewModel.copyOrShareCloudFile(file, openShareSheet = false)
                                    },
                                    onShareCloudFileDirectLink = { file ->
                                        directShareViewModel.copyOrShareCloudFile(file, openShareSheet = true)
                                    },
                                    onCopyDirectUrl = directShareViewModel::copyUrlToClipboard,
                                    onMakeDirectRepoPrivateNow = directShareViewModel::makePrivateNow,
                                    onDismissDirectShareBanner = directShareViewModel::clearBannerMessages
                                )
                            }

                            composable(ROUTE_TRANSFERS) {
                                TransfersScreen(
                                    transfers = transfers,
                                    telemetry = telemetry,
                                    networkStatus = networkStatus,
                                    onBack = { navController.popBackStack() },
                                    onPause = viewModel::pauseTransfer,
                                    onResume = viewModel::resumeTransfer,
                                    onCancel = viewModel::cancelTransfer,
                                    onDelete = viewModel::removeTransferRecord,
                                    onClearFinished = viewModel::clearFinishedTransfers,
                                    onPickFilesToUpload = { multiFilePickerLauncher.launch(arrayOf("*/*")) }
                                )
                            }
                        }

                        // Floating Mini Audio Player + Floating Bottom Pill Navigation Bar
                        if (isMainTabRoute) {
                            Column(
                                modifier = Modifier
                                    .align(Alignment.BottomCenter)
                                    .fillMaxWidth(),
                                verticalArrangement = Arrangement.spacedBy(4.dp)
                            ) {
                                if (courseAudioState.isActive) {
                                    CourseMiniAudioBar(
                                        state = courseAudioState,
                                        onExpand = mediaViewModel::openAudioFullPlayer,
                                        onTogglePlayPause = mediaViewModel::toggleAudioPlayPause,
                                        onNext = mediaViewModel::skipAudioNext,
                                        modifier = if (useNavRail) {
                                            Modifier
                                                .windowInsetsPadding(WindowInsets.navigationBars)
                                                .padding(bottom = 12.dp)
                                        } else {
                                            Modifier
                                        }
                                    )
                                }

                                if (!useNavRail) {
                                    TelegramTvBottomNav(
                                        selectedTab = selectedTopTab,
                                        onSelectTab = { tab -> navigateToTopTab(tab.route) }
                                    )
                                }
                            }
                        } else if (courseAudioState.isActive) {
                            CourseMiniAudioBar(
                                state = courseAudioState,
                                onExpand = mediaViewModel::openAudioFullPlayer,
                                onTogglePlayPause = mediaViewModel::toggleAudioPlayPause,
                                onNext = mediaViewModel::skipAudioNext,
                                modifier = Modifier
                                    .align(Alignment.BottomCenter)
                                    .windowInsetsPadding(WindowInsets.navigationBars)
                                    .padding(bottom = 12.dp)
                            )
                        }
                    }
                }
            }
        }

        if (showGlobalSearch) {
            GlobalArchiveSearchDialog(
                movies = movies,
                courses = courses,
                telegramFiles = allTelegramFiles,
                onSelectMovie = { movie ->
                    showGlobalSearch = false
                    deepLinkMovieId = movie.id
                    navigateToTopTab(TelegramTvTab.MOVIES.route)
                },
                onSelectCourse = { course ->
                    showGlobalSearch = false
                    deepLinkCourseId = course.id
                    navigateToTopTab(TelegramTvTab.COURSES.route)
                },
                onSelectTelegramFile = { entry ->
                    showGlobalSearch = false
                    viewModel.updateSearchQuery(entry.fileName)
                    navController.navigate(ROUTE_FILES) { launchSingleTop = true }
                },
                onDismiss = {
                    showGlobalSearch = false
                }
            )
        }

        if (showSetupGuide) {
            SetupGuideSheet(onDismiss = { showSetupGuide = false })
        }

        ShareUploadSheet(
            state = shareSheet,
            telegramSession = telegramSession,
            onOpenTelegramFolder = viewModel::openShareTelegramFolder,
            onNavigateBreadcrumb = viewModel::navigateShareBreadcrumb,
            onNavigateUp = viewModel::navigateShareUp,
            onCreateSubfolder = viewModel::createFolderInShareSheet,
            onConfirmUpload = viewModel::confirmShareSheetUpload,
            onOpenTelegramSettings = { navigateToTopTab(TelegramTvTab.SETTINGS.route) },
            onDismiss = viewModel::dismissShareSheet
        )

        // Fullscreen Media3 Video Player Overlay (TG TV+ Proxy + Offline Vault)
        val activeVideo = mediaViewer.activeVideo
        val videoCustomUrl = mediaViewer.activeVideoCustomUrl
        if (activeVideo != null && !videoCustomUrl.isNullOrBlank()) {
            VideoPlayerOverlay(
                file = activeVideo,
                customStreamUrl = videoCustomUrl,
                isTelegramMedia = mediaViewer.activeVideoIsTelegram,
                initialPositionMs = mediaViewer.activeVideoInitialPositionMs,
                linkedSubtitleVtt = mediaViewer.activeVideoSubtitleVtt,
                subtitleFontScale = settings.subtitleFontSizeScale,
                onSubtitleFontScaleChange = viewModel::setSubtitleFontSizeScale,
                isInPipMode = isInPipMode,
                onOpenSubtitleManager = { subtitleSheetTarget = activeVideo },
                onOpenCoverPhoto = { coverSheetTarget = activeVideo },
                onOpenExternalPlayer = if (!videoCustomUrl.startsWith("file://")) {
                    {
                        onOpenProxyExternalPlayer(
                            videoCustomUrl,
                            activeVideo.mimeType ?: "video/*",
                            activeVideo.name,
                            null,
                            null
                        )
                    }
                } else null,
                onRefreshStreamUrl = { viewModel.refreshActiveVideoStreamUrl() },
                onSavePlaybackProgress = { pos, dur ->
                    viewModel.savePlaybackProgress(
                        fileId = activeVideo.id,
                        positionMs = pos,
                        durationMs = dur
                    )
                },
                activeWatchParty = activeWatchParty,
                onOpenWatchPartyDialog = {
                    activeWatchPartyDialogTarget = WatchPartyDialogTarget(
                        mediaId = activeVideo.id,
                        mediaTitle = activeVideo.name,
                        streamUrl = videoCustomUrl,
                        initialPositionMs = mediaViewer.activeVideoInitialPositionMs
                    )
                    showWatchPartyDialog = true
                },
                watchPartyMessages = watchPartyMessages,
                onSendWatchPartyChat = viewModel::sendWatchPartyChat,
                onSendWatchPartyReaction = viewModel::sendWatchPartyReaction,
                onSyncWatchPartyHost = { pos, isPl, speed ->
                    viewModel.syncWatchPartyHost(pos, isPl, speed)
                },
                onOpenCastDialog = {
                    castDialogTarget = activeVideo.name to videoCustomUrl
                },
                onAutoSwitchToAudio = { posMs ->
                    viewModel.handOffActiveVideoToAudio(activeVideo, videoCustomUrl, posMs)
                },
                onPlaybackCompletedAutoDelete = {
                    viewModel.handleExplorerMediaAutoDelete(activeVideo.id)
                },
                onDownload = { viewModel.requestDownloadMedia(activeVideo) },
                onClose = viewModel::closeVideoPlayer
            )
        }

        // Fullscreen Standalone Audio Player Overlay
        val activeAudio = mediaViewer.activeAudio
        val audioStreamUrl = mediaViewer.activeAudioStreamUrl
        if (activeAudio != null && !audioStreamUrl.isNullOrBlank()) {
            StandaloneAudioPlayerOverlay(
                file = activeAudio,
                streamUrl = audioStreamUrl,
                isLocalVault = mediaViewer.activeAudioIsLocalVault,
                initialPositionMs = mediaViewer.activeAudioInitialPositionMs,
                onSavePlaybackProgress = { pos, dur ->
                    if (!mediaViewer.activeAudioIsLocalVault) {
                        viewModel.savePlaybackProgress(
                            fileId = activeAudio.id,
                            positionMs = pos,
                            durationMs = dur
                        )
                    }
                },
                onPlaybackCompletedAutoDelete = {
                    viewModel.handleExplorerMediaAutoDelete(activeAudio.id)
                },
                onClose = viewModel::closeAudioPlayer
            )
        }

        // Fullscreen Photo Gallery Overlay
        if (mediaViewer.photoGallery.isNotEmpty()) {
            PhotoGalleryOverlay(
                images = mediaViewer.photoGallery,
                startIndex = mediaViewer.photoStartIndex,
                onDownload = viewModel::requestDownloadMedia,
                onRequestDelete = { galleryDeleteCandidate = it },
                onClose = viewModel::closePhotoGallery
            )
        }

        galleryDeleteCandidate?.let { file ->
            DeleteConfirmDialog(
                file = file,
                isInTrash = explorer.isTrashMode,
                onMoveToTrash = {
                    viewModel.moveMediaToTrash(file)
                    viewModel.closePhotoGallery()
                },
                onRestore = {
                    viewModel.restoreMediaFromTrash(file)
                    viewModel.closePhotoGallery()
                },
                onDeletePermanently = {
                    viewModel.deleteMediaPermanently(file)
                    viewModel.closePhotoGallery()
                },
                onDismiss = { galleryDeleteCandidate = null }
            )
        }

        // Course Fullscreen Video Player Overlay
        activeCourseSession?.let { cSession ->
            CourseVideoPlayerOverlay(
                session = cSession,
                isInPipMode = isInPipMode,
                onAutoDetectedAudioOnly = { lessonId, posMs, speed ->
                    mediaViewModel.handOffAudioOnlyCourseLesson(lessonId, posMs, speed)
                },
                onSelectLesson = { nextLesson ->
                    mediaViewModel.playCourseLesson(cSession.course, nextLesson)
                },
                onSaveProgress = mediaViewModel::saveCourseLessonProgress,
                onRecordStudySecond = mediaViewModel::recordCourseStudySecond,
                onMarkLessonCompleted = { lessonId ->
                    mediaViewModel.markCourseLessonCompleted(lessonId, true)
                },
                onOpenCoverPhoto = { courseCoverTargetId = cSession.course.id },
                onOpenExternalPlayer = {
                    val lesson = cSession.currentLesson
                    if (lesson.sourceType == "TELEGRAM") {
                        onOpenProxyExternalPlayer(
                            cSession.streamUrl,
                            lesson.mimeType,
                            lesson.title,
                            null,
                            null
                        )
                    }
                },
                onRefreshStreamUrl = mediaViewModel::refreshActiveCourseStreamUrl,
                onPlaybackCompletedAutoDelete = { lessonId ->
                    mediaViewModel.handleCourseLessonAutoDelete(lessonId)
                },
                onClose = mediaViewModel::closeCourseVideoPlayer
            )
        }

        // Course Expandable Fullscreen Background Audio Overlay
        if (isAudioPlayerExpanded && courseAudioState.isActive) {
            CourseAudioFullOverlay(
                state = courseAudioState,
                onCollapse = mediaViewModel::closeAudioFullPlayer,
                onTogglePlayPause = mediaViewModel::toggleAudioPlayPause,
                onPrev = mediaViewModel::skipAudioPrevious,
                onNext = mediaViewModel::skipAudioNext,
                onSeekTo = mediaViewModel::seekAudioTo,
                onSeekBy = mediaViewModel::seekAudioBy,
                onSetSpeed = mediaViewModel::setAudioSpeed,
                onStopAndClose = mediaViewModel::stopBackgroundAudio
            )
        }

        // Movie Fullscreen Cinema Player Overlay
        activeMovieSession?.let { mSession ->
            MovieCinemaPlayerOverlay(
                session = mSession,
                isInPipMode = isInPipMode,
                onSaveProgress = mediaViewModel::saveMovieProgress,
                onSaveEpisodeProgress = mediaViewModel::saveVirtualEpisodeProgress,
                onUpdateSubtitleAppearance = mediaViewModel::updateMovieSubtitleAppearance,
                onSetSubtitleEnabled = mediaViewModel::setMovieSubtitleEnabled,
                onPickLocalSubtitle = mediaViewModel::applyLocalSubtitleToMovie,
                onClearSubtitle = mediaViewModel::clearMovieSubtitle,
                onOpenOnlineSubtitleSearch = mediaViewModel::openOnlineSubtitleSearch,
                onMarkVirtualEpisodeWatched = mediaViewModel::markVirtualEpisodeWatched,
                onSwitchVirtualEpisode = { ep ->
                    mediaViewModel.playMovie(mSession.movie, ep)
                },
                onOpenCoverPhoto = { movieCoverTargetId = mSession.movie.id },
                onOpenExternalPlayer = {
                    val mv = mSession.movie
                    if (mv.sourceType == "TELEGRAM") {
                        onOpenProxyExternalPlayer(
                            mSession.streamUrl,
                            mv.mimeType,
                            mv.title,
                            null,
                            null
                        )
                    }
                },
                onRefreshStreamUrl = mediaViewModel::refreshActiveMovieStreamUrl,
                onOpenCastDialog = {
                    castDialogTarget = (mSession.activeEpisode?.title ?: mSession.movie.title) to mSession.streamUrl
                },
                onAddToPlaylist = {
                    mediaViewModel.openPlaylistPickerForMovie(mSession.movie)
                },
                onPlaybackCompletedAutoDelete = { movieId, episodeId ->
                    mediaViewModel.handleMovieOrEpisodeAutoDelete(movieId, episodeId)
                },
                onClose = mediaViewModel::closeMoviePlayer
            )

            OnlineSubtitleDialog(
                state = onlineSubSearch,
                onSearch = mediaViewModel::executeOnlineSubtitleSearch,
                onSelectResult = { item ->
                    mediaViewModel.downloadAndApplyOnlineSubtitle(mSession.movie.id, item)
                },
                onDismiss = mediaViewModel::closeOnlineSubtitleSearch
            )
        }

        coverSheetTarget?.let { target ->
            val freshTarget = explorer.files.firstOrNull { it.id == target.id }?.mediaItem ?: target
            CoverPhotoSheet(
                videoName = freshTarget.name,
                durationHintMs = freshTarget.durationMillis,
                hasExistingCustomCover = viewModel.hasCustomCover(freshTarget.id),
                remoteStreamUrl = freshTarget.properties?.get(CloudMediaItem.PROP_TELEGRAM_STREAM_URL)
                    ?: mediaViewer.activeVideoCustomUrl,
                remoteAuthToken = null,
                isSaving = explorer.isSavingCover,
                onSaveFromImageUri = { uri ->
                    viewModel.saveVideoCoverFromUri(freshTarget, uri) {
                        coverSheetTarget = null
                    }
                },
                onSaveFromCapturedBitmap = { bmp ->
                    viewModel.saveVideoCoverFromBitmap(freshTarget, bmp) {
                        coverSheetTarget = null
                    }
                },
                onRemoveCover = {
                    viewModel.removeVideoCover(freshTarget) {
                        coverSheetTarget = null
                    }
                },
                onDismiss = { coverSheetTarget = null }
            )
        }

        courseCoverTargetId?.let { cId ->
            val cSess = activeCourseSession?.takeIf { it.course.id == cId }
            if (cSess != null) {
                val lesson = cSess.currentLesson
                CoverPhotoSheet(
                    videoName = cSess.course.title,
                    durationHintMs = lesson.durationMs,
                    hasExistingCustomCover = !cSess.course.coverUriOrUrl.isNullOrBlank(),
                    localVideoUri = if (lesson.sourceType != "TELEGRAM") {
                        lesson.localUri?.let { Uri.parse(it) }
                    } else null,
                    remoteStreamUrl = if (lesson.sourceType == "TELEGRAM") cSess.streamUrl else null,
                    remoteAuthToken = null,
                    onSaveFromImageUri = { uri ->
                        mediaViewModel.updateCourseCoverFromUri(cId, uri) { courseCoverTargetId = null }
                    },
                    onSaveFromCapturedBitmap = { bmp ->
                        mediaViewModel.updateCourseCoverFromBitmap(cId, bmp) { courseCoverTargetId = null }
                    },
                    onRemoveCover = {
                        mediaViewModel.removeCourseCover(cId) { courseCoverTargetId = null }
                    },
                    onDismiss = { courseCoverTargetId = null }
                )
            }
        }

        movieCoverTargetId?.let { mId ->
            val mSess = activeMovieSession?.takeIf { it.movie.id == mId }
            if (mSess != null) {
                val movie = mSess.movie
                CoverPhotoSheet(
                    videoName = movie.title,
                    durationHintMs = movie.durationMs,
                    hasExistingCustomCover = !movie.posterUriOrUrl.isNullOrBlank(),
                    localVideoUri = if (movie.sourceType != "TELEGRAM") {
                        movie.localUri?.let { Uri.parse(it) }
                    } else null,
                    remoteStreamUrl = if (movie.sourceType == "TELEGRAM") mSess.streamUrl else null,
                    remoteAuthToken = null,
                    onSaveFromImageUri = { uri ->
                        mediaViewModel.updateMoviePosterFromUri(mId, uri) { movieCoverTargetId = null }
                    },
                    onSaveFromCapturedBitmap = { bmp ->
                        mediaViewModel.updateMoviePosterFromBitmap(mId, bmp) { movieCoverTargetId = null }
                    },
                    onRemoveCover = {
                        mediaViewModel.removeMoviePoster(mId) { movieCoverTargetId = null }
                    },
                    onDismiss = { movieCoverTargetId = null }
                )
            }
        }

        subtitleSheetTarget?.let { target ->
            val freshTarget = mediaViewer.activeVideo?.takeIf { it.id == target.id }
                ?: explorer.files.firstOrNull { it.id == target.id }?.mediaItem
                ?: target
            SubtitleManagerSheet(
                videoFile = freshTarget,
                onAttachSubtitle = { uri, name ->
                    viewModel.attachSubtitle(freshTarget, uri, name)
                },
                onRemoveSubtitle = { viewModel.removeLinkedSubtitle(freshTarget) },
                onDismiss = { subtitleSheetTarget = null }
            )
        }

        pendingDownloadTarget?.let { target ->
            DownloadChoiceDialog(
                fileName = target.fileName,
                formattedSize = target.formattedSize,
                sourceCloudLabel = "TG TV+ Bulut",
                onSelectMode = viewModel::confirmDownloadMode,
                onDismiss = viewModel::dismissDownloadChoice
            )
        }

        if (showWatchPartyDialog && activeWatchPartyDialogTarget != null) {
            WatchPartyDialog(
                target = activeWatchPartyDialogTarget,
                googleUser = googleUser,
                activeRoom = activeWatchParty,
                isBusy = isWatchPartyBusy,
                errorText = watchPartyError,
                onRequestGoogleSignIn = {
                    showWatchPartyDialog = false
                    var curContext: Context? = context
                    var hostActivity: Activity? = null
                    while (curContext is ContextWrapper) {
                        if (curContext is Activity) {
                            hostActivity = curContext
                            break
                        }
                        curContext = curContext.baseContext
                    }
                    if (hostActivity == null && curContext is Activity) {
                        hostActivity = curContext
                    }
                    hostActivity?.let { act ->
                        scope.launch {
                            viewModel.signInWithGoogle(act)
                        }
                    }
                },
                onCreateRoom = { target ->
                    isWatchPartyBusy = true
                    viewModel.createWatchPartyRoom(
                        mediaId = target.mediaId,
                        mediaTitle = target.mediaTitle,
                        streamUrl = target.streamUrl,
                        initialPositionMs = target.initialPositionMs
                    )
                    showWatchPartyDialog = false
                    isWatchPartyBusy = false
                },
                onJoinRoom = { code ->
                    isWatchPartyBusy = true
                    viewModel.joinWatchPartyRoom(code)
                    showWatchPartyDialog = false
                    isWatchPartyBusy = false
                },
                onLeaveRoom = {
                    viewModel.leaveWatchPartyRoom()
                },
                onDismiss = {
                    showWatchPartyDialog = false
                    activeWatchPartyDialogTarget = null
                    viewModel.clearWatchPartyError()
                }
            )
        }

        playlistPickerTarget?.let { target ->
            AddToPlaylistDialog(
                target = target,
                playlists = playlistsWithItems,
                onToggleItemInPlaylist = mediaViewModel::toggleItemInPlaylist,
                onCreatePlaylist = mediaViewModel::createCustomPlaylist,
                onDismiss = mediaViewModel::dismissPlaylistPicker
            )
        }

        castDialogTarget?.let { (castTitle, castUrl) ->
            CastToTvDialog(
                mediaTitle = castTitle,
                streamUrl = castUrl,
                castState = castSessionState,
                onStartScan = mediaViewModel::startCastDiscovery,
                onCastToDevice = { dev ->
                    mediaViewModel.castMediaToDevice(dev, castTitle, castUrl)
                },
                onStopCasting = mediaViewModel::stopCasting,
                onOpenSystemCastSettings = mediaViewModel::openSystemCastSettings,
                onOpenExternalTvPlayer = {
                    mediaViewModel.openInExternalTvPlayer(castTitle, castUrl)
                },
                onDismiss = { castDialogTarget = null }
            )
        }

        if (!isInPipMode) {
            LessonCompletionBannerOverlay(
                banner = completionBanner,
                onDismiss = mediaViewModel::dismissCompletionBanner,
                modifier = Modifier.align(Alignment.TopCenter)
            )
        }
    }
}

@Composable
private fun GlobalArchiveSearchDialog(
    movies: List<MovieEntity>,
    courses: List<CourseEntity>,
    telegramFiles: List<TelegramVfsFileEntity>,
    onSelectMovie: (MovieEntity) -> Unit,
    onSelectCourse: (CourseEntity) -> Unit,
    onSelectTelegramFile: (TelegramVfsFileEntity) -> Unit,
    onDismiss: () -> Unit
) {
    var query by remember { mutableStateOf("") }
    val cleanQuery = query.trim()

    val matchedMovies = remember(movies, cleanQuery) {
        if (cleanQuery.isBlank()) movies.take(4)
        else movies.filter { it.title.contains(cleanQuery, ignoreCase = true) }
    }
    val matchedCourses = remember(courses, cleanQuery) {
        if (cleanQuery.isBlank()) courses.take(4)
        else courses.filter { it.title.contains(cleanQuery, ignoreCase = true) }
    }
    val matchedFiles = remember(telegramFiles, cleanQuery) {
        if (cleanQuery.isBlank()) emptyList()
        else telegramFiles.filter { !it.isFolder && it.fileName.contains(cleanQuery, ignoreCase = true) }.take(8)
    }

    val scheme = MaterialTheme.colorScheme
    AlertDialog(
        onDismissRequest = onDismiss,
        containerColor = scheme.surfaceContainer,
        title = { Text("Arşivde Ara", color = scheme.onSurface, fontWeight = FontWeight.Bold) },
        text = {
            Column(
                modifier = Modifier.fillMaxWidth(),
                verticalArrangement = Arrangement.spacedBy(10.dp)
            ) {
                OutlinedTextField(
                    value = query,
                    onValueChange = { query = it },
                    placeholder = { Text("Film, kurs veya TG TV+ dosyası...") },
                    leadingIcon = { Icon(Icons.Rounded.Search, contentDescription = null) },
                    trailingIcon = {
                        if (query.isNotEmpty()) {
                            IconButton(onClick = { query = "" }) {
                                Icon(Icons.Rounded.Close, contentDescription = "Temizle")
                            }
                        }
                    },
                    singleLine = true,
                    modifier = Modifier
                        .fillMaxWidth()
                        .testTag("global_search_input")
                )

                LazyColumn(
                    modifier = Modifier
                        .fillMaxWidth()
                        .heightIn(max = 320.dp),
                    verticalArrangement = Arrangement.spacedBy(8.dp)
                ) {
                    if (matchedMovies.isNotEmpty()) {
                        item {
                            Text("Filmler", color = TvBrandBlue, fontSize = 12.sp, fontWeight = FontWeight.Bold)
                        }
                        itemsIndexed(
                            items = matchedMovies,
                            key = { index, movie -> "sm_${movie.id}_$index" }
                        ) { _, movie ->
                            SearchResultRow(
                                icon = Icons.Rounded.Movie,
                                title = movie.title,
                                subtitle = when (movie.sourceType) {
                                    "TELEGRAM" -> "TG TV+ Filmi"
                                    else -> "Cihaz Filmi"
                                },
                                onClick = { onSelectMovie(movie) }
                            )
                        }
                    }
                    if (matchedCourses.isNotEmpty()) {
                        item {
                            Text("Kurslar", color = TvBrandBlue, fontSize = 12.sp, fontWeight = FontWeight.Bold)
                        }
                        itemsIndexed(
                            items = matchedCourses,
                            key = { index, course -> "sc_${course.id}_$index" }
                        ) { _, course ->
                            SearchResultRow(
                                icon = Icons.Rounded.School,
                                title = course.title,
                                subtitle = "Kurs",
                                onClick = { onSelectCourse(course) }
                            )
                        }
                    }
                    if (matchedFiles.isNotEmpty()) {
                        item {
                            Text("Telegrive Dosyaları", color = TvBrandBlue, fontSize = 12.sp, fontWeight = FontWeight.Bold)
                        }
                        itemsIndexed(
                            items = matchedFiles,
                            key = { index, file -> "sf_${file.fileId}_$index" }
                        ) { _, file ->
                            SearchResultRow(
                                icon = Icons.Rounded.Folder,
                                title = file.fileName,
                                subtitle = "${file.folderPath} • ${Formatters.formatBytes(file.totalSize)}",
                                onClick = { onSelectTelegramFile(file) }
                            )
                        }
                    }
                    if (matchedMovies.isEmpty() && matchedCourses.isEmpty() && matchedFiles.isEmpty()) {
                        item {
                            Text(
                                text = if (cleanQuery.isBlank()) "Henüz eklenmiş içerik yok." else "Sonuç bulunamadı.",
                                color = scheme.onSurfaceVariant,
                                fontSize = 13.sp,
                                modifier = Modifier.padding(vertical = 16.dp)
                            )
                        }
                    }
                }
            }
        },
        confirmButton = {
            TextButton(onClick = onDismiss) { Text("Kapat") }
        }
    )
}

@Composable
private fun SearchResultRow(
    icon: androidx.compose.ui.graphics.vector.ImageVector,
    title: String,
    subtitle: String,
    onClick: () -> Unit
) {
    val scheme = MaterialTheme.colorScheme
    Surface(
        color = scheme.surfaceContainerLow,
        shape = RoundedCornerShape(14.dp),
        border = BorderStroke(1.dp, scheme.outline),
        modifier = Modifier
            .fillMaxWidth()
            .clip(RoundedCornerShape(14.dp))
            .clickable(onClick = onClick)
    ) {
        Row(
            modifier = Modifier.padding(horizontal = 12.dp, vertical = 10.dp),
            verticalAlignment = Alignment.CenterVertically
        ) {
            Icon(icon, contentDescription = null, tint = TvBrandBlue, modifier = Modifier.size(20.dp))
            Spacer(Modifier.width(10.dp))
            Column(modifier = Modifier.weight(1f)) {
                Text(
                    text = title,
                    color = scheme.onSurface,
                    fontSize = 14.sp,
                    fontWeight = FontWeight.SemiBold,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis
                )
                Text(
                    text = subtitle,
                    color = scheme.onSurfaceVariant,
                    fontSize = 11.sp,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis
                )
            }
        }
    }
}
