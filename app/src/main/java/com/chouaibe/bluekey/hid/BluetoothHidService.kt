package com.chouaibe.bluekey.hid

import android.annotation.SuppressLint
import android.app.Notification
import android.app.NotificationChannel
import android.app.NotificationManager
import android.app.PendingIntent
import android.app.Service
import android.bluetooth.BluetoothAdapter
import android.bluetooth.BluetoothDevice
import android.bluetooth.BluetoothHidDevice
import android.bluetooth.BluetoothHidDeviceAppQosSettings
import android.bluetooth.BluetoothHidDeviceAppSdpSettings
import android.bluetooth.BluetoothManager
import android.bluetooth.BluetoothProfile
import android.content.Context
import android.content.Intent
import android.os.Binder
import android.os.Build
import android.os.IBinder
import android.util.Log
import androidx.core.app.NotificationCompat
import com.chouaibe.bluekey.MainActivity
import com.chouaibe.bluekey.R
import java.util.concurrent.Executors
import java.util.concurrent.ScheduledExecutorService

@SuppressLint("MissingPermission")
class BluetoothHidService : Service() {

    companion object {
        private const val TAG = "BluetoothHidService"
        private const val CHANNEL_ID = "bluekey_hid_channel"
        private const val NOTIFICATION_ID = 1001
    }

    enum class ConnectionState {
        DISCONNECTED,
        CONNECTING,
        CONNECTED
    }

    interface Listener {
        fun onServiceReadyChanged(registered: Boolean)
        fun onConnectionStateChanged(state: ConnectionState, device: BluetoothDevice?)
        fun onLedStateChanged(numLock: Boolean, capsLock: Boolean, scrollLock: Boolean)
        fun onError(message: String)
    }

    inner class LocalBinder : Binder() {
        fun getService(): BluetoothHidService = this@BluetoothHidService
    }

    private val binder = LocalBinder()
    private val listeners = mutableSetOf<Listener>()
    private val hidExecutor: ScheduledExecutorService = Executors.newSingleThreadScheduledExecutor()

    private var bluetoothAdapter: BluetoothAdapter? = null
    private var hidDevice: BluetoothHidDevice? = null
    private var connectedDevice: BluetoothDevice? = null
    private var connectionState: ConnectionState = ConnectionState.DISCONNECTED
    private var isAppRegistered: Boolean = false

    private var numLockOn: Boolean = false
    private var capsLockOn: Boolean = false
    private var scrollLockOn: Boolean = false

    private val profileListener = object : BluetoothProfile.ServiceListener {
        override fun onServiceConnected(profile: Int, proxy: BluetoothProfile) {
            if (profile == BluetoothProfile.HID_DEVICE) {
                hidDevice = proxy as BluetoothHidDevice
                registerHidApp()
            }
        }

        override fun onServiceDisconnected(profile: Int) {
            if (profile == BluetoothProfile.HID_DEVICE) {
                hidDevice = null
                isAppRegistered = false
                connectedDevice = null
                connectionState = ConnectionState.DISCONNECTED
                notifyServiceReady(false)
                notifyConnectionChanged(ConnectionState.DISCONNECTED, null)
            }
        }
    }

