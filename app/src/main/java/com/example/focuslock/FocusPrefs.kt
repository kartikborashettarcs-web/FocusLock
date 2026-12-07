package com.example.focuslock

import android.content.Context
import android.os.SystemClock
import android.provider.Settings

object FocusPrefs {
    private const val PREFS = "focuslock_prefs"
    // 24-hour lock length
    private const val LOCK_MS = 24 * 60 * 60 * 1000L
    // One challenge "day". For a quick test, change to 60 * 1000L (1 day = 1 minute)
    private const val DAY_MS = 24 * 60 * 60 * 1000L

    private fun prefs(c: Context) =
        c.getSharedPreferences(PREFS, Context.MODE_PRIVATE)

    // ---------- 24-hour lock ----------
    fun getLockUntil(c: Context): Long = prefs(c).getLong("lockUntil", 0L)

    private fun isDayLockActive(c: Context): Boolean =
        System.currentTimeMillis() < getLockUntil(c)

    fun startLock(c: Context) {
        if (isLocked(c)) return
        prefs(c).edit().putLong("lockUntil", System.currentTimeMillis() + LOCK_MS).apply()
    }

    // ---------- Challenge (ignores phone clock changes) ----------
    private fun bootCount(c: Context): Int =
        Settings.Global.getInt(c.contentResolver, Settings.Global.BOOT_COUNT, 0)

    private fun elapsedProgress(c: Context): Long {
        val p = prefs(c)
        var acc = p.getLong("chAccum", 0L)
        if (bootCount(c) == p.getInt("chBoot", -1)) {
            acc += maxOf(0L, SystemClock.elapsedRealtime() - p.getLong("chLast", 0L))
        }
        return acc
    }

    // The smaller of the internal timer and the wall clock: moving the clock forward can't help
    private fun challengeProgress(c: Context): Long {
        val wall = System.currentTimeMillis() - prefs(c).getLong("chStartWall", 0L)
        return minOf(elapsedProgress(c), wall)
    }

    // Saves progress. The blocker service calls this every minute.
    fun checkpoint(c: Context) {
        val p = prefs(c)
        if (!p.getBoolean("chActive", false)) return
        val acc = elapsedProgress(c)
        val wall = System.currentTimeMillis() - p.getLong("chStartWall", 0L)
        val done = minOf(acc, wall) >= p.getLong("chDuration", 0L)
        p.edit()
            .putLong("chAccum", acc)
            .putLong("chLast", SystemClock.elapsedRealtime())
            .putInt("chBoot", bootCount(c))
            .putBoolean("chActive", !done)
            .putBoolean("chFinished", done)
            .apply()
    }

    fun isChallengeActive(c: Context): Boolean {
        val p = prefs(c)
        if (!p.getBoolean("chActive", false)) return false
        if (challengeProgress(c) >= p.getLong("chDuration", 0L)) {
            checkpoint(c)   // marks the challenge as finished
            return false
        }
        return true
    }

    fun startChallenge(c: Context, days: Int) {
        if (isLocked(c)) return
        prefs(c).edit()
            .putBoolean("chActive", true)
            .putBoolean("chFinished", false)
            .putBoolean("chFinishShown", false)
            .putInt("chRewardShown", 0)
            .putLong("chDayMs", DAY_MS)
            .putLong("chDuration", days * DAY_MS)
            .putLong("chStartWall", System.currentTimeMillis())
            .putLong("chAccum", 0L)
            .putLong("chLast", SystemClock.elapsedRealtime())
            .putInt("chBoot", bootCount(c))
            .apply()
    }

    // ---------- Challenge info for the reward screens ----------
    private fun challengeDayMs(c: Context): Long = prefs(c).getLong("chDayMs", DAY_MS)

    fun challengeTotalDays(c: Context): Int =
        (prefs(c).getLong("chDuration", 0L) / challengeDayMs(c)).toInt()

    fun challengeDaysDone(c: Context): Int {
        val p = prefs(c)
        val total = challengeTotalDays(c)
        if (total <= 0) return 0
        if (p.getBoolean("chActive", false)) {
            return minOf(total.toLong(), challengeProgress(c) / challengeDayMs(c)).toInt()
        }
        return if (p.getBoolean("chFinished", false)) total else 0
    }

    fun getRewardShown(c: Context): Int = prefs(c).getInt("chRewardShown", 0)
    fun setRewardShown(c: Context, n: Int) { prefs(c).edit().putInt("chRewardShown", n).apply() }

    fun isFinishPending(c: Context): Boolean =
        prefs(c).getBoolean("chFinished", false) && !prefs(c).getBoolean("chFinishShown", false)

    fun markFinishShown(c: Context) { prefs(c).edit().putBoolean("chFinishShown", true).apply() }

    // ---------- Combined lock state ----------
    fun isLocked(c: Context): Boolean = isDayLockActive(c) || isChallengeActive(c)

    fun lockRemainingMs(c: Context): Long {
        val day = maxOf(0L, getLockUntil(c) - System.currentTimeMillis())
        var ch = 0L
        if (isChallengeActive(c)) {
            ch = maxOf(0L, prefs(c).getLong("chDuration", 0L) - challengeProgress(c))
        }
        return maxOf(day, ch)
    }

    // ---------- Blocked apps ----------
    fun getBlockedApps(c: Context): Set<String> =
        HashSet(prefs(c).getStringSet("apps", setOf("com.instagram.android", "com.snapchat.android")) ?: emptySet())

    fun setBlockedApps(c: Context, apps: Set<String>) {
        if (isLocked(c)) return
        prefs(c).edit().putStringSet("apps", HashSet(apps)).apply()
    }

    // ---------- Block window (minutes since midnight) ----------
    fun getStart(c: Context): Int = prefs(c).getInt("start", 19 * 60)
    fun getEnd(c: Context): Int = prefs(c).getInt("end", 11 * 60)
    fun setStart(c: Context, m: Int) {
        if (isLocked(c)) return
        prefs(c).edit().putInt("start", m).apply()
    }
    fun setEnd(c: Context, m: Int) {
        if (isLocked(c)) return
        prefs(c).edit().putInt("end", m).apply()
    }

    // ---------- Active days: 1 = Monday ... 7 = Sunday ----------
    fun getDays(c: Context): Set<Int> =
        (prefs(c).getStringSet("days", setOf("1", "2", "3", "4", "5", "6", "7")) ?: emptySet())
            .map { it.toInt() }.toSet()

    fun setDays(c: Context, days: Set<Int>) {
        if (isLocked(c)) return
        prefs(c).edit().putStringSet("days", days.map { it.toString() }.toSet()).apply()
    }
}