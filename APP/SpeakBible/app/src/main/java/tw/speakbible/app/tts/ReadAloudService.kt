package tw.speakbible.app.tts

import android.app.Notification
import android.app.NotificationChannel
import android.app.NotificationManager
import android.app.PendingIntent
import android.app.Service
import android.content.Context
import android.content.Intent
import android.content.pm.ServiceInfo
import android.os.Build
import android.os.IBinder
import android.os.PowerManager
import androidx.core.app.NotificationCompat
import androidx.core.app.ServiceCompat
import androidx.core.content.ContextCompat
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.cancel
import kotlinx.coroutines.launch
import tw.speakbible.app.MainActivity
import tw.speakbible.app.R
import tw.speakbible.app.SpeakBibleApp
import tw.speakbible.core.Books

/**
 * 朗讀時的前景服務：關掉螢幕或切到別的 App 也能繼續唸，
 * 通知上顯示目前讀到哪一節，可以暫停、繼續、停止。
 */
class ReadAloudService : Service() {
    private val scope = CoroutineScope(SupervisorJob() + Dispatchers.Main.immediate)
    private var wakeLock: PowerManager.WakeLock? = null

    override fun onBind(intent: Intent?): IBinder? = null

    override fun onCreate() {
        super.onCreate()
        val nm = getSystemService(NotificationManager::class.java)
        if (nm.getNotificationChannel(CHANNEL) == null) {
            nm.createNotificationChannel(
                NotificationChannel(CHANNEL, "朗讀經文", NotificationManager.IMPORTANCE_LOW).apply {
                    description = "朗讀時顯示目前讀到的經節"
                    setShowBadge(false)
                },
            )
        }
        startInForeground(build("準備朗讀…", paused = false))
        wakeLock = (getSystemService(Context.POWER_SERVICE) as PowerManager)
            .newWakeLock(PowerManager.PARTIAL_WAKE_LOCK, "SpeakBible:read").apply {
                setReferenceCounted(false)
                acquire(3 * 60 * 60 * 1000L)
            }
        val controller = (application as SpeakBibleApp).readAloud
        scope.launch {
            controller.state.collect { st ->
                when (st) {
                    is ReadState.Active -> {
                        val book = Books.all[st.ref.book].name
                        val text = "$book ${st.ref.chapter}:${st.ref.verse}"
                        nm.notify(ID, build(if (st.paused) "已暫停 · $text" else "正在朗讀 · $text", st.paused))
                    }
                    else -> stopSelf()
                }
            }
        }
    }

    override fun onStartCommand(intent: Intent?, flags: Int, startId: Int): Int {
        val controller = (application as SpeakBibleApp).readAloud
        when (intent?.action) {
            ACTION_STOP -> controller.stop()
            ACTION_TOGGLE -> {
                val st = controller.state.value
                if (st is ReadState.Active) { if (st.paused) controller.resume() else controller.pause() }
            }
        }
        return START_NOT_STICKY
    }

    private fun startInForeground(n: Notification) {
        ServiceCompat.startForeground(
            this, ID, n,
            if (Build.VERSION.SDK_INT >= 29) ServiceInfo.FOREGROUND_SERVICE_TYPE_MEDIA_PLAYBACK else 0,
        )
    }

    private fun build(text: String, paused: Boolean): Notification {
        val open = PendingIntent.getActivity(
            this, 0, Intent(this, MainActivity::class.java).addFlags(Intent.FLAG_ACTIVITY_SINGLE_TOP),
            PendingIntent.FLAG_IMMUTABLE or PendingIntent.FLAG_UPDATE_CURRENT,
        )
        fun action(a: String, code: Int) = PendingIntent.getService(
            this, code, Intent(this, ReadAloudService::class.java).setAction(a),
            PendingIntent.FLAG_IMMUTABLE or PendingIntent.FLAG_UPDATE_CURRENT,
        )
        return NotificationCompat.Builder(this, CHANNEL)
            .setSmallIcon(R.drawable.ic_notify)
            .setContentTitle("大聲說聖經")
            .setContentText(text)
            .setContentIntent(open)
            .setOngoing(!paused)
            .setOnlyAlertOnce(true)
            .setSilent(true)
            .setVisibility(NotificationCompat.VISIBILITY_PUBLIC)
            .addAction(0, if (paused) "繼續" else "暫停", action(ACTION_TOGGLE, 1))
            .addAction(0, "停止", action(ACTION_STOP, 2))
            .build()
    }

    override fun onDestroy() {
        scope.cancel()
        wakeLock?.let { if (it.isHeld) it.release() }
        super.onDestroy()
    }

    companion object {
        private const val CHANNEL = "read_aloud"
        private const val ID = 7
        private const val ACTION_STOP = "tw.speakbible.app.STOP"
        private const val ACTION_TOGGLE = "tw.speakbible.app.TOGGLE"

        fun start(context: Context) {
            runCatching { ContextCompat.startForegroundService(context, Intent(context, ReadAloudService::class.java)) }
        }

        fun stop(context: Context) { context.stopService(Intent(context, ReadAloudService::class.java)) }
    }
}
