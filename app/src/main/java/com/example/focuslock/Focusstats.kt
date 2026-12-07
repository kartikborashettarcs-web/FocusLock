package com.example.focuslock

import android.app.AppOpsManager
import android.app.usage.UsageEvents
import android.app.usage.UsageStatsManager
import android.content.Context
import android.content.Intent
import android.content.pm.PackageManager
import android.os.Process
import java.time.LocalDate
import java.time.ZoneId

data class DayStats(
    val date: LocalDate,
    val hasData: Boolean,
    val hasScreen: Boolean,
    val screenMs: Long,
    val unlocks: Int,
    val attempts: Int,
    val apps: List<Pair<String, Long>>
)

object FocusStats {
    private const val PREFS = "focuslock_stats"

    // Daily rating limits in minutes of screen time:
    // up to 1st = 5 stars, 2nd = 4 stars, 3rd = 3 stars, 4th = 2 stars, above = 1 star
    private val LIMITS_MIN = intArrayOf(120, 180, 240, 360)

    private val SKIP = setOf(
        "android",
        "com.android.systemui",
        "com.sec.android.app.launcher",
        "com.google.android.apps.nexuslauncher",
        "com.android.launcher3",
        "com.samsung.android.app.aodservice"
    )

    private var lastAttemptPkg = ""
    private var lastAttemptAt = 0L

    private fun p(c: Context) = c.getSharedPreferences(PREFS, Context.MODE_PRIVATE)

    private fun startOf(d: LocalDate): Long =
        d.atStartOfDay(ZoneId.systemDefault()).toInstant().toEpochMilli()

    // ---------- Permission ----------
    @Suppress("DEPRECATION")
    fun hasUsageAccess(c: Context): Boolean {
        val ops = c.getSystemService(Context.APP_OPS_SERVICE) as AppOpsManager
        val mode = ops.checkOpNoThrow("android:get_usage_stats", Process.myUid(), c.packageName)
        return if (mode == AppOpsManager.MODE_DEFAULT)
            c.checkCallingOrSelfPermission("android.permission.PACKAGE_USAGE_STATS") ==
                    PackageManager.PERMISSION_GRANTED
        else mode == AppOpsManager.MODE_ALLOWED
    }

    // ---------- Counters (called by the blocker service) ----------
    fun addUnlock(c: Context) {
        val k = "unl_" + LocalDate.now()
        p(c).edit().putInt(k, p(c).getInt(k, 0) + 1).apply()
    }

    fun addAttempt(c: Context, pkg: String) {
        val now = System.currentTimeMillis()
        if (pkg == lastAttemptPkg && now - lastAttemptAt < 4000) return
        lastAttemptPkg = pkg
        lastAttemptAt = now
        val k = "att_" + LocalDate.now()
        p(c).edit().putInt(k, p(c).getInt(k, 0) + 1).apply()
    }

    // ---------- Reading Android's usage data ----------
    private class Usage(val perApp: Map<String, Long>, val keyguardUnlocks: Int)

    private fun skipSet(c: Context): Set<String> {
        val set = HashSet<String>(SKIP)
        set.add(c.packageName)
        try {
            val i = Intent(Intent.ACTION_MAIN).addCategory(Intent.CATEGORY_HOME)
            c.packageManager.queryIntentActivities(i, 0).forEach { set.add(it.activityInfo.packageName) }
        } catch (e: Exception) {
        }
        return set
    }

    private fun readUsage(c: Context, date: LocalDate): Usage {
        val start = startOf(date)
        val end = minOf(System.currentTimeMillis(), startOf(date.plusDays(1)))
        val usm = c.getSystemService(Context.USAGE_STATS_SERVICE) as UsageStatsManager
        val skip = skipSet(c)
        val events = usm.queryEvents(start, end)
        val e = UsageEvents.Event()
        val open = HashMap<String, Long>()
        val total = HashMap<String, Long>()
        var unlocks = 0

        while (events.hasNextEvent()) {
            events.getNextEvent(e)
            val type = e.eventType
            if (type == 18) {          // keyguard hidden = phone unlocked
                unlocks++
                continue
            }
            if (type == 16) {          // screen off: close everything that was open
                for ((key, s) in open) {
                    val pkg = key.substringBefore("/")
                    if (pkg !in skip) total[pkg] = (total[pkg] ?: 0L) + maxOf(0L, e.timeStamp - s)
                }
                open.clear()
                continue
            }
            val pkg = e.packageName ?: continue
            val key = pkg + "/" + (e.className ?: "")
            when (type) {
                1 -> if (!open.containsKey(key)) open[key] = e.timeStamp
                2, 23, 24 -> {
                    val s = open.remove(key)
                    if (s != null && pkg !in skip) {
                        total[pkg] = (total[pkg] ?: 0L) + maxOf(0L, e.timeStamp - s)
                    }
                }
            }
        }
        for ((key, s) in open) {
            val pkg = key.substringBefore("/")
            if (pkg !in skip) total[pkg] = (total[pkg] ?: 0L) + maxOf(0L, end - s)
        }
        return Usage(total, unlocks)
    }

    private fun saveDay(c: Context, date: LocalDate) {
        val u = readUsage(c, date)
        val total = u.perApp.values.sum()
        val past = date.isBefore(LocalDate.now())
        if (past && total == 0L) return   // nothing readable for that day

        val top = u.perApp.entries
            .filter { it.value >= 30_000L }
            .sortedByDescending { it.value }
            .take(20)
        val ed = p(c).edit()
        ed.putLong("scr_$date", total)
        ed.putString("apps_$date", top.joinToString("|") { it.key + ":" + it.value })
        ed.putInt("uev_$date", u.keyguardUnlocks)
        if (past) ed.putBoolean("fin_$date", true)
        ed.apply()
    }

