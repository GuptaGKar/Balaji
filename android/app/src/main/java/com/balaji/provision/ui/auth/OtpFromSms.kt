package com.balaji.provision.ui.auth

import android.app.Activity
import android.content.BroadcastReceiver
import android.content.Context
import android.content.Intent
import android.content.IntentFilter
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.ui.platform.LocalContext
import androidx.core.content.ContextCompat
import androidx.core.content.IntentCompat
import com.google.android.gms.auth.api.phone.SmsRetriever
import com.google.android.gms.common.api.CommonStatusCodes
import com.google.android.gms.common.api.Status

/** The six digits standing alone in [message]. */
internal fun otpIn(message: String?): String? =
    message?.let { Regex("(?<!\\d)\\d{6}(?!\\d)").find(it)?.value }

/**
 * Offers to fill in the code from the store's SMS. Android itself asks the customer, shows them the
 * one message, and hands over only that one if they agree; the app has no permission to read
 * messages. Phones without Google services simply never offer it. [request] changes with every
 * code sent, because one question covers one message.
 */
@Composable
internal fun OtpFromSms(request: Int, onCode: (String) -> Unit) {
    val context = LocalContext.current
    val fill by rememberUpdatedState(onCode)
    val ask = rememberLauncherForActivityResult(ActivityResultContracts.StartActivityForResult()) { result ->
        if (result.resultCode == Activity.RESULT_OK) {
            otpIn(result.data?.getStringExtra(SmsRetriever.EXTRA_SMS_MESSAGE))?.let { fill(it) }
        }
    }
    DisposableEffect(request) {
        val receiver = object : BroadcastReceiver() {
            override fun onReceive(context: Context, intent: Intent) {
                if (intent.action != SmsRetriever.SMS_RETRIEVED_ACTION) return
                val status = IntentCompat.getParcelableExtra(intent, SmsRetriever.EXTRA_STATUS, Status::class.java)
                if (status?.statusCode != CommonStatusCodes.SUCCESS) return
                val question = IntentCompat.getParcelableExtra(
                    intent, SmsRetriever.EXTRA_CONSENT_INTENT, Intent::class.java
                ) ?: return
                runCatching { ask.launch(question) }
            }
        }
        // Only Google Play services may send this broadcast.
        ContextCompat.registerReceiver(
            context,
            receiver,
            IntentFilter(SmsRetriever.SMS_RETRIEVED_ACTION),
            SmsRetriever.SEND_PERMISSION,
            null,
            ContextCompat.RECEIVER_EXPORTED
        )
        runCatching { SmsRetriever.getClient(context).startSmsUserConsent(null) }
        onDispose { runCatching { context.unregisterReceiver(receiver) } }
    }
}
