package com.example.focuslock

import android.accessibilityservice.AccessibilityService
import android.content.BroadcastReceiver
import android.content.Context
import android.content.Intent
import android.content.IntentFilter
import android.os.Handler
import android.os.Looper
import android.view.accessibility.AccessibilityEvent
import android.view.accessibility.AccessibilityNodeInfo
import java.time.LocalDateTime

class BlockerService : AccessibilityService() {

    private val handler = Handler(Looper.getMainLooper())
    private var ticks = 0
    private var receiverOn = false

    // Counts every time the phone is unlocked
    private val unlockReceiver = object : BroadcastReceiver() {
        override fun onReceive(context: Context?, intent: Intent?) {
            FocusStats.addUnlock(this@BlockerService)
        }
    }

    private val tick = object : Runnable {
        override fun run() {
            FocusPrefs.checkpoint(this@BlockerService)
            if (ticks % 5 == 0) {
                Thread { FocusStats.refresh(this@BlockerService) }.start()
            }
            ticks++
            handler.postDelayed(this, 60_000)
        }
    }

    override fun onServiceConnected() {
        super.onServiceConnected()
        if (!receiverOn) {
            registerReceiver(unlockReceiver, IntentFilter(Intent.ACTION_USER_PRESENT))
            receiverOn = true
        }
        handler.removeCallbacks(tick)
        handler.post(tick)
    }

    override fun onDestroy() {
        handler.removeCallbacks(tick)
        if (receiverOn) {
            try {
                unregisterReceiver(unlockReceiver)
            } catch (e: Exception) {
            }
            receiverOn = false
        }
        super.onDestroy()
    }

    private fun isBlockedNow(): Boolean {
        // Any lock (24-hour or challenge): block everything selected
        if (FocusPrefs.isLocked(this)) return true

        val start = FocusPrefs.getStart(this)
        val end = FocusPrefs.getEnd(this)
        if (start == end) return false

        val days = FocusPrefs.getDays(this)
        val now = LocalDateTime.now()
        val t = now.hour * 60 + now.minute
        val today = now.dayOfWeek.value
        val yesterday = if (today == 1) 7 else today - 1

        return if (start < end) {
            today in days && t >= start && t < end
        } else {
            (today in days && t >= start) || (yesterday in days && t < end)
        }
    }

    // Does the screen show the word "FocusLock" anywhere?
    private fun screenMentionsUs(node: AccessibilityNodeInfo?, depth: Int = 0): Boolean {
        if (node == null || depth > 25) return false
        val t = node.text?.toString()
        val d = node.contentDescription?.toString()
        if ((t != null && t.contains("FocusLock", true)) ||
            (d != null && d.contains("FocusLock", true))) return true
        for (i in 0 until node.childCount) {
            if (screenMentionsUs(node.getChild(i), depth + 1)) return true
        }
        return false
    }

    private fun showBlock() {
        val intent = Intent(this, BlockActivity::class.java)
        intent.addFlags(Intent.FLAG_ACTIVITY_NEW_TASK or Intent.FLAG_ACTIVITY_CLEAR_TOP)
        startActivity(intent)
    }

    override fun onAccessibilityEvent(event: AccessibilityEvent?) {
        if (event == null) return
        val type = event.eventType
        val pkg = event.packageName?.toString() ?: return

        // During a challenge, protect FocusLock's own Settings and uninstall screens
        if ((type == AccessibilityEvent.TYPE_WINDOW_STATE_CHANGED ||
                    type == AccessibilityEvent.TYPE_WINDOW_CONTENT_CHANGED) &&
            (pkg.contains("settings") || pkg.contains("packageinstaller")) &&
            FocusPrefs.isChallengeActive(this)
        ) {
            if (screenMentionsUs(rootInActiveWindow)) {
                performGlobalAction(GLOBAL_ACTION_HOME)
                showBlock()
            }
            return
        }

        if (type != AccessibilityEvent.TYPE_WINDOW_STATE_CHANGED) return
        if (pkg in FocusPrefs.getBlockedApps(this) && isBlockedNow()) {
            FocusStats.addAttempt(this, pkg)   // counts as one "tried to open"
            showBlock()
        }
    }

    override fun onInterrupt() {}
}