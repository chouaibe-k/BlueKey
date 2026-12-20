package com.chouaibe.bluekey

import android.Manifest
import android.annotation.SuppressLint
import android.bluetooth.BluetoothAdapter
import android.bluetooth.BluetoothDevice
import android.bluetooth.BluetoothManager
import android.content.BroadcastReceiver
import android.content.ComponentName
import android.content.Context
import android.content.Intent
import android.content.IntentFilter
import android.content.ServiceConnection
import android.content.pm.PackageManager
import android.content.res.Configuration
import android.graphics.drawable.GradientDrawable
import android.os.Build
import android.os.Bundle
import android.os.Handler
import android.os.IBinder
import android.os.Looper
import android.provider.Settings
import android.view.View
import android.view.inputmethod.EditorInfo
import android.widget.ArrayAdapter
import android.widget.Toast
import androidx.activity.result.contract.ActivityResultContracts
import androidx.appcompat.app.AlertDialog
import androidx.appcompat.app.AppCompatActivity
import androidx.core.content.ContextCompat
import androidx.core.view.ViewCompat
import androidx.core.view.WindowInsetsCompat
import com.chouaibe.bluekey.databinding.ActivityMainBinding
import com.chouaibe.bluekey.hid.BluetoothHidService
import com.chouaibe.bluekey.ui.KeyboardBuilder

class MainActivity : AppCompatActivity(), BluetoothHidService.Listener {

    private lateinit var binding: ActivityMainBinding
    private lateinit var keyboardBuilder: KeyboardBuilder

    private var hidService: BluetoothHidService? = null
    private var serviceBound = false
    private var currentMode = KeyboardBuilder.Mode.QWERTY

    // Active discovery state for Devices dialog
    private val discoveredDevices = mutableListOf<BluetoothDevice>()
    private val dialogItems = mutableListOf<String>()
    private val dialogDeviceRefs = mutableListOf<BluetoothDevice?>()
    private var dialogAdapter: ArrayAdapter<String>? = null
    private var activeDeviceDialog: AlertDialog? = null
    private var pendingBondDevice: BluetoothDevice? = null
    private var receiverRegistered = false

