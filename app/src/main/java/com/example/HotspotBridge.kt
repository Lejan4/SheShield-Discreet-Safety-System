package com.example

import android.annotation.SuppressLint
import android.app.Activity
import android.content.Context
import android.net.*
import android.net.wifi.WifiManager
import android.net.wifi.WifiNetworkSpecifier
import android.os.Build
import android.os.Handler
import android.os.Looper
import org.json.JSONObject
import java.net.ServerSocket
import java.net.Socket
import java.util.UUID
import java.util.concurrent.Executors

@SuppressLint("MissingPermission")
class HotspotBridge(private val context:Context) {
    private val handler=Handler(Looper.getMainLooper())
    private val pool=Executors.newFixedThreadPool(2)
    private var reservation:WifiManager.LocalOnlyHotspotReservation?=null
    private var listener:ServerSocket?=null
    @Volatile private var running=false
    private var starting=false
    private var lastStart=0L
    @Volatile private var metadata:JSONObject?=null
    private val store=RelayStore(context)
    fun info():JSONObject?=metadata?.let {JSONObject(it.toString())}
    fun startIfNeeded() {
        if(Build.VERSION.SDK_INT<26 || running || starting || System.currentTimeMillis()-lastStart<300_000)return
        if(!DeviceSettingsPrefs(context).bool("hotspot",true) || !DeviceSettingsPrefs(context).bool("relay",true))return
        val cm=context.getSystemService(ConnectivityManager::class.java)
        val internet=cm?.activeNetwork?.let {cm.getNetworkCapabilities(it)?.hasCapability(NetworkCapabilities.NET_CAPABILITY_VALIDATED)}==true
        if(internet || store.records().none {r ->
            val payload=store.payload(r)
            payload!=null && payload.optJSONArray("contacts").objects().any {
                store.status(r.getJSONObject("packet").getString("id"),RelayCrypto.hash(it.optString("number")))?.optString("state") !in listOf("sent","delivered")
            }
        })return
        starting=true;lastStart=System.currentTimeMillis()
        runCatching {
            val wifi=context.applicationContext.getSystemService(WifiManager::class.java)
            wifi.startLocalOnlyHotspot(object:WifiManager.LocalOnlyHotspotCallback(){
                override fun onStarted(value:WifiManager.LocalOnlyHotspotReservation) {
                    reservation=value;starting=false
                    val credentials=if(Build.VERSION.SDK_INT>=30) {
                        val config=value.softApConfiguration
                        Triple(config.ssid,config.passphrase,config.securityType==android.net.wifi.SoftApConfiguration.SECURITY_TYPE_WPA3_SAE)
                    } else {
                        @Suppress("DEPRECATION") val config=value.wifiConfiguration
                        Triple(config?.SSID?.removeSurrounding("\""),config?.preSharedKey?.removeSurrounding("\""),false)
                    }
                    if(credentials.first.isNullOrBlank() || credentials.second.isNullOrBlank()){stop();return}
                    try {
                        val socket=ServerSocket(0).apply {soTimeout=10_000};listener=socket;running=true
                        metadata=JSONObject().put("ssid",credentials.first).put("password",credentials.second).put("wpa3",credentials.third)
                            .put("port",socket.localPort).put("token",UUID.randomUUID().toString()).put("until",System.currentTimeMillis()+90_000)
                        AppStatus.hotspot.value=info();AppStatus.message.value="Lokalna veza je dostupna"
                        pool.execute {serve(socket)}
                        handler.postDelayed({stop()},90_000)
                    } catch(e:Exception){stop()}
                }
                override fun onFailed(reason:Int){starting=false;AppStatus.message.value="Lokalna Wi-Fi veza nije dostupna ($reason)"}
                override fun onStopped(){stop()}
            },handler)
        }.onFailure {starting=false;AppStatus.message.value="Za lokalnu Wi-Fi vezu provjerite dozvole"}
    }
    private fun serve(server:ServerSocket) {
        while(running) {
            try {
                val socket=server.accept()
                pool.execute {socket.use {runCatching {handle(it)}}}
            } catch(_:java.net.SocketTimeoutException) {} catch(_:Exception){break}
        }
    }
    private fun handle(socket:Socket) {
        socket.soTimeout=8000
        val input=socket.getInputStream().buffered()
        fun line():String {
            val b=java.io.ByteArrayOutputStream()
            while(b.size()<4096){val v=input.read();if(v<0)error("EOF");if(v==10)return b.toString("US-ASCII").trimEnd('\r');b.write(v)}
            error("Header too long")
        }
        require(line()=="POST /exchange HTTP/1.1")
        val headers=mutableMapOf<String,String>()
        var count=0
        while(true) {
            val value=line();if(value.isEmpty())break
            require(++count<=24)
            val parts=value.split(':',limit=2);require(parts.size==2);headers[parts[0].lowercase()]=parts[1].trim()
        }
        require(headers["authorization"]=="Bearer ${metadata?.optString("token")}")
        val length=headers["content-length"]?.toIntOrNull() ?: error("Length missing")
        require(length in 1..256000)
        val bytes=ByteArray(length);java.io.DataInputStream(input).readFully(bytes)
        store.ingest(bytes)
        val response=store.export()
        socket.getOutputStream().apply {
            write("HTTP/1.1 200 OK\r\nContent-Type: application/octet-stream\r\nContent-Length: ${response.size}\r\nConnection: close\r\n\r\n".toByteArray(Charsets.US_ASCII))
            write(response);flush()
        }
        DeviceMonitorService.request(context,DeviceMonitorService.ACTION_FLUSH)
    }

