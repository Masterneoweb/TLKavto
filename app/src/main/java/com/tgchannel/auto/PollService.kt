package com.tgchannel.auto

import android.app.Service
import android.content.Context
import android.content.Intent
import android.content.pm.ServiceInfo
import android.os.Build
import android.os.IBinder
import androidx.car.app.connection.CarConnection
import androidx.core.app.ServiceCompat
import androidx.core.content.ContextCompat
import androidx.lifecycle.Observer
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.cancel
import kotlinx.coroutines.delay
import kotlinx.coroutines.isActive
import kotlinx.coroutines.launch
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale

/**
 * Всегда включённая служба, которая ждёт Android Auto.
 * Подключились к машине -> сразу последний пост канала, дальше проверка каждые N секунд.
 * Отключились -> проверки останавливаются, служба снова ждёт (почти не тратит батарею).
 */
class PollService : Service() {

    private val scope = CoroutineScope(SupervisorJob() + Dispatchers.Main)
    private var pollJob: Job? = null
    private var updateJob: Job? = null
    private var carConnection: CarConnection? = null
    private val carObserver = Observer<Int> { type ->
        onCarState(type == CarConnection.CONNECTION_TYPE_PROJECTION)
    }

    override fun onBind(intent: Intent?): IBinder? = null

    override fun onStartCommand(intent: Intent?, flags: Int, startId: Int): Int {
        if (intent?.action == ACTION_STOP) {
            Prefs.setEnabled(this, false)
            ServiceCompat.stopForeground(this, ServiceCompat.STOP_FOREGROUND_REMOVE)
            stopSelf()
            return START_NOT_STICKY
        }

        Notifier.createChannels(this)
        val type = if (Build.VERSION.SDK_INT >= 34) ServiceInfo.FOREGROUND_SERVICE_TYPE_SPECIAL_USE else 0
        ServiceCompat.startForeground(
            this, Notifier.SERVICE_ID, Notifier.serviceNotification(this, WAITING), type
        )

        if (carConnection == null) {
            carConnection = CarConnection(this).also { it.type.observeForever(carObserver) }
        }
        if (updateJob == null) updateJob = scope.launch { updateCheckLoop() }
        return START_STICKY
    }

    /** Раз в 12 часов проверяем GitHub на новую версию — только когда не в машине. */
    private suspend fun updateCheckLoop() {
        while (scope.isActive) {
            val now = System.currentTimeMillis()
            if (Updater.enabled && pollJob?.isActive != true &&
                now - Prefs.lastUpdateCheck(this) > UPDATE_EVERY_MS
            ) {
                try {
                    val r = Updater.latest()
                    Prefs.setLastUpdateCheck(this, now)
                    if (r != null && Updater.isNewer(r.version, Updater.currentVersion(this))) {
                        Notifier.showUpdateAvailable(this, r.version)
                    }
                } catch (e: CancellationException) {
                    throw e
                } catch (_: Exception) {
                    // нет сети — попробуем в следующий раз
                }
            }
            delay(60 * 60 * 1000L)
        }
    }

    private fun onCarState(connected: Boolean) {
        if (connected) {
            if (pollJob?.isActive == true) return
            Prefs.clearUnread(this) // всё, что было до поездки, не нужно
            pollJob = scope.launch { pollLoop() }
        } else {
            pollJob?.cancel()
            pollJob = null
            Notifier.updateService(this, WAITING)
        }
    }

    private suspend fun pollLoop() {
        // Первая удачная проверка после подключения берёт только самый последний пост.
        var needLatest = true
        var errorStreak = 0
        var lastStatus = ""
        while (scope.isActive) {
            val status = try {
                Poller.check(this, showLatest = needLatest).also {
                    needLatest = false
                    errorStreak = 0
                }
            } catch (e: CancellationException) {
                throw e
            } catch (e: Exception) {
                errorStreak++
                "Ошибка: ${e.message ?: e.javaClass.simpleName}"
            }
            // Служебное уведомление обновляем только при смене статуса, а не каждые 2 секунды.
            if (status != lastStatus) {
                lastStatus = status
                val time = SimpleDateFormat("HH:mm:ss", Locale.getDefault()).format(Date())
                Notifier.updateService(this, "В машине · $status · $time")
            }
            delay(nextDelayMs(Prefs.intervalSec(this), errorStreak))
        }
    }

    /**
     * Обычно — заданный интервал. При ошибках подряд (нет сети, Telegram отвечает 429 «слишком часто»)
     * пауза удваивается: 2 → 4 → 8 … до 60 секунд, чтобы не долбить Telegram. Первый удачный ответ сбрасывает.
     */
    private fun nextDelayMs(intervalSec: Int, errorStreak: Int): Long {
        val base = intervalSec * 1000L
        if (errorStreak == 0) return base
        return (base shl minOf(errorStreak, 5)).coerceAtMost(60_000L).coerceAtLeast(base)
    }

    override fun onDestroy() {
        carConnection?.type?.removeObserver(carObserver)
        scope.cancel()
        super.onDestroy()
    }

    companion object {
        private const val ACTION_STOP = "com.tgchannel.auto.STOP"
        private const val WAITING = "Жду подключения Android Auto"
        private const val UPDATE_EVERY_MS = 12 * 60 * 60 * 1000L

        fun start(c: Context) {
            Prefs.setEnabled(c, true)
            ContextCompat.startForegroundService(c, Intent(c, PollService::class.java))
        }

        fun stop(c: Context) {
            c.startService(Intent(c, PollService::class.java).setAction(ACTION_STOP))
        }
    }
}
