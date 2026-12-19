package com.chouaibe.bluekey

import android.Manifest
import android.annotation.SuppressLint
import android.bluetooth.BluetoothAdapter
import android.bluetooth.BluetoothDevice
import android.bluetooth.BluetoothManager
import android.content.ComponentName
import android.content.Context
import android.content.Intent
import android.content.ServiceConnection
import android.content.pm.PackageManager
import android.graphics.drawable.GradientDrawable
import android.os.Build
import android.os.Bundle
import android.os.IBinder
import android.provider.Settings
import android.view.View
import android.view.inputmethod.EditorInfo
import android.widget.Toast
import androidx.activity.result.contract.ActivityResultContracts
import androidx.appcompat.app.AlertDialog
import androidx.appcompat.app.AppCompatActivity
import androidx.core.content.ContextCompat
import com.chouaibe.bluekey.databinding.ActivityMainBinding
import com.chouaibe.bluekey.hid.BluetoothHidService
import com.chouaibe.bluekey.ui.KeyboardBuilder

class MainActivity : AppCompatActivity(), BluetoothHidService.Listener {

    private lateinit var binding: ActivityMainBinding
    private lateinit var keyboardBuilder: KeyboardBuilder

    private var hidService: BluetoothHidService? = null
    private var serviceBound = false
    private var currentMode = KeyboardBuilder.Mode.QWERTY

    private val permissionLauncher = registerForActivityResult(
        ActivityResultContracts.RequestMultiplePermissions()
    ) { results ->
        val allGranted = results.values.all { it }
        if (allGranted) {
            startAndBindHidService()
        } else {
            Toast.makeText(
                this,
                "Bluetooth permissions are required to act as a wireless keyboard.",
                Toast.LENGTH_LONG
            ).show()
        }
    }

    private val serviceConnection = object : ServiceConnection {
        override fun onServiceConnected(name: ComponentName?, service: IBinder?) {
            val binder = service as BluetoothHidService.LocalBinder
            hidService = binder.getService()
            serviceBound = true
            hidService?.addListener(this@MainActivity)
            hidService?.initHidProfileIfNeeded()
        }

        override fun onServiceDisconnected(name: ComponentName?) {
            hidService = null
            serviceBound = false
        }
    }

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        binding = ActivityMainBinding.inflate(layoutInflater)
        setContentView(binding.root)

