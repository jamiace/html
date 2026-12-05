package tw.speakbible.core

/**
 * 一次尋經的穩定性守門：同一個位置要在「有新文字」的兩次判斷中都出現、間隔夠久才跳轉。
 * 明確報章節：有節數時穩定 300ms 即可；只有章時多等一下，看後面是否接著報節數。
 */
class OneShotGate(
    private val stableMs: Long = 350,
    private val explicitStableMs: Long = 300,
    private val chapterOnlyWaitMs: Long = 900,
) {
    private var lastTarget: VerseRef? = null
    private var lastText: String? = null
    private var firstSeenAt = 0L
    private var hits = 0

    fun reset() { lastTarget = null; lastText = null; hits = 0 }

    /** 回傳應該跳轉的決定，或 null（繼續聽）。 */
    fun feed(decision: LocateDecision, text: String, nowMs: Long, endpoint: Boolean = false): LocateDecision.Navigate? {
        if (decision !is LocateDecision.Navigate) {
            if (decision is LocateDecision.Wait && text != lastText) { lastTarget = null; hits = 0 }
            return null
        }
        if (decision.target != lastTarget) {
            lastTarget = decision.target
            lastText = text
            firstSeenAt = nowMs
            hits = 1
        } else if (text != lastText) {
            hits++
            lastText = text
        }
        val age = nowMs - firstSeenAt
        return when {
            decision.explicit && decision.chapterOnly -> if (age >= chapterOnlyWaitMs || endpoint) decision else null
            decision.explicit -> if (age >= explicitStableMs || endpoint) decision else null
            hits >= 2 && age >= stableMs -> decision
            endpoint && hits >= 1 && (decision.evidence?.rawScore ?: 0.0) >= 0.9 -> decision
            else -> null
        }
    }
}
