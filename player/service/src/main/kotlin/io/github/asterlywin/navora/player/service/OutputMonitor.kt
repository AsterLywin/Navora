@file:OptIn(UnstableApi::class)

package io.github.asterlywin.navora.player.service

import android.content.Context
import android.media.AudioAttributes
import android.media.AudioDeviceInfo
import android.media.AudioManager
import android.os.Build
import androidx.annotation.OptIn
import androidx.media3.common.Format
import androidx.media3.common.Player
import androidx.media3.common.util.UnstableApi
import io.github.asterlywin.navora.player.api.BitPerfectState
import io.github.asterlywin.navora.player.api.OutputReport

/**
 * Reports the real output path (device, sample rate, codec, bitrate) and
 * engages Android 14+'s bit-perfect mixer mode for a USB DAC when asked.
 *
 * Bit-perfect here is honest about its limits: we ask the system mixer for
 * [android.media.AudioMixerAttributes.MIXER_BEHAVIOR_BIT_PERFECT] with the
 * format the device itself advertises, and the service bypasses every DSP
 * stage while it is active. If the platform or device cannot do it, the
 * state says so instead of pretending.
 */
internal class OutputMonitor(context: Context) {

    private val audioManager =
        context.getSystemService(Context.AUDIO_SERVICE) as? AudioManager

    private var appliedDevice: AudioDeviceInfo? = null

    /** The USB output device, if one is attached. */
    fun usbDevice(): AudioDeviceInfo? =
        audioManager?.getDevices(AudioManager.GET_DEVICES_OUTPUTS)
            ?.firstOrNull {
                it.type == AudioDeviceInfo.TYPE_USB_DEVICE ||
                    it.type == AudioDeviceInfo.TYPE_USB_HEADSET ||
                    it.type == AudioDeviceInfo.TYPE_USB_ACCESSORY
            }

    /**
     * Tries to engage/disengage bit-perfect. Returns the resulting state;
     * [BitPerfectState.ACTIVE] only when the system accepted it.
     */
    fun applyBitPerfect(requested: Boolean): BitPerfectState {
        if (!requested) {
            clearBitPerfect()
            return BitPerfectState.OFF
        }
        if (Build.VERSION.SDK_INT < 34) return BitPerfectState.UNSUPPORTED_ANDROID
        val manager = audioManager ?: return BitPerfectState.NO_USB_DEVICE
        val device = usbDevice() ?: return BitPerfectState.NO_USB_DEVICE
        val supported = runCatching { manager.getSupportedMixerAttributes(device) }
            .getOrNull().orEmpty()
        val bitPerfect = supported.firstOrNull {
            it.mixerBehavior ==
                android.media.AudioMixerAttributes.MIXER_BEHAVIOR_BIT_PERFECT
        } ?: return BitPerfectState.DEVICE_UNSUPPORTED
        val accepted = runCatching {
            manager.setPreferredMixerAttributes(MEDIA_ATTRIBUTES, device, bitPerfect)
        }.getOrDefault(false)
        if (!accepted) return BitPerfectState.DEVICE_UNSUPPORTED
        appliedDevice = device
        return BitPerfectState.ACTIVE
    }

    fun clearBitPerfect() {
        val device = appliedDevice ?: return
        appliedDevice = null
        if (Build.VERSION.SDK_INT >= 34) {
            runCatching {
                audioManager?.clearPreferredMixerAttributes(MEDIA_ATTRIBUTES, device)
            }
        }
    }

    /** Snapshot for the DSP page: device + the current file's real format. */
    fun report(player: Player, bitPerfect: BitPerfectState): OutputReport {
        val usb = usbDevice()
        val device = usb ?: audioManager
            ?.getDevices(AudioManager.GET_DEVICES_OUTPUTS)
            ?.firstOrNull { it.type == AudioDeviceInfo.TYPE_WIRED_HEADSET ||
                it.type == AudioDeviceInfo.TYPE_WIRED_HEADPHONES ||
                it.type == AudioDeviceInfo.TYPE_BLUETOOTH_A2DP ||
                it.type == AudioDeviceInfo.TYPE_BLE_HEADSET }
        val format: Format? = runCatching {
            player.currentTracks.groups
                .firstOrNull { it.type == androidx.media3.common.C.TRACK_TYPE_AUDIO }
                ?.getTrackFormat(0)
        }.getOrNull()
        return OutputReport(
            deviceName = device?.productName?.toString()?.takeIf { it.isNotBlank() },
            deviceType = device?.let { typeName(it.type) },
            isUsb = usb != null,
            sampleRateHz = format?.sampleRate?.takeIf { it > 0 },
            channelCount = format?.channelCount?.takeIf { it > 0 },
            codec = format?.codecs?.takeIf { it.isNotBlank() }
                ?: format?.sampleMimeType?.substringAfterLast('/')?.uppercase(),
            bitrateKbps = format?.bitrate?.takeIf { it > 0 }?.div(1000),
            bitPerfect = bitPerfect,
        )
    }

    private fun typeName(type: Int): String = when (type) {
        AudioDeviceInfo.TYPE_USB_DEVICE,
        AudioDeviceInfo.TYPE_USB_HEADSET,
        AudioDeviceInfo.TYPE_USB_ACCESSORY -> "USB"
        AudioDeviceInfo.TYPE_BLUETOOTH_A2DP,
        AudioDeviceInfo.TYPE_BLE_HEADSET,
        AudioDeviceInfo.TYPE_BLE_SPEAKER -> "Bluetooth"
        AudioDeviceInfo.TYPE_WIRED_HEADSET,
        AudioDeviceInfo.TYPE_WIRED_HEADPHONES -> "Wired"
        AudioDeviceInfo.TYPE_BUILTIN_SPEAKER -> "Speaker"
        else -> "Other"
    }

    private companion object {
        val MEDIA_ATTRIBUTES: AudioAttributes = AudioAttributes.Builder()
            .setUsage(AudioAttributes.USAGE_MEDIA)
            .setContentType(AudioAttributes.CONTENT_TYPE_MUSIC)
            .build()
    }
}