    private val hidCallback = object : BluetoothHidDevice.Callback() {
        override fun onAppStatusChanged(pluggedDevice: BluetoothDevice?, registered: Boolean) {
            Log.d(TAG, "onAppStatusChanged: registered=$registered, device=${pluggedDevice?.name}")
            isAppRegistered = registered
            notifyServiceReady(registered)
            if (registered && pluggedDevice != null && connectedDevice == null) {
                // System may auto-reconnect to last plugged host
                connect(pluggedDevice)
            }
        }

        override fun onConnectionStateChanged(device: BluetoothDevice?, state: Int) {
            Log.d(TAG, "onConnectionStateChanged: state=$state, device=${device?.name}")
            val mappedState = when (state) {
                BluetoothProfile.STATE_CONNECTED -> {
                    connectedDevice = device
                    ConnectionState.CONNECTED
                }
                BluetoothProfile.STATE_CONNECTING -> {
                    ConnectionState.CONNECTING
                }
                else -> {
                    if (connectedDevice?.address == device?.address || state == BluetoothProfile.STATE_DISCONNECTED) {
                        connectedDevice = null
                    }
                    ConnectionState.DISCONNECTED
                }
            }
            connectionState = mappedState
            updateNotification(mappedState, device)
            notifyConnectionChanged(mappedState, device)
        }

        override fun onGetReport(device: BluetoothDevice?, type: Byte, id: Byte, bufferSize: Int) {
            Log.d(TAG, "onGetReport: type=$type id=$id")
            val emptyReport = ByteArray(8)
            hidDevice?.replyReport(device, type, id, emptyReport)
        }

        override fun onSetReport(device: BluetoothDevice?, type: Byte, id: Byte, data: ByteArray?) {
            if (type == BluetoothHidDevice.REPORT_TYPE_OUTPUT && data != null && data.isNotEmpty()) {
                val leds = data[0].toInt()
                numLockOn = (leds and 0x01) != 0
                capsLockOn = (leds and 0x02) != 0
                scrollLockOn = (leds and 0x04) != 0
                listeners.forEach { it.onLedStateChanged(numLockOn, capsLockOn, scrollLockOn) }
            }
        }

        override fun onSetProtocol(device: BluetoothDevice?, protocol: Byte) {
            Log.d(TAG, "onSetProtocol: protocol=$protocol")
        }
    }

    override fun onCreate() {
        super.onCreate()
        createNotificationChannel()
        startForeground(NOTIFICATION_ID, buildNotification("Ready to connect", false))

        val btManager = getSystemService(Context.BLUETOOTH_SERVICE) as BluetoothManager
        bluetoothAdapter = btManager.adapter
    }

    override fun onBind(intent: Intent?): IBinder = binder

    override fun onStartCommand(intent: Intent?, flags: Int, startId: Int): Int {
        initHidProfileIfNeeded()
        return START_STICKY
    }

    override fun onDestroy() {
        super.onDestroy()
        try {
            hidDevice?.unregisterApp()
            bluetoothAdapter?.closeProfileProxy(BluetoothProfile.HID_DEVICE, hidDevice)
        } catch (e: Exception) {
            Log.w(TAG, "Error cleaning up HID profile", e)
        }
        hidExecutor.shutdownNow()
    }

    fun addListener(listener: Listener) {
        listeners.add(listener)
        listener.onServiceReadyChanged(isAppRegistered)
        listener.onConnectionStateChanged(connectionState, connectedDevice)
        listener.onLedStateChanged(numLockOn, capsLockOn, scrollLockOn)
    }

    fun removeListener(listener: Listener) {
        listeners.remove(listener)
    }

    fun initHidProfileIfNeeded() {
        val adapter = bluetoothAdapter ?: return
        if (!adapter.isEnabled) return
        if (hidDevice != null) {
            if (!isAppRegistered) registerHidApp()
            return
        }
        try {
            adapter.getProfileProxy(this, profileListener, BluetoothProfile.HID_DEVICE)
        } catch (e: SecurityException) {
            notifyError("Bluetooth permission required to initialize HID keyboard.")
        }
    }

    private fun registerHidApp() {
        val device = hidDevice ?: return
        val sdp = BluetoothHidDeviceAppSdpSettings(
            "BlueKey Wireless Keyboard",
            "Android Bluetooth HID Keyboard",
            "Chouaibe",
            BluetoothHidDevice.SUBCLASS1_KEYBOARD,
            HidDescriptor.KEYBOARD_AND_CONSUMER_DESCRIPTOR
        )
        try {
            val ok = device.registerApp(sdp, null, null, hidExecutor, hidCallback)
            if (!ok) {
                notifyError("Failed to register Bluetooth HID profile.")
            }
        } catch (e: SecurityException) {
            notifyError("Missing BLUETOOTH_CONNECT permission.")
        }
    }

