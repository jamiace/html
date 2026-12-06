package tw.speakbible.app

import android.app.Application
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.Dispatchers
import tw.speakbible.app.data.BibleRepository
import tw.speakbible.app.data.SettingsStore
import tw.speakbible.app.tts.ReadAloudController
import tw.speakbible.app.voice.VoiceFinder

class SpeakBibleApp : Application() {
    val appScope = CoroutineScope(SupervisorJob() + Dispatchers.Main.immediate)
    lateinit var repo: BibleRepository
        private set
    lateinit var settings: SettingsStore
        private set
    /** 語音尋經與朗讀都跟著 App 走（不跟著畫面），旋轉或回到前景時狀態不會不見。 */
    val voice by lazy { VoiceFinder(this, appScope) }
    val readAloud by lazy { ReadAloudController(this, appScope) }
    val donations by lazy { tw.speakbible.app.billing.Donations(this) }

    override fun onCreate() {
        super.onCreate()
        settings = SettingsStore(this)
        repo = BibleRepository(this, appScope)
    }
}
