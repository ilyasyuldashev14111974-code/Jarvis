package com.privateagent.private_agent

import android.app.Activity
import android.content.BroadcastReceiver
import android.content.Context
import android.content.Intent
import android.content.IntentFilter
import android.net.Uri
import android.os.Build
import android.os.Bundle
import android.os.Handler
import android.os.Looper
import android.widget.Toast

/** Transparent foreground handoff so Android permits opening the share sheet
 * after the user taps the notification's Capture action. */
class ScreenCaptureShareActivity : Activity() {
    private var receiverRegistered = false
    private val timeoutHandler = Handler(Looper.getMainLooper())
    private val timeout = Runnable {
        Toast.makeText(this, "Снимок не получен. Попробуй ещё раз.", Toast.LENGTH_SHORT).show()
        finish()
    }

    private val frameReceiver = object : BroadcastReceiver() {
        override fun onReceive(context: Context?, intent: Intent?) {
            val uriString = intent?.getStringExtra(ScreenCaptureService.EXTRA_FRAME_URI)
            if (uriString.isNullOrBlank()) {
                timeoutHandler.removeCallbacks(timeout)
                finish()
                return
            }
            timeoutHandler.removeCallbacks(timeout)
            shareFrame(Uri.parse(uriString))
        }
    }

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        window.setBackgroundDrawableResource(android.R.color.transparent)
        window.decorView.setBackgroundColor(android.graphics.Color.TRANSPARENT)
        if (intent?.action != ScreenCaptureService.ACTION_CAPTURE) {
            finish()
            return
        }

        val filter = IntentFilter(ScreenCaptureService.ACTION_FRAME_READY)
        if (Build.VERSION.SDK_INT >= 33) {
            registerReceiver(frameReceiver, filter, Context.RECEIVER_NOT_EXPORTED)
        } else {
            @Suppress("DEPRECATION")
            registerReceiver(frameReceiver, filter)
        }
        receiverRegistered = true
        timeoutHandler.postDelayed(timeout, 9000L)
        startService(
            Intent(this, ScreenCaptureService::class.java)
                .setAction(ScreenCaptureService.ACTION_CAPTURE),
        )
    }

    private fun shareFrame(uri: Uri) {
        val sendIntent = Intent(Intent.ACTION_SEND).apply {
            type = "image/png"
            putExtra(Intent.EXTRA_STREAM, uri)
            putExtra(
                Intent.EXTRA_TEXT,
                "Снимок экрана для помощи с настройкой. Посмотри изображение и подскажи следующий шаг.",
            )
            clipData = android.content.ClipData.newUri(contentResolver, "Снимок экрана", uri)
            addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION)
        }
        startActivity(Intent.createChooser(sendIntent, "Поделиться снимком экрана"))
        finish()
    }

    override fun onDestroy() {
        timeoutHandler.removeCallbacks(timeout)
        if (receiverRegistered) unregisterReceiver(frameReceiver)
        super.onDestroy()
    }
}
