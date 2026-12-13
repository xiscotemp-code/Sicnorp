package com.sicnorp.callbutton

import android.app.Application
import android.content.BroadcastReceiver
import android.content.Context
import android.content.Intent
import android.content.IntentFilter
import android.graphics.Color
import android.graphics.PixelFormat
import android.graphics.drawable.GradientDrawable
import android.os.Build
import android.os.Handler
import android.os.Looper
import android.provider.Settings
import android.telecom.TelecomManager
import android.telephony.TelephonyCallback
import android.telephony.TelephonyManager
import android.view.Gravity
import android.view.View
import android.view.WindowManager
import android.widget.FrameLayout
import android.widget.ImageView
import android.widget.LinearLayout
import android.widget.TextView
import android.widget.Toast

class SicnorpApp : Application() {
    private val handler = Handler(Looper.getMainLooper())
    private var overlay: View? = null
    private var testMode = false

    // Tweak these to move the button
    private val bottomOffsetDp = 120
    private val purple = Color.parseColor("#8E24AA")

    private val autoHide = Runnable { hideButton() }

    private val callback = object : TelephonyCallback(), TelephonyCallback.CallStateListener {
        override fun onCallStateChanged(state: Int) {
            if (state == TelephonyManager.CALL_STATE_RINGING) showButton(false) else hideButton()
        }
    }

    // Test mode: su -c "am broadcast -a com.sicnorp.SHOW_TEST"
    private val testReceiver = object : BroadcastReceiver() {
        override fun onReceive(context: Context, intent: Intent) {
            showButton(true)
        }
    }

    override fun onCreate() {
        super.onCreate()
        val filter = IntentFilter("com.sicnorp.SHOW_TEST")
        if (Build.VERSION.SDK_INT >= 33) {
            registerReceiver(testReceiver, filter, Context.RECEIVER_EXPORTED)
        } else {
            registerReceiver(testReceiver, filter)
        }
        register()
    }

    // Retries until service.sh has granted READ_PHONE_STATE after boot
    private fun register() {
        try {
            getSystemService(TelephonyManager::class.java)
                .registerTelephonyCallback(mainExecutor, callback)
        } catch (e: SecurityException) {
            handler.postDelayed({ register() }, 5000)
        }
    }

    private fun dp(v: Int) = (v * resources.displayMetrics.density).toInt()

    private fun showButton(test: Boolean) {
        if (overlay != null) return
        if (!Settings.canDrawOverlays(this)) {
            if (test) Toast.makeText(this, "Sicnorp: overlay permission missing", Toast.LENGTH_LONG).show()
            return
        }
        testMode = test

        val circle = FrameLayout(this).apply {
            background = GradientDrawable().apply {
                shape = GradientDrawable.OVAL
                setColor(purple)
            }
            elevation = dp(6).toFloat()
            layoutParams = LinearLayout.LayoutParams(dp(72), dp(72))
        }
        // Accept handset, mirrored = "backwards accept"
        circle.addView(ImageView(this).apply {
            setImageResource(android.R.drawable.sym_action_call)
            setColorFilter(Color.WHITE)
            scaleX = -1f
            layoutParams = FrameLayout.LayoutParams(dp(36), dp(36), Gravity.CENTER)
        })

        val label = TextView(this).apply {
            text = "Sicnorp"
            setTextColor(Color.WHITE)
            textSize = 14f
            gravity = Gravity.CENTER
            setShadowLayer(6f, 0f, 0f, Color.BLACK)
        }

        val root = LinearLayout(this).apply {
            orientation = LinearLayout.VERTICAL
            gravity = Gravity.CENTER_HORIZONTAL
            addView(circle)
            addView(label)
            setOnClickListener { if (testMode) hideButton() else sicnorp() }
        }

        val lp = WindowManager.LayoutParams(
            WindowManager.LayoutParams.WRAP_CONTENT,
            WindowManager.LayoutParams.WRAP_CONTENT,
            WindowManager.LayoutParams.TYPE_APPLICATION_OVERLAY,
            WindowManager.LayoutParams.FLAG_NOT_FOCUSABLE or
                WindowManager.LayoutParams.FLAG_LAYOUT_IN_SCREEN,
            PixelFormat.TRANSLUCENT
        ).apply {
            gravity = Gravity.BOTTOM or Gravity.CENTER_HORIZONTAL
            y = dp(bottomOffsetDp)
        }

        getSystemService(WindowManager::class.java).addView(root, lp)
        overlay = root
        if (test) handler.postDelayed(autoHide, 15000)
    }

    private fun hideButton() {
        handler.removeCallbacks(autoHide)
        overlay?.let {
            try { getSystemService(WindowManager::class.java).removeView(it) } catch (_: Exception) {}
        }
        overlay = null
    }

    // Reject the ringing call -> carrier sends the caller to voicemail
    private fun sicnorp() {
        hideButton()
        val ok = try {
            getSystemService(TelecomManager::class.java).endCall()
        } catch (e: Exception) { false }
        if (!ok) {
            try { Runtime.getRuntime().exec(arrayOf("su", "-c", "input keyevent 6")) } catch (_: Exception) {}
        }
    }
}
