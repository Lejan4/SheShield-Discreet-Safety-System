package com.example

import android.app.PendingIntent
import android.bluetooth.le.BluetoothLeScanner
import android.bluetooth.le.ScanResult
import android.content.BroadcastReceiver
import android.content.Context
import android.content.Intent
import android.os.Build

class BleWakeReceiver:BroadcastReceiver() {
    override fun onReceive(context:Context,intent:Intent) {
        if(Build.VERSION.SDK_INT<26)return
        if(intent.action!="${context.packageName}.BLE_WAKE" || !DeviceSettingsPrefs(context).isMonitoringActive)return
        if(intent.getIntExtra(BluetoothLeScanner.EXTRA_ERROR_CODE,0)!=0)return
        val results=if(Build.VERSION.SDK_INT>=33)intent.getParcelableArrayListExtra(BluetoothLeScanner.EXTRA_LIST_SCAN_RESULT,ScanResult::class.java)
        else @Suppress("DEPRECATION") intent.getParcelableArrayListExtra<ScanResult>(BluetoothLeScanner.EXTRA_LIST_SCAN_RESULT)
        if(!results.isNullOrEmpty())DeviceMonitorService.wake(context,ArrayList(results.take(8)))
    }
    companion object {
        fun intent(context:Context):PendingIntent=PendingIntent.getBroadcast(context,726,
            Intent(context,BleWakeReceiver::class.java).setAction("${context.packageName}.BLE_WAKE"),
            PendingIntent.FLAG_UPDATE_CURRENT or (if(Build.VERSION.SDK_INT>=31)PendingIntent.FLAG_MUTABLE else 0))
    }
}
