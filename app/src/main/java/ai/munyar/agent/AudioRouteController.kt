package ai.munyar.agent

import android.content.BroadcastReceiver
import android.content.Context
import android.content.Intent
import android.content.IntentFilter
import android.media.AudioDeviceCallback
import android.media.AudioDeviceInfo
import android.media.AudioManager
import android.os.Build
import android.os.Handler
import android.os.Looper

/**
 * Owns Android communication routing for the lifetime of one voice session.
 * Bluetooth is treated as a duplex SCO/HFP or BLE communication route, never
 * as A2DP-only media output. A route is reported active only after confirmation.
 */
class AudioRouteController(context: Context, private val onRouteChanged: (String) -> Unit) {
    private val appContext = context.applicationContext
    private val audioManager = appContext.getSystemService(Context.AUDIO_SERVICE) as AudioManager
    private val main = Handler(Looper.getMainLooper())
    private val previousMode = audioManager.mode
    @Suppress("DEPRECATION")
    private val previousSpeaker = audioManager.isSpeakerphoneOn

    @Volatile private var closed = false
    @Volatile private var bluetoothPending = false
    private var expectedDeviceId: Int? = null
    private var routeCheck: Runnable? = null
    private var scoTimeout: Runnable? = null
    private var scoReceiverRegistered = false

    private val deviceCallback = object : AudioDeviceCallback() {
        override fun onAudioDevicesAdded(addedDevices: Array<out AudioDeviceInfo>) {
            val headsetConnected = addedDevices.any(::isBluetoothCommunicationEndpoint)
            if (headsetConnected && !closed) {
                publish("اكتشف MUNYAR سماعة Bluetooth؛ جارٍ تحويل الصوت إليها تلقائياً...")
                selectBluetooth()
            } else {
                refresh()
                verifyPendingBluetooth()
            }
        }
        override fun onAudioDevicesRemoved(removedDevices: Array<out AudioDeviceInfo>) {
            val bluetoothRemoved = removedDevices.any(::isBluetoothCommunicationEndpoint)
            val bluetoothStillAvailable = hasBluetoothCommunicationDevice()
            if (bluetoothRemoved && !bluetoothStillAvailable && isBluetoothCurrentlyActive()) {
                publish("انفصلت سماعة Bluetooth؛ جارٍ إعادة الصوت إلى مكبر الهاتف.")
                selectSpeaker()
            } else {
                refresh()
                verifyPendingBluetooth()
            }
        }
    }

    private val scoReceiver = object : BroadcastReceiver() {
        override fun onReceive(context: Context?, intent: Intent?) {
            if (intent?.action != AudioManager.ACTION_SCO_AUDIO_STATE_UPDATED || closed) return
            val state = intent.getIntExtra(AudioManager.EXTRA_SCO_AUDIO_STATE, AudioManager.SCO_AUDIO_STATE_ERROR)
            when (state) {
                AudioManager.SCO_AUDIO_STATE_CONNECTED -> {
                    scoTimeout?.let(main::removeCallbacks)
                    scoTimeout = null
                    @Suppress("DEPRECATION")
                    runCatching { audioManager.isBluetoothScoOn = true }
                    bluetoothPending = false
                    publish("تم تأكيد اتصال سماعة Bluetooth الصوتية.")
                    refresh()
                }
                AudioManager.SCO_AUDIO_STATE_DISCONNECTED -> {
                    if (scoTimeout == null) publish("انقطع مسار Bluetooth الصوتي؛ تحقق من السماعة.")
                }
                AudioManager.SCO_AUDIO_STATE_ERROR -> {
                    bluetoothPending = false
                    scoTimeout?.let(main::removeCallbacks)
                    scoTimeout = null
                    @Suppress("DEPRECATION")
                    runCatching { audioManager.stopBluetoothSco(); audioManager.isBluetoothScoOn = false }
                    publish("تعذر إنشاء قناة Bluetooth للمكالمات على هذا الجهاز.")
                }
            }
        }
    }

    init {
        audioManager.mode = AudioManager.MODE_IN_COMMUNICATION
        audioManager.registerAudioDeviceCallback(deviceCallback, main)
        // Detect a headset that was already connected before the voice session began.
        if (hasBluetoothCommunicationDevice()) selectBluetooth() else refresh()
    }