    fun isHidRegistered(): Boolean = isAppRegistered

    fun getPairedDevices(): List<BluetoothDevice> {
        val adapter = bluetoothAdapter ?: return emptyList()
        return try {
            adapter.bondedDevices?.sortedBy { it.name ?: it.address } ?: emptyList()
        } catch (e: SecurityException) {
            emptyList()
        }
    }

    fun connect(device: BluetoothDevice) {
        val hid = hidDevice
        if (hid == null || !isAppRegistered) {
            notifyError("Bluetooth HID service not ready yet. Make sure Bluetooth is ON.")
            initHidProfileIfNeeded()
            return
        }
        try {
            if (connectedDevice != null && connectedDevice?.address != device.address) {
                hid.disconnect(connectedDevice)
            }
            connectionState = ConnectionState.CONNECTING
            notifyConnectionChanged(ConnectionState.CONNECTING, device)
            updateNotification(ConnectionState.CONNECTING, device)
            val initiated = hid.connect(device)
            if (!initiated) {
                connectionState = ConnectionState.DISCONNECTED
                notifyConnectionChanged(ConnectionState.DISCONNECTED, device)
                updateNotification(ConnectionState.DISCONNECTED, device)
                notifyError("Could not connect to ${device.name ?: device.address}. If paired earlier, unpair on both PC & Phone and re-pair while BlueKey is open.")
            }
        } catch (e: SecurityException) {
            notifyError("Missing Bluetooth connect permission.")
        }
    }

    fun disconnect() {
        val device = connectedDevice ?: return
        try {
            hidDevice?.disconnect(device)
        } catch (e: SecurityException) {
            notifyError("Missing Bluetooth connect permission.")
        }
    }

    fun isConnected(): Boolean = connectionState == ConnectionState.CONNECTED && connectedDevice != null

    fun getConnectedDevice(): BluetoothDevice? = connectedDevice

    fun getConnectionState(): ConnectionState = connectionState

    /**
     * Sends a single key press (key down + key up) with optional modifier bitmask.
     */
    fun sendKeyPress(modifier: Int, usageId: Int) {
        val device = connectedDevice ?: return
        val hid = hidDevice ?: return
        hidExecutor.execute {
            try {
                val downReport = byteArrayOf(
                    modifier.toByte(),
                    0x00,
                    usageId.toByte(),
                    0x00, 0x00, 0x00, 0x00, 0x00
                )
                hid.sendReport(device, HidDescriptor.REPORT_ID_KEYBOARD, downReport)
                Thread.sleep(10)
                val upReport = ByteArray(8)
                hid.sendReport(device, HidDescriptor.REPORT_ID_KEYBOARD, upReport)
            } catch (e: Exception) {
                Log.w(TAG, "sendKeyPress failed", e)
            }
        }
    }

    fun sendKeyDown(modifier: Int, usageId: Int) {
        val device = connectedDevice ?: return
        val hid = hidDevice ?: return
        hidExecutor.execute {
            try {
                val downReport = byteArrayOf(
                    modifier.toByte(),
                    0x00,
                    usageId.toByte(),
                    0x00, 0x00, 0x00, 0x00, 0x00
                )
                hid.sendReport(device, HidDescriptor.REPORT_ID_KEYBOARD, downReport)
            } catch (e: Exception) {
                Log.w(TAG, "sendKeyDown failed", e)
            }
        }
    }

