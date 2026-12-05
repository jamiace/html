package tw.speakbible.core

import java.io.BufferedReader

/**
 * 搜尋與語音比對用的文字正規化。只產生索引與查詢用的字串，從不改動顯示經文。
 * 規則：繁→簡（單字表）、全形→半形數字、英文小寫、去掉標點與空白。
 */
class TextNorm(private val t2s: Map<Char, Char>, private val pinyin: Map<Char, List<String>>) {

    fun normChar(c: Char): Char? {
        val ch = when (c) {
            in '０'..'９' -> '0' + (c - '０')
            in 'Ａ'..'Ｚ' -> 'a' + (c - 'Ａ')
            in 'ａ'..'ｚ' -> 'a' + (c - 'ａ')
            else -> c
        }
        return when {
            isHan(ch) -> t2s[ch] ?: ch
            ch in '0'..'9' -> ch
            ch in 'a'..'z' -> ch
            ch in 'A'..'Z' -> ch.lowercaseChar()
            else -> null
        }
    }

    /** 正規化字串；offsets[i] = 結果第 i 字在原字串中的位置。 */
    fun normalize(s: String): Normalized {
        val sb = StringBuilder(s.length)
        val off = IntArray(s.length)
        var n = 0
        for (i in s.indices) {
            val c = normChar(s[i]) ?: continue
            sb.append(c)
            off[n++] = i
        }
        return Normalized(sb.toString(), off.copyOf(n))
    }

    fun norm(s: String): String = normalize(s).text

    /** 單字的可能讀音（無聲調）；查不到回傳空集合。 */
    fun readings(c: Char): List<String> = pinyin[c] ?: pinyin[t2s[c] ?: c] ?: emptyList()

    class Normalized(val text: String, val offsets: IntArray)

    companion object {
        fun isHan(c: Char) = c in '一'..'鿿' || c in '㐀'..'䶿' || c in '豈'..'﫿'

        fun load(t2sTsv: BufferedReader, pinyinTsv: BufferedReader): TextNorm {
            val t2s = HashMap<Char, Char>(8000)
            t2sTsv.forEachLine { l ->
                if (l.length >= 3 && l[1] == '\t') t2s[l[0]] = l[2]
            }
            val py = HashMap<Char, List<String>>(24000)
            pinyinTsv.forEachLine { l ->
                if (l.length >= 3 && l[1] == '\t') py[l[0]] = l.substring(2).split(',')
            }
            return TextNorm(t2s, py)
        }
    }
}
