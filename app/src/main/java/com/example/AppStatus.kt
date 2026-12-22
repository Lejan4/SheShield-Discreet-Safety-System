package com.example

import kotlinx.coroutines.flow.MutableStateFlow
import org.json.JSONObject

data class NearbyDevice(val name:String,val mac:String,val rssi:Int)
object AppStatus {
    val nearby=MutableStateFlow<List<NearbyDevice>>(emptyList())
    val message=MutableStateFlow("Profil je spreman")
    val hotspot=MutableStateFlow<JSONObject?>(null)
    val offer=MutableStateFlow<JSONObject?>(null)
    @Volatile var foreground=false
        private set
    private val visibleSession=com.example.core.VisibleSession()
    @Synchronized fun activityStarted(owner:Any){visibleSession.start(owner);foreground=visibleSession.isVisible}
    @Synchronized fun activityStopped(owner:Any){visibleSession.stop(owner);foreground=visibleSession.isVisible}
    val motionReady=MutableStateFlow(false)
    val bluetoothReady=MutableStateFlow(false)
    val lastSignal=MutableStateFlow("Još nema lokalnog znaka")
    fun found(name:String,mac:String,rssi:Int) {
        nearby.value=(nearby.value.filterNot {it.mac==mac}+NearbyDevice(name.ifBlank {"Uređaj bez naziva"},mac,rssi)).takeLast(40)
    }
}
