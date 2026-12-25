package com.example.simnumberfinder

import androidx.compose.animation.AnimatedContent
import androidx.compose.animation.animateColorAsState
import androidx.compose.animation.ExperimentalAnimationApi
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.slideInHorizontally
import androidx.compose.animation.slideOutHorizontally
import androidx.compose.animation.togetherWith
import androidx.compose.animation.core.animateDpAsState
import androidx.compose.animation.core.spring
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.unit.IntOffset
import androidx.compose.foundation.gestures.detectHorizontalDragGestures
import android.Manifest
import android.app.PendingIntent
import android.content.BroadcastReceiver
import android.content.Context
import android.content.Intent
import android.content.IntentFilter
import android.content.pm.PackageManager
import android.media.AudioAttributes
import android.media.MediaPlayer
import android.net.Uri
import android.os.Build
import android.os.Bundle
import android.provider.OpenableColumns
import android.telephony.PhoneStateListener
import android.telephony.SmsManager
import android.telephony.SubscriptionManager
import android.telephony.TelephonyCallback
import android.telephony.TelephonyManager
import androidx.activity.ComponentActivity
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.compose.setContent
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.res.painterResource
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.ui.platform.LocalView
import androidx.compose.ui.window.Dialog
import androidx.compose.ui.window.DialogProperties
import androidx.compose.ui.window.DialogWindowProvider
import androidx.compose.runtime.SideEffect
import androidx.compose.ui.draw.clip
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.core.content.ContextCompat
import kotlinx.coroutines.delay
import java.util.concurrent.Executor

