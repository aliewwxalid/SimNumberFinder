package com.example.simnumberfinder

import android.Manifest
import android.app.Activity
import android.content.ClipData
import android.content.ClipboardManager
import android.content.Context
import android.content.pm.PackageManager
import android.os.Build
import android.os.Bundle
import android.telephony.SubscriptionManager
import android.view.Gravity
import android.widget.Button
import android.widget.LinearLayout
import android.widget.TextView
import android.widget.Toast

class MainActivity : Activity() {
    private lateinit var resultBox: LinearLayout
    private val requestCode = 410

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        buildScreen()
        if (hasPhonePermissions()) {
            showNumbers()
        } else {
            requestPhonePermissions()
        }
    }

    private fun hasPhonePermissions(): Boolean =
        checkSelfPermission(Manifest.permission.READ_PHONE_NUMBERS) == PackageManager.PERMISSION_GRANTED &&
        checkSelfPermission(Manifest.permission.READ_PHONE_STATE) == PackageManager.PERMISSION_GRANTED

    private fun requestPhonePermissions() {
        requestPermissions(
            arrayOf(
                Manifest.permission.READ_PHONE_NUMBERS,
                Manifest.permission.READ_PHONE_STATE
            ),
            requestCode
        )
    }

    private fun buildScreen() {
        val page = LinearLayout(this).apply {
            orientation = LinearLayout.VERTICAL
            gravity = Gravity.CENTER_HORIZONTAL
            setPadding(28, 48, 28, 28)
            setBackgroundColor(0xFFF4F6FA.toInt())
        }

        val title = TextView(this).apply {
            text = "SIM Number Finder"
            textSize = 26f
            setTextColor(0xFF172033.toInt())
            gravity = Gravity.CENTER
        }
        page.addView(title, matchWrap())

        val subtitle = TextView(this).apply {
            text = "Номер телефона установленной SIM-карты"
            textSize = 15f
            setTextColor(0xFF657087.toInt())
            gravity = Gravity.CENTER
            setPadding(0, 12, 0, 28)
        }
        page.addView(subtitle, matchWrap())

        resultBox = LinearLayout(this).apply {
            orientation = LinearLayout.VERTICAL
            setPadding(18, 18, 18, 18)
            setBackgroundColor(0xFFFFFFFF.toInt())
        }
        page.addView(
            resultBox,
            LinearLayout.LayoutParams(
                LinearLayout.LayoutParams.MATCH_PARENT,
                LinearLayout.LayoutParams.WRAP_CONTENT
            )
        )

        val refresh = Button(this).apply {
            text = "Обновить"
            setOnClickListener {
                if (hasPhonePermissions()) showNumbers() else requestPhonePermissions()
            }
        }
        page.addView(
            refresh,
            LinearLayout.LayoutParams(
                LinearLayout.LayoutParams.MATCH_PARENT,
                LinearLayout.LayoutParams.WRAP_CONTENT
            ).apply { topMargin = 20 }
        )

        val note = TextView(this).apply {
            text = "Важно: Android или мобильный оператор могут не предоставлять номер SIM-карты. В таком случае приложение покажет «Номер недоступен»."
            textSize = 13f
            setTextColor(0xFF657087.toInt())
            setPadding(4, 24, 4, 0)
        }
        page.addView(note, matchWrap())
        setContentView(page)
    }

    private fun showNumbers() {
        resultBox.removeAllViews()
        if (!hasPhonePermissions()) {
            addMessage("Нет необходимых разрешений для чтения информации о SIM.")
            return
        }

        try {
            val manager = getSystemService(Context.TELEPHONY_SUBSCRIPTION_SERVICE) as SubscriptionManager
            val subscriptions = manager.activeSubscriptionInfoList.orEmpty()

            if (subscriptions.isEmpty()) {
                addMessage("Активная SIM-карта не найдена.")
                return
            }

            subscriptions.forEachIndexed { index, info ->
                val number = try {
                    if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU) {
                        manager.getPhoneNumber(info.subscriptionId)
                    } else {
                        @Suppress("DEPRECATION")
                        info.number
                    }
                } catch (_: SecurityException) {
                    ""
                }.orEmpty().trim()

                val label = info.displayName?.toString()?.takeIf { it.isNotBlank() }
                    ?: "SIM ${index + 1}"
                val shownNumber = number.takeIf { it.isNotBlank() } ?: "Номер недоступен"
                addMessage("$label\n$shownNumber")

                if (number.isNotBlank()) {
                    val copy = Button(this).apply {
                        text = "Копировать номер"
                        setOnClickListener {
                            val clipboard = getSystemService(Context.CLIPBOARD_SERVICE) as ClipboardManager
                            clipboard.setPrimaryClip(
                                ClipData.newPlainText("SIM phone number", number)
                            )
                            Toast.makeText(
                                this@MainActivity,
                                "Номер скопирован",
                                Toast.LENGTH_SHORT
                            ).show()
                        }
                    }
                    resultBox.addView(copy, matchWrap())
                }
            }
        } catch (_: SecurityException) {
            addMessage("Не удалось получить данные SIM. Проверьте разрешения.")
        } catch (_: Exception) {
            addMessage("Не удалось прочитать данные SIM на этом устройстве.")
        }
    }

    private fun addMessage(message: String) {
        val text = TextView(this).apply {
            this.text = message
            textSize = 17f
            setTextColor(0xFF172033.toInt())
            setPadding(4, 10, 4, 10)
        }
        resultBox.addView(text, matchWrap())
    }

    private fun matchWrap() = LinearLayout.LayoutParams(
        LinearLayout.LayoutParams.MATCH_PARENT,
        LinearLayout.LayoutParams.WRAP_CONTENT
    )

    override fun onRequestPermissionsResult(
        requestCode: Int,
        permissions: Array<out String>,
        grantResults: IntArray
    ) {
        super.onRequestPermissionsResult(requestCode, permissions, grantResults)
        if (requestCode == this.requestCode) {
            if (hasPhonePermissions()) {
                showNumbers()
            } else {
                resultBox.removeAllViews()
                addMessage("Разрешения не предоставлены. Разрешите доступ к данным телефона в настройках приложения.")
            }
        }
    }
}
