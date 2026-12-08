package id.mrobis.siobi.miror

import android.app.PendingIntent
import android.appwidget.AppWidgetManager
import android.appwidget.AppWidgetProvider
import android.content.Context
import android.content.Intent
import android.widget.RemoteViews
import id.mrobis.siobi.miror.data.HostRepository

/**
 * Widget layar utama: ketuk untuk langsung sambung ke host tersemat/pertama.
 */
class QuickConnectWidget : AppWidgetProvider() {

    override fun onUpdate(
        context: Context,
        appWidgetManager: AppWidgetManager,
        appWidgetIds: IntArray
    ) {
        val hosts = try {
            HostRepository(context).hosts.value
        } catch (e: Exception) {
            emptyList()
        }
        val target = hosts.firstOrNull { it.pinned } ?: hosts.firstOrNull()

        for (appWidgetId in appWidgetIds) {
            val views = RemoteViews(context.packageName, R.layout.widget_quick_connect)
            views.setTextViewText(
                R.id.widget_host_name,
                target?.name ?: "Belum ada host"
            )
            views.setTextViewText(
                R.id.widget_host_subtitle,
                if (target != null) "Ketuk untuk sambung" else "Buka siobi miror"
            )
            val intent = Intent(context, MainActivity::class.java).apply {
                flags = Intent.FLAG_ACTIVITY_NEW_TASK or Intent.FLAG_ACTIVITY_CLEAR_TOP
                if (target != null) putExtra(MainActivity.EXTRA_CONNECT_HOST_ID, target.id)
            }
            val pendingIntent = PendingIntent.getActivity(
                context,
                appWidgetId,
                intent,
                PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE
            )
            views.setOnClickPendingIntent(R.id.widget_root, pendingIntent)
            appWidgetManager.updateAppWidget(appWidgetId, views)
        }
    }
}
