package com.vortessence.mahjong

import androidx.compose.animation.AnimatedContent
import androidx.compose.animation.EnterTransition
import androidx.compose.animation.ExitTransition
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.scaleIn
import androidx.compose.animation.scaleOut
import androidx.compose.animation.togetherWith
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.displayCutout
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.windowInsetsPadding
import androidx.compose.material3.MaterialTheme
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.remember
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.vortessence.mahjong.data.model.TileSet
import com.vortessence.mahjong.data.model.WideBoards
import com.vortessence.mahjong.data.repository.ConstellationRepository
import com.vortessence.mahjong.engine.TodaysPuzzle
import com.vortessence.mahjong.engine.TutorialScript
import com.vortessence.mahjong.tips.Tips
import com.vortessence.mahjong.ui.components.ImperialImages
import com.vortessence.mahjong.ui.components.PerfSwitches
import com.vortessence.mahjong.ui.components.PerformanceNotice
import com.vortessence.mahjong.ui.components.PredictiveBackHandling
import com.vortessence.mahjong.ui.components.PredictiveBackState
import com.vortessence.mahjong.ui.components.isWideBoard
import com.vortessence.mahjong.ui.components.predictiveBack
import com.vortessence.mahjong.ui.screens.ConstellationSelectScreen
import com.vortessence.mahjong.ui.screens.GameScreen
import com.vortessence.mahjong.ui.screens.ImperialProgress
import com.vortessence.mahjong.ui.screens.LevelSelectScreen
import com.vortessence.mahjong.ui.screens.MainMenuScreen
import com.vortessence.mahjong.ui.screens.SettingsScreen
import com.vortessence.mahjong.ui.screens.TodaysPuzzleScreen
import com.vortessence.mahjong.ui.theme.MahjongTheme
import com.vortessence.mahjong.ui.viewmodel.MahjongViewModel
import com.vortessence.mahjong.ui.viewmodel.Screen
import com.vortessence.mahjong.update.AppUpdates
import java.time.LocalDate
import java.time.format.TextStyle
import java.util.Locale
import kotlinx.coroutines.flow.MutableStateFlow
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.platform.LocalConfiguration
import androidx.compose.ui.unit.dp
import com.vortessence.mahjong.ui.components.SettingsPreviews
import com.vortessence.mahjong.ui.components.TileKits
import com.vortessence.mahjong.ui.components.TileRenderer

