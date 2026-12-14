package com.tgchannel.auto

import android.Manifest
import android.annotation.SuppressLint
import android.app.Activity
import android.content.Intent
import android.net.Uri
import android.os.Build
import android.os.Bundle
import android.os.PowerManager
import android.provider.Settings
import android.view.View
import android.widget.Button
import android.widget.EditText
import android.widget.TextView
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.MainScope
import kotlinx.coroutines.cancel
import kotlinx.coroutines.launch

class MainActivity : Activity() {

    private val scope = MainScope()
    private lateinit var channelEdit: EditText
    private lateinit var intervalEdit: EditText
    private lateinit var status: TextView

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        setContentView(R.layout.activity_main)
        Notifier.createChannels(this)

        channelEdit = findViewById(R.id.channel)
        intervalEdit = findViewById(R.id.interval)
        status = findViewById(R.id.status)

        channelEdit.setText("@${Prefs.channel(this)}")
        intervalEdit.setText(Prefs.intervalSec(this).toString())

        if (Build.VERSION.SDK_INT >= 33 && !Notifier.canNotify(this)) {
            requestPermissions(arrayOf(Manifest.permission.POST_NOTIFICATIONS), 1)
        }

        status.text = if (Prefs.enabled(this)) "Включено: жду Android Auto" else "Выключено"

        findViewById<Button>(R.id.start).setOnClickListener {
            if (saveSettings()) {
                PollService.start(this)
                status.text = "Включено: при подключении Android Auto придёт последний пост, " +
                    "дальше новые (проверка каждые ${Prefs.intervalSec(this)} с)"
            }
        }
        findViewById<Button>(R.id.stop).setOnClickListener {
            PollService.stop(this)
            status.text = "Выключено"
        }
        findViewById<Button>(R.id.battery).setOnClickListener {
            val pm = getSystemService(PowerManager::class.java)
            if (pm.isIgnoringBatteryOptimizations(packageName)) {
                status.text = "Ограничений батареи уже нет"
            } else {
                @SuppressLint("BatteryLife")
                val intent = Intent(Settings.ACTION_REQUEST_IGNORE_BATTERY_OPTIMIZATIONS)
                    .setData(Uri.parse("package:$packageName"))
                startActivity(intent)
            }
        }
        findViewById<TextView>(R.id.version).text = "Версия ${Updater.currentVersion(this)}"
        val updateBtn = findViewById<Button>(R.id.update)
        if (Updater.enabled) {
            scope.launch {
                val r = runCatching { Updater.latest() }.getOrNull() ?: return@launch
                if (!Updater.isNewer(r.version, Updater.currentVersion(this@MainActivity))) return@launch
                updateBtn.text = "Обновить до версии ${r.version}"
                updateBtn.visibility = View.VISIBLE
                updateBtn.setOnClickListener { startUpdate(r, updateBtn) }
            }
        }

        findViewById<Button>(R.id.test).setOnClickListener {
            if (!saveSettings()) return@setOnClickListener
            status.text = "Загружаю…"
            scope.launch {
                status.text = try {
                    Poller.check(this@MainActivity, showLatest = true)
                    if (Notifier.canNotify(this@MainActivity)) "Последний пост отправлен в уведомление"
                    else "Пост получен, но уведомления запрещены — разрешите их в настройках"
                } catch (e: CancellationException) {
                    throw e
                } catch (e: Exception) {
                    "Ошибка: ${e.message ?: e.javaClass.simpleName}"
                }
            }
        }
    }

    private fun startUpdate(r: Updater.Release, btn: Button) {
        // Один раз Android просит разрешить приложению ставить APK («Установка неизвестных приложений»).
        if (!packageManager.canRequestPackageInstalls()) {
            status.text = "Разрешите «Установку неизвестных приложений» для этого приложения, " +
                "вернитесь назад и нажмите «Обновить» ещё раз"
            startActivity(
                Intent(Settings.ACTION_MANAGE_UNKNOWN_APP_SOURCES, Uri.parse("package:$packageName"))
            )
            return
        }
        btn.isEnabled = false
        scope.launch {
            try {
                val apk = Updater.download(this@MainActivity, r) { pct -> status.text = "Скачиваю обновление… $pct%" }
                status.text = "Устанавливаю…"
                Updater.install(this@MainActivity, apk)
            } catch (e: CancellationException) {
                throw e
            } catch (e: Exception) {
                status.text = "Не удалось обновить: ${e.message ?: e.javaClass.simpleName}"
                btn.isEnabled = true
            }
        }
    }

    private fun saveSettings(): Boolean {
        val channel = ChannelFetcher.normalize(channelEdit.text.toString())
        if (channel == null) {
            status.text = "Неверное имя канала. Пример: @durov или https://t.me/durov"
            return false
        }
        if (channel != Prefs.channel(this)) Prefs.resetChannel(this, channel)
        val seconds = intervalEdit.text.toString().toIntOrNull()?.coerceIn(2, 3600)
            ?: Prefs.DEFAULT_INTERVAL_SEC
        Prefs.setIntervalSec(this, seconds)
        channelEdit.setText("@$channel")
        intervalEdit.setText(seconds.toString())
        return true
    }

    override fun onDestroy() {
        scope.cancel()
        super.onDestroy()
    }
}
