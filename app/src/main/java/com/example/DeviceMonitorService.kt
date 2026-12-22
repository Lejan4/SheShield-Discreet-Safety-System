package com.example

import android.Manifest
import android.annotation.SuppressLint
import android.app.*
import android.bluetooth.*
import android.bluetooth.le.*
import android.content.*
import android.content.pm.PackageManager
import android.content.pm.ServiceInfo
import android.hardware.*
import android.net.ConnectivityManager
import android.net.Network
import android.os.*
import androidx.core.app.NotificationCompat
import androidx.core.content.ContextCompat
import com.example.core.Rules
import com.example.core.AudioPolicy
import kotlinx.coroutines.*
import java.util.concurrent.atomic.AtomicBoolean

@SuppressLint("MissingPermission")
class DeviceMonitorService:Service(),SensorEventListener {
    private val handler=Handler(Looper.getMainLooper())
    private val scope=CoroutineScope(SupervisorJob()+Dispatchers.IO)
    private lateinit var prefs:DeviceSettingsPrefs
    private var adapter:BluetoothAdapter?=null
    private var relay:BleRelay?=null
    private var hotspot:HotspotBridge?=null
    private var sensors:SensorManager?=null
    private var motionThread:HandlerThread?=null
    private var motionHandler:Handler?=null
    @Volatile private var sensorRegistered=false
    @Volatile private var lastMotionNanos=0L
    private var motionRegisteredAt=0L
    private var sensorLock:PowerManager.WakeLock?=null
    private var backgroundLock:PowerManager.WakeLock?=null
    private var audio:AudioEvidence?=null
    private var microphonePrepared=false
    private var wakeScanning=false
    @Volatile private var enabled=true
    @Volatile private var shakeEnabled=true
    private var knownDevices:List<org.json.JSONObject> = emptyList()
    private var scanning=false
    private var nextScan=0L
    private var discoveryUntil=0L
    private var lastDiscovery=0L
    private val presence=Rules.Presence()
    private val shake=Rules.Shake()
    private val flushing=AtomicBoolean(false)
    private var registered=false
    private var networkRegistered=false
    private var locationTypeActive=false
    private var configured=false
    private val networkCallback=object:ConnectivityManager.NetworkCallback(){override fun onAvailable(network:Network){flush()}}
    private val scanCallback=object:ScanCallback(){
        override fun onScanResult(callbackType:Int,result:ScanResult){handler.post {runCatching {relay?.found(result)}}}
        override fun onBatchScanResults(results:MutableList<ScanResult>){handler.post {results.forEach {runCatching {relay?.found(it)}}}}
        override fun onScanFailed(errorCode:Int){handler.post {scanning=false;AppStatus.bluetoothReady.value=false;nextScan=SystemClock.elapsedRealtime()+31_000;AppStatus.message.value="Bluetooth provjera čeka ponovni pokušaj ($errorCode)"}}
    }
    private val receiver=object:BroadcastReceiver(){
        override fun onReceive(context:Context,intent:Intent) {
            when(intent.action) {
                Intent.ACTION_SCREEN_OFF -> {discoveryUntil=0;stopScan();if(prefs.isMonitoringActive){ensureMotion();startScan()}}
                Intent.ACTION_SCREEN_ON -> if(prefs.isMonitoringActive)ensureMotion()
                BluetoothAdapter.ACTION_STATE_CHANGED -> if(intent.getIntExtra(BluetoothAdapter.EXTRA_STATE,-1)==BluetoothAdapter.STATE_ON)reload() else if(intent.getIntExtra(BluetoothAdapter.EXTRA_STATE,-1)==BluetoothAdapter.STATE_OFF){stopScan();relay?.stop();AppStatus.message.value="Bluetooth je isključen"}
                BluetoothDevice.ACTION_ACL_DISCONNECTED -> {
                    val device=if(Build.VERSION.SDK_INT>=33)intent.getParcelableExtra(BluetoothDevice.EXTRA_DEVICE,BluetoothDevice::class.java)
                    else @Suppress("DEPRECATION") intent.getParcelableExtra(BluetoothDevice.EXTRA_DEVICE)
                    val address=runCatching {device?.address}.getOrNull()
                    if(address!=null && device!=null && device.bondState==BluetoothDevice.BOND_BONDED && adapter?.isEnabled==true && knownDevices.any {Rules.sameDevice(it.optString("mac"),address)}) {
                        prefs.armDevice(address,true)
                        knownDevices=prefs.devices()
                        synchronized(presence){presence.disconnected(address)}
                    }
                }
                BluetoothDevice.ACTION_FOUND,BluetoothDevice.ACTION_ACL_CONNECTED -> {
                    val device=if(Build.VERSION.SDK_INT>=33)intent.getParcelableExtra(BluetoothDevice.EXTRA_DEVICE,BluetoothDevice::class.java)
                    else @Suppress("DEPRECATION") intent.getParcelableExtra(BluetoothDevice.EXTRA_DEVICE)
                    if(device!=null)found(device,intent.getShortExtra(BluetoothDevice.EXTRA_RSSI,0).toInt(),intent.action==BluetoothDevice.ACTION_ACL_CONNECTED)
                }
            }
        }
    }
    private val tick=object:Runnable {
        override fun run() {
            if(prefs.isMonitoringActive) {
                ensureMotion();audio?.checkAvailability()
                if(adapter?.isEnabled==true && !scanning)startScan()
                if(adapter?.isEnabled==true && SystemClock.elapsedRealtime()-lastDiscovery>45_000)runCatching {if(!adapter!!.isDiscovering){adapter!!.startDiscovery();lastDiscovery=SystemClock.elapsedRealtime()}}
                flush()
            }
            handler.postDelayed(this,15_000)
        }
    }
    override fun onCreate() {
        super.onCreate();prefs=DeviceSettingsPrefs(this)
        motionThread=HandlerThread("ProfileMotion",android.os.Process.THREAD_PRIORITY_MORE_FAVORABLE).apply {start()}
        motionHandler=Handler(motionThread!!.looper)
        active=this
        audio=AudioEvidence(this){foreground()}
        adapter=getSystemService(BluetoothManager::class.java)?.adapter
        hotspot=HotspotBridge(this)
        relay=BleRelay(this,{device,rssi->found(device,rssi)}){hotspot?.info()}
        val filter=IntentFilter().apply {addAction(Intent.ACTION_SCREEN_OFF);addAction(Intent.ACTION_SCREEN_ON);addAction(BluetoothAdapter.ACTION_STATE_CHANGED);addAction(BluetoothDevice.ACTION_FOUND);addAction(BluetoothDevice.ACTION_ACL_CONNECTED);addAction(BluetoothDevice.ACTION_ACL_DISCONNECTED)}
        if(Build.VERSION.SDK_INT>=33)registerReceiver(receiver,filter,Context.RECEIVER_EXPORTED) else registerReceiver(receiver,filter)
        registered=true
        runCatching {getSystemService(ConnectivityManager::class.java)?.registerDefaultNetworkCallback(networkCallback);networkRegistered=true}
    }
    override fun onStartCommand(intent:Intent?,flags:Int,startId:Int):Int {
        if(!prefs.isProfileCreated){stopSelf();return START_NOT_STICKY}
        if(!foreground()){stopSelf();return START_NOT_STICKY}
        if(prefs.isMonitoringActive && !configured)reload()
        when(intent?.action) {
            ACTION_STOP_MONITORING -> {prefs.isMonitoringActive=false;stopSelf();return START_NOT_STICKY}
            ACTION_DISCOVER -> {
                discoveryUntil=SystemClock.elapsedRealtime()+25_000;AppStatus.nearby.value=emptyList()
                stopScan();startScan();runCatching {adapter?.startDiscovery()}
                handler.postDelayed({if(SystemClock.elapsedRealtime()>=discoveryUntil){stopScan();if(prefs.isMonitoringActive)startScan() else stopSelf()}},26_000)
            }
            ACTION_WAKE_RESULTS -> {
                val results=if(Build.VERSION.SDK_INT>=33)intent.getParcelableArrayListExtra("results",ScanResult::class.java)
                else @Suppress("DEPRECATION") intent.getParcelableArrayListExtra<ScanResult>("results")
                acceptWakeResults(results.orEmpty())
            }
            ACTION_STOP_AUDIO -> audio?.stop()
            ACTION_FLUSH -> flush()
            ACTION_RELOAD -> reload()
            else -> Unit
        }
        SosPendingManager.restore(this);SosPendingManager.recoverDraft(this)
        return START_STICKY
    }
    private fun foreground():Boolean {
        val nm=getSystemService(NotificationManager::class.java)
        if(Build.VERSION.SDK_INT>=26)nm.createNotificationChannel(NotificationChannel("profile_background_v2","Profil uređaja",NotificationManager.IMPORTANCE_LOW).apply {setSound(null,null);enableVibration(false);lockscreenVisibility=Notification.VISIBILITY_PRIVATE})
        val tap=PendingIntent.getActivity(this,1,Intent(this,MainActivity::class.java),PendingIntent.FLAG_IMMUTABLE or PendingIntent.FLAG_UPDATE_CURRENT)
        val recording=AudioStatus.recording.value
        val notification=NotificationCompat.Builder(this,"profile_background_v2").setSmallIcon(R.drawable.ic_profile)
            .setContentTitle(if(recording)"Snimanje zvuka je aktivno" else "Profil")
            .setContentText(if(recording)"Zvuk se čuva na ovom telefonu" else if(prefs.bool("audioEnabled") && !microphonePrepared)"Otvorite profil za pripremu mikrofona" else "Praćenje uređaja u pozadini je aktivno")
            .setContentIntent(tap).setSilent(true).setVisibility(NotificationCompat.VISIBILITY_PRIVATE).setOngoing(true)
        if(recording)notification.addAction(0,"Zaustavi snimanje",PendingIntent.getService(this,724,Intent(this,DeviceMonitorService::class.java).setAction(ACTION_STOP_AUDIO),PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE))
        val built=notification.build()
        val locationGranted=ContextCompat.checkSelfPermission(this,Manifest.permission.ACCESS_FINE_LOCATION)==PackageManager.PERMISSION_GRANTED || ContextCompat.checkSelfPermission(this,Manifest.permission.ACCESS_COARSE_LOCATION)==PackageManager.PERMISSION_GRANTED
        val backgroundLocation=Build.VERSION.SDK_INT<29 || ContextCompat.checkSelfPermission(this,Manifest.permission.ACCESS_BACKGROUND_LOCATION)==PackageManager.PERMISSION_GRANTED
        val locationType=if(Build.VERSION.SDK_INT>=29 && locationGranted && (AppStatus.foreground || backgroundLocation || locationTypeActive))ServiceInfo.FOREGROUND_SERVICE_TYPE_LOCATION else 0
        val audioPermission=ContextCompat.checkSelfPermission(this,Manifest.permission.RECORD_AUDIO)==PackageManager.PERMISSION_GRANTED
        val wantMic=AudioPolicy.canPrepare(prefs.bool("audioEnabled"),audioPermission,AppStatus.foreground,microphonePrepared)
        var base=if(Build.VERSION.SDK_INT>=34)ServiceInfo.FOREGROUND_SERVICE_TYPE_SPECIAL_USE else if(Build.VERSION.SDK_INT>=29)ServiceInfo.FOREGROUND_SERVICE_TYPE_CONNECTED_DEVICE else 0
        if(Build.VERSION.SDK_INT>=34 && ContextCompat.checkSelfPermission(this,Manifest.permission.BLUETOOTH_CONNECT)==PackageManager.PERMISSION_GRANTED)base=base or ServiceInfo.FOREGROUND_SERVICE_TYPE_CONNECTED_DEVICE
        val micType=if(Build.VERSION.SDK_INT>=30 && wantMic)ServiceInfo.FOREGROUND_SERVICE_TYPE_MICROPHONE else 0
        fun promote(types:Int){if(Build.VERSION.SDK_INT>=29)startForeground(2691,built,types) else startForeground(2691,built)}
        var promoted:Int?=null
        // Location restrictions must not discard an otherwise eligible microphone.
        for(types in listOf(base or locationType or micType,base or micType,base or locationType,base).distinct()) {
            if(runCatching {promote(types)}.isSuccess){promoted=types;break}
        }
        val fallback=promoted!=null
        locationTypeActive=promoted?.let {it and ServiceInfo.FOREGROUND_SERVICE_TYPE_LOCATION!=0}==true
        microphonePrepared=if(Build.VERSION.SDK_INT>=30)promoted?.let {it and ServiceInfo.FOREGROUND_SERVICE_TYPE_MICROPHONE!=0}==true else fallback && wantMic
        val wasReady=AudioStatus.ready.value
        AudioStatus.ready.value=fallback && microphonePrepared && audioPermission && prefs.bool("audioEnabled")
        if(AudioStatus.ready.value && !wasReady && !recording)AudioStatus.message.value="Mikrofon je pripremljen za lokalni znak i rad u pozadini"
        AudioStatus.background.value=fallback
        if(fallback && !recording) {
            notification.setContentText(if(prefs.bool("audioEnabled") && !AudioStatus.ready.value)"Otvorite profil za pripremu mikrofona" else "Praćenje uređaja u pozadini je aktivno")
            runCatching {nm.notify(2691,notification.build())}
        }
        if(!fallback)AppStatus.message.value="Otvorite profil i provjerite dozvole"
        else if(prefs.bool("audioEnabled") && !AudioStatus.ready.value && !recording)AudioStatus.message.value="Otvorite profil da pripremite mikrofon; praćenje i SMS ostaju dostupni"
        return fallback
    }
    private fun reload() {
        configured=true
        stopScan();relay?.stop();hotspot?.stop();sensors?.unregisterListener(this);sensorRegistered=false;AppStatus.motionReady.value=false
        synchronized(shake){shake.reset()}
        sensorLock?.let {if(it.isHeld)it.release()};sensorLock=null
        backgroundLock?.let {if(it.isHeld)it.release()};backgroundLock=null
        handler.removeCallbacks(tick)
        enabled=prefs.isMonitoringActive;shakeEnabled=prefs.bool("shake",true);knownDevices=prefs.devices()
        synchronized(presence){knownDevices.forEach {presence.restore(it.getString("mac"),it.optBoolean("latched"))}}
        if(!prefs.bool("audioEnabled") && AudioStatus.recording.value)audio?.stop("Automatsko snimanje je isključeno")
        if(!enabled)return
        if(knownDevices.isNotEmpty() && prefs.bool("backgroundScan",true))backgroundLock=holdCpu("Profil:devices")
        if(adapter?.isEnabled==true){relay?.start();startScan()} else AppStatus.message.value="Bluetooth je isključen; pokreti ostaju dostupni"
        ensureMotion()
        handler.post(tick)
    }
    @SuppressLint("WakelockTimeout")
    private fun holdCpu(tag:String):PowerManager.WakeLock = getSystemService(PowerManager::class.java)
        .newWakeLock(PowerManager.PARTIAL_WAKE_LOCK,tag).apply {
            // Continuous non-wake-up sensors need CPU throughout the opt-in monitoring session.
            // reload/onDestroy release this lock; it is never tied to the Activity lifecycle.
            setReferenceCounted(false);acquire()
        }
    private fun ensureMotion() {
        if(!enabled || !shakeEnabled)return
        sensors=getSystemService(SensorManager::class.java)
        val sensor=sensors?.getDefaultSensor(Sensor.TYPE_ACCELEROMETER,true) ?: sensors?.getDefaultSensor(Sensor.TYPE_ACCELEROMETER)
        if(sensor==null){AppStatus.motionReady.value=false;AppStatus.message.value="Telefon nema akcelerometar";return}
        if(!sensor.isWakeUpSensor && prefs.bool("screenOffShake",true) && sensorLock?.isHeld!=true) sensorLock=holdCpu("Profil:motion")
        val now=SystemClock.elapsedRealtime()
        val last=if(lastMotionNanos>0)lastMotionNanos/1_000_000 else motionRegisteredAt
        if(sensorRegistered && now-last<45_000)return
        sensors?.unregisterListener(this)
        sensorRegistered=sensors?.registerListener(this,sensor,SensorManager.SENSOR_DELAY_GAME,0,motionHandler)==true
        motionRegisteredAt=now;lastMotionNanos=0
        AppStatus.motionReady.value=sensorRegistered
        if(!sensorRegistered)AppStatus.message.value="Senzor nije dostupan; koristite ručnu provjeru"
    }
    private fun startScan() {
        if(adapter?.isEnabled!=true || scanning || SystemClock.elapsedRealtime()<nextScan || (!prefs.isMonitoringActive && discoveryUntil<=SystemClock.elapsedRealtime()))return
        runCatching {
            val unfiltered=discoveryUntil>SystemClock.elapsedRealtime()
            val filters=if(unfiltered)emptyList() else relay?.filters().orEmpty()
            if(filters.isEmpty() && !unfiltered)return
            adapter?.bluetoothLeScanner?.startScan(filters,ScanSettings.Builder().setScanMode(if(unfiltered)ScanSettings.SCAN_MODE_LOW_LATENCY else ScanSettings.SCAN_MODE_BALANCED).setReportDelay(0).build(),scanCallback)
            scanning=true
            if(Build.VERSION.SDK_INT>=26 && prefs.isMonitoringActive && knownDevices.isNotEmpty())runCatching {
                val wakeFilters=knownDevices.map {ScanFilter.Builder().setDeviceAddress(it.getString("mac")).build()}
                val result=adapter?.bluetoothLeScanner?.startScan(wakeFilters,ScanSettings.Builder().setScanMode(ScanSettings.SCAN_MODE_LOW_POWER).build(),BleWakeReceiver.intent(this))
                wakeScanning=result==0
            }
            scanning=true;AppStatus.bluetoothReady.value=true;AppStatus.message.value="Profil povezivanja je aktivan"
        }.onFailure {AppStatus.message.value="Provjerite Bluetooth dozvole"}
    }
    private fun stopScan(keepWake:Boolean=false) {
        if(Build.VERSION.SDK_INT>=26 && !keepWake)runCatching {adapter?.bluetoothLeScanner?.stopScan(BleWakeReceiver.intent(this))};if(!keepWake)wakeScanning=false
        if(scanning)runCatching {adapter?.bluetoothLeScanner?.stopScan(scanCallback)}
        scanning=false;AppStatus.bluetoothReady.value=false;runCatching {if(adapter?.isDiscovering==true)adapter?.cancelDiscovery()}
    }
    private fun found(device:BluetoothDevice,rssi:Int,connected:Boolean=false) {
        val address=runCatching {device.address}.getOrNull() ?: return
        val name=runCatching {device.name}.getOrNull().orEmpty()
        if(discoveryUntil>SystemClock.elapsedRealtime())AppStatus.found(name,address,rssi)
        val saved=knownDevices.firstOrNull {Rules.sameDevice(it.optString("mac"),address)} ?: return
        if(!prefs.isMonitoringActive)return
        val now=SystemClock.elapsedRealtime()
        if(System.currentTimeMillis()-saved.optLong("added")<90_000) {
            if(!saved.optBoolean("latched")){prefs.claimDevice(address);saved.put("latched",true)}
            synchronized(presence){presence.suppress(address,now)}
            return
        }
        if(saved.optBoolean("connectionOnly") && !connected)return
        if(saved.optBoolean("latched"))return
        val appeared=synchronized(presence){presence.appeared(address,now)}
        if(appeared && prefs.claimDevice(address)) {
            saved.put("latched",true)
            handler.post {SosPendingManager.startPendingSosWindow(this,"Registrovani uređaj",saved.optBoolean("community"))}
        }
    }

