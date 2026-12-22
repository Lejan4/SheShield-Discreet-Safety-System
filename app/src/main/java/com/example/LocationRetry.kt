package com.example

import android.content.Context
import kotlinx.coroutines.*
import org.json.JSONArray
import org.json.JSONObject

object LocationRetry {
    private val scope=CoroutineScope(SupervisorJob()+Dispatchers.IO)
    @Volatile private var running=false
    fun remember(context:Context,id:String,payload:JSONObject) {
        DeviceSettingsPrefs(context).update {d ->
            val entries=d.optJSONArray("locationRetries").objects().filter {it.optLong("until")>System.currentTimeMillis()}.takeLast(7)
            d.put("locationRetries",JSONArray(entries+JSONObject().put("id",id).put("payload",payload).put("until",System.currentTimeMillis()+15*60_000)))
        }
    }
    @Synchronized fun retry(context:Context) {
        if(running)return
        val prefs=DeviceSettingsPrefs(context)
        val entries=prefs.data().optJSONArray("locationRetries").objects().filter {(it.optJSONObject("payload")?.optLong("activated",0) ?: 0) >= prefs.data().optLong("deliveryCutover")}
        if(entries.isEmpty())return
        val entry=entries.firstOrNull {it.optLong("until")>System.currentTimeMillis()}
        if(entry==null){prefs.update {it.remove("locationRetries")};return}
        running=true
        fun save(location:JSONObject?) {
            scope.launch {
                try {
                    val key=prefs.networkKey() ?: return@launch
                    val packet=entry.optJSONObject("packet") ?: location?.let {
                        val payload=JSONObject(entry.getJSONObject("payload").toString()).put("location",it)
                            .put("locationUpdate",true).put("followupOf",entry.getString("id"))
                        RelayCrypto.make(key,payload).also {packet ->
                            prefs.update {d ->
                                val all=d.optJSONArray("locationRetries").objects()
                                all.firstOrNull {it.optString("id")==entry.optString("id")}?.put("packet",packet)
                                d.put("locationRetries",JSONArray(all))
                            }
                        }
                    } ?: return@launch
                    if(RelayStore(context).put(packet,0) || RelayStore(context).records().any {it.getJSONObject("packet").getString("id")==packet.getString("id")}) {
                        prefs.update {d ->d.put("locationRetries",JSONArray(d.optJSONArray("locationRetries").objects().filter {it.optString("id")!=entry.optString("id")}))}
                        DeviceMonitorService.request(context,DeviceMonitorService.ACTION_FLUSH)
                    }
                } finally {running=false}
            }
        }
        if(entry.has("packet"))save(null) else LocationHelper.capture(context,::save)
    }
}