    fun sendKeyUp(modifierOnly: Int = 0) {
        val device = connectedDevice ?: return
        val hid = hidDevice ?: return
        hidExecutor.execute {
            try {
                val upReport = byteArrayOf(
                    modifierOnly.toByte(),
                    0x00, 0x00, 0x00, 0x00, 0x00, 0x00, 0x00
                )
                hid.sendReport(device, HidDescriptor.REPORT_ID_KEYBOARD, upReport)
            } catch (e: Exception) {
                Log.w(TAG, "sendKeyUp failed", e)
            }
        }
    }

    /**
     * Sends a Consumer Control (Media) key press.
     */
    fun sendConsumerKey(usageId: Int) {
        val device = connectedDevice ?: return
        val hid = hidDevice ?: return
        hidExecutor.execute {
            try {
                val low = (usageId and 0xFF).toByte()
                val high = ((usageId shr 8) and 0xFF).toByte()
                hid.sendReport(device, HidDescriptor.REPORT_ID_CONSUMER, byteArrayOf(low, high))
                Thread.sleep(15)
                hid.sendReport(device, HidDescriptor.REPORT_ID_CONSUMER, byteArrayOf(0x00, 0x00))
            } catch (e: Exception) {
                Log.w(TAG, "sendConsumerKey failed", e)
            }
        }
    }

    /**
     * Types a full string over Bluetooth HID character by character.
     */
    fun sendText(text: String) {
        val device = connectedDevice ?: return
        val hid = hidDevice ?: return
        hidExecutor.execute {
            try {
                for (ch in text) {
                    val stroke = HidKeyMap.fromChar(ch) ?: continue
                    val downReport = byteArrayOf(
                        stroke.modifier.toByte(),
                        0x00,
                        stroke.usageId.toByte(),
                        0x00, 0x00, 0x00, 0x00, 0x00
                    )
                    hid.sendReport(device, HidDescriptor.REPORT_ID_KEYBOARD, downReport)
                    Thread.sleep(12)
                    hid.sendReport(device, HidDescriptor.REPORT_ID_KEYBOARD, ByteArray(8))
                    Thread.sleep(10)
                }
            } catch (e: Exception) {
                Log.w(TAG, "sendText failed", e)
            }
        }
    }

    private fun notifyServiceReady(ready: Boolean) {
        listeners.forEach { it.onServiceReadyChanged(ready) }
    }

    private fun notifyConnectionChanged(state: ConnectionState, device: BluetoothDevice?) {
        listeners.forEach { it.onConnectionStateChanged(state, device) }
    }

    private fun notifyError(msg: String) {
        listeners.forEach { it.onError(msg) }
    }

    private fun createNotificationChannel() {
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.O) {
            val channel = NotificationChannel(
                CHANNEL_ID,
                "BlueKey HID Connection",
                NotificationManager.IMPORTANCE_LOW
            ).apply {
                description = "Keeps the Bluetooth keyboard connection active"
            }
            val nm = getSystemService(NotificationManager::class.java)
            nm.createNotificationChannel(channel)
        }
    }

    private fun updateNotification(state: ConnectionState, device: BluetoothDevice?) {
        val name = device?.name ?: device?.address ?: "Computer"
        val text = when (state) {
            ConnectionState.CONNECTED -> "Connected to $name"
            ConnectionState.CONNECTING -> "Connecting to $name..."
            ConnectionState.DISCONNECTED -> "Ready to connect"
        }
        val nm = getSystemService(NotificationManager::class.java)
        nm.notify(NOTIFICATION_ID, buildNotification(text, state == ConnectionState.CONNECTED))
    }

    private fun buildNotification(contentText: String, connected: Boolean): Notification {
        val intent = Intent(this, MainActivity::class.java)
        val pendingIntent = PendingIntent.getActivity(
            this, 0, intent,
            PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE
        )
        return NotificationCompat.Builder(this, CHANNEL_ID)
            .setContentTitle("BlueKey Wireless Keyboard")
            .setContentText(contentText)
            .setSmallIcon(R.drawable.ic_keyboard_notif)
            .setOngoing(connected)
            .setContentIntent(pendingIntent)
            .build()
    }
}
