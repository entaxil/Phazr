package app.phazr.data

/** Which of the two readers of YouTube is asked first. YouTube changes often; when the first one keeps failing, or hands out addresses that YouTube then refuses, the second goes first for a while. */
class Readers {
    private val strikes = ArrayDeque<Long>(); /** Finding a song and being let in are two things: that the first works says nothing about the second. */ private val turned = ArrayDeque<Long>(); private val refused = HashMap<String, Pair<Long, Int>>(); private var until = 0L; private var last = Long.MIN_VALUE / 2
    @Synchronized fun secondFirst(now: Long): Boolean = now < until
    /** An address of the first reader for this very song was not let in. */
    @Synchronized fun turnedDown(id: String, now: Long): Boolean = refused[id]?.let { (at, n) -> n >= 1 && now - at < WHILE } ?: false
    /** The first reader gave nothing although the song should be there. True when the order has just changed. */
    @Synchronized fun failed(now: Long): Boolean = count(strikes, now)
    private fun count(strikes: ArrayDeque<Long>, now: Long): Boolean { if (now < until) return false; while (strikes.isNotEmpty() && now - strikes.first() > WINDOW) strikes.removeFirst(); strikes.addLast(now)
        // Once it has been out of order today, a single failure is enough to know that it still is.
        if (strikes.size < if (now - last < 24 * 3_600_000L) 1 else 3) return false; until = now + WHILE; last = now; this.strikes.clear(); turned.clear(); return true }
    /** YouTube turned down an address that was handed out for this song. */
    @Synchronized fun refused(id: String, now: Long): Boolean { if (refused.size > 300) refused.clear(); val n = (refused[id]?.takeIf { now - it.first < WHILE }?.second ?: 0) + 1; refused[id] = now to n; return count(turned, now) }
    /** Both readers gave addresses for this song, and none was let in. */
    @Synchronized fun hopeless(id: String, now: Long): Boolean = refused[id]?.let { (at, n) -> n >= 2 && now - at < WHILE } ?: false
    @Synchronized fun worked() { strikes.clear() }
    companion object { const val WHILE = 30 * 60_000L; const val WINDOW = 15 * 60_000L
        /** Reasons that lie with the song or the network, and not with the reader. */
        fun atFault(e: Throwable?): Boolean { val m = generateSequence(e) { it.cause }.mapNotNull { it.message }.joinToString(" ").lowercase()
            return generateSequence(e) { it.cause }.none { it is java.net.UnknownHostException || it is java.io.InterruptedIOException || it is InterruptedException || it is java.net.ConnectException } && listOf("country", "region", "restrict", "private", "unavailable", "unable to resolve", "timeout", "paid", "members").none { it in m } } }
}
