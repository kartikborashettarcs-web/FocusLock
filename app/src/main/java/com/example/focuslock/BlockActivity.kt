package com.example.focuslock

import android.app.Activity
import android.content.Intent
import android.graphics.Color
import android.graphics.Outline
import android.graphics.Typeface
import android.graphics.drawable.GradientDrawable
import android.os.Bundle
import android.view.Gravity
import android.view.View
import android.view.ViewOutlineProvider
import android.widget.Button
import android.widget.ImageView
import android.widget.LinearLayout
import android.widget.TextView

class BlockActivity : Activity() {

    private fun dp(v: Int) = (v * resources.displayMetrics.density).toInt()

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        val bg = Color.parseColor("#0D0E10")
        window.statusBarColor = bg
        window.navigationBarColor = bg

        val layout = LinearLayout(this).apply {
            orientation = LinearLayout.VERTICAL
            gravity = Gravity.CENTER
            setBackgroundColor(bg)
            setPadding(dp(32), dp(32), dp(32), dp(32))
        }

        val photo = ImageView(this).apply {
            val bmp = IdolPhoto.load(this@BlockActivity)
            if (bmp != null) setImageBitmap(bmp) else setBackgroundColor(Color.parseColor("#23262C"))
            scaleType = ImageView.ScaleType.CENTER_CROP
            outlineProvider = object : ViewOutlineProvider() {
                override fun getOutline(view: View, outline: Outline) {
                    outline.setOval(0, 0, view.width, view.height)
                }
            }
            clipToOutline = true
        }

        val quote = TextView(this).apply {
            text = "GET BACK TO FUCKING WORK !"
            textSize = 22f
            letterSpacing = 0.04f
            setTextColor(Color.parseColor("#ECEDEF"))
            setTypeface(typeface, Typeface.BOLD)
            gravity = Gravity.CENTER
            setPadding(0, dp(32), 0, dp(40))
        }

        val btn = Button(this).apply {
            text = "Go home"
            isAllCaps = false
            textSize = 15f
            setTextColor(bg)
            background = GradientDrawable().apply {
                setColor(Color.parseColor("#8EB8FF"))
                cornerRadius = dp(14).toFloat()
            }
            stateListAnimator = null
            setOnClickListener { goHome() }
        }

        layout.addView(photo, LinearLayout.LayoutParams(dp(220), dp(220)))
        layout.addView(quote)
        layout.addView(btn, LinearLayout.LayoutParams(dp(220), dp(50)))
        setContentView(layout)
    }

    override fun onBackPressed() {
        goHome()
    }

    private fun goHome() {
        val home = Intent(Intent.ACTION_MAIN).apply {
            addCategory(Intent.CATEGORY_HOME)
            flags = Intent.FLAG_ACTIVITY_NEW_TASK
        }
        startActivity(home)
        finish()
    }
}