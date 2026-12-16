package com.mocuscuk.yoldaingilizce.audio

import android.content.Context
import android.media.AudioDeviceInfo
import android.media.AudioManager
import android.os.Build
import android.util.Log
import kotlinx.coroutines.delay

/**
 * Takes the microphone of the car's hands-free system, or of a Bluetooth headset, while
 * the app listens. Without it Android records with the phone's own microphone, which in
 * a holder on the dashboard hears the road more than the driver.
 *
 * The hands-free link is the one used for phone calls, so the car may show a call for a
 * moment. It is released as soon as listening ends, so the app's speech keeps playing in
 * media quality. When no such device is connected nothing changes.
 */
class CarMic(context: Context) {
    private val am = context.applicationContext.getSystemService(AudioManager::class.java)
    private val lock = Any()
    private var holds = 0
    private var routed = false
    private var savedMode = AudioManager.MODE_NORMAL

    /** Starts using the hands-free microphone (when there is one). Pair every call with [release]. */
    suspend fun acquire() {
        val first = synchronized(lock) { holds++ == 0 }
        if (!first) return
        if (route()) delay(SETTLE_MS)
    }

    fun release() {
        synchronized(lock) {
            if (holds == 0) return
            if (--holds > 0) return
        }
        unroute()
    }

    private fun handsFree(type: Int): Boolean =
        type == AudioDeviceInfo.TYPE_BLUETOOTH_SCO ||
            (Build.VERSION.SDK_INT >= 31 && type == AudioDeviceInfo.TYPE_BLE_HEADSET)

    private fun route(): Boolean = runCatching {
        synchronized(lock) {
            if (routed) return@runCatching true
            if (Build.VERSION.SDK_INT >= 31) {
                val device = am.availableCommunicationDevices.firstOrNull { handsFree(it.type) }
                    ?: return@runCatching false
                savedMode = am.mode
                am.mode = AudioManager.MODE_IN_COMMUNICATION
                routed = am.setCommunicationDevice(device)
                if (!routed) am.mode = savedMode
            } else {
                val present = am.getDevices(AudioManager.GET_DEVICES_INPUTS).any { handsFree(it.type) }
                if (!present || !am.isBluetoothScoAvailableOffCall) return@runCatching false
                savedMode = am.mode
                am.mode = AudioManager.MODE_IN_COMMUNICATION
                @Suppress("DEPRECATION")
                am.startBluetoothSco()
                @Suppress("DEPRECATION")
                am.isBluetoothScoOn = true
                routed = true
            }
            routed
        }
    }.onFailure { Log.w("CarMic", "could not route", it) }.getOrDefault(false)

    private fun unroute() {
        runCatching {
            synchronized(lock) {
                if (!routed || holds > 0) return@runCatching
                if (Build.VERSION.SDK_INT >= 31) {
                    am.clearCommunicationDevice()
                } else {
                    @Suppress("DEPRECATION")
                    am.isBluetoothScoOn = false
                    @Suppress("DEPRECATION")
                    am.stopBluetoothSco()
                }
                am.mode = savedMode
                routed = false
            }
        }.onFailure { Log.w("CarMic", "could not release", it) }
    }

    private companion object {
        /** The hands-free link needs a moment before it carries sound. */
        const val SETTLE_MS = 600L
    }
}
