package com.ninecsdev.wallpaperchanger.ui.navigation

import androidx.compose.animation.EnterTransition
import androidx.compose.animation.ExitTransition
import androidx.compose.animation.SharedTransitionLayout
import androidx.compose.animation.core.tween
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.slideInHorizontally
import androidx.compose.animation.slideOutHorizontally
import androidx.compose.foundation.gestures.awaitEachGesture
import androidx.compose.foundation.gestures.awaitFirstDown
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.foundation.background
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.ninecsdev.wallpaperchanger.ui.setup.SetupRoute
import com.ninecsdev.wallpaperchanger.ui.setup.SetupViewModel
import com.ninecsdev.wallpaperchanger.ui.theme.NothingBlack
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.input.pointer.PointerEventPass
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.unit.dp
import androidx.hilt.lifecycle.viewmodel.compose.hiltViewModel
import androidx.navigation.NavHostController
import androidx.navigation.NavType
import androidx.navigation.compose.NavHost
import androidx.navigation.compose.composable
import androidx.navigation.navArgument
import com.ninecsdev.wallpaperchanger.model.EditParams
import com.ninecsdev.wallpaperchanger.ui.ServiceCommand
import com.ninecsdev.wallpaperchanger.ui.collectionimages.CollectionImageRoute
import com.ninecsdev.wallpaperchanger.ui.collectionlist.CollectionListRoute
import com.ninecsdev.wallpaperchanger.ui.collectionlist.CollectionListViewModel
import com.ninecsdev.wallpaperchanger.ui.main.MainRoute
import com.ninecsdev.wallpaperchanger.ui.main.MainViewModel
import com.ninecsdev.wallpaperchanger.ui.backup.BackupRoute
import com.ninecsdev.wallpaperchanger.ui.clockshade.ClockShadeRoute
import com.ninecsdev.wallpaperchanger.ui.settings.SettingsRoute
import com.ninecsdev.wallpaperchanger.ui.tilepicker.TilePickerActivity
import com.ninecsdev.wallpaperchanger.ui.wallpaperedit.WallpaperEditRoute
import kotlin.math.abs

