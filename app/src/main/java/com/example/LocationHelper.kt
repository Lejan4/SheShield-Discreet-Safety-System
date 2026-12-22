package com.example

import android.annotation.SuppressLint
import android.content.Context
import android.location.Location
import android.location.LocationListener
import android.location.LocationManager
import android.os.Bundle
import android.os.Handler
import android.os.Looper
import org.json.JSONObject

object LocationHelper {
    private var warming=false
    fun json(location:Location?):JSONObject?=location?.let {
        JSONObject().put("lat",it.latitude).put("lon",it.longitude).put("time",it.time)
            .put("accuracy",it.accuracy.toDouble()).put("provider",it.provider)
    }
    fun warm(context:Context) {
        if(warming)return
        warming=true
        capture(context){warming=false}
    }
    @SuppressLint("MissingPermission")
    fun capture(context:Context,done:(JSONObject?)->Unit) {
        val handler=Handler(Looper.getMainLooper())
        handler.post {
            val lm=context.getSystemService(LocationManager::class.java)
            if(lm==null){done(null);return@post}
            fun fresh(location:Location?)=location!=null && System.currentTimeMillis()-location.time in -5000..60_000 && location.hasAccuracy()
            val cached=runCatching {lm.getProviders(true).mapNotNull {lm.getLastKnownLocation(it)}.filter {fresh(it)}.minByOrNull {it.accuracy}}.getOrNull()
            if(cached!=null && cached.accuracy<=50){done(json(cached));return@post}
            var best=cached
            var completed=false
            lateinit var listener:LocationListener
            lateinit var timeout:Runnable
            fun finish() {
                if(completed)return
                completed=true
                handler.removeCallbacks(timeout)
                runCatching {lm.removeUpdates(listener)}
                done(json(best?.takeIf {fresh(it)}))
            }
            listener=object:LocationListener {
                override fun onLocationChanged(location:Location) {
                    if(!fresh(location))return
                    if(best==null || location.accuracy<best!!.accuracy)best=location
                    if(location.accuracy<=30)finish()
                }
                override fun onProviderEnabled(provider:String) {}
                override fun onProviderDisabled(provider:String) {}
                @Deprecated("Legacy callback") override fun onStatusChanged(provider:String?,status:Int,extras:Bundle?) {}
            }
            timeout=Runnable {finish()}
            var started=false
            for(provider in listOf(LocationManager.GPS_PROVIDER,LocationManager.NETWORK_PROVIDER)) {
                if(runCatching {lm.isProviderEnabled(provider)}.getOrDefault(false)) {
                    if(runCatching {lm.requestLocationUpdates(provider,1000,0f,listener,Looper.getMainLooper())}.isSuccess)started=true
                }
            }
            if(!started)finish() else handler.postDelayed(timeout,20_000)
        }
    }
}
