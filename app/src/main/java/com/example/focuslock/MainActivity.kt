package com.example.focuslock

import android.app.Activity
import android.app.AlertDialog
import android.app.TimePickerDialog
import android.content.Intent
import android.content.res.ColorStateList
import android.graphics.Color
import android.graphics.Outline
import android.graphics.Typeface
import android.graphics.drawable.ColorDrawable
import android.graphics.drawable.GradientDrawable
import android.net.Uri
import android.os.Build
import android.os.Bundle
import android.os.Handler
import android.os.Looper
import android.provider.Settings
import android.view.Gravity
import android.view.View
import android.view.ViewOutlineProvider
import android.view.WindowInsetsController
import android.widget.Button
import android.widget.CheckBox
import android.widget.ImageView
import android.widget.LinearLayout
import android.widget.ScrollView
import android.widget.TextView
import android.widget.Toast
import java.time.LocalDate
import java.time.format.TextStyle
import java.util.Locale

class MainActivity : Activity() {

    // ---- Palette: flat and minimal ----
    private val bg = Color.parseColor("#0D0E10")
    private val card = Color.parseColor("#16181C")
    private val line = Color.parseColor("#23262C")
    private val accent = Color.parseColor("#8EB8FF")
    private val textMain = Color.parseColor("#ECEDEF")
    private val muted = Color.parseColor("#868B94")
    private val chipOff = Color.parseColor("#1E2126")
    private val danger = Color.parseColor("#E8665D")

    private val MATCH = LinearLayout.LayoutParams.MATCH_PARENT
    private val WRAP = LinearLayout.LayoutParams.WRAP_CONTENT

    private val handler = Handler(Looper.getMainLooper())
    private var countdownView: TextView? = null
    private var shownLocked = false
    private var shownServiceOn = false
    private var shownUsageOn = false
    private var challengeDays = 21
    private var chartMode = 0

    private val ticker = object : Runnable {
        override fun run() {
            val left = FocusPrefs.lockRemainingMs(this@MainActivity)
            if (left <= 0) {
                recreate()
                return
            }
            val d = left / 86_400_000
            val h = (left / 3_600_000) % 24
            val m = (left / 60_000) % 60
            val s = (left / 1_000) % 60
            countdownView?.text = if (d > 0) "%dd %02d:%02d:%02d".format(d, h, m, s)
            else "%02d:%02d:%02d".format(h, m, s)
            handler.postDelayed(this, 1000)
        }
    }

    // ---------- helpers ----------
    private fun dp(v: Int) = (v * resources.displayMetrics.density).toInt()

    private fun fmt(min: Int) = "%02d:%02d".format(min / 60, min % 60)

    private fun flat(color: Int, radius: Int, stroke: Int? = null) = GradientDrawable().apply {
        setColor(color)
        cornerRadius = dp(radius).toFloat()
        if (stroke != null) setStroke(dp(1), stroke)
    }

    private fun label(t: String, size: Float, color: Int, bold: Boolean = false) =
        TextView(this).apply {
            text = t
            textSize = size
            setTextColor(color)
            if (bold) setTypeface(typeface, Typeface.BOLD)
        }

    private fun light(t: String, size: Float, color: Int) = TextView(this).apply {
        text = t
        textSize = size
        setTextColor(color)
        typeface = Typeface.create("sans-serif-light", Typeface.NORMAL)
    }

    private fun section(t: String) = TextView(this).apply {
        text = t.uppercase()
        textSize = 11f
        letterSpacing = 0.12f
        setTextColor(muted)
        setTypeface(typeface, Typeface.BOLD)
    }

    private fun logoBadge(sizeDp: Int) = TextView(this).apply {
        text = "FL"
        setTextColor(bg)
        setTypeface(typeface, Typeface.BOLD)
        textSize = sizeDp * 0.36f
        gravity = Gravity.CENTER
        background = flat(accent, sizeDp / 4)
        layoutParams = LinearLayout.LayoutParams(dp(sizeDp), dp(sizeDp))
    }

    private fun idolImage(sizeDp: Int) = ImageView(this).apply {
        val bmp = IdolPhoto.load(this@MainActivity)
        if (bmp != null) setImageBitmap(bmp) else setBackgroundColor(line)
        scaleType = ImageView.ScaleType.CENTER_CROP
        layoutParams = LinearLayout.LayoutParams(dp(sizeDp), dp(sizeDp))
        outlineProvider = object : ViewOutlineProvider() {
            override fun getOutline(view: View, outline: Outline) {
                outline.setOval(0, 0, view.width, view.height)
            }
        }
        clipToOutline = true
    }

