package com.example

import android.annotation.SuppressLint
import android.app.Notification
import android.app.NotificationChannel
import android.app.NotificationManager
import android.app.Service
import android.bluetooth.BluetoothAdapter
import android.bluetooth.BluetoothDevice
import android.bluetooth.BluetoothManager
import android.bluetooth.le.ScanCallback
import android.bluetooth.le.ScanResult
import android.content.Context
import android.content.Intent
import android.os.Build
import android.os.IBinder
import android.util.Log
import androidx.core.app.NotificationCompat

class DeviceMonitorService : Service() {

    private var bluetoothAdapter: BluetoothAdapter? = null
    private var isScanning = false

    private val bluetoothReceiver = object : android.content.BroadcastReceiver() {
        @SuppressLint("MissingPermission")
        override fun onReceive(context: Context?, intent: Intent?) {
            val action = intent?.action
            Log.d(TAG, "Bluetooth Broadcast Intent Received Action: $action")
            if (BluetoothDevice.ACTION_ACL_CONNECTED == action || BluetoothDevice.ACTION_FOUND == action) {
                val device: BluetoothDevice? = if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU) {
                    intent.getParcelableExtra(BluetoothDevice.EXTRA_DEVICE, BluetoothDevice::class.java)
                } else {
                    @Suppress("DEPRECATION")
                    intent.getParcelableExtra(BluetoothDevice.EXTRA_DEVICE)
                }
                
                val name = device?.name ?: intent.getStringExtra(BluetoothDevice.EXTRA_NAME)
                Log.d(TAG, "Bluetooth device action $action: device name = $name, address = ${device?.address}")
                if (name != null) {
                    processScannedName(name)
                }
            } else if (BluetoothAdapter.ACTION_DISCOVERY_FINISHED == action) {
                Log.d(TAG, "Classic Bluetooth discovery finished. Checking isScanning=$isScanning to restart...")
                if (isScanning) {
                    try {
                        bluetoothAdapter?.startDiscovery()
                    } catch (e: Exception) {
                        Log.e(TAG, "Failed to restart classic discovery: ${e.message}")
                    }
                }
            }
        }
    }

    companion object {
        private const val TAG = "DeviceMonitorService"
        private const val CHANNEL_ID = "device_monitor_service_channel"
        private const val NOTIFICATION_ID = 2691

        private val TARGET_DEVICE_NAMES = setOf(
            "AB Shutter 3",
            "AB SHUTTER 3",
            "AB-Shutter-3",
            "ABShutter3",
            "AIB Shutter 3"
        )

        // Broadcast actions for easily triggering simulated scans / UI updates
        const val ACTION_START_MONITORING = "com.example.ACTION_START_MONITORING"
        const val ACTION_STOP_MONITORING = "com.example.ACTION_STOP_MONITORING"
        const val ACTION_SIMULATE_DETECTION = "com.example.ACTION_SIMULATE_DETECTION"
    }

    override fun onCreate() {
        super.onCreate()
        Log.d(TAG, "DeviceMonitorService onCreate")
        createNotificationChannel()

        val bluetoothManager = getSystemService(Context.BLUETOOTH_SERVICE) as? BluetoothManager
        bluetoothAdapter = bluetoothManager?.adapter

        val filter = android.content.IntentFilter().apply {
            addAction(BluetoothDevice.ACTION_ACL_CONNECTED)
            addAction(BluetoothDevice.ACTION_FOUND)
            addAction(BluetoothAdapter.ACTION_DISCOVERY_FINISHED)
        }
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU) {
            registerReceiver(bluetoothReceiver, filter, Context.RECEIVER_EXPORTED)
        } else {
            registerReceiver(bluetoothReceiver, filter)
        }
    }

    override fun onStartCommand(intent: Intent?, flags: Int, startId: Int): Int {
        val action = intent?.action
        Log.d(TAG, "DeviceMonitorService onStartCommand action=$action")

        // Crucial behavior: Always make sure the service is in foreground with the exact requested neutral state
        startNeutralForeground()

        when (action) {
            ACTION_START_MONITORING -> {
                startBluetoothScan()
            }
            ACTION_STOP_MONITORING -> {
                stopBluetoothScan()
                stopSelf()
            }
            ACTION_SIMULATE_DETECTION -> {
                Log.d(TAG, "Received simulated detection action trigger")
                onTargetDetected("Simulated AB Shutter 3 Detect")
            }
        }

        return START_STICKY
    }

    private fun startNeutralForeground() {
        val title = "Device Settings"
        val text = "Profil uređaja je aktivan" // Neutral Bosnian string

        val notification: Notification = NotificationCompat.Builder(this, CHANNEL_ID)
            .setContentTitle(title)
            .setContentText(text)
            .setSmallIcon(android.R.drawable.ic_menu_preferences) // Neutral icon
            .setPriority(NotificationCompat.PRIORITY_LOW)
            .setOngoing(true)
            .build()

        startForeground(NOTIFICATION_ID, notification)
    }

    @SuppressLint("MissingPermission")
    private fun startBluetoothScan() {
        if (isScanning) return
        
        val adapter = bluetoothAdapter
        if (adapter == null || !adapter.isEnabled) {
            Log.w(TAG, "Bluetooth is disabled or not supported. Live hardware scan aborted.")
            isScanning = true // set true to allow simulated actions perfectly
            return
        }

        val scanner = adapter.bluetoothLeScanner
        if (scanner == null) {
            Log.w(TAG, "BluetoothLeScanner is unavailable.")
            return
        }

        try {
            Log.d(TAG, "BLUETOOTH_SCAN_STARTED")
            Log.d(TAG, "Starting Bluetooth LE hardware scanner...")
            scanner.startScan(leScanCallback)
            isScanning = true
        } catch (e: Exception) {
            Log.e(TAG, "Error starting BLE scan: ${e.message}")
        }

        try {
            Log.d(TAG, "Starting Classic Bluetooth discovery scanner...")
            if (adapter.isDiscovering) {
                adapter.cancelDiscovery()
            }
            adapter.startDiscovery()
            isScanning = true
        } catch (e: Exception) {
            Log.e(TAG, "Error starting classic bluetooth discovery: ${e.message}")
        }
    }

    @SuppressLint("MissingPermission")
    private fun stopBluetoothScan() {
        if (!isScanning) return
        val scanner = bluetoothAdapter?.bluetoothLeScanner
        if (scanner != null) {
            try {
                scanner.stopScan(leScanCallback)
            } catch (e: Exception) {
                Log.e(TAG, "Error stopping BLE scan: ${e.message}")
            }
        }
        try {
            if (bluetoothAdapter?.isDiscovering == true) {
                bluetoothAdapter?.cancelDiscovery()
            }
        } catch (e: Exception) {
            Log.e(TAG, "Error cancelling classic discovery: ${e.message}")
        }
        isScanning = false
        Log.d(TAG, "Stopped Bluetooth scan.")
    }

    private val leScanCallback = object : ScanCallback() {
        @SuppressLint("MissingPermission")
        override fun onScanResult(callbackType: Int, result: ScanResult?) {
            super.onScanResult(callbackType, result)
            val device: BluetoothDevice? = result?.device
            val name = result?.scanRecord?.deviceName ?: device?.name
            if (name != null) {
                Log.d(TAG, "BLUETOOTH_DEVICE_FOUND name=$name")
                processScannedName(name)
            }
        }

        override fun onBatchScanResults(results: MutableList<ScanResult>?) {
            super.onBatchScanResults(results)
            results?.forEach { result ->
                @SuppressLint("MissingPermission")
                val name = result.scanRecord?.deviceName ?: result.device?.name
                if (name != null) {
                    Log.d(TAG, "BLUETOOTH_DEVICE_FOUND name=$name")
                    processScannedName(name)
                }
            }
        }

        override fun onScanFailed(errorCode: Int) {
            super.onScanFailed(errorCode)
            Log.e(TAG, "Bluetooth BLE Scan failed with system error code: $errorCode")
        }
    }

    private fun processScannedName(name: String) {
        val trimmed = name.trim()
        val prefs = DeviceSettingsPrefs(applicationContext)
        val customName = prefs.targetDeviceName.trim()

        val isTarget = TARGET_DEVICE_NAMES.any { target ->
            target.equals(trimmed, ignoreCase = true)
        } || trimmed.contains("AB Shutter", ignoreCase = true) || 
          trimmed.contains("Shutter 3", ignoreCase = true) ||
          trimmed.contains("AB Shutter 3", ignoreCase = true) ||
          (customName.isNotEmpty() && trimmed.equals(customName, ignoreCase = true))

        if (isTarget) {
            Log.d(TAG, "AB_SHUTTER_3_DETECTED")
            Log.d(TAG, "Target device detected physically in Bluetooth scan results: $trimmed")
            onTargetDetected(trimmed)
        }
    }

    private fun onTargetDetected(deviceName: String) {
        // Stop scanning momentarily to save resource and avoid duplicates (which are also guarded by SosPendingManager)
        Log.d(TAG, "onTargetDetected triggered for device name: $deviceName")
        SosPendingManager.startPendingSosWindow(applicationContext, deviceName)
    }

    private fun createNotificationChannel() {
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.O) {
            val serviceChannel = NotificationChannel(
                CHANNEL_ID,
                "Device Settings Utility Profile",
                NotificationManager.IMPORTANCE_LOW
            )
            val manager = getSystemService(NotificationManager::class.java)
            manager?.createNotificationChannel(serviceChannel)
        }
    }

    override fun onDestroy() {
        stopBluetoothScan()
        try {
            unregisterReceiver(bluetoothReceiver)
        } catch (e: Exception) {
            Log.e(TAG, "Error unregistering receiver: ${e.message}")
        }
        super.onDestroy()
        Log.d(TAG, "DeviceMonitorService onDestroy")
    }

    override fun onBind(intent: Intent?): IBinder? {
        return null
    }
}