    private val permissionLauncher = registerForActivityResult(
        ActivityResultContracts.RequestMultiplePermissions()
    ) { results ->
        val btGranted = if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.S) {
            results[Manifest.permission.BLUETOOTH_CONNECT] == true
        } else {
            true
        }
        if (btGranted) {
            startAndBindHidService()
        } else {
            Toast.makeText(
                this,
                "Bluetooth permissions are required to act as a wireless keyboard.",
                Toast.LENGTH_LONG
            ).show()
        }
    }

    private val btReceiver = object : BroadcastReceiver() {
        @SuppressLint("MissingPermission")
        override fun onReceive(context: Context?, intent: Intent?) {
            when (intent?.action) {
                BluetoothDevice.ACTION_FOUND -> {
                    val device: BluetoothDevice? = if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU) {
                        intent.getParcelableExtra(BluetoothDevice.EXTRA_DEVICE, BluetoothDevice::class.java)
                    } else {
                        @Suppress("DEPRECATION")
                        intent.getParcelableExtra(BluetoothDevice.EXTRA_DEVICE)
                    }
                    if (device != null && discoveredDevices.none { it.address == device.address }) {
                        // Only list devices that have a name or are not already in paired list
                        val alreadyPaired = hidService?.getPairedDevices()?.any { it.address == device.address } == true
                        if (!alreadyPaired && !device.name.isNullOrBlank()) {
                            discoveredDevices.add(device)
                            refreshDeviceDialogList()
                        }
                    }
                }
                BluetoothAdapter.ACTION_DISCOVERY_FINISHED -> {
                    refreshDeviceDialogList(scanFinished = true)
                }
                BluetoothAdapter.ACTION_STATE_CHANGED -> {
                    val state = intent.getIntExtra(BluetoothAdapter.EXTRA_STATE, BluetoothAdapter.ERROR)
                    if (state == BluetoothAdapter.STATE_ON) {
                        hidService?.initHidProfileIfNeeded()
                    }
                }
                BluetoothDevice.ACTION_BOND_STATE_CHANGED -> {
                    val device: BluetoothDevice? = if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU) {
                        intent.getParcelableExtra(BluetoothDevice.EXTRA_DEVICE, BluetoothDevice::class.java)
                    } else {
                        @Suppress("DEPRECATION")
                        intent.getParcelableExtra(BluetoothDevice.EXTRA_DEVICE)
                    }
                    val bondState = intent.getIntExtra(BluetoothDevice.EXTRA_BOND_STATE, BluetoothDevice.BOND_NONE)
                    if (device != null && bondState == BluetoothDevice.BOND_BONDED) {
                        Toast.makeText(
                            this@MainActivity,
                            "Paired with ${device.name ?: device.address}! Connecting...",
                            Toast.LENGTH_SHORT
                        ).show()
                        Handler(Looper.getMainLooper()).postDelayed({
                            hidService?.connect(device)
                        }, 1500)
                        if (pendingBondDevice?.address == device.address) {
                            pendingBondDevice = null
                        }
                        refreshDeviceDialogList()
                    }
                }
            }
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

        applySystemBarInsets()
        applyOrientationLayout(resources.configuration.orientation)
        registerBtReceiver()
        setupKeyboard()
        setupControls()
        ensurePermissionsAndStart()
        AppUpdater.checkForUpdates(this)
    }

    override fun onConfigurationChanged(newConfig: Configuration) {
        super.onConfigurationChanged(newConfig)
        applyOrientationLayout(newConfig.orientation)
        keyboardBuilder.render(binding.keyboardContainer, currentMode)
    }

    private fun applyOrientationLayout(orientation: Int) {
        val isLandscape = orientation == Configuration.ORIENTATION_LANDSCAPE
        binding.previewCard.visibility = if (isLandscape) View.GONE else View.VISIBLE
    }

    override fun onDestroy() {
        super.onDestroy()
        if (receiverRegistered) {
            unregisterReceiver(btReceiver)
            receiverRegistered = false
        }
        if (serviceBound) {
            hidService?.removeListener(this)
            unbindService(serviceConnection)
            serviceBound = false
        }
    }

    private fun applySystemBarInsets() {
        val baseLeft = binding.rootLayout.paddingLeft
        val baseTop = binding.rootLayout.paddingTop
        val baseRight = binding.rootLayout.paddingRight
        val baseBottom = binding.rootLayout.paddingBottom

        ViewCompat.setOnApplyWindowInsetsListener(binding.rootLayout) { v, insets ->
            val bars = insets.getInsets(WindowInsetsCompat.Type.systemBars())
            v.setPadding(
                baseLeft + bars.left,
                baseTop + bars.top,
                baseRight + bars.right,
                baseBottom + bars.bottom
            )
            insets
        }
    }

    private fun registerBtReceiver() {
        val filter = IntentFilter().apply {
            addAction(BluetoothDevice.ACTION_FOUND)
            addAction(BluetoothAdapter.ACTION_DISCOVERY_FINISHED)
            addAction(BluetoothDevice.ACTION_BOND_STATE_CHANGED)
            addAction(BluetoothAdapter.ACTION_STATE_CHANGED)
        }
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU) {
            registerReceiver(btReceiver, filter, Context.RECEIVER_EXPORTED)
        } else {
            registerReceiver(btReceiver, filter)
        }
        receiverRegistered = true
    }

    private fun setupKeyboard() {
        keyboardBuilder = KeyboardBuilder(
            context = this,
            onKeyTap = { modifier, usageId, previewLabel ->
                if (ensureConnectedToast()) {
                    hidService?.sendKeyPress(modifier, usageId)
                    appendPreview(previewLabel)
                }
            },
            onConsumerTap = { usageId ->
                if (ensureConnectedToast()) {
                    hidService?.sendConsumerKey(usageId)
                }
            },
            onComboTap = { modifier, usageId, previewLabel ->
                if (ensureConnectedToast()) {
                    hidService?.sendKeyPress(modifier, usageId)
                    appendPreview(previewLabel)
                }
            }
        )
        selectMode(KeyboardBuilder.Mode.QWERTY)
    }

    private fun appendPreview(label: String?) {
        if (label == null) return
        val current = binding.tvTypedPreview.text.toString()
        if (label == "\b") {
            if (current.isNotEmpty()) {
                binding.tvTypedPreview.text = current.dropLast(1)
            }
        } else {
            val next = current + label
            binding.tvTypedPreview.text = if (next.length > 300) next.takeLast(300) else next
        }
    }

    private fun setupControls() {
        binding.btnDevices.setOnClickListener {
            showDevicePickerDialog()
        }

        binding.btnSendText.setOnClickListener {
            sendQuickText()
        }

        binding.btnClearLog.setOnClickListener {
            binding.tvTypedPreview.text = ""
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
        appendPreview(text)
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
        if (checkSelfPermission(Manifest.permission.ACCESS_FINE_LOCATION) != PackageManager.PERMISSION_GRANTED) {
            needed.add(Manifest.permission.ACCESS_FINE_LOCATION)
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

        discoveredDevices.clear()
        try {
            if (adapter.isDiscovering) adapter.cancelDiscovery()
            adapter.startDiscovery()
        } catch (_: SecurityException) {
            Toast.makeText(this, "Grant Location/Nearby Devices permission to scan for PCs.", Toast.LENGTH_SHORT).show()
        }

        dialogAdapter = ArrayAdapter(this, android.R.layout.simple_list_item_1, dialogItems)
        refreshDeviceDialogList()

        val hidReady = hidService?.isHidRegistered() == true
        val dialogTitle = if (hidReady) "Bluetooth Computers (HID Ready)" else "Bluetooth Computers (HID Not Ready)"

        activeDeviceDialog = AlertDialog.Builder(this)
            .setTitle(dialogTitle)
            .setAdapter(dialogAdapter) { _, which ->
                val target = dialogDeviceRefs.getOrNull(which)
                val svc = hidService
                val connected = svc?.getConnectedDevice()
                if (which == 0 && connected != null && target == null) {
                    svc.disconnect()
                } else if (target != null) {
                    try { if (adapter.isDiscovering) adapter.cancelDiscovery() } catch (_: Exception) {}
                    if (target.bondState == BluetoothDevice.BOND_BONDED) {
                        svc?.connect(target)
                    } else {
                        pendingBondDevice = target
                        Toast.makeText(this, "Pairing with ${target.name ?: target.address}...", Toast.LENGTH_SHORT).show()
                        target.createBond()
                    }
                }
            }
            .setNeutralButton("Discoverable (PC Pair)") { _, _ ->
                // Makes phone visible so Windows (Dell OptiPlex 3000) can find it via Add Device -> Bluetooth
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
            .setNegativeButton("Close") { _, _ ->
                try { if (adapter.isDiscovering) adapter.cancelDiscovery() } catch (_: Exception) {}
            }
            .setOnDismissListener {
                try { if (adapter.isDiscovering) adapter.cancelDiscovery() } catch (_: Exception) {}
                activeDeviceDialog = null
            }
            .show()
    }

    @SuppressLint("MissingPermission")
    private fun refreshDeviceDialogList(scanFinished: Boolean = false) {
        val svc = hidService
        val paired = svc?.getPairedDevices().orEmpty()
        val connected = svc?.getConnectedDevice()

        dialogItems.clear()
        dialogDeviceRefs.clear()

        if (connected != null) {
            dialogItems.add("Disconnect from ${connected.name ?: connected.address}")
            dialogDeviceRefs.add(null)
        }

        if (paired.isNotEmpty()) {
            for (d in paired) {
                val suffix = if (d.address == connected?.address) " (Connected)" else " (Paired)"
                dialogItems.add("${d.name ?: "Unknown Device"}$suffix\n${d.address}")
                dialogDeviceRefs.add(d)
            }
        }

        if (discoveredDevices.isNotEmpty()) {
            for (d in discoveredDevices) {
                dialogItems.add("${d.name ?: "Nearby PC"} (Tap to Pair)\n${d.address}")
                dialogDeviceRefs.add(d)
            }
        } else if (!scanFinished) {
            dialogItems.add("Scanning for nearby PCs...\nTip: On your Dell OptiPlex, open Windows Bluetooth Settings -> Add device -> Bluetooth")
            dialogDeviceRefs.add(null)
        } else if (paired.isEmpty()) {
            dialogItems.add("No PCs found.\nTap 'Discoverable (PC Pair)' below and add from Windows Bluetooth settings.")
            dialogDeviceRefs.add(null)
        }

        dialogAdapter?.notifyDataSetChanged()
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