@Composable
fun MahjongApp(viewModel: MahjongViewModel, updates: AppUpdates, tips: Tips? = null) {
    val currentScreen by viewModel.currentScreen.collectAsStateWithLifecycle()
    val gameState by viewModel.gameState.collectAsStateWithLifecycle()
    val finishing by viewModel.finishing.collectAsStateWithLifecycle()
    val levelIndex by viewModel.currentLevelIndex.collectAsStateWithLifecycle()
    val settings by viewModel.settings.collectAsStateWithLifecycle()
    val progress by viewModel.progress.collectAsStateWithLifecycle()
    // Load Imperial's images early so its tiles are ready to draw
    LaunchedEffect(settings.tileSet) {
        if (settings.tileSet == TileSet.IMPERIAL && ImperialImages.available) ImperialImages.loadSoon()
    }
    val density = LocalDensity.current
    val configuration = LocalConfiguration.current
    // The set's tile images, made while the menu shows, so the first board needn't wait for them
    LaunchedEffect(settings.tileSet) {
        with(density) {
            TileRenderer.TileAtlas.warm(TileKits.of(settings.tileSet), minOf(configuration.screenWidthDp, configuration.screenHeightDp).dp.roundToPx())
        }
    }
    // Settings' tile samples and swatches, made ahead shortly after launch
    LaunchedEffect(Unit) {
        with(density) {
            val width = maxOf(configuration.screenWidthDp, configuration.screenHeightDp).dp.roundToPx()
            SettingsPreviews.make(width, SettingsPreviews.HEIGHT.roundToPx())
        }
    }
    val continueInfo by viewModel.continueInfo.collectAsStateWithLifecycle()
    val tutorialStep by viewModel.tutorialStep.collectAsStateWithLifecycle()
    val winMessage by viewModel.winMessage.collectAsStateWithLifecycle()
    val firstRibbon by viewModel.firstRibbon.collectAsStateWithLifecycle()
    val quickGame by viewModel.quickGame.collectAsStateWithLifecycle()
    val update by updates.notice.collectAsStateWithLifecycle()
    val tipOffers by (tips?.offers ?: remember { MutableStateFlow(emptyList()) }).collectAsStateWithLifecycle()
    val tipThanked by (tips?.thanked ?: remember { MutableStateFlow(false) }).collectAsStateWithLifecycle()
    val gameOrigin by viewModel.gameOrigin.collectAsStateWithLifecycle()
    val puzzleDay by viewModel.puzzleDay.collectAsStateWithLifecycle()
    val puzzleStarted by viewModel.todaysPuzzleStarted.collectAsStateWithLifecycle()
    val perfQuestion by viewModel.perfQuestion.collectAsStateWithLifecycle()
    val boardFresh by viewModel.boardFresh.collectAsStateWithLifecycle()
    val deal by viewModel.deal.collectAsStateWithLifecycle()
    val dealDrop by viewModel.dealDrop.collectAsStateWithLifecycle()
    val today by viewModel.today.collectAsStateWithLifecycle()

    val back = remember { PredictiveBackState() }
    val toMenu = { viewModel.navigateTo(Screen.MainMenu) }
    // From a game, back to where it was started; from anything else, the title
    val backTarget = if (currentScreen is Screen.Game) gameOrigin else Screen.MainMenu
    val stepBack = {
        viewModel.navigateTo(if (viewModel.currentScreen.value is Screen.Game) viewModel.gameOrigin.value else Screen.MainMenu)
    }
    PredictiveBackHandling(enabled = currentScreen !is Screen.MainMenu, state = back, onBack = stepBack)
    LaunchedEffect(currentScreen) { back.reset() }

    val mainMenu = @Composable {
        MainMenuScreen(
            continueInfo = continueInfo,
            onContinue = { viewModel.continueGame() },
            todaysPuzzle = remember(today) { todaysPuzzleLine(today) },
            todaysPuzzleSolved = today in progress.puzzleDaysSolved,
            onTodaysPuzzle = { viewModel.navigateTo(Screen.TodaysPuzzle) },
            onQuickGame = { viewModel.startQuickGame(it) },
            onPlayLevels = { viewModel.navigateTo(Screen.LevelSelect) },
            onChooseConstellation = { viewModel.navigateTo(Screen.ConstellationSelect) },
            onSettings = { viewModel.navigateTo(Screen.Settings) },
            onMenuClick = { viewModel.audioManager.playMenuClick() },
            update = update,
            onUpdate = {
                viewModel.audioManager.playMenuClick()
                updates.act()
            },
        )
    }

    // Also revealed behind a back swipe
    val screenContent: @Composable (Screen) -> Unit = { screen ->
        // All but the full-bleed title keep clear of the camera cutout
        val contentModifier = if (screen is Screen.MainMenu) {
            Modifier.fillMaxSize()
        } else {
            Modifier
                .fillMaxSize()
                .background(MaterialTheme.colorScheme.background)
                .windowInsetsPadding(WindowInsets.displayCutout)
        }
        Box(modifier = contentModifier) {
            when (screen) {
                is Screen.MainMenu -> mainMenu()

                is Screen.LevelSelect -> {
                    LevelSelectScreen(
                        progress = progress,
                        levels = viewModel.currentLevelConstellations,
                        onLevelSelected = { level -> viewModel.startLevel(level) },
                        onBack = toMenu,
                        fireIntensity = settings.fireIntensity,
                        fire = settings.animationsEnabled,
                    )
                }

                is Screen.ConstellationSelect -> {
                    ConstellationSelectScreen(
                        progress = progress,
                        onConstellationSelected = { constellation -> viewModel.startConstellation(constellation) },
                        onBack = toMenu,
                        fireIntensity = settings.fireIntensity,
                        fire = settings.animationsEnabled,
                    )
                }

                is Screen.TodaysPuzzle -> {
                    TodaysPuzzleScreen(
                        today = today,
                        progress = progress,
                        inProgress = puzzleStarted,
                        onPlay = { viewModel.startTodaysPuzzle() },
                        onBack = toMenu,
                        fireIntensity = settings.fireIntensity,
                        fire = settings.animationsEnabled,
                    )
                }

                is Screen.Game -> {
                    GameScreen(
                        gameState = gameState,
                        levelIndex = levelIndex,
                        settings = settings,
                        todaysPuzzle = puzzleDay != null,
                        tutorialStep = tutorialStep,
                        winMessage = winMessage,
                        firstRibbon = firstRibbon,
                        // Free in the tutorial (and its free play)
                        hints = if (tutorialStep != null || gameState?.let { TutorialScript.isTutorial(it) } == true) null else progress.hints,
                        deal = deal,
                        dealDrop = dealDrop,
                        onDealClack = { viewModel.playDealClack(it) },
                        onDealDone = { viewModel.dealDropped() },
                        quickGame = quickGame,
                        onAnotherQuickGame = { viewModel.anotherQuickGame() },
                        totalLevels = viewModel.currentLevelConstellations.size,
                        onBack = stepBack,
                        onTileClick = { tileId -> viewModel.onTileTapped(tileId) },
                        onTileMatch = { viewModel.playTileMatch() },
                        onHint = { viewModel.requestHint() },
                        onUndo = { viewModel.undo() },
                        onRestart = { viewModel.restartGame() },
                        onReshuffle = { viewModel.reshuffle() },
                        onReplay = { viewModel.replayDeal() },
                        onNextLevel = { viewModel.playNextLevel() },
                        // From Today's Puzzle: its Calendar
                        onMainMenu = { viewModel.navigateTo(if (puzzleDay != null) Screen.TodaysPuzzle else Screen.MainMenu) },
                        onTutorialContinue = { step -> viewModel.continueTutorial(step) },
                        onBoardZoom = { viewModel.onBoardZoom(it) },
                        onWinShown = { viewModel.playWin() },
                        finishing = finishing,
                        onFinish = { viewModel.finish() },
                        onSettingsChanged = { updated -> viewModel.updateSettings(updated) },
                    )
                }

                is Screen.Settings -> {
                    SettingsScreen(
                        settings = settings,
                        onSettingsChanged = { updated -> viewModel.updateSettings(updated) },
                        onBack = toMenu,
                        onSettingsPreview = { updated -> viewModel.previewSettings(updated) },
                        onSettingsCommit = { viewModel.commitSettings() },
                        onFireAudition = { viewModel.auditionFire(it) },
                        onGooglePlay = BuildConfig.FLAVOR == "play",
                        imperial = if (ImperialImages.available) {
                            val levels = ConstellationRepository.levelConstellations.map { it.id }
                            val cleared = if (BuildConfig.PERF_HOOKS && PerfSwitches.imperialEarned) levels.size else progress.journeyLevelsCleared(levels)
                            ImperialProgress(cleared, levels.size)
                        } else {
                            null
                        },
                        brocade = progress.brocadeProgress(TodaysPuzzle.today()).let {
                            if (BuildConfig.PERF_HOOKS && PerfSwitches.brocadeEarned) it.copy(earned = true) else it
                        },
                        tipsAvailable = tips?.available == true,
                        tipOffers = tipOffers,
                        tipThanked = tipThanked,
                        onTip = { tips?.tip(it) },
                        onTipOpened = { tips?.refresh() },
                        onTipClosed = { tips?.clearThanks() },
                    )
                }
            }
        }
    }

    MahjongTheme {
        val motion = MaterialTheme.motionScheme
        Box(Modifier.fillMaxSize().background(Color.Black)) {
            if (back.revealing) {
                Box(Modifier.fillMaxSize()) { screenContent(backTarget) }
            }

            AnimatedContent(
                targetState = currentScreen,
                transitionSpec = {
                    when {
                        back.committed -> EnterTransition.None togetherWith ExitTransition.None
                        // Material shared-axis depth motion
                        targetState is Screen.MainMenu || initialState is Screen.Game ->
                            (fadeIn(motion.defaultEffectsSpec()) + scaleIn(motion.defaultSpatialSpec(), initialScale = 1.06f)) togetherWith
                                (fadeOut(motion.fastEffectsSpec()) + scaleOut(motion.defaultSpatialSpec(), targetScale = 0.94f))
                        else ->
                            (fadeIn(motion.defaultEffectsSpec()) + scaleIn(motion.defaultSpatialSpec(), initialScale = 0.94f)) togetherWith
                                (fadeOut(motion.fastEffectsSpec()) + scaleOut(motion.defaultSpatialSpec(), targetScale = 1.06f))
                    }
                },
                modifier = Modifier.predictiveBack(back),
                label = "ScreenTransition",
            ) { screen -> screenContent(screen) }

            // Only between games: never over a touched board, the tutorial, Settings or the
            // wide-board question
            if (perfQuestion) {
                val game = gameState
                val between = when (currentScreen) {
                    is Screen.Settings -> false
                    is Screen.Game -> game != null && !game.isWon && game.moveHistory.isEmpty() && boardFresh && tutorialStep == null &&
                        !(settings.wideBoards == WideBoards.ASK && isWideBoard(game.tiles, game.constellation.onSide))
                    else -> true
                }
                if (between) {
                    PerformanceNotice(
                        onTurnOn = { viewModel.perfQuestionAnswered(turnOn = true) },
                        onNoThanks = { viewModel.perfQuestionAnswered(turnOn = false) },
                    )
                }
            }
        }
    }
}

// "Saturday · Expert"
private fun todaysPuzzleLine(today: Long): String {
    val weekday = LocalDate.ofEpochDay(today).dayOfWeek.getDisplayName(TextStyle.FULL, Locale.getDefault())
    return "$weekday · ${TodaysPuzzle.layoutOn(today).difficulty.displayName}"
}