    private fun isBluetoothCommunicationEndpoint(device: AudioDeviceInfo): Boolean =
        device.type == AudioDeviceInfo.TYPE_BLUETOOTH_SCO ||
            (Build.VERSION.SDK_INT >= Build.VERSION_CODES.S && device.type == AudioDeviceInfo.TYPE_BLE_HEADSET)

    private fun hasBluetoothCommunicationDevice(): Boolean = runCatching {
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.S) {
            audioManager.availableCommunicationDevices.any(::isBluetoothCommunicationEndpoint)
        } else {
            audioManager.getDevices(AudioManager.GET_DEVICES_OUTPUTS).any(::isBluetoothCommunicationEndpoint)
        }
    }.getOrDefault(false)

    private fun isBluetoothCurrentlyActive(): Boolean = if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.S) {
        audioManager.communicationDevice?.let(::isBluetoothCommunicationEndpoint) == true
    } else {
        @Suppress("DEPRECATION")
        audioManager.isBluetoothScoOn
    }

    fun selectSpeaker(): Boolean = selectBuiltIn(AudioDeviceInfo.TYPE_BUILTIN_SPEAKER, true)
    fun selectEarpiece(): Boolean = selectBuiltIn(AudioDeviceInfo.TYPE_BUILTIN_EARPIECE, false)

    private fun selectBuiltIn(type: Int, speaker: Boolean): Boolean {
        if (closed) return false
        cancelPendingBluetooth()
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.S) {
            val device = audioManager.availableCommunicationDevices.firstOrNull { it.type == type }
            if (device == null) {
                publish("مخرج الصوت المطلوب غير متاح حالياً.")
                return false
            }
            bluetoothPending = true
            val accepted = runCatching { audioManager.setCommunicationDevice(device) }.getOrDefault(false)
            if (!accepted) {
                bluetoothPending = false
                publish("رفض Android تغيير مخرج الصوت.")
                return false
            }
            verifyCommunicationDevice(device.id, "المخرج النشط: " + if (speaker) "مكبر الهاتف" else "سماعة الأذن", 0)
            return true
        }
        @Suppress("DEPRECATION")
        val accepted = runCatching {
            audioManager.isBluetoothScoOn = false
            audioManager.stopBluetoothSco()
            audioManager.isSpeakerphoneOn = speaker
        }.isSuccess
        if (accepted) publish(if (speaker) "المخرج النشط: مكبر الهاتف." else "المخرج النشط: سماعة الأذن.")
        return accepted
    }

    fun selectBluetooth(): Boolean {
        if (closed) return false
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.S) {
            val device = audioManager.availableCommunicationDevices.firstOrNull {
                it.type == AudioDeviceInfo.TYPE_BLUETOOTH_SCO || it.type == AudioDeviceInfo.TYPE_BLE_HEADSET
            }
            if (device == null) {
                publish("لم يعرض Android سماعة Bluetooth متوافقة مع المحادثات الصوتية. تأكد من توصيلها.")
                return false
            }
            val accepted = runCatching { audioManager.setCommunicationDevice(device) }.getOrDefault(false)
            if (!accepted) {
                publish("رفض Android تفعيل مسار سماعة Bluetooth.")
                return false
            }
            expectedDeviceId = device.id
            publish("جارٍ تفعيل مسار Bluetooth والتحقق منه...")
            verifyCommunicationDevice(device.id, "المخرج النشط: سماعة Bluetooth (صوت وميكروفون).", 0)
            return true
        }

        // SCO endpoints may appear only after Android starts negotiation.
        // Attempt the duplex call route and wait for the system broadcast; A2DP
        // presence alone is intentionally not treated as a successful route.
        return runCatching {
            bluetoothPending = true
            registerScoReceiver()
            @Suppress("DEPRECATION")
            run {
                audioManager.isSpeakerphoneOn = false
                audioManager.startBluetoothSco()
            }
            scoTimeout?.let(main::removeCallbacks)
            val timeout = Runnable {
                scoTimeout = null
                bluetoothPending = false
                @Suppress("DEPRECATION")
                runCatching { audioManager.stopBluetoothSco(); audioManager.isBluetoothScoOn = false }
                publish("لم يؤكد Android اتصال Bluetooth الصوتي خلال المهلة. أعد توصيل السماعة وحاول مجدداً.")
            }
            scoTimeout = timeout
            main.postDelayed(timeout, 7_000)
            publish("جارٍ الاتصال بسماعة Bluetooth...")
            true
        }.getOrElse {
            bluetoothPending = false
            unregisterScoReceiver()
            publish("تعذر بدء اتصال Bluetooth الصوتي على هذا الهاتف.")
            false
        }
    }

    private fun registerScoReceiver() {
        if (scoReceiverRegistered) return
        val filter = IntentFilter(AudioManager.ACTION_SCO_AUDIO_STATE_UPDATED)
        if (Build.VERSION.SDK_INT >= 33) {
            appContext.registerReceiver(scoReceiver, filter, Context.RECEIVER_NOT_EXPORTED)
        } else {
            @Suppress("DEPRECATION")
            appContext.registerReceiver(scoReceiver, filter)
        }
        scoReceiverRegistered = true
    }

    private fun unregisterScoReceiver() {
        if (!scoReceiverRegistered) return
        runCatching { appContext.unregisterReceiver(scoReceiver) }
        scoReceiverRegistered = false
    }

    private fun verifyPendingBluetooth() {
        val id = expectedDeviceId ?: return
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.S) {
            verifyCommunicationDevice(id, "المخرج النشط: سماعة Bluetooth (صوت وميكروفون).", 0)
        }
    }

    private fun verifyCommunicationDevice(deviceId: Int, successLabel: String, attempt: Int) {
        routeCheck?.let(main::removeCallbacks)
        val check = Runnable {
            if (closed) return@Runnable
            val activeId = if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.S) audioManager.communicationDevice?.id else null
            if (activeId == deviceId) {
                bluetoothPending = false
                expectedDeviceId = null
                publish(successLabel)
            } else if (attempt >= 39) {
                bluetoothPending = false
                expectedDeviceId = null
                publish("قبل Android طلب تغيير المخرج لكنه لم يؤكد تفعيله. سيبقى المسار السابق نشطاً.")
            } else {
                verifyCommunicationDevice(deviceId, successLabel, attempt + 1)
            }
        }
        routeCheck = check
        main.postDelayed(check, 150)
    }

    fun isBluetoothRoutePending(): Boolean = bluetoothPending

    private fun cancelPendingBluetooth() {
        bluetoothPending = false
        expectedDeviceId = null
        routeCheck?.let(main::removeCallbacks)
        routeCheck = null
        scoTimeout?.let(main::removeCallbacks)
        scoTimeout = null
        unregisterScoReceiver()
    }

    fun refresh() {
        if (closed) return
        main.post {
            if (closed) return@post
            val label = if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.S) {
                val device = audioManager.communicationDevice
                when (device?.type) {
                    AudioDeviceInfo.TYPE_BUILTIN_SPEAKER -> "المخرج النشط: مكبر الهاتف."
                    AudioDeviceInfo.TYPE_BUILTIN_EARPIECE -> "المخرج النشط: سماعة الأذن."
                    AudioDeviceInfo.TYPE_BLUETOOTH_SCO, AudioDeviceInfo.TYPE_BLE_HEADSET -> "المخرج النشط: سماعة Bluetooth."
                    else -> "مخرج الصوت الحالي: ${device?.productName ?: "يحدده Android"}."
                }
            } else {
                @Suppress("DEPRECATION")
                when {
                    audioManager.isBluetoothScoOn -> "المخرج النشط: Bluetooth."
                    audioManager.isSpeakerphoneOn -> "المخرج النشط: مكبر الهاتف."
                    else -> "المخرج النشط: سماعة الأذن أو جهاز الاتصال."
                }
            }
            onRouteChanged(label)
        }
    }

    private fun publish(message: String) {
        main.post { if (!closed) onRouteChanged(message) }
    }

    fun close() {
        if (closed) return
        closed = true
        bluetoothPending = false
        routeCheck?.let(main::removeCallbacks)
        scoTimeout?.let(main::removeCallbacks)
        unregisterScoReceiver()
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.S) {
            runCatching { audioManager.clearCommunicationDevice() }
        } else {
            @Suppress("DEPRECATION")
            runCatching {
                audioManager.stopBluetoothSco()
                audioManager.isBluetoothScoOn = false
                audioManager.isSpeakerphoneOn = previousSpeaker
            }
        }
        runCatching { audioManager.unregisterAudioDeviceCallback(deviceCallback) }
        audioManager.mode = previousMode
    }
}
