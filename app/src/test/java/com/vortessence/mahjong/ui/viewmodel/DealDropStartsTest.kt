package com.vortessence.mahjong.ui.viewmodel

import androidx.test.core.app.ApplicationProvider
import com.vortessence.mahjong.data.repository.ConstellationRepository
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.Shadows.shadowOf

/** Which starts drop the tiles in: fresh deals, not a game carried on, the tutorial or the perf scene. */
@RunWith(RobolectricTestRunner::class)
class DealDropStartsTest {
    private fun withViewModel(test: (MahjongViewModel, () -> Unit) -> Unit) {
        MahjongViewModel.dealContext = kotlin.coroutines.EmptyCoroutineContext
        val store = androidx.lifecycle.ViewModelStore()
        val looper = shadowOf(android.os.Looper.getMainLooper())
        try {
            val app = ApplicationProvider.getApplicationContext<android.app.Application>()
            val vm = androidx.lifecycle.ViewModelProvider(store, object : androidx.lifecycle.ViewModelProvider.Factory {
                @Suppress("UNCHECKED_CAST")
                override fun <T : androidx.lifecycle.ViewModel> create(modelClass: Class<T>): T = MahjongViewModel(app) as T
            })[MahjongViewModel::class.java]
            looper.idle()
            test(vm) { looper.idle() }
        } finally {
            store.clear()
            looper.idle()
            MahjongViewModel.dealContext = kotlinx.coroutines.Dispatchers.Default
        }
    }

    @Test
    fun aNewGameDropsInOnceAndContinuingDoesNot() = withViewModel { vm, idle ->
        vm.startLevel(2)
        idle()
        assertTrue(vm.dealDrop.value)
        vm.dealDropped()
        vm.navigateTo(Screen.MainMenu)
        vm.continueGame()
        idle()
        assertFalse(vm.dealDrop.value)
    }

    @Test
    fun restartAndReplayDropIn() = withViewModel { vm, idle ->
        vm.startLevel(2)
        idle()
        vm.dealDropped()
        vm.restartGame()
        idle()
        assertTrue(vm.dealDrop.value)
        vm.dealDropped()
        vm.replayDeal()
        idle()
        assertTrue(vm.dealDrop.value)
    }

    @Test
    fun quickGamesAndLayoutsDropIn() = withViewModel { vm, idle ->
        vm.startQuickGame(null)
        idle()
        assertTrue(vm.dealDrop.value)
        vm.dealDropped()
        vm.startConstellation(ConstellationRepository.getById("mini_turtle")!!)
        idle()
        assertTrue(vm.dealDrop.value)
    }

    @Test
    fun theTutorialAndPerfSceneOpenSettled() = withViewModel { vm, idle ->
        vm.startConstellation(ConstellationRepository.tutorialConstellation)
        idle()
        assertFalse(vm.dealDrop.value)
        vm.startPerfScene("Quad", fireplace = false, surface = null)
        idle()
        assertFalse(vm.dealDrop.value)
    }
}
