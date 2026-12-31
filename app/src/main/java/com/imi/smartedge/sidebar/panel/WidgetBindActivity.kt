package com.imi.smartedge.sidebar.panel

import android.app.Activity
import android.appwidget.AppWidgetHost
import android.appwidget.AppWidgetManager
import android.appwidget.AppWidgetProviderInfo
import android.content.Context
import android.content.Intent
import android.os.Bundle
import android.os.ResultReceiver

/** Owns a single allocation until it is committed or the picker/configuration is cancelled. */
class WidgetBindActivity : Activity() {
    private val host by lazy { AppWidgetHost(this, PANEL_HOST_ID) }
    private val manager by lazy { AppWidgetManager.getInstance(this) }
    private var id = AppWidgetManager.INVALID_APPWIDGET_ID

    /** Opening the settings of a widget already on the panel: never deletes it. */
    private val reconfigure by lazy { intent.getBooleanExtra(EXTRA_RECONFIGURE, false) }

    override fun attachBaseContext(newBase: Context) {
        super.attachBaseContext(LocaleHelper.onAttach(newBase))
    }

    override fun onCreate(state: Bundle?) {
        super.onCreate(state)
        if (state != null) {
            id = state.getInt("id", AppWidgetManager.INVALID_APPWIDGET_ID)
            return
        }
        id = intent.getIntExtra(AppWidgetManager.EXTRA_APPWIDGET_ID, AppWidgetManager.INVALID_APPWIDGET_ID)
        if (reconfigure) {
            runCatching {
                host.startAppWidgetConfigureActivityForResult(this, id, 0, RECONFIGURE, null)
            }.onFailure {
                showModernToast(getString(R.string.grid_widget_settings_failed))
                finish()
            }
            return
        }
        runCatching {
            if (manager.getAppWidgetInfo(id) != null) configure()
            else startActivityForResult(Intent(AppWidgetManager.ACTION_APPWIDGET_BIND)
                .putExtra(AppWidgetManager.EXTRA_APPWIDGET_ID, id)
                .putExtra(AppWidgetManager.EXTRA_APPWIDGET_PROVIDER,
                    intent.getParcelableExtra<android.content.ComponentName>("provider")), BIND)
        }.onFailure { cancel() }
    }

    override fun onSaveInstanceState(outState: Bundle) {
        outState.putInt("id", id)
        super.onSaveInstanceState(outState)
    }

    override fun onActivityResult(request: Int, result: Int, data: Intent?) {
        super.onActivityResult(request, result, data)
        if (reconfigure) {
            // The widget stays as it is whatever its settings screen returns.
            finish()
            return
        }
        if (result != RESULT_OK || manager.getAppWidgetInfo(id) == null) {
            cancel()
            return
        }
        runCatching {
            if (request == CONFIGURE) commit() else configure()
        }.onFailure { cancel() }
    }

    private fun configure() {
        val info = manager.getAppWidgetInfo(id) ?: return cancel()
        if (needsSetup(info)) host.startAppWidgetConfigureActivityForResult(this, id, 0, CONFIGURE, null)
        else commit()
    }

    private fun commit() {
        val info = manager.getAppWidgetInfo(id) ?: return cancel()
        if (!save(this, id, info)) return cancel()
        complete(id)
    }

    private fun cancel() {
        if (id != AppWidgetManager.INVALID_APPWIDGET_ID) {
            host.deleteAppWidgetId(id)
        }
        complete(AppWidgetManager.INVALID_APPWIDGET_ID)
    }

    @Suppress("DEPRECATION")
    private fun complete(result: Int) {
        id = AppWidgetManager.INVALID_APPWIDGET_ID
        intent.getParcelableExtra<ResultReceiver>("receiver")?.send(result, null)
        finish()
    }

    override fun onDestroy() {
        if (isFinishing && !reconfigure && id != AppWidgetManager.INVALID_APPWIDGET_ID) host.deleteAppWidgetId(id)
        super.onDestroy()
    }

    companion object {
        private const val BIND = 2
        private const val CONFIGURE = 3
        private const val RECONFIGURE = 4
        private const val EXTRA_RECONFIGURE = "reconfigure"

        /**
         * Whether adding the widget opens its settings first. Like home screens, a widget that marks
         * its settings optional is added at once; its settings stay in the widget's hold menu.
         */
        fun needsSetup(info: AppWidgetProviderInfo): Boolean {
            if (info.configure == null) return false
            if (android.os.Build.VERSION.SDK_INT >= android.os.Build.VERSION_CODES.P) {
                val optional = info.widgetFeatures and
                    (if (android.os.Build.VERSION.SDK_INT >= android.os.Build.VERSION_CODES.S)
                        AppWidgetProviderInfo.WIDGET_FEATURE_CONFIGURATION_OPTIONAL else 0)
                if (optional != 0) return false
            }
            return true
        }

        /** Opens the settings screen of a widget already on the panel. */
        fun reconfigure(context: Context, id: Int) {
            context.startActivity(Intent(context, WidgetBindActivity::class.java)
                .putExtra(AppWidgetManager.EXTRA_APPWIDGET_ID, id)
                .putExtra(EXTRA_RECONFIGURE, true)
                .addFlags(Intent.FLAG_ACTIVITY_NEW_TASK or Intent.FLAG_ACTIVITY_MULTIPLE_TASK))
        }

        private fun save(context: Context, id: Int, info: AppWidgetProviderInfo): Boolean {
            if (PanelGridStore(context).addWidget(id, info)) return true
            context.showModernToast(context.getString(R.string.grid_no_widget_space))
            return false
        }

        // Only hand ownership of the ID to an activity when Android needs user input.
        fun add(context: Context, host: AppWidgetHost, info: AppWidgetProviderInfo, receiver: ResultReceiver): Boolean {
            val id = host.allocateAppWidgetId()
            try {
                val bound = AppWidgetManager.getInstance(context).bindAppWidgetIdIfAllowed(id, info.provider)
                if (bound && !needsSetup(info)) {
                    if (save(context, id, info)) receiver.send(id, null)
                    else host.deleteAppWidgetId(id)
                    return false
                }
                context.startActivity(Intent(context, WidgetBindActivity::class.java)
                    .putExtra(AppWidgetManager.EXTRA_APPWIDGET_ID, id)
                    .putExtra("provider", info.provider)
                    .putExtra("receiver", receiver)
                    .addFlags(Intent.FLAG_ACTIVITY_NEW_TASK or Intent.FLAG_ACTIVITY_MULTIPLE_TASK))
                return true
            } catch (e: RuntimeException) {
                host.deleteAppWidgetId(id)
                android.util.Log.w("WidgetBind", "Could not add widget", e)
                return false
            }
        }
    }
}
