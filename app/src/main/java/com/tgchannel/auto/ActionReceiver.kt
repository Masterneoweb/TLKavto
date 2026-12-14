package com.tgchannel.auto

import android.content.BroadcastReceiver
import android.content.Context
import android.content.Intent

/**
 * «Прочитано» и «Ответить» из машины. Ответить в канал нельзя, поэтому ответ просто
 * помечает посты прочитанными: кнопка нужна только потому, что без неё Android Auto не покажет уведомление.
 */
class ActionReceiver : BroadcastReceiver() {
    override fun onReceive(context: Context, intent: Intent) {
        when (intent.action) {
            Notifier.ACTION_READ, Notifier.ACTION_REPLY -> {
                Prefs.clearUnread(context)
                Notifier.showUnread(context) // пустой список -> уведомление убирается
            }
        }
    }
}
