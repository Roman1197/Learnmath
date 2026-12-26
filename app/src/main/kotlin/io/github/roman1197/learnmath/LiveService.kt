package io.github.roman1197.learnmath

import android.app.Service
import android.content.Context
import android.content.Intent
import android.content.pm.ServiceInfo
import android.os.Build
import android.os.IBinder
import android.util.Log
import androidx.core.app.ServiceCompat
import androidx.core.content.ContextCompat

/** Держит связь постоянно, чтобы уведомления приходили сразу, а не раз в 15 минут. */
class LiveService : Service() {
    private var listening = false

    override fun onBind(intent: Intent?): IBinder? = null

    override fun onStartCommand(intent: Intent?, flags: Int, startId: Int): Int {
        val type = if (Build.VERSION.SDK_INT >= 34) ServiceInfo.FOREGROUND_SERVICE_TYPE_SPECIAL_USE else 0
        ServiceCompat.startForeground(this, Notify.LIVE_ID, Notify.live(this), type)
        if (!listening) {
            listening = true
            app.sync.startListening()
        }
        return START_STICKY
    }

    override fun onDestroy() {
        if (listening) app.sync.stopListening()
        super.onDestroy()
    }

    companion object {
        fun refresh(context: Context) {
            val s = context.app.store.now
            val intent = Intent(context, LiveService::class.java)
            if (s.role != null && s.code != null && s.instantOn) {
                try {
                    ContextCompat.startForegroundService(context, intent)
                } catch (e: IllegalStateException) {
                    // Система не дала запустить из фона. Остаётся проверка раз в 15 минут.
                    Log.w("LiveService", "Не запущен: ${e.message}")
                }
            } else {
                context.stopService(intent)
            }
        }
    }
}