        setupKeyboard()
        setupControls()
        ensurePermissionsAndStart()
    }

    override fun onDestroy() {
        super.onDestroy()
        if (serviceBound) {
            hidService?.removeListener(this)
            unbindService(serviceConnection)
            serviceBound = false
        }
    }

    private fun setupKeyboard() {
        keyboardBuilder = KeyboardBuilder(
            context = this,
            onKeyTap = { modifier, usageId ->
                if (ensureConnectedToast()) {
                    hidService?.sendKeyPress(modifier, usageId)
                }
            },
            onConsumerTap = { usageId ->
                if (ensureConnectedToast()) {
                    hidService?.sendConsumerKey(usageId)
                }
            },
            onComboTap = { modifier, usageId ->
                if (ensureConnectedToast()) {
                    hidService?.sendKeyPress(modifier, usageId)
                }
            }
        )
        selectMode(KeyboardBuilder.Mode.QWERTY)
    }

    private fun setupControls() {
        binding.btnDevices.setOnClickListener {
            showDevicePickerDialog()
        }

        binding.btnSendText.setOnClickListener {
            sendQuickText()
        }

        binding.etQuickText.setOnEditorActionListener { _, actionId, _ ->
            if (actionId == EditorInfo.IME_ACTION_SEND) {
                sendQuickText()
                true
            } else {
                false
            }
        }

        binding.tabQwerty.setOnClickListener { selectMode(KeyboardBuilder.Mode.QWERTY) }
        binding.tabFnNav.setOnClickListener { selectMode(KeyboardBuilder.Mode.FN_NAV) }
        binding.tabMedia.setOnClickListener { selectMode(KeyboardBuilder.Mode.MEDIA_MACROS) }
    }

    private fun sendQuickText() {
        val text = binding.etQuickText.text?.toString().orEmpty()
        if (text.isEmpty()) return
        if (!ensureConnectedToast()) return
        hidService?.sendText(text)
        binding.etQuickText.text?.clear()
    }

    private fun selectMode(mode: KeyboardBuilder.Mode) {
        currentMode = mode
        keyboardBuilder.render(binding.keyboardContainer, mode)

        val activeBg = ContextCompat.getColor(this, R.color.key_accent)
        val activeText = ContextCompat.getColor(this, R.color.bg_dark)
        val inactiveBg = ContextCompat.getColor(this, R.color.surface_dark)
        val inactiveText = ContextCompat.getColor(this, R.color.text_secondary)

        val tabs = listOf(
            binding.tabQwerty to KeyboardBuilder.Mode.QWERTY,
            binding.tabFnNav to KeyboardBuilder.Mode.FN_NAV,
            binding.tabMedia to KeyboardBuilder.Mode.MEDIA_MACROS
        )
        for ((btn, tabMode) in tabs) {
            if (tabMode == mode) {
                btn.setBackgroundColor(activeBg)
                btn.setTextColor(activeText)
            } else {
                btn.setBackgroundColor(inactiveBg)
                btn.setTextColor(inactiveText)
            }
        }
    }

    private fun ensureConnectedToast(): Boolean {
        val svc = hidService
        if (svc == null || !svc.isConnected()) {
            Toast.makeText(this, "Not connected to a computer. Tap Devices to connect.", Toast.LENGTH_SHORT).show()
            return false
        }
        return true
    }

    private fun ensurePermissionsAndStart() {
        val needed = mutableListOf<String>()
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.S) {
            if (checkSelfPermission(Manifest.permission.BLUETOOTH_CONNECT) != PackageManager.PERMISSION_GRANTED) {
                needed.add(Manifest.permission.BLUETOOTH_CONNECT)
            }
            if (checkSelfPermission(Manifest.permission.BLUETOOTH_ADVERTISE) != PackageManager.PERMISSION_GRANTED) {
                needed.add(Manifest.permission.BLUETOOTH_ADVERTISE)
            }
            if (checkSelfPermission(Manifest.permission.BLUETOOTH_SCAN) != PackageManager.PERMISSION_GRANTED) {
                needed.add(Manifest.permission.BLUETOOTH_SCAN)
            }
        }
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU) {
            if (checkSelfPermission(Manifest.permission.POST_NOTIFICATIONS) != PackageManager.PERMISSION_GRANTED) {
                needed.add(Manifest.permission.POST_NOTIFICATIONS)
            }
        }

        if (needed.isNotEmpty()) {
            permissionLauncher.launch(needed.toTypedArray())
        } else {
            startAndBindHidService()
        }
    }

    private fun startAndBindHidService() {
        val intent = Intent(this, BluetoothHidService::class.java)
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.O) {
            startForegroundService(intent)
        } else {
            startService(intent)
        }
        bindService(intent, serviceConnection, Context.BIND_AUTO_CREATE)
    }

    @SuppressLint("MissingPermission")
    private fun showDevicePickerDialog() {
        val btManager = getSystemService(Context.BLUETOOTH_SERVICE) as BluetoothManager
        val adapter = btManager.adapter
        if (adapter == null) {
            Toast.makeText(this, "Bluetooth is not supported on this device.", Toast.LENGTH_LONG).show()
            return
        }
        if (!adapter.isEnabled) {
            startActivity(Intent(BluetoothAdapter.ACTION_REQUEST_ENABLE))
            return
        }

        val svc = hidService
        val paired = svc?.getPairedDevices().orEmpty()
        val connected = svc?.getConnectedDevice()

        val items = mutableListOf<String>()
        val devices = mutableListOf<BluetoothDevice?>()

        if (connected != null) {
            items.add("Disconnect from ${connected.name ?: connected.address}")
            devices.add(null)
        }

        for (d in paired) {
            val suffix = if (d.address == connected?.address) " (Connected)" else ""
            items.add("${d.name ?: "Unknown Device"}$suffix\n${d.address}")
            devices.add(d)
        }

        if (paired.isEmpty()) {
            items.add("No paired computers found")
            devices.add(null)
        }

        AlertDialog.Builder(this)
            .setTitle("Bluetooth Computers")
            .setItems(items.toTypedArray()) { _, which ->
                val target = devices.getOrNull(which)
                if (which == 0 && connected != null && target == null) {
                    svc?.disconnect()
                } else if (target != null) {
                    svc?.connect(target)
                }
            }
            .setNeutralButton("Pair New PC") { _, _ ->
                // Make phone discoverable so PC can pair, and open Bluetooth settings
                try {
                    val discoverIntent = Intent(BluetoothAdapter.ACTION_REQUEST_DISCOVERABLE).apply {
                        putExtra(BluetoothAdapter.EXTRA_DISCOVERABLE_DURATION, 300)
                    }
                    startActivity(discoverIntent)
                } catch (_: Exception) {
                    startActivity(Intent(Settings.ACTION_BLUETOOTH_SETTINGS))
                }
            }
            .setPositiveButton("BT Settings") { _, _ ->
                startActivity(Intent(Settings.ACTION_BLUETOOTH_SETTINGS))
            }
            .setNegativeButton("Close", null)
            .show()
    }

    // ==========================================
    // BluetoothHidService.Listener callbacks
    // ==========================================

    override fun onServiceReadyChanged(registered: Boolean) {
        runOnUiThread {
            if (!registered) {
                binding.tvStatus.text = "Initializing HID profile..."
            } else if (hidService?.isConnected() != true) {
                binding.tvStatus.text = "Ready — tap Devices to connect"
            }
        }
    }

    @SuppressLint("MissingPermission")
    override fun onConnectionStateChanged(
        state: BluetoothHidService.ConnectionState,
        device: BluetoothDevice?
    ) {
        runOnUiThread {
            val dotColor = when (state) {
                BluetoothHidService.ConnectionState.CONNECTED -> R.color.status_connected
                BluetoothHidService.ConnectionState.CONNECTING -> R.color.status_connecting
                BluetoothHidService.ConnectionState.DISCONNECTED -> R.color.status_disconnected
            }
            val bg = binding.statusDot.background as? GradientDrawable
            bg?.setColor(ContextCompat.getColor(this, dotColor))

            val devName = device?.name ?: device?.address ?: "Computer"
            binding.tvStatus.text = when (state) {
                BluetoothHidService.ConnectionState.CONNECTED -> "Connected to $devName"
                BluetoothHidService.ConnectionState.CONNECTING -> "Connecting to $devName..."
                BluetoothHidService.ConnectionState.DISCONNECTED -> "Disconnected — tap Devices"
            }
        }
    }

    override fun onLedStateChanged(numLock: Boolean, capsLock: Boolean, scrollLock: Boolean) {
        runOnUiThread {
            binding.tvCapsIndicator.visibility = if (capsLock) View.VISIBLE else View.GONE
            if (capsLock) {
                binding.tvCapsIndicator.setTextColor(ContextCompat.getColor(this, R.color.key_accent))
            }
        }
    }

    override fun onError(message: String) {
        runOnUiThread {
            Toast.makeText(this, message, Toast.LENGTH_LONG).show()
        }
    }
}