class MainActivity : ComponentActivity() {
    private var mediaPlayer: MediaPlayer? = null
    private var stateCallback: TelephonyCallback? = null
    private var legacyListener: PhoneStateListener? = null
    private val callState = mutableIntStateOf(TelephonyManager.CALL_STATE_IDLE)
    private val smsStatus = mutableStateOf("Ожидание отправки")
    private val showSmsPromptDialog = mutableStateOf(false)
    private val showSmsGuideDialog = mutableStateOf(false)
    private val selectedGuideStep = mutableIntStateOf(0)
    private val statusReceiver = object : BroadcastReceiver() {
        override fun onReceive(context: Context?, intent: Intent?) {
            smsStatus.value = getSharedPreferences(SmsStatusReceiver.PREFS, MODE_PRIVATE)
                .getString(SmsStatusReceiver.KEY_STATUS, "Ожидание отправки") ?: "Ожидание отправки"
        }
    }

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        ContextCompat.registerReceiver(this, statusReceiver, IntentFilter(SmsStatusReceiver.ACTION_STATUS_UPDATE), ContextCompat.RECEIVER_NOT_EXPORTED)
        setContent { SimVoiceLabScreen(
            callState = callState.intValue,
            smsStatus = smsStatus.value,
            showSmsPromptDialog = showSmsPromptDialog,
            showSmsGuideDialog = showSmsGuideDialog,
            selectedGuideStep = selectedGuideStep,
            onSendSms = ::sendSms,
            onPlay = ::playAudio,
            onPause = { mediaPlayer?.pause() },
            onStop = ::stopAudio,
            onCall = ::placeCall,
            onDial = ::openDialer,
            onRefreshSim = {}
        ) }
    }

    override fun onResume() {
        super.onResume()
        if (ContextCompat.checkSelfPermission(this, Manifest.permission.SEND_SMS) == PackageManager.PERMISSION_GRANTED) {
            showSmsPromptDialog.value = false
            showSmsGuideDialog.value = false
            smsStatus.value = "Разрешение SMS выдано"
        }
    }

    override fun onStart() {
        super.onStart()
        if (ContextCompat.checkSelfPermission(this, Manifest.permission.READ_PHONE_STATE) == PackageManager.PERMISSION_GRANTED) {
            val tm = getSystemService(TELEPHONY_SERVICE) as TelephonyManager
            if (Build.VERSION.SDK_INT >= 31) {
                val cb = object : TelephonyCallback(), TelephonyCallback.CallStateListener {
                    override fun onCallStateChanged(state: Int) { callState.intValue = state }
                }
                stateCallback = cb
                tm.registerTelephonyCallback(mainExecutor, cb)
            } else {
                @Suppress("DEPRECATION")
                val listener = object : PhoneStateListener() {
                    @Deprecated("Deprecated in API 31")
                    override fun onCallStateChanged(state: Int, phoneNumber: String?) { callState.intValue = state }
                }
                legacyListener = listener
                @Suppress("DEPRECATION")
                tm.listen(listener, PhoneStateListener.LISTEN_CALL_STATE)
            }
        }
    }

    override fun onStop() {
        val tm = getSystemService(TELEPHONY_SERVICE) as TelephonyManager
        if (Build.VERSION.SDK_INT >= 31) stateCallback?.let { tm.unregisterTelephonyCallback(it) }
        else legacyListener?.let {
            @Suppress("DEPRECATION")
            tm.listen(it, PhoneStateListener.LISTEN_NONE)
        }
        stateCallback = null
        legacyListener = null
        super.onStop()
    }

    override fun onDestroy() {
        unregisterReceiver(statusReceiver)
        stopAudio()
        super.onDestroy()
    }

    private fun sendSms(number: String, message: String) {
        if (ContextCompat.checkSelfPermission(this, Manifest.permission.SEND_SMS) != PackageManager.PERMISSION_GRANTED) return
        try {
            val sent = PendingIntent.getBroadcast(this, 1, Intent(this, SmsStatusReceiver::class.java).setAction(SmsStatusReceiver.ACTION_SENT), PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE)
            val delivered = PendingIntent.getBroadcast(this, 2, Intent(this, SmsStatusReceiver::class.java).setAction(SmsStatusReceiver.ACTION_DELIVERED), PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE)
            val manager = if (Build.VERSION.SDK_INT >= 31) getSystemService(SmsManager::class.java) else @Suppress("DEPRECATION") SmsManager.getDefault()
            manager.sendTextMessage(number, null, message, sent, delivered)
            smsStatus.value = "SMS передано на отправку…"
        } catch (e: Exception) { smsStatus.value = "Ошибка: ${e.localizedMessage ?: "не удалось отправить"}" }
    }

    private fun placeCall(number: String) {
        if (ContextCompat.checkSelfPermission(this, Manifest.permission.CALL_PHONE) != PackageManager.PERMISSION_GRANTED) return
        try { startActivity(Intent(Intent.ACTION_CALL, Uri.parse("tel:${Uri.encode(number)}"))) }
        catch (_: Exception) { openDialer(number) }
    }

    private fun openDialer(number: String) {
        startActivity(Intent(Intent.ACTION_DIAL, Uri.parse("tel:${Uri.encode(number)}")))
    }

    private fun playAudio(uri: Uri, voiceMode: Boolean) {
        stopAudio()
        try {
            mediaPlayer = MediaPlayer().apply {
                setAudioAttributes(AudioAttributes.Builder()
                    .setUsage(if (voiceMode) AudioAttributes.USAGE_VOICE_COMMUNICATION else AudioAttributes.USAGE_MEDIA)
                    .setContentType(AudioAttributes.CONTENT_TYPE_MUSIC).build())
                setDataSource(this@MainActivity, uri)
                setOnPreparedListener { it.start() }
                setOnCompletionListener { it.seekTo(0) }
                setOnErrorListener { _, _, _ -> true }
                prepareAsync()
            }
        } catch (_: Exception) { stopAudio() }
    }

    private fun stopAudio() { mediaPlayer?.runCatching { stop(); release() }; mediaPlayer = null }
}