    fun stop() {
        running=false;starting=false;metadata=null;AppStatus.hotspot.value=null
        runCatching {listener?.close()};listener=null
        val old=reservation;reservation=null;if(Build.VERSION.SDK_INT>=26)runCatching {old?.close()}
    }
    fun close(){stop();pool.shutdownNow()}
    companion object {
        fun connect(activity:Activity,offer:JSONObject) {
            if(Build.VERSION.SDK_INT<29){AppStatus.message.value="Za povezivanje otvorite Wi-Fi postavke";return}
            if(offer.optLong("until")<System.currentTimeMillis()){AppStatus.offer.value=null;return}
            val cm=activity.getSystemService(ConnectivityManager::class.java)
            val handler=Handler(Looper.getMainLooper())
            val spec=runCatching {
                val builder=WifiNetworkSpecifier.Builder().setSsid(offer.getString("ssid"))
                if(offer.optBoolean("wpa3"))builder.setWpa3Passphrase(offer.getString("password")) else builder.setWpa2Passphrase(offer.getString("password"))
                builder.build()
            }.getOrElse {return}
            var completed=false
            lateinit var callback:ConnectivityManager.NetworkCallback
            fun finish() {if(completed)return;completed=true;runCatching {cm.unregisterNetworkCallback(callback)};AppStatus.offer.value=null}
            callback=object:ConnectivityManager.NetworkCallback(){
                override fun onAvailable(network:Network) {
                    Thread {
                        try {
                            val gateway=cm.getLinkProperties(network)?.routes?.firstOrNull {it.gateway is java.net.Inet4Address}?.gateway ?: error("Gateway nije dostupan")
                            val store=RelayStore(activity.applicationContext);val bytes=store.export()
                            network.socketFactory.createSocket().use {socket ->
                                socket.connect(java.net.InetSocketAddress(gateway,offer.getInt("port")),8000);socket.soTimeout=10000
                                val head="POST /exchange HTTP/1.1\r\nHost: local\r\nAuthorization: Bearer ${offer.getString("token")}\r\nContent-Length: ${bytes.size}\r\nConnection: close\r\n\r\n"
                                socket.getOutputStream().apply {write(head.toByteArray(Charsets.US_ASCII));write(bytes);flush()}
                                val raw=socket.getInputStream().readBytesLimited(260000)
                                val marker="\r\n\r\n".toByteArray(Charsets.US_ASCII)
                                val index=(0..raw.size-marker.size).firstOrNull {i ->marker.indices.all {raw[i+it]==marker[it]}} ?: error("Neispravan odgovor")
                                require(String(raw.copyOfRange(0,index),Charsets.US_ASCII).startsWith("HTTP/1.1 200"))
                                store.ingest(raw.copyOfRange(index+4,raw.size));AppStatus.message.value="Lokalna razmjena je završena"
                                DeviceMonitorService.request(activity,DeviceMonitorService.ACTION_FLUSH)
                            }
                        } catch(e:Exception){AppStatus.message.value="Lokalna razmjena nije završena"}
                        finally {handler.post {finish()}}
                    }.start()
                }
                override fun onUnavailable(){AppStatus.message.value="Povezivanje nije odobreno ili nije dostupno";handler.post {finish()}}
            }
            runCatching {
                cm.requestNetwork(NetworkRequest.Builder().addTransportType(NetworkCapabilities.TRANSPORT_WIFI)
                    .removeCapability(NetworkCapabilities.NET_CAPABILITY_INTERNET).setNetworkSpecifier(spec).build(),callback,30_000)
                handler.postDelayed({finish()},45_000)
            }.onFailure {AppStatus.message.value="Provjerite Wi-Fi dozvole"}
        }
    }
}
