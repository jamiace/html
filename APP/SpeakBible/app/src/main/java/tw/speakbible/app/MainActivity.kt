package tw.speakbible.app

import android.graphics.Color as AColor
import android.os.Bundle
import android.view.WindowManager
import androidx.activity.ComponentActivity
import androidx.activity.SystemBarStyle
import androidx.activity.compose.BackHandler
import androidx.activity.compose.setContent
import androidx.activity.enableEdgeToEdge
import androidx.activity.viewModels
import androidx.compose.foundation.isSystemInDarkTheme
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.systemBarsPadding
import androidx.compose.foundation.background
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.core.splashscreen.SplashScreen.Companion.installSplashScreen
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import tw.speakbible.app.data.ThemeMode
import tw.speakbible.app.ui.AboutScreen
import tw.speakbible.app.ui.DarkPalette
import tw.speakbible.app.ui.Dock
import tw.speakbible.app.ui.IntroScreen
import tw.speakbible.app.ui.LaunchScreen
import tw.speakbible.app.ui.LightPalette
import tw.speakbible.app.ui.MainViewModel
import tw.speakbible.app.ui.MarksScreen
import tw.speakbible.app.ui.PickerScreen
import tw.speakbible.app.ui.ReaderScreen
import tw.speakbible.app.ui.ReadAloudSheet
import tw.speakbible.app.ui.VoicesScreen
import tw.speakbible.app.tts.ReadState
import tw.speakbible.app.voice.VoiceState
import tw.speakbible.app.ui.Screen
import tw.speakbible.app.ui.SearchScreen
import tw.speakbible.app.ui.SettingsSheet
import tw.speakbible.app.ui.Sheet
import tw.speakbible.app.ui.SpeakBibleTheme

class MainActivity : ComponentActivity() {
    private val vm: MainViewModel by viewModels()

    /** 離開前景就停止聆聽（朗讀則繼續在背景進行）。 */
    override fun onStop() {
        super.onStop()
        vm.stopVoice()
        vm.stopPreview()
    }

    override fun onCreate(savedInstanceState: Bundle?) {
        installSplashScreen()
        super.onCreate(savedInstanceState)
        setContent {
            val settings by vm.settings.collectAsStateWithLifecycle()
            val loaded by vm.repo.loaded.collectAsStateWithLifecycle()
            val s = settings
            val dark = when (s?.theme) {
                ThemeMode.DARK -> true
                ThemeMode.SYSTEM -> isSystemInDarkTheme()
                else -> false
            }
            val palette = if (dark) DarkPalette else LightPalette
            LaunchedEffect(dark) {
                val bar = if (dark) SystemBarStyle.dark(AColor.TRANSPARENT) else SystemBarStyle.light(AColor.TRANSPARENT, AColor.TRANSPARENT)
                enableEdgeToEdge(statusBarStyle = bar, navigationBarStyle = bar)
            }

            // 朗讀中或聆聽中，螢幕不要自己變暗鎖住（長輩跟著看經文時不用一直解鎖）
            val readNow by vm.readAloud.state.collectAsStateWithLifecycle()
            val voiceNow by vm.voice.state.collectAsStateWithLifecycle()
            val keepOn = (readNow as? ReadState.Active)?.paused == false ||
                voiceNow is VoiceState.Listening || voiceNow is VoiceState.Preparing
            LaunchedEffect(keepOn) {
                if (keepOn) window.addFlags(WindowManager.LayoutParams.FLAG_KEEP_SCREEN_ON)
                else window.clearFlags(WindowManager.LayoutParams.FLAG_KEEP_SCREEN_ON)
            }

            SpeakBibleTheme(palette) {
                val l = loaded
                when {
                    s == null || l == null || vm.chapter == null -> LaunchScreen()
                    !s.introSeen || vm.showTutorial -> IntroScreen(onStart = { vm.showTutorial = false; if (!s.introSeen) vm.introDone() })
                    else -> {
                        BackHandler(enabled = vm.screen != Screen.Reader || vm.sheet != Sheet.None) { vm.back() }
                        Box(Modifier.fillMaxSize().background(palette.bg).systemBarsPadding()) {
                            when (vm.screen) {
                                Screen.Reader -> {
                                    val rs by vm.readAloud.state.collectAsStateWithLifecycle()
                                    val ch = vm.chapter
                                    val reading = (rs as? ReadState.Active)?.ref?.takeIf { ch != null && it.book == ch.book && it.chapter == ch.chapter }
                                    ReaderScreen(vm, l.bible, s, readingVerse = reading?.verse) { Dock(vm, l.bible, s) }
                                }
                                Screen.Picker -> PickerScreen(vm, l.bible, l.parser, s.recent)
                                Screen.Search -> SearchScreen(vm, l.search)
                                Screen.About -> AboutScreen(vm)
                                Screen.Voices -> VoicesScreen(vm, s)
                                Screen.Marks -> MarksScreen(vm, l.bible)
                            }
                        }
                        if (vm.sheet == Sheet.Settings && vm.screen == Screen.Reader) SettingsSheet(vm, s)
                        if (vm.sheet == Sheet.ReadAloud && vm.screen == Screen.Reader) ReadAloudSheet(vm, l.bible, s)
                    }
                }
            }
        }
    }
}
