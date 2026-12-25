package com.example.simnumberfinder

import android.content.BroadcastReceiver
import android.content.Context
import android.content.Intent
import android.telephony.SmsManager

class SmsStatusReceiver : BroadcastReceiver() {
    override fun onReceive(context: Context, intent: Intent) {
        val delivered = intent.action == ACTION_DELIVERED
        val status = if (!delivered) {
            when (resultCode) {
                android.app.Activity.RESULT_OK -> "SMS отправлено оператору"
                SmsManager.RESULT_ERROR_GENERIC_FAILURE -> "Ошибка отправки SMS"
                SmsManager.RESULT_ERROR_NO_SERVICE -> "Нет сети для отправки SMS"
                SmsManager.RESULT_ERROR_NULL_PDU -> "Ошибка формирования SMS"
                SmsManager.RESULT_ERROR_RADIO_OFF -> "Радиомодуль выключен"
                else -> "Не удалось отправить SMS (код $resultCode)"
            }
        } else if (resultCode == android.app.Activity.RESULT_OK) {
            "SMS доставлено"
        } else {
            "Статус доставки неизвестен"
        }
        context.getSharedPreferences(PREFS, Context.MODE_PRIVATE).edit().putString(KEY_STATUS, status).apply()
        context.sendBroadcast(Intent(ACTION_STATUS_UPDATE).setPackage(context.packageName))
    }

    companion object {
        const val ACTION_SENT = "com.example.simvoicelab.SMS_SENT"
        const val ACTION_DELIVERED = "com.example.simvoicelab.SMS_DELIVERED"
        const val ACTION_STATUS_UPDATE = "com.example.simvoicelab.SMS_STATUS_UPDATE"
        const val PREFS = "sim_voice_lab"
        const val KEY_STATUS = "sms_status"
    }
}