    // Saves today's numbers and fills in any unsaved recent days
    fun refresh(c: Context) {
        if (!hasUsageAccess(c)) return
        try {
            saveDay(c, LocalDate.now())
            for (i in 1..7) {
                val d = LocalDate.now().minusDays(i.toLong())
                if (!p(c).getBoolean("fin_$d", false)) saveDay(c, d)
            }
        } catch (e: Exception) {
        }
    }

    // ---------- Reading saved stats ----------
    fun getDay(c: Context, d: LocalDate): DayStats {
        val sp = p(c)
        val unlocks = maxOf(sp.getInt("unl_$d", 0), sp.getInt("uev_$d", 0))
        val hasScreen = sp.contains("scr_$d")
        val hasData = hasScreen || sp.contains("att_$d") || sp.contains("unl_$d")
        val apps = (sp.getString("apps_$d", "") ?: "")
            .split("|")
            .filter { it.contains(":") }
            .map { it.substringBeforeLast(":") to (it.substringAfterLast(":").toLongOrNull() ?: 0L) }
        return DayStats(d, hasData, hasScreen, sp.getLong("scr_$d", 0L), unlocks, sp.getInt("att_$d", 0), apps)
    }

    fun appLabel(c: Context, pkg: String): String =
        try {
            val pm = c.packageManager
            pm.getApplicationLabel(pm.getApplicationInfo(pkg, 0)).toString()
        } catch (e: Exception) {
            pkg.substringAfterLast('.').replaceFirstChar { it.uppercase() }
        }

    fun fmtDuration(ms: Long): String {
        val m = ms / 60_000
        return if (m >= 60) "${m / 60}h ${m % 60}m" else "${m}m"
    }

    // ---------- Ratings ----------
    fun stars(ms: Long): Int {
        val m = ms / 60_000
        return when {
            m <= LIMITS_MIN[0] -> 5
            m <= LIMITS_MIN[1] -> 4
            m <= LIMITS_MIN[2] -> 3
            m <= LIMITS_MIN[3] -> 2
            else -> 1
        }
    }

    fun starsText(n: Int) = "★".repeat(n) + "☆".repeat(5 - n)

    fun ratingName(n: Int) = when (n) {
        5 -> "Elite focus"
        4 -> "Strong"
        3 -> "Decent"
        2 -> "Needs work"
        else -> "Rough day"
    }

    // ---------- Appreciation lines ----------
    private val tierLines = mapOf(
        5 to listOf(
            "Barely touched the scroll today. That's real discipline.",
            "This is what control looks like. Keep this energy.",
            "Your attention stayed yours today. Most people never get here."
        ),
        4 to listOf(
            "Strong day. You're clearly the one in charge now.",
            "Solid control today. A little tighter and you're elite."
        ),
        3 to listOf(
            "Decent day. Every minute you reclaim is invested in yourself.",
            "Not bad at all. Trim a little more tomorrow."
        ),
        2 to listOf(
            "Heavy day, but you're tracking it, and that's step one. Reset tomorrow.",
            "It happens. What matters is the next choice you make."
        ),
        1 to listOf(
            "Rough one. No shame. Put the phone down and start the reset now.",
            "Today got away from you. Tomorrow is a clean slate."
        )
    )

    fun dailyLine(stars: Int, date: LocalDate, attempts: Int): String {
        val list = tierLines[stars] ?: tierLines[3]!!
        var s = list[(date.toEpochDay() % list.size).toInt()]
        if (attempts >= 3) s += " You hit the block $attempts times today, and every time the urge passed."
        return s
    }

    private val challengeLines = listOf(
        "One more day taken back. That's discipline, not luck.",
        "You felt the pull and walked away anyway. That's strength.",
        "Every urge you ignored today was a rep. Your self-control is growing.",
        "Your future self just got a little closer. Keep going.",
        "Boredom, cravings, habit. You beat all three today.",
        "The person you're becoming is proud of you right now.",
        "Control isn't never feeling the urge. It's not obeying it. You didn't.",
        "Another day, another win against the scroll.",
        "Your attention is yours again. Spend it on what matters.",
        "Small daily wins build a different person. Today was a win.",
        "You're rewiring your habits one blocked impulse at a time.",
        "Quiet progress still counts. Today counts.",
        "The urge passed. You're still here, still on track.",
        "That's proof you can do hard things."
    )

    fun challengeLine(day: Int): String =
        challengeLines[(day - 1).coerceAtLeast(0) % challengeLines.size]

    fun milestoneTitle(day: Int, total: Int): String = when {
        day == 1 -> "Day 1 done"
        day == 3 -> "Three days strong"
        day == 7 -> "One week strong"
        day == 10 -> "Double digits"
        day == 14 -> "Two weeks unshaken"
        day == 21 -> "Habit forming"
        day == 30 -> "A full month"
        else -> "Day $day of $total complete"
    }

    // ---------- Improvement ----------
    fun trendText(c: Context): String? {
        val y = getDay(c, LocalDate.now().minusDays(1))
        if (!y.hasScreen || y.screenMs <= 0L) return null
        val earlier = (2..7)
            .map { getDay(c, LocalDate.now().minusDays(it.toLong())) }
            .filter { it.hasScreen && it.screenMs > 0L }
        if (earlier.isEmpty()) return null
        val avg = earlier.sumOf { it.screenMs } / earlier.size
        if (avg <= 0L) return null
        val pct = ((avg - y.screenMs) * 100 / avg).toInt()
        return when {
            pct >= 5 -> "Yesterday you used your phone $pct% less than your earlier average. That's real progress."
            pct <= -5 -> "Yesterday was ${-pct}% above your earlier average. Today is a fresh start."
            else -> "Yesterday was right on your average. Push a little lower today."
        }
    }
}