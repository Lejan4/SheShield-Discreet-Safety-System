package com.example

import android.annotation.SuppressLint
import android.bluetooth.*
import android.bluetooth.le.*
import android.content.Context
import android.os.Build
import android.os.Handler
import android.os.Looper
import android.os.ParcelUuid
import org.json.JSONObject
import java.nio.ByteBuffer
import java.util.UUID
import java.io.ByteArrayOutputStream

@SuppressLint("MissingPermission")
class BleRelay(private val context:Context,private val onDevice:(BluetoothDevice,Int)->Unit,private val extra:()->JSONObject?) {
    private val manager=context.getSystemService(BluetoothManager::class.java)
    private val adapter=manager?.adapter
    private val queue=RelayStore(context)
    private val handler=Handler(Looper.getMainLooper())
    private var uuid:UUID?=null
    private var server:BluetoothGattServer?=null
    private var client:BluetoothGatt?=null
    private var busy=false
    private var running=false
    private var publishedService:BluetoothGattService?=null
    private var control:BluetoothGattCharacteristic?=null
    private var stream:BluetoothGattCharacteristic?=null
    private val snapshots=mutableMapOf<String,ByteArray>()
    private val cursors=mutableMapOf<String,Int>()
    private val mtus=mutableMapOf<String,Int>()
    private val attempted=mutableMapOf<String,Long>()
    private var timeout:Runnable?=null
    private var page=0
    private var expected=-1
    private var received=ByteArrayOutputStream()
    private val controlId=UUID.fromString("77db2783-8c21-4c6a-9fb0-38650589c941")
    private val streamId=UUID.fromString("77db2783-8c21-4c6a-9fb0-38650589c942")
    private val advertisingCallback=object:AdvertiseCallback(){
        override fun onStartFailure(errorCode:Int){AppStatus.message.value="Telefon ne podržava lokalno oglašavanje ($errorCode)"}
    }
    private val serverCallback=object:BluetoothGattServerCallback(){
        override fun onConnectionStateChange(device:BluetoothDevice,status:Int,newState:Int) {
            if(newState==BluetoothProfile.STATE_DISCONNECTED)synchronized(snapshots){snapshots.remove(device.address);cursors.remove(device.address);mtus.remove(device.address)}
        }
        override fun onMtuChanged(device:BluetoothDevice,mtu:Int){synchronized(snapshots){mtus[device.address]=mtu}}
        override fun onCharacteristicWriteRequest(device:BluetoothDevice,requestId:Int,characteristic:BluetoothGattCharacteristic,preparedWrite:Boolean,responseNeeded:Boolean,offset:Int,value:ByteArray) {
            var status=BluetoothGatt.GATT_FAILURE
            if(characteristic.uuid==controlId && !preparedWrite && offset==0 && value.size==4) {
                synchronized(snapshots) {
                    val index=ByteBuffer.wrap(value).int
                    if(index==0 && snapshots.size<4) {
                        runCatching {queue.export(extra())}.getOrNull()?.takeIf {it.size in 1..256000}?.let {snapshots[device.address]=it}
                    }
                    val blob=snapshots[device.address]
                    if(blob!=null && index in 0 until ((blob.size+CHUNK-1)/CHUNK)){cursors[device.address]=index;status=BluetoothGatt.GATT_SUCCESS}
                }
            }
            if(responseNeeded)server?.sendResponse(device,requestId,status,0,null)
        }
        override fun onCharacteristicReadRequest(device:BluetoothDevice,requestId:Int,offset:Int,characteristic:BluetoothGattCharacteristic) {
            synchronized(snapshots) {
                val blob=snapshots[device.address];val index=cursors[device.address] ?: 0
                if(characteristic.uuid!=streamId || blob==null){server?.sendResponse(device,requestId,BluetoothGatt.GATT_FAILURE,0,null);return}
                val start=index*CHUNK;val end=minOf(start+CHUNK,blob.size)
                if(start>=end){server?.sendResponse(device,requestId,BluetoothGatt.GATT_FAILURE,0,null);return}
                val response=ByteBuffer.allocate(8+end-start).putInt(blob.size).putInt(index).put(blob,start,end-start).array()
                if(offset>response.size){server?.sendResponse(device,requestId,BluetoothGatt.GATT_INVALID_OFFSET,offset,null);return}
                val max=(mtus[device.address] ?: 23)-1
                server?.sendResponse(device,requestId,BluetoothGatt.GATT_SUCCESS,offset,response.copyOfRange(offset,minOf(response.size,offset+max)))
            }
        }
        override fun onServiceAdded(status:Int,service:BluetoothGattService) {
            if(status!=BluetoothGatt.GATT_SUCCESS || !running || service!==publishedService)return
            handler.post {
                if(!running || service!==publishedService)return@post
                runCatching {adapter?.bluetoothLeAdvertiser?.startAdvertising(AdvertiseSettings.Builder().setAdvertiseMode(AdvertiseSettings.ADVERTISE_MODE_LOW_POWER)
                    .setConnectable(true).setTxPowerLevel(AdvertiseSettings.ADVERTISE_TX_POWER_MEDIUM).build(),
                    AdvertiseData.Builder().addServiceUuid(ParcelUuid(service.uuid)).setIncludeDeviceName(false).build(),advertisingCallback)}
            }
        }
    }
    private val clientCallback=object:BluetoothGattCallback(){
        override fun onConnectionStateChange(gatt:BluetoothGatt,status:Int,newState:Int) {
            handler.post {
                if(gatt!==client){gatt.close();return@post}
                if(status==BluetoothGatt.GATT_SUCCESS && newState==BluetoothProfile.STATE_CONNECTED) {
                    if(!gatt.requestMtu(185))gatt.discoverServices()
                } else finish()
            }
        }
        override fun onMtuChanged(gatt:BluetoothGatt,mtu:Int,status:Int){handler.post {if(gatt===client)gatt.discoverServices()}}
        override fun onServicesDiscovered(gatt:BluetoothGatt,status:Int) {handler.post {
            if(gatt!==client)return@post
            val service=gatt.getService(uuid)
            control=service?.getCharacteristic(controlId);stream=service?.getCharacteristic(streamId)
            if(status!=BluetoothGatt.GATT_SUCCESS || control==null || stream==null){finish();return@post}
            page=0;expected=-1;received=ByteArrayOutputStream();writePage()
        }}
        override fun onCharacteristicWrite(gatt:BluetoothGatt,characteristic:BluetoothGattCharacteristic,status:Int){handler.post {
            if(gatt!==client)return@post
            if(status!=BluetoothGatt.GATT_SUCCESS || stream==null || !gatt.readCharacteristic(stream))finish()
        }}
        @Deprecated("Legacy callback") override fun onCharacteristicRead(gatt:BluetoothGatt,characteristic:BluetoothGattCharacteristic,status:Int) {
            @Suppress("DEPRECATION") val bytes=characteristic.value ?: ByteArray(0)
            onRead(gatt,bytes,status)
        }
        override fun onCharacteristicRead(gatt:BluetoothGatt,characteristic:BluetoothGattCharacteristic,value:ByteArray,status:Int)=onRead(gatt,value,status)
    }
    private fun onRead(gatt:BluetoothGatt,value:ByteArray,status:Int){handler.post {
        if(gatt!==client)return@post
        if(status!=BluetoothGatt.GATT_SUCCESS || value.size<8){finish();return@post}
        runCatching {
            val b=ByteBuffer.wrap(value);val total=b.int;val index=b.int
            require(total in 1..256000 && index==page && (expected==-1 || total==expected))
            expected=total;received.write(value,8,value.size-8);require(received.size()<=total)
            if(received.size()==total) {
                val offer=queue.ingest(received.toByteArray())
                if(offer!=null)AppStatus.offer.value=offer
                DeviceMonitorService.request(context,DeviceMonitorService.ACTION_FLUSH)
                AppStatus.message.value="Lokalna razmjena je završena";finish()
            } else {page++;writePage()}
        }.onFailure {finish()}
    }}
    private fun writePage() {
        val gatt=client ?: return;val c=control ?: return
        val value=ByteBuffer.allocate(4).putInt(page).array()
        val started=if(Build.VERSION.SDK_INT>=33)gatt.writeCharacteristic(c,value,BluetoothGattCharacteristic.WRITE_TYPE_DEFAULT)==BluetoothStatusCodes.SUCCESS
        else {
            @Suppress("DEPRECATION")
            c.value=value
            c.writeType=BluetoothGattCharacteristic.WRITE_TYPE_DEFAULT
            @Suppress("DEPRECATION")
            gatt.writeCharacteristic(c)
        }
        if(!started)finish()
    }
    fun start() {
        val prefs=DeviceSettingsPrefs(context)
        if(!prefs.bool("relay",true)){uuid=null;running=false;return}
        val key=prefs.networkKey() ?: return
        uuid=RelayCrypto.serviceUuid(key);running=true
        if(adapter?.isEnabled!=true)return
        runCatching {
            server=manager?.openGattServer(context,serverCallback)
            val service=BluetoothGattService(uuid,BluetoothGattService.SERVICE_TYPE_PRIMARY)
            service.addCharacteristic(BluetoothGattCharacteristic(controlId,BluetoothGattCharacteristic.PROPERTY_WRITE,BluetoothGattCharacteristic.PERMISSION_WRITE))
            service.addCharacteristic(BluetoothGattCharacteristic(streamId,BluetoothGattCharacteristic.PROPERTY_READ,BluetoothGattCharacteristic.PERMISSION_READ))
            publishedService=service;server?.addService(service)
        }.onFailure {AppStatus.message.value="Lokalni prenos nije dostupan na ovom telefonu"}
    }
    fun filters():List<ScanFilter> {
        val saved=DeviceSettingsPrefs(context).devices().mapNotNull {runCatching {ScanFilter.Builder().setDeviceAddress(it.getString("mac")).build()}.getOrNull()}.toMutableList()
        uuid?.let {saved.add(ScanFilter.Builder().setServiceUuid(ParcelUuid(it)).build())};return saved
    }
    fun found(result:ScanResult) {
        onDevice(result.device,result.rssi)
        val service=uuid ?: return
        if(result.scanRecord?.serviceUuids?.contains(ParcelUuid(service))!=true || !DeviceSettingsPrefs(context).bool("relay",true))return
        handler.post {
            val now=System.currentTimeMillis();val address=result.device.address
            if(!running || busy || now-(attempted[address] ?: 0)<30_000)return@post
            if(attempted.size>100)attempted.clear()
            attempted[address]=now;busy=true
            timeout=Runnable {finish()}.also {handler.postDelayed(it,45_000)}
            runCatching {client=result.device.connectGatt(context,false,clientCallback,BluetoothDevice.TRANSPORT_LE)}.onFailure {finish()}
        }
    }
    private fun finish() {
        timeout?.let {handler.removeCallbacks(it)};timeout=null
        runCatching {client?.disconnect()};runCatching {client?.close()};client=null;busy=false;control=null;stream=null
    }
    fun stop() {
        running=false;publishedService=null;finish();runCatching {adapter?.bluetoothLeAdvertiser?.stopAdvertising(advertisingCallback)}
        runCatching {server?.close()};server=null;synchronized(snapshots){snapshots.clear();cursors.clear();mtus.clear()}
    }
    companion object{private const val CHUNK=160}
}
