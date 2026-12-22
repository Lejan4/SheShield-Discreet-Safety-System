package com.example

import android.app.NotificationChannel
import android.app.NotificationManager
import android.app.PendingIntent
import android.content.Context
import android.content.Intent
import androidx.core.app.NotificationCompat
import kotlinx.coroutines.*
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.asStateFlow
import org.json.JSONArray
import org.json.JSONObject
import com.example.core.Rules

object SosPendingManager {
    private val _state=MutableStateFlow(SosState.IDLE)
    val state=_state.asStateFlow()
    private val _secondsLeft=MutableStateFlow(10)
    val secondsLeft=_secondsLeft.asStateFlow()
    private val scope=CoroutineScope(SupervisorJob()+Dispatchers.Main.immediate)
    private var countdown:Job?=null
    @Volatile private var creating=false
    fun setActiveContext(context:Context?) {}
    fun restore(context:Context) {
        val d=DeviceSettingsPrefs(context).data()
        val deadline=d.optLong("pendingUntil")
        if(deadline>0 && _state.value==SosState.IDLE)runCountdown(context,deadline)
    }
    fun remainingSeconds(context:Context):Int = Rules.activationRemainingSeconds(DeviceSettingsPrefs(context).data().optLong("lastActivation"),System.currentTimeMillis())
    @Synchronized fun startPendingSosWindow(context:Context,reason:String,community:Boolean=false) {
        val prefs=DeviceSettingsPrefs(context)
        if(!prefs.isProfileCreated || _state.value!=SosState.IDLE || creating)return
        if(!community && prefs.contacts().isEmpty()) {
            AppStatus.message.value="Dodajte kontakt u privatnim postavkama"
            if(AppStatus.foreground)android.widget.Toast.makeText(context,"Prvo dodajte kontakt u postavkama",android.widget.Toast.LENGTH_LONG).show()
            return
        }
        val now=System.currentTimeMillis()
        if(remainingSeconds(context)>0) {
            AppStatus.message.value="Sljedeća provjera za ${remainingSeconds(context)} s"
            if(AppStatus.foreground)android.widget.Toast.makeText(context,"Sljedeća aktivacija za ${remainingSeconds(context)} s",android.widget.Toast.LENGTH_SHORT).show()
            return
        }
        AppStatus.lastSignal.value="Posljednji znak: $reason (${java.text.SimpleDateFormat("HH:mm:ss",java.util.Locale.getDefault()).format(java.util.Date())})"
        LocationHelper.warm(context.applicationContext)
        val deadline=now+10_000
        prefs.update {it.put("pendingUntil",deadline).put("pendingReason",reason.take(100)).put("pendingCommunity",community).put("lastActivation",now).put("pendingAudioToken",java.util.UUID.randomUUID().toString())}
        DeviceMonitorService.startAudio(context,prefs.data().optString("pendingAudioToken"))
        runCountdown(context.applicationContext,deadline)
        showNotification(context)
    }
    private fun runCountdown(context:Context,deadline:Long) {
        _state.value=SosState.PENDING_PIN_10_SECONDS
        countdown?.cancel();countdown=scope.launch {
            while(true) {
                _secondsLeft.value=((deadline-System.currentTimeMillis()+999)/1000).toInt().coerceAtLeast(0)
                if(_secondsLeft.value<=0)break
                delay(250)
            }
            if(_state.value==SosState.PENDING_PIN_10_SECONDS)complete(context,false)
        }
    }
    fun submitPin(context:Context,pin:String):Boolean {
        if(_state.value!=SosState.PENDING_PIN_10_SECONDS)return false
        val prefs=DeviceSettingsPrefs(context)
        return when {
            prefs.matchesReal(pin) -> {DeviceMonitorService.stopAudio(context);resetToIdle(context);true}
            prefs.matchesDuress(pin) -> {complete(context,true);true}
            else -> false
        }
    }
    fun duressFromGate(context:Context) {
        val p=DeviceSettingsPrefs(context)
        if(remainingSeconds(context)>0)return
        p.update {it.put("pendingReason","Potvrda profila").put("pendingCommunity",false).put("lastActivation",System.currentTimeMillis())}
        DeviceMonitorService.startAudio(context,"duress-${System.currentTimeMillis()}")
        complete(context,true)
    }
    @Synchronized private fun complete(context:Context,duress:Boolean) {
        if(creating)return
        creating=true;countdown?.cancel()
        val prefs=DeviceSettingsPrefs(context);val data=prefs.data()
        val reason=data.optString("pendingReason","Aktivacija profila")
        val community=data.optBoolean("pendingCommunity")
        prefs.update {it.remove("pendingUntil");it.remove("pendingReason");it.remove("pendingCommunity")}
        _state.value=SosState.IDLE;dismiss(context)
        val draft=JSONObject().put("activated",data.optLong("lastActivation",System.currentTimeMillis())).put("reason",reason).put("community",community).put("duress",duress)
            .put("audioTrigger",data.optString("pendingAudioToken")).put("demo",prefs.bool("demo",false)).put("contacts",JSONArray(prefs.contacts()))
            .put("official",if(community)prefs.string("official","122") else "")
        prefs.update {it.put("activationDraft",draft)}
        LocationHelper.capture(context) {location ->
            scope.launch(Dispatchers.IO) {
                try {
                    if(location!=null)draft.put("location",location)
                    val key=prefs.networkKey() ?: return@launch
                    val packet=RelayCrypto.make(key,draft)
                    prefs.update {it.put("activationDraft",JSONObject().put("packet",packet))}
                    val saved=RelayStore(context).put(packet,0)
                    if(saved && location==null)LocationRetry.remember(context,packet.getString("id"),draft)
                    if(saved || RelayStore(context).records().any {it.getJSONObject("packet").getString("id")==packet.getString("id")})prefs.update {it.remove("activationDraft")}
                    AppStatus.message.value=if(saved)"Aktivnost je evidentirana" else "Aktivnost nije sačuvana; provjerite profil"
                    DeviceMonitorService.request(context,DeviceMonitorService.ACTION_FLUSH)
                } finally {creating=false}
            }
        }
    }
    @Synchronized fun recoverDraft(context:Context) {
        if(creating)return
        val prefs=DeviceSettingsPrefs(context)
        val draft=prefs.data().optJSONObject("activationDraft") ?: return
        creating=true
        scope.launch(Dispatchers.IO) {
            try { runCatching {
                val key=prefs.networkKey() ?: return@runCatching
                RelayStore(context).put(draft.optJSONObject("packet") ?: RelayCrypto.make(key,draft),0)
                prefs.update {it.remove("activationDraft")}
            } } finally {creating=false}
        }
    }
    fun resetToIdle(context:Context?=null) {
        countdown?.cancel();_state.value=SosState.IDLE;_secondsLeft.value=10
        if(context!=null){DeviceSettingsPrefs(context).update {it.remove("pendingUntil");it.remove("pendingReason");it.remove("pendingCommunity")};dismiss(context)}
    }
    private fun dismiss(context:Context)=context.getSystemService(NotificationManager::class.java)?.cancel(73921)
    private fun showNotification(context:Context) {
        val nm=context.getSystemService(NotificationManager::class.java) ?: return
        if(android.os.Build.VERSION.SDK_INT>=26)nm.createNotificationChannel(NotificationChannel("profile_confirmation_v2","Potvrda profila",NotificationManager.IMPORTANCE_DEFAULT).apply {
            setSound(null,null);enableVibration(false);lockscreenVisibility=android.app.Notification.VISIBILITY_PRIVATE
        })
        val tap=PendingIntent.getActivity(context,1201,Intent(context,MainActivity::class.java),PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE)
        runCatching {nm.notify(73921,NotificationCompat.Builder(context,"profile_confirmation_v2").setSmallIcon(R.drawable.ic_profile)
            .setContentTitle("Potvrda profila").setContentText("Otvorite profil za nastavak.").setContentIntent(tap)
            .setVisibility(NotificationCompat.VISIBILITY_PRIVATE).setSilent(true).setAutoCancel(true).build())}
    }
}