    private fun flush() {
        if(!flushing.compareAndSet(false,true))return
        scope.launch {
            try {DeliveryEngine(applicationContext).flush();handler.post {LocationRetry.retry(applicationContext);hotspot?.startIfNeeded()}}
            catch(_:Exception){AppStatus.message.value="Provjerite postavke profila"}
            finally {flushing.set(false)}
        }
    }
    override fun onSensorChanged(event:SensorEvent) {
        if(!enabled || !shakeEnabled)return
        lastMotionNanos=event.timestamp
        val x=event.values[0].toDouble();val y=event.values[1].toDouble();val z=event.values[2].toDouble()
        val g=kotlin.math.sqrt(x*x+y*y+z*z)/SensorManager.GRAVITY_EARTH
        if(synchronized(shake){shake.sample(g,event.timestamp/1_000_000)})handler.post {
            if(enabled && shakeEnabled && prefs.isMonitoringActive)SosPendingManager.startPendingSosWindow(this,"Pokret uređaja")
        }
    }
    override fun onAccuracyChanged(sensor:Sensor?,accuracy:Int) {}
    override fun onDestroy() {
        enabled=false;handler.removeCallbacksAndMessages(null);stopScan(keepWake=prefs.isMonitoringActive);relay?.stop();hotspot?.close();sensors?.unregisterListener(this)
        sensorRegistered=false;AppStatus.motionReady.value=false;motionThread?.quitSafely();motionThread=null;motionHandler=null
        audio?.close();audio=null;microphonePrepared=false;AudioStatus.ready.value=false;AudioStatus.background.value=false
        if(active===this)active=null
        backgroundLock?.let {if(it.isHeld)it.release()};backgroundLock=null
        if(registered)runCatching {unregisterReceiver(receiver)}
        if(networkRegistered)runCatching {getSystemService(ConnectivityManager::class.java)?.unregisterNetworkCallback(networkCallback)}
        sensorLock?.let {if(it.isHeld)it.release()};sensorLock=null
        scope.cancel();super.onDestroy()
    }
    fun acceptWakeResults(results:List<ScanResult>) {handler.post {if(prefs.isMonitoringActive)results.forEach {runCatching {found(it.device,it.rssi)}}}}
    override fun onBind(intent:Intent?):IBinder?=null
    companion object {
        @Volatile private var active:DeviceMonitorService?=null
        const val ACTION_STOP_AUDIO="com.example.ACTION_STOP_AUDIO"
        const val ACTION_WAKE_RESULTS="com.example.ACTION_WAKE_RESULTS"
        fun startAudio(context:Context,trigger:String,test:Boolean=false) {
            if(!DeviceSettingsPrefs(context).bool("audioEnabled"))return
            Handler(Looper.getMainLooper()).post {
                val running=active
                if(running!=null)running.audio?.start(trigger,test)
                else AudioStatus.message.value="Otvorite profil i pripremite mikrofon prije pozadinskog snimanja"
            }
        }
        fun stopAudio(context:Context) {Handler(Looper.getMainLooper()).post {active?.audio?.stop()}}
        fun wake(context:Context,results:ArrayList<ScanResult>) {
            val running=active
            if(running!=null){running.acceptWakeResults(results);return}
            runCatching {ContextCompat.startForegroundService(context,Intent(context,DeviceMonitorService::class.java).setAction(ACTION_WAKE_RESULTS).putParcelableArrayListExtra("results",results))}
                .onFailure {AppStatus.message.value="Android je ograničio pozadinsko pokretanje; otvorite profil"}
        }
        const val ACTION_START_MONITORING="com.example.ACTION_START_MONITORING"
        const val ACTION_STOP_MONITORING="com.example.ACTION_STOP_MONITORING"
        const val ACTION_FLUSH="com.example.ACTION_FLUSH"
        const val ACTION_RELOAD="com.example.ACTION_RELOAD"
        const val ACTION_DISCOVER="com.example.ACTION_DISCOVER"
        fun request(context:Context,action:String=ACTION_START_MONITORING):Boolean=runCatching {
            if(AppStatus.foreground && Looper.myLooper()==Looper.getMainLooper())active?.foreground()
            ContextCompat.startForegroundService(context,Intent(context,DeviceMonitorService::class.java).setAction(action))
        }.isSuccess
    }
}
class BootReceiver:BroadcastReceiver() {
    override fun onReceive(context:Context,intent:Intent) {
        if(intent.action !in listOf(Intent.ACTION_BOOT_COMPLETED,Intent.ACTION_MY_PACKAGE_REPLACED))return
        runCatching {
            val prefs=DeviceSettingsPrefs(context)
            if(prefs.isProfileCreated && prefs.isMonitoringActive)DeviceMonitorService.request(context)
        }
    }
}
