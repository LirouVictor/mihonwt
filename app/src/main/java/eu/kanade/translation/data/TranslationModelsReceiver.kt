package eu.kanade.translation.data

import android.app.PendingIntent
import android.content.BroadcastReceiver
import android.content.Context
import android.content.Intent
import eu.kanade.tachiyomi.data.notification.Notifications
import eu.kanade.tachiyomi.util.system.cancelNotification
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch
import logcat.LogPriority
import mihon.app.di.appGraph
import tachiyomi.core.common.util.system.logcat

/** Answers the notification that asks to delete unused models: deletes those it names, or keeps them. */
class TranslationModelsReceiver : BroadcastReceiver() {

    override fun onReceive(context: Context, intent: Intent) {
        context.cancelNotification(Notifications.ID_TRANSLATION_UNUSED_MODELS)
        val keys = intent.getStringArrayExtra(EXTRA_KEYS).orEmpty()
        if (keys.isEmpty()) return
        val models = context.appGraph.translationModels
        val result = goAsync()
        CoroutineScope(Dispatchers.IO).launch {
            try {
                keys.forEach { models.delete(it) }
            } catch (e: Exception) {
                logcat(LogPriority.ERROR, e)
            } finally {
                result.finish()
            }
        }
    }

    companion object {
        private const val EXTRA_KEYS = "keys"

        fun deletePendingBroadcast(context: Context, keys: List<String>): PendingIntent =
            pendingBroadcast(context, REQUEST_DELETE, keys)

        fun keepPendingBroadcast(context: Context): PendingIntent = pendingBroadcast(context, REQUEST_KEEP, emptyList())

        private fun pendingBroadcast(context: Context, requestCode: Int, keys: List<String>): PendingIntent {
            val intent = Intent(context, TranslationModelsReceiver::class.java)
                .putExtra(EXTRA_KEYS, keys.toTypedArray())
            return PendingIntent.getBroadcast(
                context,
                requestCode,
                intent,
                PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE,
            )
        }

        private const val REQUEST_DELETE = 0
        private const val REQUEST_KEEP = 1
    }
}
