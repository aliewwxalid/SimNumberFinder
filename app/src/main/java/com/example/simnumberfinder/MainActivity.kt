package com.example.simnumberfinder

import android.Manifest
import android.app.Activity
import android.app.AlertDialog
import android.content.ClipData
import android.content.ClipboardManager
import android.content.Context
import android.content.Intent
import android.content.pm.PackageManager
import android.graphics.Color
import android.graphics.Typeface
import android.graphics.drawable.GradientDrawable
import android.media.MediaPlayer
import android.net.Uri
import android.os.Build
import android.os.Bundle
import android.telephony.SubscriptionManager
import android.view.Gravity
import android.view.View
import android.view.ViewGroup
import android.widget.Button
import android.widget.EditText
import android.widget.LinearLayout
import android.widget.ScrollView
import android.widget.TextView
import android.widget.VideoView
import android.speech.tts.TextToSpeech
import android.widget.Toast
import java.util.Locale

class MainActivity : Activity(), TextToSpeech.OnInitListener {
    private lateinit var resultBox: LinearLayout
    private lateinit var phoneInput: EditText
    private lateinit var messageInput: EditText
    private lateinit var tts: TextToSpeech
    private var ttsReady = false
    private var player: MediaPlayer? = null
    private val requestCode = 410
    private val mediaRequestCode = 411
    private val bg = Color.rgb(10, 15, 29)
    private val panel = Color.rgb(22, 30, 49)
    private val accent = Color.rgb(126, 158, 204)
    private val buttonSurface = Color.rgb(37, 47, 65)
    private val primaryText = Color.rgb(240, 245, 255)
    private val mutedText = Color.rgb(155, 169, 195)

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        tts = TextToSpeech(this, this)
        buildScreen()
        if (hasPhonePermissions()) showNumbers() else requestPhonePermissions()
    }

    override fun onInit(status: Int) {
        ttsReady = status == TextToSpeech.SUCCESS
        if (ttsReady) tts.language = Locale.getDefault()
    }

    private fun hasPhonePermissions() =
        checkSelfPermission(Manifest.permission.READ_PHONE_NUMBERS) == PackageManager.PERMISSION_GRANTED &&
        checkSelfPermission(Manifest.permission.READ_PHONE_STATE) == PackageManager.PERMISSION_GRANTED

    private fun requestPhonePermissions() {
        requestPermissions(arrayOf(
            Manifest.permission.READ_PHONE_NUMBERS,
            Manifest.permission.READ_PHONE_STATE
        ), requestCode)
    }

    private fun buildScreen() {
        val page = LinearLayout(this).apply {
            orientation = LinearLayout.VERTICAL
            setPadding(18, 22, 18, 24)
            setBackgroundColor(bg)
        }
        val scroll = ScrollView(this).apply { addView(page) }

        val brandRow = LinearLayout(this).apply {
            orientation = LinearLayout.HORIZONTAL
            gravity = Gravity.CENTER_VERTICAL
        }
        val avatar = TextView(this).apply {
            text = "♫"
            textSize = 23f
            gravity = Gravity.CENTER
            setTextColor(Color.WHITE)
            typeface = Typeface.create("sans-serif", Typeface.BOLD)
            background = rounded(accent, 16)
        }
        brandRow.addView(avatar, LinearLayout.LayoutParams(48, 48))
        val header = TextView(this).apply {
            text = "SIM VOICE LAB"
            textSize = 12f
            letterSpacing = 0.18f
            setTextColor(accent)
            typeface = Typeface.DEFAULT_BOLD
            gravity = Gravity.CENTER_VERTICAL
            setPadding(12, 0, 0, 0)
        }
        brandRow.addView(header, LinearLayout.LayoutParams(0, 48, 1f))
        page.addView(brandRow, matchWrap())

        val title = TextView(this).apply {
            text = "Звук. Голос.\nЭксперименты."
            textSize = 28f
            setTextColor(primaryText)
            typeface = Typeface.create("sans-serif", Typeface.BOLD)
            setPadding(0, 10, 0, 6)
        }
        page.addView(title, matchWrap())
        page.addView(label("SIM-карты и быстрые действия — всё в одном месте."), matchWrap())

        val simCard = card()
        simCard.addView(sectionTitle("ИНФОРМАЦИЯ О SIM"))
        resultBox = LinearLayout(this).apply { orientation = LinearLayout.VERTICAL }
        simCard.addView(resultBox, matchWrap())
        simCard.addView(actionButton("Обновить данные SIM", buttonSurface) {
            if (hasPhonePermissions()) showNumbers() else requestPhonePermissions()
        }, matchWrap())
        page.addView(simCard, matchWrap())

        val actions = card()
        actions.addView(sectionTitle("СООБЩЕНИЕ И ЗВОНОК"))
        phoneInput = editField("Номер телефона")
        actions.addView(phoneInput, matchWrap())
        messageInput = editField("Текст сообщения или фраза для озвучивания", multiline = true)
        actions.addView(messageInput, matchWrap())
        actions.addView(actionButton("Открыть SMS", buttonSurface) { composeSms() }, matchWrap())
        actions.addView(actionButton("Открыть набор номера", buttonSurface) { openDialer() }, matchWrap())
        actions.addView(actionButton("Прослушать текст", buttonSurface) { speakText() }, matchWrap())
        page.addView(actions, matchWrap())

        val media = card()
        media.addView(sectionTitle("МЕДИАФАЙЛЫ"))
        media.addView(label("Выбери аудио- или видеофайл на устройстве. Воспроизведение запускается только по твоему нажатию."), matchWrap())
        media.addView(actionButton("Выбрать MP3 / MP4", buttonSurface) { chooseMedia() }, matchWrap())
        page.addView(media, matchWrap())

        val footer = TextView(this).apply {
            text = "Открытый исходный код  ↗\n github.com/aliewwxalid/SimNumberFinder"
            textSize = 12f
            gravity = Gravity.CENTER
            setTextColor(accent)
            setPadding(8, 24, 8, 12)
            setOnClickListener {
                openUrl("https://github.com/aliewwxalid/SimNumberFinder")
            }
        }
        page.addView(footer, matchWrap())
        setContentView(scroll)
    }

    private fun showNumbers() {
        resultBox.removeAllViews()
        if (!hasPhonePermissions()) {
            resultBox.addView(label("Нет разрешения на чтение информации о SIM."), matchWrap())
            return
        }
        try {
            val manager = getSystemService(Context.TELEPHONY_SUBSCRIPTION_SERVICE) as SubscriptionManager
            val subscriptions = manager.activeSubscriptionInfoList.orEmpty()
            if (subscriptions.isEmpty()) {
                resultBox.addView(label("Активная SIM-карта не найдена."), matchWrap())
                return
            }
            var firstDetectedNumber: String? = null
            subscriptions.forEachIndexed { index, info ->
                val number = try {
                    if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU) {
                        manager.getPhoneNumber(info.subscriptionId)
                    } else {
                        @Suppress("DEPRECATION")
                        info.number
                    }
                } catch (_: Exception) { "" }.orEmpty().trim()
                val name = info.displayName?.toString()?.takeIf { it.isNotBlank() } ?: "SIM ${index + 1}"
                if (number.isNotBlank() && firstDetectedNumber == null) firstDetectedNumber = number
                val shown = if (number.isBlank()) "Номер недоступен" else number
                val line = TextView(this).apply {
                    text = "$name\n$shown"
                    textSize = 16f
                    setTextColor(primaryText)
                    setPadding(0, 12, 0, 12)
                }
                resultBox.addView(line, matchWrap())
                if (number.isNotBlank()) {
                    resultBox.addView(actionButton("Копировать номер", panel) {
                        val clipboard = getSystemService(Context.CLIPBOARD_SERVICE) as ClipboardManager
                        clipboard.setPrimaryClip(ClipData.newPlainText("SIM phone number", number))
                        toast("Номер скопирован")
                    }, matchWrap())
                }
            }
            if (phoneInput.text.isNullOrBlank() && !firstDetectedNumber.isNullOrBlank()) {
                phoneInput.setText(firstDetectedNumber)
            }
        } catch (_: Exception) {
            resultBox.addView(label("Не удалось прочитать данные SIM. Проверь разрешения."), matchWrap())
        }
    }

    private fun composeSms() {
        val number = phoneInput.text.toString().trim()
        val message = messageInput.text.toString()
        if (number.isBlank()) { toast("Сначала введи номер"); return }
        val intent = Intent(Intent.ACTION_SENDTO, Uri.fromParts("smsto", number, null)).apply {
            putExtra("sms_body", message)
        }
        launchSafely(intent, "Не найдено приложение для SMS")
    }

    private fun openDialer() {
        val number = phoneInput.text.toString().trim()
        if (number.isBlank()) { toast("Сначала введи номер"); return }
        launchSafely(Intent(Intent.ACTION_DIAL, Uri.fromParts("tel", number, null)), "Не удалось открыть набор номера")
    }

    private fun speakText() {
        val text = messageInput.text.toString().trim()
        if (text.isBlank()) { toast("Введи текст для озвучивания"); return }
        if (!ttsReady) { toast("Синтез речи пока недоступен"); return }
        tts.speak(text, TextToSpeech.QUEUE_FLUSH, null, "preview-utterance")
    }

    private fun chooseMedia() {
        val intent = Intent(Intent.ACTION_OPEN_DOCUMENT).apply {
            addCategory(Intent.CATEGORY_OPENABLE)
            type = "*/*"
            putExtra(Intent.EXTRA_MIME_TYPES, arrayOf("audio/*", "video/mp4"))
        }
        startActivityForResult(intent, mediaRequestCode)
    }

    @Deprecated("Handled for compatibility with the current minimal project")
    override fun onActivityResult(requestCode: Int, resultCode: Int, data: Intent?) {
        super.onActivityResult(requestCode, resultCode, data)
        if (requestCode != mediaRequestCode || resultCode != RESULT_OK) return
        val uri = data?.data ?: return
        val type = contentResolver.getType(uri).orEmpty()
        if (type.startsWith("video/")) playVideo(uri) else playAudio(uri)
    }

    private fun playAudio(uri: Uri) {
        try {
            player?.release()
            player = MediaPlayer().apply {
                setDataSource(this@MainActivity, uri)
                setOnCompletionListener { it.release(); if (player === it) player = null }
                setOnErrorListener { mp, _, _ -> mp.release(); player = null; toast("Не удалось воспроизвести файл"); true }
                prepare()
                start()
            }
            toast("Воспроизведение аудио запущено")
        } catch (_: Exception) {
            toast("Не удалось открыть аудиофайл")
        }
    }

    private fun playVideo(uri: Uri) {
        val video = VideoView(this)
        val dialog = AlertDialog.Builder(this)
            .setTitle("Воспроизведение видео")
            .setView(video)
            .setPositiveButton("Закрыть") { _, _ -> video.stopPlayback() }
            .create()
        video.setVideoURI(uri)
        video.setOnPreparedListener { it.isLooping = false; video.start() }
        dialog.setOnDismissListener { video.stopPlayback() }
        dialog.show()
    }

    private fun launchSafely(intent: Intent, error: String) {
        try { startActivity(intent) } catch (_: Exception) { toast(error) }
    }

    private fun openUrl(url: String) {
        launchSafely(Intent(Intent.ACTION_VIEW, Uri.parse(url)), "Не удалось открыть ссылку")
    }

    private fun card() = LinearLayout(this).apply {
        orientation = LinearLayout.VERTICAL
        setPadding(16, 16, 16, 16)
        background = rounded(panel, 18)
        val lp = LinearLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT)
        lp.topMargin = 18
        layoutParams = lp
    }

    private fun sectionTitle(value: String) = TextView(this).apply {
        text = value
        textSize = 11f
        letterSpacing = 0.14f
        typeface = Typeface.DEFAULT_BOLD
        setTextColor(accent)
        setPadding(0, 0, 0, 12)
    }

    private fun label(value: String) = TextView(this).apply {
        text = value
        textSize = 14f
        setTextColor(mutedText)
        setPadding(0, 4, 0, 10)
    }

    private fun editField(hintText: String, multiline: Boolean = false) = EditText(this).apply {
        hint = hintText
        textSize = 15f
        setTextColor(primaryText)
        setHintTextColor(mutedText)
        setPadding(14, 12, 14, 12)
        background = rounded(Color.rgb(12, 19, 34), 14)
        if (multiline) {
            minLines = 3
            gravity = Gravity.TOP
        } else {
            setSingleLine(true)
        }
        val lp = LinearLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT)
        lp.bottomMargin = 10
        layoutParams = lp
    }

    private fun actionButton(value: String, color: Int, action: () -> Unit) = Button(this).apply {
        text = value
        isAllCaps = false
        textSize = 14f
        setTextColor(primaryText)
        background = rounded(buttonSurface, 16)
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.LOLLIPOP) {
            backgroundTintList = null
            stateListAnimator = null
        }
        elevation = 0f
        minHeight = 52
        setPadding(16, 12, 16, 12)
        setOnClickListener { action() }
        val lp = LinearLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT)
        lp.topMargin = 8
        layoutParams = lp
    }

    private fun rounded(color: Int, radius: Int) = GradientDrawable().apply {
        setColor(color)
        cornerRadius = radius.toFloat()
    }

    private fun matchWrap() = LinearLayout.LayoutParams(
        ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT
    )

    private fun toast(value: String) = Toast.makeText(this, value, Toast.LENGTH_SHORT).show()

    override fun onRequestPermissionsResult(
        requestCode: Int, permissions: Array<out String>, grantResults: IntArray
    ) {
        super.onRequestPermissionsResult(requestCode, permissions, grantResults)
        if (requestCode == this.requestCode) {
            if (hasPhonePermissions()) showNumbers()
            else {
                resultBox.removeAllViews()
                resultBox.addView(label("Разрешения не предоставлены. Данные SIM не будут показаны."), matchWrap())
            }
        }
    }

    override fun onDestroy() {
        player?.release()
        player = null
        if (::tts.isInitialized) { tts.stop(); tts.shutdown() }
        super.onDestroy()
    }
}