@Composable
fun AppNavigation(
    navController: NavHostController,
    onStartClick: () -> Unit,
    onStopService: () -> Unit,
    onLaunchFolderPicker: () -> Unit,
    onLaunchPhotosPicker: () -> Unit,
    onLaunchDefaultWallpaperPicker: () -> Unit,
    modifier: Modifier = Modifier,
    mainViewModel: MainViewModel = hiltViewModel(),
    collectionListViewModel: CollectionListViewModel = hiltViewModel(),
    setupViewModel: SetupViewModel = hiltViewModel()
) {
    val popBack: () -> Unit = {
        if (navController.previousBackStackEntry != null) {
            navController.popBackStack()
        }
    }
    // A second swipe or tap while the screen is still sliding in must not stack another copy.
    // Checked here rather than with launchSingleTop, which swaps the entry and cuts the slide short
    val openCollections: () -> Unit = {
        if (navController.currentDestination?.route != Route.COLLECTIONS) {
            navController.navigate(Route.COLLECTIONS)
        }
    }
    val leaveSetup: () -> Unit = {
        navController.navigate(Route.MAIN) {
            popUpTo(Route.SETUP) { inclusive = true }
        }
    }

    // Collected out here rather than inside the destination: the collection that asks for a start
    // may finish saving after the user has already navigated on, and the request is still theirs
    LaunchedEffect(Unit) {
        collectionListViewModel.serviceCommands.collect { command ->
            when (command) {
                ServiceCommand.Start -> onStartClick()
                ServiceCommand.Stop -> onStopService()
            }
        }
    }

    // Creating the setup's collection returns to Main, where an Atmosphere choice is carried out
    LaunchedEffect(Unit) {
        collectionListViewModel.setupCollectionCreated.collect {
            navController.popBackStack(Route.MAIN, inclusive = false)
            mainViewModel.onSetupCollectionCreated()
        }
    }

    // Black until the gate is read, so Main never flashes before the setup
    val showsSetup by setupViewModel.showsSetup.collectAsStateWithLifecycle()
    val startsWithSetup = showsSetup ?: run {
        Box(modifier = modifier.background(NothingBlack))
        return
    }

    val visibleEntries by navController.visibleEntries.collectAsStateWithLifecycle()
    val collectionScreenShown = visibleEntries.any { it.destination.route == Route.COLLECTION_IMAGES }

    SharedTransitionLayout(modifier = modifier.background(NothingBlack)) {
        NavHost(
            navController = navController,
            startDestination = if (startsWithSetup) Route.SETUP else Route.MAIN,
            enterTransition = { NavigationTransitions.enterDefault },
            exitTransition = { NavigationTransitions.exitToward(targetState.destination.route) },
            popEnterTransition = { NavigationTransitions.enterDefault },
            popExitTransition = { NavigationTransitions.exitDefault },
            predictivePopEnterTransition = { NavigationTransitions.predictivePopEnter(initialState.destination.route, targetState.destination.route) },
            predictivePopExitTransition = { NavigationTransitions.predictivePopExit(initialState.destination.route, targetState.destination.route) },
            modifier = untouchableDuringTransform()
        ) {
            composable(route = Route.SETUP) {
                SetupRoute(
                    viewModel = setupViewModel,
                    onLeave = leaveSetup,
                    onAddWallpapers = {
                        leaveSetup()
                        collectionListViewModel.requestCreateOnArrival(fromSetup = true)
                        openCollections()
                    },
                    onRestoreBackup = { navController.navigate(Route.BACKUP) }
                )
            }

            composable(
                route = Route.MAIN,
                enterTransition = { NavigationTransitions.enterMain_Collections },
                exitTransition = { NavigationTransitions.exitMain_Collections },
                popEnterTransition = { NavigationTransitions.popEnterMain_Collections },
                popExitTransition = { NavigationTransitions.popExitMain_Collections }
            ) {
                Box(
                    modifier = Modifier
                        .fillMaxSize()
                        .navSwipe(direction = -1f, beforeChildren = false) {
                            openCollections()
                        }
                ) {
                    MainRoute(
                        viewModel = mainViewModel,
                        onOpenCollections = { openCollections() },
                        onCreateCollection = { target ->
                            collectionListViewModel.requestCreateOnArrival(assignTo = target)
                            openCollections()
                        },
                        onOpenSettings = { navController.navigate(Route.SETTINGS) },
                        onStartService = onStartClick,
                        onStopService = onStopService,
                        onLaunchDefaultWallpaperPicker = onLaunchDefaultWallpaperPicker,
                        onEditWallpaper = { id -> navController.navigate(Route.wallpaperEdit(id)) }
                    )
                }
            }

            composable(
                route = Route.COLLECTIONS,
                enterTransition = { NavigationTransitions.enterMain_Collections },
                exitTransition = { NavigationTransitions.exitCollections(targetState.destination.route) },
                popEnterTransition = { NavigationTransitions.popEnterCollections(initialState.destination.route) },
                popExitTransition = { NavigationTransitions.popExitMain_Collections }
            ) {
                Box(
                    modifier = Modifier
                        .fillMaxSize()
                        .navSwipe(direction = 1f, beforeChildren = true, onSwipe = popBack)
                ) {
                    CollectionListRoute(
                        viewModel = collectionListViewModel,
                        onBack = popBack,
                        onViewImages = { id ->
                            if (navController.currentDestination?.route == Route.COLLECTIONS) {
                                navController.navigate(Route.collectionImages(id))
                            }
                        },
                        onLaunchFolderPicker = onLaunchFolderPicker,
                        onLaunchPhotosPicker = onLaunchPhotosPicker,
                        onRestoreBackup = { navController.navigate(Route.BACKUP) },
                        tileModifier = { id -> collectionTileModifier(id, this@composable, collectionScreenShown) },
                        addButtonModifier = addButtonAboveTransform()
                    )
                }
            }

            composable(
                route = Route.COLLECTION_IMAGES,
                arguments = listOf(
                    navArgument("collectionId") { type = NavType.LongType }
                ),
                enterTransition = { NavigationTransitions.enterCollectionImages(initialState.destination.route) },
                popExitTransition = { NavigationTransitions.popExitCollectionImages(targetState.destination.route) }
            ) { entry ->
                val collectionId = entry.arguments?.getLong("collectionId") ?: 0L
                Box(modifier = collectionScreenModifier(collectionId, this)) {
                    CollectionImageRoute(
                        onBack = popBack,
                        onEditWallpaper = { wallpaper, entryFraming ->
                            navController.navigate(Route.wallpaperEdit(wallpaper.id, entryFraming))
                        },
                        addButtonModifier = addButtonHiddenDuringTransform()
                    )
                }
            }

            composable(
                route = Route.WALLPAPER_EDIT,
                arguments = listOf(
                    navArgument("wallpaperId") { type = NavType.LongType },
                    // A zoom of 0 is no entry framing: every real zoom is at least 1
                    navArgument("entryZoom") { type = NavType.FloatType; defaultValue = 0f },
                    navArgument("entryOffsetX") { type = NavType.FloatType; defaultValue = 0f },
                    navArgument("entryOffsetY") { type = NavType.FloatType; defaultValue = 0f }
                )
            ) {
                WallpaperEditRoute(onBack = popBack)
            }

            composable(
                route = Route.SETTINGS
            ) {
                val context = LocalContext.current
                SettingsRoute(
                    onBack = popBack,
                    onOpenBackup = { navController.navigate(Route.BACKUP) },
                    onPlaceClockShade = { navController.navigate(Route.CLOCK_SHADE) },
                    onPickTileCollection = { context.startActivity(TilePickerActivity.intent(context, switchNow = false)) },
                    // The pick is made on Main, where the card then shows both collections
                    onSplitCollections = {
                        mainViewModel.openSplitPicker()
                        navController.popBackStack(Route.MAIN, inclusive = false)
                    }
                )
            }

            composable(route = Route.CLOCK_SHADE) {
                ClockShadeRoute(onBack = popBack)
            }

            composable(
                route = Route.BACKUP
            ) {
                BackupRoute(
                    onBack = popBack,
                    // A restore begun from the setup ends it, so it lands on Main without showing the setup again
                    onCollectionsRestored = {
                        if (navController.previousBackStackEntry?.destination?.route == Route.SETUP) {
                            setupViewModel.markSeen()
                            leaveSetup()
                        } else {
                            popBack()
                        }
                    },
                    onStartService = onStartClick
                )
            }
        }
    }
}

