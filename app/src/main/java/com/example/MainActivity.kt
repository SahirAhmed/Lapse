package com.example

import android.content.Intent
import android.os.Bundle
import androidx.activity.ComponentActivity
import androidx.activity.compose.setContent
import androidx.activity.enableEdgeToEdge
import androidx.activity.viewModels
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.navigation.NavType
import androidx.navigation.compose.NavHost
import androidx.navigation.compose.composable
import androidx.navigation.compose.rememberNavController
import androidx.navigation.navArgument
import com.example.ai.configureAppCheck
import com.example.notifications.ReminderScheduler
import com.example.ui.LapseViewModel
import com.example.ui.components.AiSubjectAskerSheet
import com.example.ui.screens.CameraCaptureScreen
import com.example.ui.screens.CollectionDetailScreen
import com.example.ui.screens.HomeScreen
import com.example.ui.screens.SupportScreen
import com.example.ui.screens.TimelapsePlayerScreen
import com.example.ui.theme.LapseTheme

private data class NotificationDeepLink(
    val collectionId: Long,
    val openCamera: Boolean,
    val token: Long = System.nanoTime()
)

class MainActivity : ComponentActivity() {

    private val viewModel: LapseViewModel by viewModels {
        LapseViewModel.Factory(application as LapseApplication)
    }

    private var pendingDeepLink by mutableStateOf<NotificationDeepLink?>(null)

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        configureAppCheck(this, intent)
        enableEdgeToEdge()
        extractDeepLink(intent)

        setContent {
            val themeMode by viewModel.themeMode.collectAsStateWithLifecycle()
            LapseTheme(themeMode = themeMode) {
                LapseAppNavHost(
                    viewModel = viewModel,
                    deepLink = pendingDeepLink,
                    onDeepLinkConsumed = { pendingDeepLink = null }
                )
            }
        }
    }

    override fun onNewIntent(intent: Intent) {
        super.onNewIntent(intent)
        setIntent(intent)
        extractDeepLink(intent)
    }

    private fun extractDeepLink(intent: Intent?) {
        val collectionId = intent?.getLongExtra(ReminderScheduler.EXTRA_COLLECTION_ID, -1L) ?: -1L
        if (collectionId > 0L) {
            val openCamera = intent?.getBooleanExtra(ReminderScheduler.EXTRA_OPEN_CAMERA, false) ?: false
            pendingDeepLink = NotificationDeepLink(collectionId, openCamera)
        }
    }
}

private const val ROUTE_HOME = "home"
private const val ROUTE_DETAIL = "collection/{collectionId}"
private const val ROUTE_CAMERA = "camera/{collectionId}"
private const val ROUTE_PLAYER = "player/{collectionId}"
private const val ROUTE_SUPPORT = "support"

