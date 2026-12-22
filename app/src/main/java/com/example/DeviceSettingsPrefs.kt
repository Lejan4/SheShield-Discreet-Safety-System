package com.example

import android.content.Context
import org.json.JSONArray
import org.json.JSONObject
import com.example.core.Rules

class DeviceSettingsPrefs(context: Context) {
    private val db=SecureJson(context.applicationContext,"DeviceLinkProfileV2")
    init {
        val old=context.getSharedPreferences("DeviceSettingsPrefs",Context.MODE_PRIVATE)
        if (!db.read().optBoolean("migrated")) {
            db.change { d ->
                val pin=old.getString("KEY_REAL_PIN","").orEmpty()
                val duress=old.getString("KEY_DURESS_PIN","").orEmpty()
                if(pin.matches(Regex("[0-9]{4,8}")) && duress.matches(Regex("[0-9]{4,8}")) && pin!=duress) {
                    d.put("realHash",Vault.pinHash(pin)).put("duressHash",Vault.pinHash(duress)).put("created",true)
                }
                val number=old.getString("KEY_EMERGENCY_NUMBER","").orEmpty()
                if(number !in listOf("", "123123123", "123456") && Rules.ordinaryNumber(number))
                    d.put("contacts",JSONArray().put(JSONObject().put("name","Primarni kontakt").put("number",number)))
                d.put("monitor",true).put("migrated",true)
            }
            old.edit().clear().commit()
        }
        if (!db.read().optBoolean("live21")) db.change { it.put("demo",false).put("live21",true) }
        if (!db.read().optBoolean("repeatFix22")) db.change {d ->
            if(d.optBoolean("repeatFix22"))return@change
            d.put("deliveryCutover",System.currentTimeMillis()).put("repeatFix22",true)
            d.optJSONArray("devices").objects().forEach {it.put("latched",true)}
            d.remove("locationRetries");d.remove("pendingUntil");d.remove("pendingReason");d.remove("pendingCommunity")
        }
        if (db.read().optString("networkKey").isBlank()) db.change { it.put("networkKey",Vault.encode(ByteArray(32).also { b -> java.security.SecureRandom().nextBytes(b) })) }
    }
    fun data()=db.read()
    fun update(block:(JSONObject)->Unit)=db.change(block)
    var isProfileCreated: Boolean
        get()=data().optBoolean("created")
        set(v)=update { it.put("created",v) }
    var isMonitoringActive: Boolean
        get()=data().optBoolean("monitor",true)
        set(v)=update { it.put("monitor",v) }
    fun matchesReal(pin:String)=Vault.matches(pin,data().optString("realHash"))
    fun matchesDuress(pin:String)=Vault.matches(pin,data().optString("duressHash"))
    fun setPins(real:String,duress:String) {
        require(real!=duress) { "PIN-ovi moraju biti različiti." }
        val a=Vault.pinHash(real);val b=Vault.pinHash(duress)
        update {it.put("realHash",a).put("duressHash",b).put("created",true).put("monitor",true)}
    }
    fun contacts():List<JSONObject> = data().optJSONArray("contacts").objects()
    fun devices():List<JSONObject> = data().optJSONArray("devices").objects()
    fun addDevice(name:String,mac:String,community:Boolean) {
        val address=Rules.mac(mac)
        update {d ->
            val items=d.optJSONArray("devices").objects().filter { it.optString("mac")!=address }.toMutableList()
            require(items.size<12) {"Najviše 12 uređaja."}
            items.add(JSONObject().put("name",name.take(60)).put("mac",address).put("community",community).put("added",System.currentTimeMillis()))
            d.put("devices",JSONArray(items))
        }
    }
    fun claimDevice(mac:String):Boolean {
        var claimed=false
        update {d ->d.optJSONArray("devices").objects().firstOrNull {it.optString("mac")==mac}?.let {
            if(!it.optBoolean("latched")){it.put("latched",true);claimed=true}
        }}
        return claimed
    }
    fun armDevice(mac:String,connectionOnly:Boolean=false)=update {d ->
        d.optJSONArray("devices").objects().firstOrNull {it.optString("mac")==mac}?.put("latched",false)?.put("connectionOnly",connectionOnly)
    }
    fun removeDevice(mac:String)=update {it.put("devices",JSONArray(devices().filter {d->d.optString("mac")!=mac}))}
    fun addContact(name:String,number:String) {
        val n=Rules.contactInput(number)
        update {d ->
            val items=d.optJSONArray("contacts").objects().filter {Rules.localDisplay(it.optString("number"))!=n}.toMutableList()
            require(items.size<8) {"Najviše 8 kontakata."}
            items.add(JSONObject().put("name",name.take(50)).put("number",n));d.put("contacts",JSONArray(items))
        }
    }
    fun removeContact(number:String)=update {it.put("contacts",JSONArray(contacts().filter {c->c.optString("number")!=number}))}
    fun bool(name:String,default:Boolean=false)=data().optBoolean(name,default)
    fun string(name:String,default:String="")=data().optString(name,default)
    fun networkKey():ByteArray? = runCatching {Vault.decode(string("networkKey")).also {require(it.size==32)}}.getOrNull()
}
fun JSONArray?.objects():List<JSONObject> = if(this==null) emptyList() else (0 until length()).mapNotNull {optJSONObject(it)}
