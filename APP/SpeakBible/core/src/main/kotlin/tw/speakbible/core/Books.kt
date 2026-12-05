package tw.speakbible.core

/** 一卷書的基本資料。章數由經文資料計算，不寫死。 */
data class BookInfo(
    val index: Int,          // 0..65，正典順序
    val id: String,          // USFM 代碼
    val name: String,        // 全名（台灣常用）
    val short: String,       // 縮寫
    val isNewTestament: Boolean,
    /** 語音或口語常見的其他說法（不含全名與縮寫）。 */
    val spokenAliases: List<String> = emptyList(),
)

object Books {
    private val raw = listOf(
        "GEN|創世記|創", "EXO|出埃及記|出", "LEV|利未記|利", "NUM|民數記|民", "DEU|申命記|申",
        "JOS|約書亞記|書", "JDG|士師記|士", "RUT|路得記|得", "1SA|撒母耳記上|撒上", "2SA|撒母耳記下|撒下",
        "1KI|列王紀上|王上", "2KI|列王紀下|王下", "1CH|歷代志上|代上", "2CH|歷代志下|代下", "EZR|以斯拉記|拉",
        "NEH|尼希米記|尼", "EST|以斯帖記|斯", "JOB|約伯記|伯", "PSA|詩篇|詩", "PRO|箴言|箴",
        "ECC|傳道書|傳", "SNG|雅歌|歌", "ISA|以賽亞書|賽", "JER|耶利米書|耶", "LAM|耶利米哀歌|哀",
        "EZK|以西結書|結", "DAN|但以理書|但", "HOS|何西阿書|何", "JOL|約珥書|珥", "AMO|阿摩司書|摩",
        "OBA|俄巴底亞書|俄", "JON|約拿書|拿", "MIC|彌迦書|彌", "NAM|那鴻書|鴻", "HAB|哈巴谷書|哈",
        "ZEP|西番雅書|番", "HAG|哈該書|該", "ZEC|撒迦利亞書|亞", "MAL|瑪拉基書|瑪",
        "MAT|馬太福音|太", "MRK|馬可福音|可", "LUK|路加福音|路", "JHN|約翰福音|約", "ACT|使徒行傳|徒",
        "ROM|羅馬書|羅", "1CO|哥林多前書|林前", "2CO|哥林多後書|林後", "GAL|加拉太書|加", "EPH|以弗所書|弗",
        "PHP|腓立比書|腓", "COL|歌羅西書|西", "1TH|帖撒羅尼迦前書|帖前", "2TH|帖撒羅尼迦後書|帖後",
        "1TI|提摩太前書|提前", "2TI|提摩太後書|提後", "TIT|提多書|多", "PHM|腓利門書|門", "HEB|希伯來書|來",
        "JAS|雅各書|雅", "1PE|彼得前書|彼前", "2PE|彼得後書|彼後", "1JN|約翰一書|約一", "2JN|約翰二書|約二",
        "3JN|約翰三書|約三", "JUD|猶大書|猶", "REV|啟示錄|啟",
    )

    /** 口語說法：書名去掉「記／書」、上下卷說成「上／下」等。 */
    private val spoken = mapOf(
        "GEN" to listOf("創世紀"), "EXO" to listOf("出埃及"), "LEV" to listOf("利未"),
        "NUM" to listOf("民數"), "DEU" to listOf("申命"), "JOS" to listOf("約書亞"),
        "JDG" to listOf("士師"), "RUT" to listOf("路得"), "1SA" to listOf("撒母耳上"), "2SA" to listOf("撒母耳下"),
        "1KI" to listOf("列王記上", "列王上"), "2KI" to listOf("列王記下", "列王下"),
        "1CH" to listOf("歷代志上", "歷代上", "歷代誌上"), "2CH" to listOf("歷代下", "歷代誌下"),
        "EZR" to listOf("以斯拉"), "NEH" to listOf("尼希米"), "EST" to listOf("以斯帖"), "JOB" to listOf("約伯"),
        "PSA" to listOf("詩編"), "ECC" to listOf("傳道"), "ISA" to listOf("以賽亞"), "JER" to listOf("耶利米"),
        "LAM" to listOf("哀歌"), "EZK" to listOf("以西結"), "DAN" to listOf("但以理"), "HOS" to listOf("何西阿"),
        "JOL" to listOf("約珥"), "AMO" to listOf("阿摩司"), "OBA" to listOf("俄巴底亞"), "JON" to listOf("約拿"),
        "MIC" to listOf("彌迦"), "NAM" to listOf("那鴻"), "HAB" to listOf("哈巴谷"), "ZEP" to listOf("西番雅"),
        "HAG" to listOf("哈該"), "ZEC" to listOf("撒迦利亞"), "MAL" to listOf("瑪拉基"),
        "MAT" to listOf("馬太"), "MRK" to listOf("馬可"), "LUK" to listOf("路加"), "JHN" to listOf("約翰"),
        "ACT" to listOf("使徒"), "ROM" to listOf("羅馬"), "1CO" to listOf("哥林多前"), "2CO" to listOf("哥林多後"),
        "GAL" to listOf("加拉太"), "EPH" to listOf("以弗所"), "PHP" to listOf("腓立比"), "COL" to listOf("歌羅西"),
        "1TH" to listOf("帖撒羅尼迦前"), "2TH" to listOf("帖撒羅尼迦後"), "1TI" to listOf("提摩太前"),
        "2TI" to listOf("提摩太後"), "TIT" to listOf("提多"), "PHM" to listOf("腓利門"), "HEB" to listOf("希伯來"),
        "JAS" to listOf("雅各"), "1PE" to listOf("彼得前"), "2PE" to listOf("彼得後"),
        "1JN" to listOf("約翰壹書", "約翰1書"), "2JN" to listOf("約翰貳書", "約翰2書"), "3JN" to listOf("約翰參書", "約翰3書"),
        "JUD" to listOf("猶大"), "REV" to listOf("啟示", "默示錄"),
    )

    val all: List<BookInfo> = raw.mapIndexed { i, s ->
        val (id, name, short) = s.split("|")
        BookInfo(i, id, name, short, i >= 39, spoken[id].orEmpty())
    }

    val oldTestament get() = all.subList(0, 39)
    val newTestament get() = all.subList(39, 66)

    private val byId = all.associateBy { it.id }
    fun byId(id: String): BookInfo = byId[id] ?: error("unknown book $id")
    fun indexOf(id: String): Int = byId(id).index
}
