package de.senpai234.tvwall

import java.util.Calendar

/**
 * Time-of-day rules from [Settings]: an evening window with its own screensaver playlist and
 * extra dimming, and a night window in which nothing plays. Times are minutes since midnight;
 * a window may cross midnight (e.g. 23:00 to 06:00).
 */
object Schedule {

    enum class Phase { DAY, EVENING, NIGHT }

    fun nowMinute(): Int = Calendar.getInstance().let { it.get(Calendar.HOUR_OF_DAY) * 60 + it.get(Calendar.MINUTE) }

    /** Night wins over evening where the two overlap. */
    fun phase(s: Settings, minute: Int = nowMinute()): Phase = when {
        s.night && inWindow(minute, s.nightFrom, s.nightTo) -> Phase.NIGHT
        s.evening && inWindow(minute, s.eveningFrom, s.eveningTo) -> Phase.EVENING
        else -> Phase.DAY
    }

    /** The settings playback uses in [phase]: in the evening the extra dimming is added. */
    fun effective(s: Settings, phase: Phase): Settings =
        if (phase == Phase.EVENING && s.eveningDimPercent > 0) {
            s.copy(dim = true, dimPercent = maxOf(if (s.dim) s.dimPercent else 0, s.eveningDimPercent))
        } else s

    /** Equal start and end means the window is empty. */
    private fun inWindow(minute: Int, from: Int, to: Int): Boolean = when {
        from == to -> false
        from < to -> minute in from until to
        else -> minute >= from || minute < to
    }

    fun label(minute: Int) = "%02d:%02d".format(minute / 60, minute % 60)

    /** How often running playback looks at the clock. */
    const val CHECK_MS = 30_000L
}
