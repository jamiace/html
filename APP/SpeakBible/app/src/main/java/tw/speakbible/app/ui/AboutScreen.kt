package tw.speakbible.app.ui

import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Modifier
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import tw.speakbible.app.BuildConfig

@Composable
fun AboutScreen(vm: MainViewModel) {
    val c = LocalPalette.current
    Column(Modifier.fillMaxSize().background(c.bg)) {
        TopBar("關於、經文來源與授權", onBack = { vm.back() })
        Column(Modifier.verticalScroll(rememberScrollState()).padding(20.dp)) {
            H("大聲說聖經 ${BuildConfig.VERSION_NAME}")
            P("離線的繁體中文聖經。閱讀、搜尋、語音尋經與朗讀都在手機上處理，不需要網路，也不錄音或上傳。")
            H("經文")
            P("新標點和合本（繁體，上帝版），來源 eBible.org cmn-cu89t，來源頁標示為 Public Domain（公共領域）。經文逐字取自來源檔，不經 AI 生成或改寫。")
            H("語音辨識")
            P("sherpa-onnx（Apache-2.0）與 streaming Zipformer 中文模型（Apache-2.0），全部在手機上執行。")
            H("朗讀聲音")
            P("Kokoro-82M v1.1-zh（Apache-2.0），透過 sherpa-onnx 離線執行。聲音名稱為 App 內的稱呼。也可以使用手機已下載的離線中文聲音。")
            H("其他")
            P("讀音與斷詞：espeak-ng 音素資料（GPL-3.0）、cppjieba 字典（MIT），破音字由本 App 另外校正。")
            P("繁簡對照：OpenCC（Apache-2.0）。拼音字表：pypinyin（MIT）。介面：Jetpack Compose（Apache-2.0）。")
            P("本 App 僅供內部使用。")
        }
    }
}

@Composable
private fun H(t: String) {
    val c = LocalPalette.current
    Text(t, style = Type.ui(18, FontWeight.Bold, c.text), modifier = Modifier.padding(top = 14.dp, bottom = 4.dp))
}

@Composable
private fun P(t: String) {
    val c = LocalPalette.current
    Text(t, style = Type.ui(16, color = c.text))
}
