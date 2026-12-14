package com.tgchannel.auto

import android.Manifest
import android.annotation.SuppressLint
import android.app.Notification
import android.app.NotificationChannel
import android.app.NotificationManager
import android.app.PendingIntent
import android.content.Context
import android.content.Intent
import android.content.pm.PackageManager
import android.os.Build
import androidx.core.app.NotificationCompat
import androidx.core.app.NotificationManagerCompat
import androidx.core.app.Person
import androidx.core.app.RemoteInput
import androidx.core.content.ContextCompat

/**
 * Android Auto показывает уведомление, только если оно оформлено как переписка:
 * MessagingStyle + действие «Ответить» (с RemoteInput) + действие «Прочитано».
 */
object Notifier {
    const val POSTS_CHANNEL = "channel_posts"
    const val SERVICE_CHANNEL = "poll_service"
    const val POSTS_ID = 1001
    const val SERVICE_ID = 1
    const val UPDATE_CHANNEL = "app_update"
    const val UPDATE_ID = 2001

    const val ACTION_REPLY = "com.tgchannel.auto.REPLY"
    const val ACTION_READ = "com.tgchannel.auto.READ"
    const val KEY_REPLY = "reply_text"

    fun createChannels(c: Context) {
        val nm = c.getSystemService(NotificationManager::class.java)
        nm.createNotificationChannel(
            NotificationChannel(POSTS_CHANNEL, "Посты канала", NotificationManager.IMPORTANCE_HIGH)
        )
        nm.createNotificationChannel(
            NotificationChannel(SERVICE_CHANNEL, "Фоновая проверка", NotificationManager.IMPORTANCE_LOW)
        )
        nm.createNotificationChannel(
            NotificationChannel(UPDATE_CHANNEL, "Обновления приложения", NotificationManager.IMPORTANCE_DEFAULT)
        )
    }

    /** «Доступна новая версия» — по нажатию открывается приложение с кнопкой «Обновить». */
    @SuppressLint("MissingPermission")
    fun showUpdateAvailable(c: Context, version: String) {
        if (!canNotify(c)) return
        val n = NotificationCompat.Builder(c, UPDATE_CHANNEL)
            .setSmallIcon(R.drawable.ic_notification)
            .setContentTitle("Доступна версия $version")
            .setContentText("Нажмите, чтобы обновить ${c.getString(R.string.app_name)}")
            .setContentIntent(openAppIntent(c))
            .setAutoCancel(true)
            .build()
        NotificationManagerCompat.from(c).notify(UPDATE_ID, n)
    }

    fun canNotify(c: Context): Boolean =
        Build.VERSION.SDK_INT < 33 ||
            ContextCompat.checkSelfPermission(c, Manifest.permission.POST_NOTIFICATIONS) ==
            PackageManager.PERMISSION_GRANTED

    @SuppressLint("MissingPermission")
    fun showUnread(c: Context) {
        val nm = NotificationManagerCompat.from(c)
        val unread = Prefs.unread(c)
        if (unread.isEmpty()) {
            nm.cancel(POSTS_ID)
            return
        }
        if (!canNotify(c)) return

        val title = Prefs.title(c)
        val me = Person.Builder().setName("Я").build()
        val sender = Person.Builder().setName(title).setKey("channel").build()

        val style = NotificationCompat.MessagingStyle(me)
            .setConversationTitle(title)
            .setGroupConversation(false)
        unread.forEach { style.addMessage(it.text, it.timeMs, sender) }

        val replyAction = NotificationCompat.Action.Builder(
            R.drawable.ic_notification, "Ответить", actionIntent(c, ACTION_REPLY, mutable = true)
        )
            .addRemoteInput(RemoteInput.Builder(KEY_REPLY).setLabel("Ответ").build())
            .setSemanticAction(NotificationCompat.Action.SEMANTIC_ACTION_REPLY)
            .setShowsUserInterface(false)
            .build()

        val readAction = NotificationCompat.Action.Builder(
            R.drawable.ic_notification, "Прочитано", actionIntent(c, ACTION_READ, mutable = false)
        )
            .setSemanticAction(NotificationCompat.Action.SEMANTIC_ACTION_MARK_AS_READ)
            .setShowsUserInterface(false)
            .build()

        val n = NotificationCompat.Builder(c, POSTS_CHANNEL)
            .setSmallIcon(R.drawable.ic_notification)
            .setStyle(style)
            .setCategory(NotificationCompat.CATEGORY_MESSAGE)
            .setPriority(NotificationCompat.PRIORITY_HIGH)
            .setNumber(unread.size)
            .setContentIntent(openAppIntent(c))
            .setDeleteIntent(actionIntent(c, ACTION_READ, mutable = false))
            .addAction(replyAction)
            .addInvisibleAction(readAction)
            .setAutoCancel(true)
            .build()

        nm.notify(POSTS_ID, n)
    }

    fun serviceNotification(c: Context, text: String): Notification =
        NotificationCompat.Builder(c, SERVICE_CHANNEL)
            .setSmallIcon(R.drawable.ic_notification)
            .setContentTitle("Слежу за ${Prefs.title(c)}")
            .setContentText(text)
            .setOngoing(true)
            .setContentIntent(openAppIntent(c))
            .build()

    @SuppressLint("MissingPermission")
    fun updateService(c: Context, text: String) {
        if (canNotify(c)) NotificationManagerCompat.from(c).notify(SERVICE_ID, serviceNotification(c, text))
    }

    private fun openAppIntent(c: Context): PendingIntent =
        PendingIntent.getActivity(
            c, 0, Intent(c, MainActivity::class.java),
            PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE
        )

    private fun actionIntent(c: Context, action: String, mutable: Boolean): PendingIntent {
        val intent = Intent(c, ActionReceiver::class.java).setAction(action)
        // RemoteInput требует изменяемый PendingIntent (Android 12+).
        val mutability = if (mutable && Build.VERSION.SDK_INT >= 31) PendingIntent.FLAG_MUTABLE
        else PendingIntent.FLAG_IMMUTABLE
        return PendingIntent.getBroadcast(
            c, action.hashCode(), intent, PendingIntent.FLAG_UPDATE_CURRENT or mutability
        )
    }
}