@Composable
private fun LapseAppNavHost(
    viewModel: LapseViewModel,
    deepLink: NotificationDeepLink?,
    onDeepLinkConsumed: () -> Unit
) {
    val navController = rememberNavController()
    val collections by viewModel.collections.collectAsStateWithLifecycle()
    val themeMode by viewModel.themeMode.collectAsStateWithLifecycle()
    val isBusy by viewModel.isBusy.collectAsStateWithLifecycle()
    val alignmentProgress by viewModel.alignmentProgress.collectAsStateWithLifecycle()
    val statusMessage by viewModel.statusMessage.collectAsStateWithLifecycle()
    val exportState by viewModel.exportState.collectAsStateWithLifecycle()
    val subjectAskerState by viewModel.subjectAskerState.collectAsStateWithLifecycle()
    val supportState by viewModel.supportState.collectAsStateWithLifecycle()

    LaunchedEffect(deepLink?.token) {
        if (deepLink != null) {
            navController.navigate("collection/${deepLink.collectionId}") {
                launchSingleTop = true
            }
            if (deepLink.openCamera) {
                navController.navigate("camera/${deepLink.collectionId}") {
                    launchSingleTop = true
                }
            }
            onDeepLinkConsumed()
        }
    }

    NavHost(
        navController = navController,
        startDestination = ROUTE_HOME
    ) {
        composable(ROUTE_HOME) {
            HomeScreen(
                collections = collections,
                themeMode = themeMode,
                statusMessage = statusMessage,
                onClearStatusMessage = viewModel::clearStatusMessage,
                onCycleTheme = viewModel::cycleThemeMode,
                previewFolderProvider = viewModel::previewFolderPath,
                onCreateCollection = { name, desc, enabled, days, hour, min ->
                    viewModel.createCollection(
                        name = name,
                        description = desc,
                        reminderEnabled = enabled,
                        intervalDays = days,
                        reminderHour = hour,
                        reminderMinute = min
                    )
                },
                onUpdateCollection = viewModel::updateCollection,
                onDeleteCollection = { id, deleteFiles ->
                    viewModel.deleteCollection(id, deleteFiles)
                },
                onOpenCollection = { id ->
                    navController.navigate("collection/$id")
                },
                onQuickCapture = { id ->
                    navController.navigate("camera/$id")
                },
                onQuickPlay = { id ->
                    navController.navigate("player/$id")
                },
                onOpenSupport = {
                    viewModel.resetSupportState()
                    navController.navigate(ROUTE_SUPPORT)
                }
            )
        }

        composable(ROUTE_SUPPORT) {
            SupportScreen(
                supportState = supportState,
                onNavigateBack = {
                    viewModel.resetSupportState()
                    navController.popBackStack()
                },
                onSubmitSupport = viewModel::sendSupportMessage,
                onResetSupport = viewModel::resetSupportState
            )
        }

        composable(
            route = ROUTE_DETAIL,
            arguments = listOf(navArgument("collectionId") { type = NavType.LongType })
        ) { backStackEntry ->
            val collectionId = backStackEntry.arguments?.getLong("collectionId") ?: return@composable
            val collection by viewModel.observeCollection(collectionId)
                .collectAsStateWithLifecycle(initialValue = null)
            val photos by viewModel.observePhotos(collectionId)
                .collectAsStateWithLifecycle(initialValue = emptyList())

            CollectionDetailScreen(
                collection = collection,
                photos = photos,
                isBusy = isBusy,
                alignmentProgress = alignmentProgress,
                statusMessage = statusMessage,
                onClearStatusMessage = viewModel::clearStatusMessage,
                previewFolderProvider = viewModel::previewFolderPath,
                onNavigateBack = { navController.popBackStack() },
                onOpenCamera = { navController.navigate("camera/$collectionId") },
                onOpenPlayer = { navController.navigate("player/$collectionId") },
                onUpdateCollection = viewModel::updateCollection,
                onDeleteCollection = { deleteFiles ->
                    viewModel.deleteCollection(collectionId, deleteFiles) {
                        navController.popBackStack(ROUTE_HOME, inclusive = false)
                    }
                },
                onImportPhotos = { uris, prepend, autoAlign ->
                    viewModel.importOrderedPhotos(collectionId, uris, prepend, autoAlign)
                },
                onAutoAlignAll = { viewModel.openAiSubjectAsker(collectionId) },
                onAutoAlignPhoto = { photo -> viewModel.autoAlignSinglePhoto(collectionId, photo) },
                onUpdatePhotoAlignment = viewModel::updatePhotoAlignment,
                onMovePhoto = { from, to ->
                    viewModel.movePhoto(collectionId, from, to)
                },
                onUpdatePhotoDate = viewModel::updatePhotoDate,
                onDeletePhoto = { photo ->
                    viewModel.deletePhoto(photo, deleteLocalFile = true)
                }
            )
        }

        composable(
            route = ROUTE_CAMERA,
            arguments = listOf(navArgument("collectionId") { type = NavType.LongType })
        ) { backStackEntry ->
            val collectionId = backStackEntry.arguments?.getLong("collectionId") ?: return@composable
            val collection by viewModel.observeCollection(collectionId)
                .collectAsStateWithLifecycle(initialValue = null)
            val photos by viewModel.observePhotos(collectionId)
                .collectAsStateWithLifecycle(initialValue = emptyList())

            CameraCaptureScreen(
                collection = collection,
                previousPhotoUri = photos.lastOrNull()?.contentUri,
                nextFrameNumber = photos.size + 1,
                isSaving = isBusy,
                onNavigateBack = { navController.popBackStack() },
                onSaveCapturedFile = { file ->
                    viewModel.saveCapturedPhoto(collectionId, file) {
                        navController.popBackStack()
                    }
                }
            )
        }

        composable(
            route = ROUTE_PLAYER,
            arguments = listOf(navArgument("collectionId") { type = NavType.LongType })
        ) { backStackEntry ->
            val collectionId = backStackEntry.arguments?.getLong("collectionId") ?: return@composable
            val collection by viewModel.observeCollection(collectionId)
                .collectAsStateWithLifecycle(initialValue = null)
            val photos by viewModel.observePhotos(collectionId)
                .collectAsStateWithLifecycle(initialValue = emptyList())

            TimelapsePlayerScreen(
                collection = collection,
                photos = photos,
                exportState = exportState,
                onNavigateBack = {
                    viewModel.cancelExport()
                    navController.popBackStack()
                },
                onAutoAlignAll = { viewModel.openAiSubjectAsker(collectionId) },
                onStartExport = { fps, resolution, burnStamp, applyAlignment ->
                    collection?.let { active ->
                        viewModel.startMp4Export(active, photos, fps, resolution, burnStamp, applyAlignment)
                    }
                },
                onCancelExport = viewModel::cancelExport,
                onResetExport = viewModel::resetExportState
            )
        }
    }

    AiSubjectAskerSheet(
        state = subjectAskerState,
        onDismiss = viewModel::dismissAiSubjectAsker,
        onConfirmSubject = viewModel::alignCollectionBySubject,
        onRetrySuggest = viewModel::openAiSubjectAsker,
        onFallbackOffline = viewModel::runOfflinePixelAlign
    )
}