    private fun cardBox(parent: LinearLayout): LinearLayout {
        val box = LinearLayout(this).apply {
            orientation = LinearLayout.VERTICAL
            background = flat(card, 18, line)
            setPadding(dp(20), dp(18), dp(20), dp(18))
        }
        parent.addView(box, LinearLayout.LayoutParams(MATCH, WRAP).apply { topMargin = dp(14) })
        return box
    }

    private fun flatButton(t: String, fill: Int, textColor: Int, onClick: () -> Unit) =
        Button(this).apply {
            text = t
            isAllCaps = false
            textSize = 15f
            setTextColor(textColor)
            background = flat(fill, 14)
            stateListAnimator = null
            setOnClickListener { onClick() }
        }

    private fun timeRow(title: String, get: () -> Int, set: (Int) -> Unit): LinearLayout {
        val row = LinearLayout(this).apply {
            orientation = LinearLayout.HORIZONTAL
            gravity = Gravity.CENTER_VERTICAL
            setPadding(0, dp(14), 0, dp(14))
        }
        val value = light(fmt(get()), 24f, accent)
        row.addView(label(title, 15f, muted), LinearLayout.LayoutParams(0, WRAP, 1f))
        row.addView(value)
        row.setOnClickListener {
            val m = get()
            TimePickerDialog(
                this, android.R.style.Theme_DeviceDefault_Dialog_Alert,
                { _, h, min ->
                    set(h * 60 + min)
                    value.text = fmt(get())
                }, m / 60, m % 60, true
            ).show()
        }
        return row
    }

    private fun serviceEnabled(): Boolean =
        (Settings.Secure.getString(
            contentResolver, Settings.Secure.ENABLED_ACCESSIBILITY_SERVICES
        ) ?: "").contains(packageName)

    private fun openUsageAccess() {
        try {
            startActivity(Intent(Settings.ACTION_USAGE_ACCESS_SETTINGS, Uri.parse("package:$packageName")))
        } catch (e: Exception) {
            startActivity(Intent(Settings.ACTION_USAGE_ACCESS_SETTINGS))
        }
    }

    private fun readyToLock(): Boolean {
        if (!serviceEnabled()) {
            Toast.makeText(this, "Turn the blocker on in Accessibility first.", Toast.LENGTH_LONG).show()
            return false
        }
        if (FocusPrefs.getBlockedApps(this).isEmpty()) {
            Toast.makeText(this, "Tick at least one app to block first.", Toast.LENGTH_LONG).show()
            return false
        }
        return true
    }
    // ---------- first-launch photo setup ----------
    private val pickImageCode = 1001

    private fun showPhotoSetup() {
        val root = LinearLayout(this).apply {
            orientation = LinearLayout.VERTICAL
            gravity = Gravity.CENTER
            setBackgroundColor(bg)
            setPadding(dp(32), dp(32), dp(32), dp(32))
        }
        root.addView(logoBadge(64))
        root.addView(label("Who are you becoming?", 24f, textMain, true).apply {
            gravity = Gravity.CENTER
            setPadding(0, dp(28), 0, dp(10))
        })
        root.addView(
            label(
                "Choose a photo of the person who inspires you. It appears whenever you reach for a blocked app. " +
                        "You choose it once, and it stays private on this phone.",
                14f, muted
            ).apply {
                gravity = Gravity.CENTER
                setPadding(0, 0, 0, dp(32))
            }
        )
        root.addView(
            flatButton("Choose photo", accent, bg) { pickPhoto() },
            LinearLayout.LayoutParams(dp(240), dp(52))
        )
        setContentView(root)
    }

    @Suppress("DEPRECATION")
    private fun pickPhoto() {
        val i = Intent(Intent.ACTION_GET_CONTENT).apply {
            type = "image/*"
            addCategory(Intent.CATEGORY_OPENABLE)
        }
        startActivityForResult(Intent.createChooser(i, "Choose photo"), pickImageCode)
    }

