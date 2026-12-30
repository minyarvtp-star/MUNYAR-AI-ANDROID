package ai.munyar.agent

import android.content.Context
import android.media.AudioDeviceCallback
import android.media.AudioDeviceInfo
import android.media.AudioManager
import android.os.Build
import android.os.Handler
import android.os.Looper

/** Selects a real Android communication output and reports the active route. */
class AudioRouteController(context: Context, private val onRouteChanged: (String) -> Unit) {
    private val audioManager = context.getSystemService(Context.AUDIO_SERVICE) as AudioManager
    private val main = Handler(Looper.getMainLooper())
    private val previousMode = audioManager.mode
    private val previousSpeaker = audioManager.isSpeakerphoneOn
    private var closed = false

    private val deviceCallback = object : AudioDeviceCallback() {
        override fun onAudioDevicesAdded(addedDevices: Array<out AudioDeviceInfo>) = refresh()
        override fun onAudioDevicesRemoved(removedDevices: Array<out AudioDeviceInfo>) = refresh()
    }

    init {
        audioManager.mode = AudioManager.MODE_IN_COMMUNICATION
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.M) {
            audioManager.registerAudioDeviceCallback(deviceCallback, main)
        }
    }

    fun selectSpeaker(): Boolean = selectType(AudioDeviceInfo.TYPE_BUILTIN_SPEAKER, true)
    fun selectEarpiece(): Boolean = selectType(AudioDeviceInfo.TYPE_BUILTIN_EARPIECE, false)

    fun selectBluetooth(): Boolean {
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.S) {
            val device = audioManager.availableCommunicationDevices.firstOrNull {
                it.type == AudioDeviceInfo.TYPE_BLUETOOTH_SCO || it.type == AudioDeviceInfo.TYPE_BLE_HEADSET
            } ?: return false
            val selected = audioManager.setCommunicationDevice(device)
            refresh()
            return selected
        }
        @Suppress("DEPRECATION")
        return runCatching {
            audioManager.isSpeakerphoneOn = false
            audioManager.startBluetoothSco()
            audioManager.isBluetoothScoOn = true
            refresh()
            true
        }.getOrDefault(false)
    }

    private fun selectType(type: Int, speaker: Boolean): Boolean {
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.S) {
            val device = audioManager.availableCommunicationDevices.firstOrNull { it.type == type }
            if (device == null) {
                publish("المخرج المطلوب غير متاح حالياً")
                return false
            }
            val selected = audioManager.setCommunicationDevice(device)
            refresh()
            return selected
        }
        @Suppress("DEPRECATION")
        val selected = runCatching { audioManager.isSpeakerphoneOn = speaker }.isSuccess
        refresh()
        return selected
    }

    fun hasBluetoothRoute(): Boolean = if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.S) {
        audioManager.availableCommunicationDevices.any {
            it.type == AudioDeviceInfo.TYPE_BLUETOOTH_SCO || it.type == AudioDeviceInfo.TYPE_BLE_HEADSET
        }
    } else {
        audioManager.getDevices(AudioManager.GET_DEVICES_OUTPUTS).any {
            it.type == AudioDeviceInfo.TYPE_BLUETOOTH_SCO || it.type == AudioDeviceInfo.TYPE_BLUETOOTH_A2DP
        }
    }

    fun refresh() {
        // Android may apply route changes asynchronously; inspect the selected
        // communication device after the platform has had time to switch.
        main.postDelayed({
            if (closed) return@postDelayed
            val label = if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.S) {
                val device = audioManager.communicationDevice
                when (device?.type) {
                    AudioDeviceInfo.TYPE_BUILTIN_SPEAKER -> "المخرج النشط: مكبر الهاتف"
                    AudioDeviceInfo.TYPE_BUILTIN_EARPIECE -> "المخرج النشط: سماعة الأذن"
                    AudioDeviceInfo.TYPE_BLUETOOTH_SCO, AudioDeviceInfo.TYPE_BLE_HEADSET -> "المخرج النشط: Bluetooth"
                    else -> "المخرج النشط: ${device?.productName ?: "يحدده Android"}"
                }
            } else {
                @Suppress("DEPRECATION")
                if (audioManager.isSpeakerphoneOn) "المخرج النشط: مكبر الهاتف (توافق قديم)"
                else "المخرج النشط: سماعة الأذن أو جهاز الاتصال المحدد من Android"
            }
            onRouteChanged(label)
        }, 250)
    }

    private fun publish(label: String) = main.post { if (!closed) onRouteChanged(label) }

    fun close() {
        if (closed) return
        closed = true
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.S) {
            runCatching { audioManager.clearCommunicationDevice() }
        } else {
            @Suppress("DEPRECATION")
            runCatching { audioManager.stopBluetoothSco(); audioManager.isBluetoothScoOn = false }
            @Suppress("DEPRECATION")
            runCatching { audioManager.isSpeakerphoneOn = previousSpeaker }
        }
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.M) {
            runCatching { audioManager.unregisterAudioDeviceCallback(deviceCallback) }
        }
        audioManager.mode = previousMode
    }
}