@OptIn(ExperimentalMaterial3Api::class)
@Composable
private fun SimVoiceLabScreen(
    callState: Int, smsStatus: String,
    showSmsPromptDialog: MutableState<Boolean>,
    showSmsGuideDialog: MutableState<Boolean>,
    selectedGuideStep: MutableIntState,
    onSendSms: (String, String) -> Unit, onPlay: (Uri, Boolean) -> Unit,
    onPause: () -> Unit, onStop: () -> Unit, onCall: (String) -> Unit,
    onDial: (String) -> Unit, onRefreshSim: () -> Unit
) {
    val context = LocalContext.current
    var number by remember { mutableStateOf("") }
    var message by remember { mutableStateOf("Проверка связи") }
    var simSlots by remember { mutableStateOf(listOf<Pair<Int, String>>()) }
    var selectedSlot by remember { mutableIntStateOf(0) }
    var simInfo by remember { mutableStateOf("Номер SIM ещё не определён") }
    var selectedUri by remember { mutableStateOf<Uri?>(null) }
    var fileName by remember { mutableStateOf("Файл не выбран") }
    var duration by remember { mutableLongStateOf(0L) }
    var autoPlay by remember { mutableStateOf(false) }
    var voiceMode by remember { mutableStateOf(false) }
    var permissionMessage by remember { mutableStateOf("") }

    val permissions = rememberLauncherForActivityResult(ActivityResultContracts.RequestMultiplePermissions()) { result ->
        permissionMessage = if (result.values.all { it }) "Разрешения получены" else "Часть разрешений не выдана. Можно использовать системные приложения."
        if (Manifest.permission.CALL_PHONE in result && result[Manifest.permission.CALL_PHONE] == true && number.isNotBlank()) {
            onCall(number.trim())
        }
        loadSimNumbers(context) { slots, info ->
            simSlots = slots; simInfo = info
            slots.getOrNull(selectedSlot)?.second?.takeIf { it.isNotBlank() }?.let { number = it }
        }
    }
    val filePicker = rememberLauncherForActivityResult(ActivityResultContracts.OpenDocument()) { uri ->
        if (uri != null) {
            selectedUri = uri
            runCatching { context.contentResolver.takePersistableUriPermission(uri, Intent.FLAG_GRANT_READ_URI_PERMISSION) }
            fileName = queryDisplayName(context, uri)
            duration = 0L
        }
    }

    LaunchedEffect(callState, autoPlay, selectedUri, voiceMode) {
        if (autoPlay && callState == TelephonyManager.CALL_STATE_OFFHOOK && selectedUri != null) {
            onPlay(selectedUri!!, voiceMode)
        }
    }

    if (showSmsPromptDialog.value) {
        AlertDialog(onDismissRequest = { showSmsPromptDialog.value = false },
            shape = RoundedCornerShape(24.dp),
            containerColor = MaterialTheme.colorScheme.surface.copy(alpha = 0.90f),
            title = { Text("Для отправки SMS требуется разрешение") },
            text = { Text("Если Android заблокировал выдачу разрешения, откройте инструкцию и включите доступ вручную.") },
            confirmButton = { TextButton(onClick = {
                showSmsPromptDialog.value = false
                selectedGuideStep.intValue = 0
                showSmsGuideDialog.value = true
            }) { Text("Разрешить") } },
            dismissButton = { TextButton(onClick = { showSmsPromptDialog.value = false }) { Text("Отмена") } })
    }
    if (showSmsGuideDialog.value) {
        SmsPermissionGuide(selectedStep = selectedGuideStep.intValue, onSelectStep = { selectedGuideStep.intValue = it },
            onClose = { showSmsGuideDialog.value = false }, onOpenSettings = {
                context.startActivity(Intent(android.provider.Settings.ACTION_APPLICATION_DETAILS_SETTINGS,
                    Uri.fromParts("package", context.packageName, null)))
            })
    }
    Scaffold(topBar = {
        TopAppBar(title = {
            Column {
                Text("SIM Voice Lab", fontWeight = FontWeight.Bold)
                Text("Инструменты SIM и аудиотестирования", style = MaterialTheme.typography.labelSmall)
            }
        })
    }) { padding ->
        Column(Modifier.fillMaxSize().padding(padding).verticalScroll(rememberScrollState()).padding(16.dp), verticalArrangement = Arrangement.spacedBy(14.dp)) {
            Card(colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surfaceVariant)) {
                Column(Modifier.padding(16.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
                    Text("SIM-КАРТА", style = MaterialTheme.typography.labelLarge, color = MaterialTheme.colorScheme.primary)
                    Text(simInfo)
                    if (simSlots.size > 1) {
                        Text("Выберите SIM")
                        Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                            simSlots.forEachIndexed { index, slot ->
                                FilterChip(selected = selectedSlot == index, onClick = {
                                    selectedSlot = index
                                    slot.second.takeIf { it.isNotBlank() }?.let { number = it }
                                }, label = { Text("SIM ${slot.first + 1}") })
                            }
                        }
                    }
                    OutlinedButton(onClick = {
                        permissions.launch(arrayOf(Manifest.permission.READ_PHONE_NUMBERS, Manifest.permission.READ_PHONE_STATE))
                    }, modifier = Modifier.fillMaxWidth()) { Text("Определить номер SIM") }
                    OutlinedTextField(value = number, onValueChange = { number = it }, label = { Text("Номер телефона") }, placeholder = { Text("+49…") }, modifier = Modifier.fillMaxWidth(), singleLine = true)
                    Text("Если оператор не сохранил номер на SIM, введите его вручную.", style = MaterialTheme.typography.bodySmall)
                    if (permissionMessage.isNotBlank()) Text(permissionMessage, style = MaterialTheme.typography.bodySmall)
                }
            }

            Card {
                Column(Modifier.padding(16.dp), verticalArrangement = Arrangement.spacedBy(10.dp)) {
                    Text("СООБЩЕНИЯ", style = MaterialTheme.typography.labelLarge, color = MaterialTheme.colorScheme.primary)
                    OutlinedTextField(value = message, onValueChange = { message = it }, label = { Text("Текст SMS") }, modifier = Modifier.fillMaxWidth(), minLines = 2)
                    Button(onClick = {
                        if (ContextCompat.checkSelfPermission(context, Manifest.permission.SEND_SMS) == PackageManager.PERMISSION_GRANTED) onSendSms(number.trim(), message)
                        else showSmsPromptDialog.value = true
                    }, enabled = number.isNotBlank() && message.isNotBlank(), modifier = Modifier.fillMaxWidth()) { Text("Отправить SMS") }
                    OutlinedButton(onClick = {
                        context.startActivity(Intent(Intent.ACTION_SENDTO, Uri.parse("smsto:${Uri.encode(number)}")).putExtra("sms_body", message))
                    }, enabled = number.isNotBlank(), modifier = Modifier.fillMaxWidth()) { Text("Открыть SMS-приложение") }
                    Text("Статус: $smsStatus", style = MaterialTheme.typography.bodySmall)
                }
            }

            Card {
                Column(Modifier.padding(16.dp), verticalArrangement = Arrangement.spacedBy(10.dp)) {
                    Text("ЗВОНКИ", style = MaterialTheme.typography.labelLarge, color = MaterialTheme.colorScheme.primary)
                    val stateText = when (callState) {
                        TelephonyManager.CALL_STATE_RINGING -> "Входящий вызов"
                        TelephonyManager.CALL_STATE_OFFHOOK -> "Вызов активен"
                        else -> "Нет активного вызова"
                    }
                    Text("Состояние: $stateText")
                    Button(onClick = {
                        if (ContextCompat.checkSelfPermission(context, Manifest.permission.CALL_PHONE) == PackageManager.PERMISSION_GRANTED) {
                            onCall(number.trim())
                        } else {
                            permissions.launch(arrayOf(Manifest.permission.CALL_PHONE))
                        }
                    }, enabled = number.isNotBlank(), modifier = Modifier.fillMaxWidth()) { Text("Позвонить") }
                    OutlinedButton(onClick = { onDial(number.trim()) }, enabled = number.isNotBlank(), modifier = Modifier.fillMaxWidth()) { Text("Открыть номеронабиратель") }
                }
            }

            Card {
                Column(Modifier.padding(16.dp), verticalArrangement = Arrangement.spacedBy(10.dp)) {
                    Text("АУДИОТЕСТ", style = MaterialTheme.typography.labelLarge, color = MaterialTheme.colorScheme.primary)
                    Text(fileName, fontWeight = FontWeight.Medium)
                    OutlinedButton(onClick = { filePicker.launch(arrayOf("audio/mpeg", "video/mp4")) }, modifier = Modifier.fillMaxWidth()) { Text("Выбрать MP3 или MP4") }
                    Text(if (duration > 0) "Длительность: ${duration / 1000 / 60}:${(duration / 1000 % 60).toString().padStart(2, '0')}" else "Длительность будет доступна после подготовки аудио", style = MaterialTheme.typography.bodySmall)
                    Row(horizontalArrangement = Arrangement.spacedBy(8.dp), modifier = Modifier.fillMaxWidth()) {
                        Button(onClick = { selectedUri?.let { onPlay(it, voiceMode) } }, enabled = selectedUri != null, modifier = Modifier.weight(1f)) { Text("Play") }
                        OutlinedButton(onClick = onPause, modifier = Modifier.weight(1f)) { Text("Pause") }
                        OutlinedButton(onClick = onStop, modifier = Modifier.weight(1f)) { Text("Stop") }
                    }
                    Row(verticalAlignment = Alignment.CenterVertically) {
                        Checkbox(checked = autoPlay, onCheckedChange = { autoPlay = it })
                        Text("Автовоспроизведение при активном звонке")
                    }
                    Row(verticalAlignment = Alignment.CenterVertically) {
                        Checkbox(checked = voiceMode, onCheckedChange = { voiceMode = it })
                        Text("Режим аудио: голосовая связь")
                    }
                    Text("Ограничение Android: аудио воспроизводится локально на устройстве и не подмешивается в исходящий канал сотового вызова.", style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.error)
                }
            }
            Text("SIM Voice Lab • Версия 1.0.0", style = MaterialTheme.typography.labelSmall, modifier = Modifier.align(Alignment.CenterHorizontally))
        }
    }
}