    @Suppress("DEPRECATION")
    override fun onActivityResult(requestCode: Int, resultCode: Int, data: Intent?) {
        super.onActivityResult(requestCode, resultCode, data)
        if (requestCode == pickImageCode && resultCode == RESULT_OK) {
            val uri = data?.data
            if (uri != null && IdolPhoto.save(this, uri)) {
                recreate()
            } else {
                Toast.makeText(this, "Couldn't use that photo. Try another.", Toast.LENGTH_LONG).show()
            }
        }
    }

    // ---------- lifecycle ----------
    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        window.setBackgroundDrawable(ColorDrawable(bg))
        window.statusBarColor = bg
        window.navigationBarColor = bg

        FocusStats.refresh(this)
        shownServiceOn = serviceEnabled()
        shownUsageOn = FocusStats.hasUsageAccess(this)
        shownLocked = FocusPrefs.isLocked(this)
        when {
            !shownLocked && !IdolPhoto.exists(this) -> showPhotoSetup()
            shownLocked -> showLocked()
            else -> showSettings()
        }

        if (Build.VERSION.SDK_INT >= 30) {
            window.decorView.windowInsetsController?.setSystemBarsAppearance(
                0,
                WindowInsetsController.APPEARANCE_LIGHT_STATUS_BARS or
                        WindowInsetsController.APPEARANCE_LIGHT_NAVIGATION_BARS
            )
        }
    }

    override fun onResume() {
        super.onResume()
        if (FocusPrefs.isLocked(this) != shownLocked) {
            recreate()
            return
        }
        if (FocusStats.hasUsageAccess(this) != shownUsageOn) {
            recreate()
            return
        }
        if (!shownLocked && serviceEnabled() != shownServiceOn) {
            recreate()
            return
        }
        if (shownLocked) {
            handler.post(ticker)
            maybeShowDayReward()
        } else {
            maybeShowFinish()
        }
    }

    override fun onPause() {
        super.onPause()
        handler.removeCallbacks(ticker)
    }

    // ---------- reward pop-ups ----------
    private fun maybeShowDayReward() {
        if (!FocusPrefs.isChallengeActive(this)) return
        val done = FocusPrefs.challengeDaysDone(this)
        if (done > FocusPrefs.getRewardShown(this)) {
            FocusPrefs.setRewardShown(this, done)
            val total = FocusPrefs.challengeTotalDays(this)
            AlertDialog.Builder(this, android.R.style.Theme_DeviceDefault_Dialog_Alert)
                .setTitle(FocusStats.milestoneTitle(done, total))
                .setMessage(FocusStats.challengeLine(done) + "\n\n${total - done} to go.")
                .setPositiveButton("Keep going", null)
                .show()
        }
    }

    private fun maybeShowFinish() {
        if (!FocusPrefs.isFinishPending(this)) return
        FocusPrefs.markFinishShown(this)
        val total = FocusPrefs.challengeTotalDays(this)
        AlertDialog.Builder(this, android.R.style.Theme_DeviceDefault_Dialog_Alert)
            .setTitle("Challenge complete")
            .setMessage(
                "$total days. No shortcuts, just you choosing yourself every single day.\n\n" +
                        "That's not a streak, that's a new baseline. Be proud of this."
            )
            .setPositiveButton("Done", null)
            .show()
    }

    // ---------- report cards ----------
    private fun addChallengeCard(root: LinearLayout) {
        if (!FocusPrefs.isChallengeActive(this)) return
        val total = FocusPrefs.challengeTotalDays(this)
        val done = FocusPrefs.challengeDaysDone(this)
        val box = cardBox(root)
        box.addView(section("Challenge"))
        box.addView(light("$done of $total days complete", 24f, textMain).apply {
            setPadding(0, dp(10), 0, dp(12))
        })

        val frac = if (total > 0) done.toFloat() / total else 0f
        val bar = LinearLayout(this).apply {
            orientation = LinearLayout.HORIZONTAL
            background = flat(chipOff, 3)
        }
        bar.addView(View(this).apply { background = flat(accent, 3) },
            LinearLayout.LayoutParams(0, dp(6), maxOf(frac, 0.001f)))
        bar.addView(View(this), LinearLayout.LayoutParams(0, dp(6), 1f - frac))
        box.addView(bar, LinearLayout.LayoutParams(MATCH, dp(6)))

        if (done >= 1) {
            box.addView(label(FocusStats.milestoneTitle(done, total), 15f, accent, true).apply {
                setPadding(0, dp(16), 0, dp(4))
            })
            box.addView(label(FocusStats.challengeLine(done), 14f, textMain))
        } else {
            box.addView(label("Finish day 1 to unlock your first reward.", 14f, muted).apply {
                setPadding(0, dp(16), 0, 0)
            })
        }
    }

    private fun addTodayCard(root: LinearLayout, interactive: Boolean) {
        val t = FocusStats.getDay(this, LocalDate.now())
        val box = cardBox(root)
        box.addView(section("Today"))

        if (!shownUsageOn) {
            box.addView(label(
                "Turn on Usage access so FocusLock can track your screen time, apps and daily rating.",
                14f, muted
            ).apply { setPadding(0, dp(10), 0, 0) })
            if (interactive) {
                box.addView(
                    flatButton("Turn on usage access", accent, bg) { openUsageAccess() },
                    LinearLayout.LayoutParams(MATCH, dp(48)).apply { topMargin = dp(14) }
                )
            }
        } else {
            val stars = FocusStats.stars(t.screenMs)
            val top = LinearLayout(this).apply {
                orientation = LinearLayout.HORIZONTAL
                gravity = Gravity.CENTER_VERTICAL
                setPadding(0, dp(10), 0, 0)
            }
            val left = LinearLayout(this).apply { orientation = LinearLayout.VERTICAL }
            left.addView(light(FocusStats.fmtDuration(t.screenMs), 38f, textMain))
            left.addView(label("screen time so far", 13f, muted))
            top.addView(left, LinearLayout.LayoutParams(0, WRAP, 1f))
            val right = LinearLayout(this).apply {
                orientation = LinearLayout.VERTICAL
                gravity = Gravity.END
            }
            right.addView(label(FocusStats.starsText(stars), 18f, accent))
            right.addView(label(FocusStats.ratingName(stars), 13f, muted).apply { gravity = Gravity.END })
            top.addView(right)
            box.addView(top)
        }

        val stats = LinearLayout(this).apply {
            orientation = LinearLayout.HORIZONTAL
            setPadding(0, dp(18), 0, 0)
        }
        fun stat(value: String, cap: String) {
            val col = LinearLayout(this).apply { orientation = LinearLayout.VERTICAL }
            col.addView(label(value, 22f, textMain, true))
            col.addView(label(cap, 12f, muted))
            stats.addView(col, LinearLayout.LayoutParams(0, WRAP, 1f))
        }
        stat("${t.unlocks}", "phone unlocks")
        stat("${t.attempts}", "blocked attempts")
        box.addView(stats)

        if (shownUsageOn) {
            box.addView(label(
                FocusStats.dailyLine(FocusStats.stars(t.screenMs), t.date, t.attempts),
                14f, textMain
            ).apply { setPadding(0, dp(18), 0, 0) })

            if (t.apps.isNotEmpty()) {
                box.addView(section("Apps used today").apply { setPadding(0, dp(22), 0, dp(4)) })
                val maxMs = t.apps[0].second.toFloat()
                t.apps.take(10).forEach { (pkg, ms) ->
                    val row = LinearLayout(this).apply {
                        orientation = LinearLayout.VERTICAL
                        setPadding(0, dp(8), 0, dp(2))
                    }
                    val head = LinearLayout(this).apply { orientation = LinearLayout.HORIZONTAL }
                    head.addView(label(FocusStats.appLabel(this, pkg), 14f, textMain),
                        LinearLayout.LayoutParams(0, WRAP, 1f))
                    head.addView(label(FocusStats.fmtDuration(ms), 13f, muted))
                    row.addView(head)

                    val frac = (ms / maxMs).coerceIn(0.02f, 1f)
                    val bar = LinearLayout(this).apply {
                        orientation = LinearLayout.HORIZONTAL
                        background = flat(chipOff, 3)
                    }
                    bar.addView(View(this).apply { background = flat(accent, 3) },
                        LinearLayout.LayoutParams(0, dp(5), frac))
                    bar.addView(View(this), LinearLayout.LayoutParams(0, dp(5), 1f - frac))
                    row.addView(bar, LinearLayout.LayoutParams(MATCH, dp(5)).apply { topMargin = dp(6) })
                    box.addView(row)
                }
            }
        }
    }

    private fun addChartCard(root: LinearLayout) {
        val box = cardBox(root)
        box.addView(section("Last 7 days"))

        val days = (6 downTo 0).map { LocalDate.now().minusDays(it.toLong()) }
        val stats = days.map { FocusStats.getDay(this, it) }
        val labels = days.mapIndexed { i, d ->
            if (i == 6) "Today" else d.dayOfWeek.getDisplayName(TextStyle.SHORT, Locale.getDefault())
        }
        val chart = BarChartView(this)
        val tabViews = ArrayList<TextView>()

        fun refreshChart() {
            val vals = ArrayList<Float>()
            val texts = ArrayList<String>()
            stats.forEach { s ->
                val ok = if (chartMode == 0) s.hasScreen else s.hasData
                if (!ok) {
                    vals.add(-1f)
                    texts.add("–")
                } else when (chartMode) {
                    0 -> {
                        val h = s.screenMs / 3_600_000f
                        vals.add(h)
                        texts.add("%.1fh".format(h))
                    }
                    1 -> {
                        vals.add(s.unlocks.toFloat())
                        texts.add("${s.unlocks}")
                    }
                    else -> {
                        vals.add(s.attempts.toFloat())
                        texts.add("${s.attempts}")
                    }
                }
            }
            chart.setData(vals, labels, texts)
            tabViews.forEachIndexed { i, tv ->
                val sel = i == chartMode
                tv.background = flat(if (sel) accent else chipOff, 10)
                tv.setTextColor(if (sel) bg else muted)
            }
        }

        val tabs = LinearLayout(this).apply {
            orientation = LinearLayout.HORIZONTAL
            setPadding(0, dp(12), 0, dp(8))
        }
        listOf("Screen time", "Unlocks", "Blocked tries").forEachIndexed { i, n ->
            val tv = TextView(this).apply {
                text = n
                textSize = 12f
                gravity = Gravity.CENTER
                setPadding(dp(12), dp(7), dp(12), dp(7))
            }
            tv.setOnClickListener {
                chartMode = i
                refreshChart()
            }
            tabViews.add(tv)
            tabs.addView(tv, LinearLayout.LayoutParams(WRAP, WRAP).apply { marginEnd = dp(8) })
        }
        box.addView(tabs)
        box.addView(chart, LinearLayout.LayoutParams(MATCH, dp(170)))
        refreshChart()

        val trend = FocusStats.trendText(this)
        if (trend != null) {
            box.addView(label(trend, 13f, muted).apply { setPadding(0, dp(14), 0, 0) })
        }
    }

    // ---------- locked screen ----------
    private fun showLocked() {
        val root = LinearLayout(this).apply {
            orientation = LinearLayout.VERTICAL
            setPadding(dp(20), dp(28), dp(20), dp(40))
        }
        val scroll = ScrollView(this).apply {
            setBackgroundColor(bg)
            addView(root)
        }
        scroll.setOnApplyWindowInsetsListener { v, insets ->
            v.setPadding(0, insets.systemWindowInsetTop, 0, insets.systemWindowInsetBottom)
            insets
        }

        val top = LinearLayout(this).apply {
            orientation = LinearLayout.VERTICAL
            gravity = Gravity.CENTER_HORIZONTAL
        }
        top.addView(idolImage(110))
        top.addView(section("Locked in").apply { setPadding(0, dp(20), 0, dp(6)) })
        val cd = light("", 36f, textMain).apply { gravity = Gravity.CENTER }
        countdownView = cd
        top.addView(cd)
        val msg = if (FocusPrefs.isChallengeActive(this))
            "Challenge in progress. Your apps are blocked and this app is frozen."
        else
            "Your apps are blocked and your settings are frozen until the timer ends."
        top.addView(label(msg, 13f, muted).apply {
            gravity = Gravity.CENTER
            setPadding(0, dp(10), 0, 0)
        })
        root.addView(top)

        addChallengeCard(root)
        addTodayCard(root, false)
        addChartCard(root)
        setContentView(scroll)
    }

    // ---------- confirmations ----------
    private fun confirmLock() {
        if (!readyToLock()) return
        AlertDialog.Builder(this, android.R.style.Theme_DeviceDefault_Dialog_Alert)
            .setTitle("Lock for 24 hours?")
            .setMessage(
                "Your selected apps will be blocked for the next 24 hours. " +
                        "You will not be able to change anything or cancel, and FocusLock will only show a countdown."
            )
            .setPositiveButton("Lock it") { _, _ ->
                FocusPrefs.startLock(this)
                recreate()
            }
            .setNegativeButton("Cancel", null)
            .show()
    }

    private fun confirmChallenge() {
        if (!readyToLock()) return
        AlertDialog.Builder(this, android.R.style.Theme_DeviceDefault_Dialog_Alert)
            .setTitle("Start $challengeDays-day challenge?")
            .setMessage(
                "Your selected apps will be blocked non-stop for $challengeDays days. " +
                        "Nothing can be changed or cancelled. FocusLock will only show a countdown, " +
                        "and its Accessibility and uninstall screens will be locked. " +
                        "Do not tick apps you need, like Phone or payments."
            )
            .setPositiveButton("Start") { _, _ ->
                FocusPrefs.startChallenge(this, challengeDays)
                recreate()
            }
            .setNegativeButton("Cancel", null)
            .show()
    }

    // ---------- settings screen ----------
    private fun showSettings() {
        val root = LinearLayout(this).apply {
            orientation = LinearLayout.VERTICAL
            setPadding(dp(20), dp(20), dp(20), dp(40))
        }
        val scroll = ScrollView(this).apply {
            setBackgroundColor(bg)
            addView(root)
        }
        scroll.setOnApplyWindowInsetsListener { v, insets ->
            v.setPadding(0, insets.systemWindowInsetTop, 0, insets.systemWindowInsetBottom)
            insets
        }

        // Header
        val header = LinearLayout(this).apply {
            orientation = LinearLayout.HORIZONTAL
            gravity = Gravity.CENTER_VERTICAL
        }
        header.addView(logoBadge(44))
        val titles = LinearLayout(this).apply {
            orientation = LinearLayout.VERTICAL
            setPadding(dp(14), 0, 0, 0)
        }
        titles.addView(label("FocusLock", 22f, textMain, true))
        titles.addView(label("Take your attention back", 13f, muted))
        header.addView(titles)
        root.addView(header)

        // Blocker status chip
        val on = shownServiceOn
        val sc = if (on) accent else danger
        val status = TextView(this).apply {
            text = if (on) "●  Blocker on" else "●  Blocker off · tap to enable"
            textSize = 12f
            setTextColor(sc)
            background = flat(card, 12, sc)
            setPadding(dp(14), dp(8), dp(14), dp(8))
            setOnClickListener {
                startActivity(Intent(Settings.ACTION_ACCESSIBILITY_SETTINGS))
            }
        }
        root.addView(status, LinearLayout.LayoutParams(WRAP, WRAP).apply { topMargin = dp(16) })

        // Photo
        val photoBox = LinearLayout(this).apply {
            orientation = LinearLayout.VERTICAL
            gravity = Gravity.CENTER_HORIZONTAL
            setPadding(0, dp(22), 0, dp(4))
        }
        photoBox.addView(idolImage(110))
        photoBox.addView(label("This is who I'm becoming.", 14f, muted).apply {
            gravity = Gravity.CENTER
            setPadding(0, dp(12), 0, 0)
        })
        root.addView(photoBox, LinearLayout.LayoutParams(MATCH, WRAP))

        // Daily report and graph
        addTodayCard(root, true)
        addChartCard(root)

        // Challenge mode
        val ch = cardBox(root)
        ch.addView(section("Challenge mode"))
        ch.addView(
            label(
                "Blocks your ticked apps non-stop for the days you choose. Phone clock changes don't help. " +
                        "This app and its Accessibility and uninstall screens lock too. No undo.",
                13f, muted
            ).apply { setPadding(0, dp(8), 0, dp(14)) }
        )
        val daysRow = LinearLayout(this).apply {
            orientation = LinearLayout.HORIZONTAL
            gravity = Gravity.CENTER_VERTICAL
        }
        val daysText = light("$challengeDays days", 24f, accent).apply { gravity = Gravity.CENTER }
        val minus = flatButton("-", chipOff, textMain) {
            if (challengeDays > 1) {
                challengeDays--
                daysText.text = "$challengeDays days"
            }
        }
        val plus = flatButton("+", chipOff, textMain) {
            if (challengeDays < 60) {
                challengeDays++
                daysText.text = "$challengeDays days"
            }
        }
        daysRow.addView(minus, LinearLayout.LayoutParams(dp(64), dp(48)))
        daysRow.addView(daysText, LinearLayout.LayoutParams(0, WRAP, 1f))
        daysRow.addView(plus, LinearLayout.LayoutParams(dp(64), dp(48)))
        ch.addView(daysRow)
        ch.addView(
            flatButton("Start challenge", danger, Color.WHITE) { confirmChallenge() },
            LinearLayout.LayoutParams(MATCH, dp(50)).apply { topMargin = dp(16) }
        )

        // 24-hour lock
        val lockCard = cardBox(root)
        lockCard.addView(section("24-hour lock"))
        lockCard.addView(
            label(
                "Blocks your selected apps for 24 hours. Settings and this app stay locked until the timer ends. No undo.",
                13f, muted
            ).apply { setPadding(0, dp(8), 0, dp(14)) }
        )
        lockCard.addView(
            flatButton("Lock for 24 hours", chipOff, textMain) { confirmLock() },
            LinearLayout.LayoutParams(MATCH, dp(50))
        )

        // Schedule
        val sched = cardBox(root)
        sched.addView(section("Daily block window"))
        sched.addView(timeRow("Block starts", { FocusPrefs.getStart(this) }, { FocusPrefs.setStart(this, it) }))
        sched.addView(timeRow("Block ends", { FocusPrefs.getEnd(this) }, { FocusPrefs.setEnd(this, it) }))

        // Days
        val daysCard = cardBox(root)
        daysCard.addView(section("Active days"))
        daysCard.addView(
            label("The block starts on the evenings you select.", 13f, muted)
                .apply { setPadding(0, dp(8), 0, dp(14)) }
        )
        val chips = LinearLayout(this).apply { orientation = LinearLayout.HORIZONTAL }
        val letters = listOf("M", "T", "W", "T", "F", "S", "S")
        val active = FocusPrefs.getDays(this).toMutableSet()
        letters.forEachIndexed { i, l ->
            val day = i + 1
            val chip = TextView(this).apply {
                text = l
                textSize = 14f
                gravity = Gravity.CENTER
                setTypeface(typeface, Typeface.BOLD)
            }
            fun paint() {
                val isOn = day in active
                chip.background = flat(if (isOn) accent else chipOff, 12)
                chip.setTextColor(if (isOn) bg else muted)
            }
            paint()
            chip.setOnClickListener {
                if (day in active) active.remove(day) else active.add(day)
                FocusPrefs.setDays(this, active)
                paint()
            }
            val lp = LinearLayout.LayoutParams(0, dp(42), 1f)
            lp.marginEnd = dp(6)
            chips.addView(chip, lp)
        }
        daysCard.addView(chips)

        // Apps
        val appsCard = cardBox(root)
        appsCard.addView(section("Apps to block"))
        appsCard.addView(
            label("Tick the apps you want blocked.", 13f, muted)
                .apply { setPadding(0, dp(8), 0, dp(8)) }
        )
        val pm = packageManager
        val launcher = Intent(Intent.ACTION_MAIN).addCategory(Intent.CATEGORY_LAUNCHER)
        val apps = pm.queryIntentActivities(launcher, 0)
            .map { it.activityInfo.packageName to it.loadLabel(pm).toString() }
            .filter { it.first != packageName }
            .distinctBy { it.first }
            .sortedBy { it.second.lowercase() }

        val blocked = FocusPrefs.getBlockedApps(this)
        val tint = ColorStateList(
            arrayOf(intArrayOf(android.R.attr.state_checked), intArrayOf()),
            intArrayOf(accent, muted)
        )
        apps.forEach { (pkg, name) ->
            val box = CheckBox(this).apply {
                text = name
                textSize = 15f
                setTextColor(textMain)
                buttonTintList = tint
                isChecked = pkg in blocked
                setPadding(dp(8), dp(10), 0, dp(10))
            }
            box.setOnCheckedChangeListener { _, checked ->
                val cur = FocusPrefs.getBlockedApps(this).toMutableSet()
                if (checked) cur.add(pkg) else cur.remove(pkg)
                FocusPrefs.setBlockedApps(this, cur)
            }
            appsCard.addView(box)
        }

        setContentView(scroll)
    }
}