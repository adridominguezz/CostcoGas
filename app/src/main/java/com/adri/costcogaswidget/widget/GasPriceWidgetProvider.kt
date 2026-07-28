package com.adri.costcogaswidget.widget

import android.appwidget.AppWidgetManager
import android.appwidget.AppWidgetProvider
import android.content.Context
import android.content.SharedPreferences
import android.widget.RemoteViews
import com.adri.costcogaswidget.R
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale

/**
 * Home screen widget that shows the last known Costco gasoline price.
 *
 * This provider never polls: `updatePeriodMillis` is 0 in the widget info xml.
 * Instead [updateAllWidgets] is called directly by the Telegram-listening
 * service whenever a new price is detected, and it repaints every widget
 * instance immediately.
 */
class GasPriceWidgetProvider : AppWidgetProvider() {

    override fun onUpdate(
        context: Context,
        appWidgetManager: AppWidgetManager,
        appWidgetIds: IntArray
    ) {
        val prefs = context.getSharedPreferences(PREFS_NAME, Context.MODE_PRIVATE)
        val price = prefs.getString(KEY_LAST_PRICE, null)
        val updatedAt = prefs.getLong(KEY_LAST_UPDATED_AT, 0L)

        for (appWidgetId in appWidgetIds) {
            appWidgetManager.updateAppWidget(appWidgetId, buildRemoteViews(context, price, updatedAt))
        }
    }

    companion object {
        private const val PREFS_NAME = "gas_price_widget_prefs"
        private const val KEY_LAST_PRICE = "last_price"
        private const val KEY_LAST_UPDATED_AT = "last_updated_at"

        const val ACTION_PRICE_UPDATED = "com.adri.costcogaswidget.ACTION_PRICE_UPDATED"

        /**
         * Persists [price] and repaints every widget instance currently on the
         * home screen. Safe to call from any thread that already has a
         * background/service context (e.g. from TdLibManager's update callback).
         */
        fun updateAllWidgets(context: Context, price: String) {
            val now = System.currentTimeMillis()

            context.getSharedPreferences(PREFS_NAME, Context.MODE_PRIVATE).edit()
                .putString(KEY_LAST_PRICE, price)
                .putLong(KEY_LAST_UPDATED_AT, now)
                .apply()

            val appWidgetManager = AppWidgetManager.getInstance(context)
            val ids = appWidgetManager.getAppWidgetIds(
                android.content.ComponentName(context, GasPriceWidgetProvider::class.java)
            )
            if (ids.isEmpty()) return

            val remoteViews = buildRemoteViews(context, price, now)
            for (id in ids) {
                appWidgetManager.updateAppWidget(id, remoteViews)
            }
        }

        private fun buildRemoteViews(context: Context, price: String?, updatedAt: Long): RemoteViews {
            val views = RemoteViews(context.packageName, R.layout.widget_gas_price)
            views.setTextViewText(
                R.id.widgetPrice,
                price ?: context.getString(R.string.widget_price_placeholder)
            )

            val updatedText = if (updatedAt > 0) {
                val timeFormat = SimpleDateFormat("dd/MM HH:mm", Locale.getDefault())
                context.getString(R.string.widget_updated_at, timeFormat.format(Date(updatedAt)))
            } else {
                context.getString(R.string.widget_updated_placeholder)
            }
            views.setTextViewText(R.id.widgetUpdatedAt, updatedText)
            return views
        }
    }
}