@OptIn(ExperimentalAnimationApi::class)
@Composable
private fun SmsPermissionGuide(
    selectedStep: Int,
    onSelectStep: (Int) -> Unit,
    onClose: () -> Unit,
    onOpenSettings: () -> Unit
) {
    val haptics = androidx.compose.ui.platform.LocalHapticFeedback.current
    val blue = Color(0xFF0A84FF)
    val inactiveBlue = Color(0x550A84FF)
    val slideSpring = spring<IntOffset>(dampingRatio = 0.82f, stiffness = 360f)
    val fadeSpring = spring<Float>(dampingRatio = 0.82f, stiffness = 360f)

    AlertDialog(
        onDismissRequest = onClose,
        shape = RoundedCornerShape(24.dp),
        containerColor = MaterialTheme.colorScheme.surface.copy(alpha = 0.94f),
        title = {
            Text("Доступ к смс запрещен принудительно системой андроид, как убрать это?")
        },
        text = {
            Column(
                modifier = Modifier.fillMaxWidth(),
                verticalArrangement = Arrangement.spacedBy(12.dp),
                horizontalAlignment = Alignment.CenterHorizontally
            ) {
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.Center,
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    (0..1).forEach { index ->
                        val active = selectedStep == index
                        val indicatorWidth by animateDpAsState(
                            targetValue = if (active) 24.dp else 8.dp,
                            animationSpec = spring(dampingRatio = 0.68f, stiffness = 380f),
                            label = "sms_step_width_$index"
                        )
                        val indicatorColor by animateColorAsState(
                            targetValue = if (active) blue else inactiveBlue,
                            animationSpec = spring(dampingRatio = 0.68f, stiffness = 380f),
                            label = "sms_step_color_$index"
                        )
                        Box(
                            modifier = Modifier
                                .size(width = 36.dp, height = 36.dp)
                                .clickable {
                                    haptics.performHapticFeedback(
                                        androidx.compose.ui.hapticfeedback.HapticFeedbackType.TextHandleMove
                                    )
                                    onSelectStep(index)
                                },
                            contentAlignment = Alignment.Center
                        ) {
                            Box(
                                modifier = Modifier
                                    .size(width = indicatorWidth, height = 8.dp)
                                    .clip(CircleShape)
                                    .background(indicatorColor)
                            )
                        }
                    }
                }

                AnimatedContent(
                    targetState = selectedStep,
                    transitionSpec = {
                        if (targetState > initialState) {
                            (slideInHorizontally(animationSpec = slideSpring) { it } +
                                fadeIn(animationSpec = fadeSpring)) togetherWith
                                (slideOutHorizontally(animationSpec = slideSpring) { -it } +
                                    fadeOut(animationSpec = fadeSpring))
                        } else {
                            (slideInHorizontally(animationSpec = transitionSpring) { -it } +
                                fadeIn(animationSpec = transitionSpring)) togetherWith
                                (slideOutHorizontally(animationSpec = transitionSpring) { it } +
                                    fadeOut(animationSpec = transitionSpring))
                        }
                    },
                    label = "sms_guide_step"
                ) { step ->
                    Column(
                        modifier = Modifier
                            .fillMaxWidth()
                            .pointerInput(step) {
                                var dragDistance = 0f
                                detectHorizontalDragGestures(
                                    onHorizontalDrag = { change, amount ->
                                        dragDistance += amount
                                        change.consume()
                                    },
                                    onDragEnd = {
                                        when {
                                            dragDistance < -48f && step == 0 -> onSelectStep(1)
                                            dragDistance > 48f && step == 1 -> onSelectStep(0)
                                        }
                                    },
                                    onDragCancel = { dragDistance = 0f }
                                )
                            },
                        horizontalAlignment = Alignment.CenterHorizontally,
                        verticalArrangement = Arrangement.spacedBy(10.dp)
                    ) {
                        Box(
                            modifier = Modifier
                                .fillMaxWidth()
                                .height(260.dp)
                                .clip(RoundedCornerShape(16.dp)),
                            contentAlignment = Alignment.Center
                        ) {
                            Image(
                                painter = painterResource(
                                    if (step == 0) R.drawable.sms_step_1 else R.drawable.sms_step_2
                                ),
                                contentDescription = "Скриншот шага ${step + 1}",
                                contentScale = ContentScale.Fit,
                                modifier = Modifier.fillMaxSize()
                            )
                        }
                        Text(
                            if (step == 0) {
                                "Шаг 1. Откройте «Расширенные настройки» и включите «Разрешить запрещенные настройки»."
                            } else {
                                "Шаг 2. Откройте «Разрешение \\"SMS\\"» для SIM Voice Lab и выберите «Разрешить»."
                            }
                        )
                    }
                }
            }
        },
        confirmButton = {
            TextButton(onClick = onOpenSettings) {
                Text("Открыть настройки приложения")
            }
        },
        dismissButton = {
            TextButton(onClick = onClose) { Text("Закрыть") }
        }
    )
}

