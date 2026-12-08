package id.vern.antigravity.service

import android.content.BroadcastReceiver
import android.content.Context
import android.content.Intent
import androidx.core.app.RemoteInput
import id.vern.antigravity.executor.CustomApiExecutor
import id.vern.antigravity.executor.EngineExecutor
import id.vern.antigravity.ui.MainActivity
import id.vern.antigravity.viewmodel.AntigravityViewModel
import java.lang.ref.WeakReference

object NotificationActionBus {
    @Volatile
    private var vmRef: WeakReference<AntigravityViewModel>? = null

    fun bind(viewModel: AntigravityViewModel) {
        vmRef = WeakReference(viewModel)
    }

    fun get(): AntigravityViewModel? = vmRef?.get()
}

/**
 * Handles inline notification replies (RemoteInput) and notification action buttons
 * (e.g., stopping active agent execution directly from the notification shade).
 */
class NotificationActionReceiver : BroadcastReceiver() {
    companion object {
        const val ACTION_QUICK_REPLY = "id.vern.antigravity.action.QUICK_REPLY"
        const val ACTION_STOP_AGENT = "id.vern.antigravity.action.STOP_AGENT"
        const val KEY_REPLY_TEXT = "key_reply_text"
        const val EXTRA_QUICK_REPLY = "extra_quick_reply"
    }

    override fun onReceive(context: Context, intent: Intent?) {
        val action = intent?.action ?: return
        when (action) {
            ACTION_QUICK_REPLY -> {
                val replyText = RemoteInput.getResultsFromIntent(intent)
                    ?.getCharSequence(KEY_REPLY_TEXT)
                    ?.toString()
                    ?.trim()
                    .orEmpty()
                AgentCompletionNotification.cancel(context)
                if (replyText.isNotEmpty()) {
                    val vm = NotificationActionBus.get()
                    if (vm != null) {
                        vm.sendMessage(context.applicationContext, replyText)
                    } else {
                        val launch = Intent(context, MainActivity::class.java).apply {
                            flags = Intent.FLAG_ACTIVITY_NEW_TASK or Intent.FLAG_ACTIVITY_SINGLE_TOP
                            putExtra(EXTRA_QUICK_REPLY, replyText)
                        }
                        context.startActivity(launch)
                    }
                }
            }
            ACTION_STOP_AGENT -> {
                TurnRecoveryManager.clearAll(context.applicationContext ?: context)
                val vm = NotificationActionBus.get()
                if (vm != null) {
                    vm.stopAiExecution()
                } else {
                    CustomApiExecutor.cancelAllTurns()
                    EngineExecutor.stopUserAgyProcesses()
                }
            }
        }
    }
}