/** How far past touch slop a swipe travels before it navigates. */
private val SwipeTravel = 24.dp

/** Navigates as soon as a drag towards [direction] (-1 left, +1 right) has traveled enough.
 *
 * [beforeChildren] claims a mostly-horizontal drag ahead of the content.
 */
private fun Modifier.navSwipe(
    direction: Float,
    beforeChildren: Boolean,
    onSwipe: () -> Unit
): Modifier = pointerInput(Unit) {
    val pass = if (beforeChildren) PointerEventPass.Initial else PointerEventPass.Main
    val slop = viewConfiguration.touchSlop
    val travel = slop + SwipeTravel.toPx()
    awaitEachGesture {
        val down = awaitFirstDown(requireUnconsumed = false, pass = pass)
        var claimed = false
        while (true) {
            val change = awaitPointerEvent(pass).changes.firstOrNull { it.id == down.id } ?: break
            if (!change.pressed || (!beforeChildren && change.isConsumed)) break
            val drag = change.position - down.position
            if (!claimed) {
                if (drag.getDistance() < slop) continue
                if (abs(drag.x) <= abs(drag.y) || drag.x * direction < 0f) break
                claimed = true
            }
            change.consume()
            if (drag.x * direction >= travel) {
                onSwipe()
                break
            }
        }
    }
}

private object NavigationTransitions {
    private const val ANIM_DURATION = 750 // TODO: decide if reduce to 750 or not
    private const val FADE_DURATION = 500

    val enterMain_Collections = slideInHorizontally(
        initialOffsetX = { it },
        animationSpec = tween(ANIM_DURATION)
    )

    val exitMain_Collections = ExitTransition.None
    val popEnterMain_Collections = EnterTransition.None

    val popExitMain_Collections = slideOutHorizontally(
        targetOffsetX = { it },
        animationSpec = tween(ANIM_DURATION)
    )

    val enterDefault = fadeIn(
        animationSpec = tween(FADE_DURATION)
    )
    val exitDefault = fadeOut(
        animationSpec = tween(FADE_DURATION)
    )

    private val slideRoutes = setOf(Route.MAIN, Route.COLLECTIONS)

    fun exitToward(targetRoute: String?): ExitTransition =
        if (targetRoute in slideRoutes) exitMain_Collections else exitDefault

    // Between Collections and a collection the container transform does the moving
    fun exitCollections(targetRoute: String?): ExitTransition =
        if (targetRoute == Route.COLLECTION_IMAGES) dimUnderCollection else exitMain_Collections

    fun popEnterCollections(initialRoute: String?): EnterTransition =
        if (initialRoute == Route.COLLECTION_IMAGES) undimFromCollection else popEnterMain_Collections

    fun enterCollectionImages(initialRoute: String?): EnterTransition? =
        if (initialRoute == Route.COLLECTIONS) EnterTransition.None else null

    fun popExitCollectionImages(targetRoute: String?): ExitTransition? =
        if (targetRoute == Route.COLLECTIONS) ExitTransition.None else null

    fun predictivePopEnter(initialRoute: String?, targetRoute: String?): EnterTransition = when (targetRoute) {
        Route.COLLECTIONS -> popEnterCollections(initialRoute)
        in slideRoutes -> popEnterMain_Collections
        else -> enterDefault
    }

    fun predictivePopExit(initialRoute: String?, targetRoute: String?): ExitTransition = when (initialRoute) {
        Route.COLLECTION_IMAGES if targetRoute == Route.COLLECTIONS -> ExitTransition.None
        in slideRoutes -> popExitMain_Collections
        else -> exitDefault
    }
}

object Route {
    const val SETUP = "setup"
    const val MAIN = "main"
    const val COLLECTIONS = "collections"
    const val COLLECTION_IMAGES = "collection_images/{collectionId}"
    const val WALLPAPER_EDIT = "wallpaper_edit/{wallpaperId}?entryZoom={entryZoom}&entryOffsetX={entryOffsetX}&entryOffsetY={entryOffsetY}"
    const val SETTINGS = "settings"
    const val BACKUP = "backup"
    const val CLOCK_SHADE = "clock_shade"

    /** Builds the route for a specific collection's image screen. */
    fun collectionImages(collectionId: Long) = "collection_images/$collectionId"

    /** Builds the route for editing a specific wallpaper; [entryFraming] is where an unedited one opens. */
    fun wallpaperEdit(wallpaperId: Long, entryFraming: EditParams? = null) =
        if (entryFraming == null) "wallpaper_edit/$wallpaperId"
        else "wallpaper_edit/$wallpaperId?entryZoom=${entryFraming.zoom}" +
            "&entryOffsetX=${entryFraming.offsetX}&entryOffsetY=${entryFraming.offsetY}"
}