private fun loadSimNumbers(context: Context, callback: (List<Pair<Int, String>>, String) -> Unit) {
    if (ContextCompat.checkSelfPermission(context, Manifest.permission.READ_PHONE_STATE) != PackageManager.PERMISSION_GRANTED ||
        ContextCompat.checkSelfPermission(context, Manifest.permission.READ_PHONE_NUMBERS) != PackageManager.PERMISSION_GRANTED) {
        callback(emptyList(), "Нужны разрешения на чтение состояния телефона и номера SIM.")
        return
    }
    try {
        val manager = context.getSystemService(SubscriptionManager::class.java)
        val active = manager.activeSubscriptionInfoList.orEmpty()
        val slots = active.map { info ->
            val number = if (Build.VERSION.SDK_INT >= 33) manager.getPhoneNumber(info.subscriptionId).orEmpty()
            else {
                @Suppress("DEPRECATION")
                (context.getSystemService(Context.TELEPHONY_SERVICE) as TelephonyManager)
                    .createForSubscriptionId(info.subscriptionId).line1Number.orEmpty()
            }
            info.simSlotIndex to number
        }
        callback(slots, if (slots.isEmpty()) "Активная SIM-карта не найдена." else if (slots.all { it.second.isBlank() }) "SIM найдена, но оператор не предоставил номер. Введите его вручную." else "Найдена активная SIM-карта.")
    } catch (e: SecurityException) { callback(emptyList(), "Нет разрешения на чтение SIM.") }
    catch (e: Exception) { callback(emptyList(), "Не удалось прочитать SIM: ${e.localizedMessage}") }
}

private fun queryDisplayName(context: Context, uri: Uri): String {
    context.contentResolver.query(uri, arrayOf(OpenableColumns.DISPLAY_NAME), null, null, null)?.use { cursor ->
        if (cursor.moveToFirst()) return cursor.getString(0) ?: "Выбранный файл"
    }
    return uri.lastPathSegment ?: "Выбранный файл"
}
