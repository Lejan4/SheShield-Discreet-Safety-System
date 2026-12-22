package com.example

import android.Manifest
import android.app.Activity
import android.app.PendingIntent
import android.app.NotificationChannel
import android.app.NotificationManager
import android.content.BroadcastReceiver
import android.content.Context
import android.content.Intent
import android.content.pm.PackageManager
import android.net.Uri
import android.os.Build
import android.telephony.SmsManager
import androidx.core.app.NotificationCompat
import androidx.core.content.ContextCompat
import com.example.core.Rules
import org.json.JSONObject
import java.net.URL
import javax.net.ssl.HttpsURLConnection
import java.util.UUID

class DeliveryEngine(private val context:Context) {
    private val prefs=DeviceSettingsPrefs(context)
    private val queue=RelayStore(context)
    fun flush() {
        for(record in queue.records()) {
            val packet=record.getJSONObject("packet");val id=packet.getString("id")
            if(queue.isHeld(record))continue
            val payload=queue.payload(record) ?: continue
            val local=packet.getString("origin")==RelayCrypto.origin()
            if(payload.optBoolean("demo",true) || prefs.bool("demo",false)) {
                queue.mark(id,"local","demo");continue
            }
            if(local || prefs.bool("relaySms")) {
                payload.optJSONArray("contacts").objects().forEach {contact ->sendSms(id,payload,contact.getString("number"))}
            }
            if(local && !payload.optBoolean("duress") && !payload.optBoolean("locationUpdate") && prefs.bool("calls",true) && !record.optBoolean("callRequested")) {
                val number=if(payload.optBoolean("community"))payload.optString("official") else payload.optJSONArray("contacts").objects().firstOrNull()?.optString("number").orEmpty()
                if(number.isNotBlank()) {
                    queue.update(id){it.put("callRequested",true)}
                    callOrNotify(number,payload.optBoolean("community"))
                }
            }
            if(prefs.string("endpoint").isNotBlank())upload(id,payload,packet.getLong("created"),packet.getLong("expires"))
        }
    }
    private fun message(id:String,payload:JSONObject):String {
        val loc=payload.optJSONObject("location")
        val where=if(loc!=null) {
            val age=((System.currentTimeMillis()-loc.optLong("time"))/60000).coerceAtLeast(0)
            "GPS: ${loc.getDouble("lat")}, ${loc.getDouble("lon")}. https://maps.google.com/?q=${loc.getDouble("lat")},${loc.getDouble("lon")} (starost ${age} min, preciznost ${loc.optDouble("accuracy").toInt()} m)"
        } else "GPS lokacija trenutno nije dostupna; slijedi dopuna kada bude dobijena."
        val subject=if(payload.optBoolean("locationUpdate"))"SOS: dopuna lokacije prethodnog alarma." else if(payload.optBoolean("community"))"SOS: aktiviran registrovani uredjaj drugog clana. Lokacija je priblizna, prema prijemnom telefonu." else "SOS: zena se nalazi u opasnosti."
        val activated=java.text.SimpleDateFormat("dd.MM. HH:mm",java.util.Locale.getDefault()).format(java.util.Date(payload.optLong("activated",System.currentTimeMillis())))
        return "$subject Aktivacija: $activated. $where ID: $id"
    }
    private fun sendSms(id:String,payload:JSONObject,number:String) {
        if(!Rules.ordinaryNumber(number))return
        val recipient=RelayCrypto.hash(number);val previous=queue.status(id,recipient)
        val state=previous?.optString("state")
        if(!Rules.canSubmitSms(state.orEmpty(),previous?.optLong("next",0) ?: 0,System.currentTimeMillis())) {
            if(state in listOf("submitting","submitted") && System.currentTimeMillis()-(previous?.optLong("updated") ?: 0)>5*60_000)
                queue.mark(id,recipient,"uncertain")
            return
        }
        if(ContextCompat.checkSelfPermission(context,Manifest.permission.SEND_SMS)!=PackageManager.PERMISSION_GRANTED) {
            queue.mark(id,RelayCrypto.hash(number),"permission_required")
            AppStatus.message.value="Odobrite SMS dozvolu u postavkama profila"
            return
        }
        val attempt=UUID.randomUUID().toString()
        var token=prefs.string("callbackToken")
        if(token.isBlank()){token=UUID.randomUUID().toString();prefs.update {it.put("callbackToken",token)}}
        val baseManager=if(Build.VERSION.SDK_INT>=31) context.getSystemService(SmsManager::class.java) else @Suppress("DEPRECATION") SmsManager.getDefault()
        val subscription=android.telephony.SubscriptionManager.getDefaultSmsSubscriptionId()
        val manager=if((subscription>=0)) {
            if(Build.VERSION.SDK_INT>=31)baseManager.createForSubscriptionId(subscription)
            else @Suppress("DEPRECATION") SmsManager.getSmsManagerForSubscriptionId(subscription)
        } else baseManager
        try {
            val parts=manager.divideMessage(message(id,payload))
            if(!queue.claimSms(id,recipient,attempt,parts.size))return
            fun callback(index:Int,kind:String):PendingIntent {
                val intent=Intent(context,SmsResultReceiver::class.java).setAction("${context.packageName}.$kind")
                    .setData(Uri.parse("profile-result://$id/$recipient/$attempt/$index/$kind"))
                    .putExtra("id",id).putExtra("recipient",recipient).putExtra("index",index).putExtra("kind",kind)
                    .putExtra("token",token).putExtra("attempt",attempt)
                return PendingIntent.getBroadcast(context,0,intent,PendingIntent.FLAG_UPDATE_CURRENT or (if(Build.VERSION.SDK_INT>=31)PendingIntent.FLAG_MUTABLE else 0))
            }
            manager.sendMultipartTextMessage(Rules.smsDestination(number),null,parts,ArrayList(parts.indices.map {callback(it,"sent")}),ArrayList(parts.indices.map {callback(it,"delivered")}))
            queue.update(id) {r ->
                val item=r.optJSONObject("status")?.optJSONObject(recipient)
                if(item?.optString("attempt")==attempt && item.optString("state")=="submitting")
                    item.put("state","submitted").put("updated",System.currentTimeMillis())
            }
        } catch(e:Exception) {
            queue.mark(id,recipient,"uncertain") {it.put("error",e.javaClass.simpleName)}
        }
    }
    private fun callOrNotify(number:String,official:Boolean) {
        val isEmergency=official || !Rules.ordinaryNumber(number)
        val intent=Intent(if(isEmergency)Intent.ACTION_DIAL else Intent.ACTION_CALL,Uri.parse("tel:$number")).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
        if(AppStatus.foreground && !AudioStatus.recording.value && (isEmergency || ContextCompat.checkSelfPermission(context,Manifest.permission.CALL_PHONE)==PackageManager.PERMISSION_GRANTED)) {
            runCatching {context.startActivity(intent)}.onFailure {notifyCall(number)}
        } else notifyCall(number)
    }
    private fun notifyCall(number:String) {
        val nm=context.getSystemService(NotificationManager::class.java) ?: return
        if(Build.VERSION.SDK_INT>=26)nm.createNotificationChannel(NotificationChannel("profile_action","Radnje profila",NotificationManager.IMPORTANCE_DEFAULT).apply {setSound(null,null)})
        val call=PendingIntent.getActivity(context,438,Intent(Intent.ACTION_DIAL,Uri.parse("tel:$number")),PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE)
        runCatching {nm.notify(438,NotificationCompat.Builder(context,"profile_action").setSmallIcon(R.drawable.ic_profile)
            .setContentTitle("Radnja profila").setContentText("Dodirnite za nastavak.").setVisibility(NotificationCompat.VISIBILITY_PRIVATE).setSilent(true).setContentIntent(call).build())}
    }
    private fun upload(id:String,payload:JSONObject,created:Long,expires:Long) {
        val prior=queue.status(id,"gateway")
        if(prior?.optString("state")=="gateway_sent" || (prior?.optLong("next",0) ?: 0)>System.currentTimeMillis())return
        val endpoint=prefs.string("endpoint");val token=prefs.string("apiToken")
        try {
            val url=URL(endpoint);require(url.protocol=="https" && url.userInfo==null)
            val connection=url.openConnection() as HttpsURLConnection
            try {
                connection.requestMethod="POST";connection.connectTimeout=8000;connection.readTimeout=8000;connection.doOutput=true;connection.instanceFollowRedirects=false
                connection.setRequestProperty("Content-Type","application/json");connection.setRequestProperty("Authorization","Bearer $token")
                connection.outputStream.use {it.write(JSONObject().put("id",id).put("created",created).put("expires",expires).put("payload",payload).toString().toByteArray(Charsets.UTF_8))}
                require(connection.responseCode in 200..299)
                val bytes=connection.inputStream.use {it.readBytesLimited(16000)}
                val response=JSONObject(String(bytes,Charsets.UTF_8))
                val state=if(response.optString("status")=="sent")"gateway_sent" else "gateway_stored"
                queue.mark(id,"gateway",state) {it.put("next",System.currentTimeMillis()+30_000)}
                response.optJSONArray("sentRecipients")?.let {items ->
                    for(i in 0 until items.length())queue.receipt(id,items.getString(i),"sent")
                }
            } finally {connection.disconnect()}
        } catch(e:Exception){queue.mark(id,"gateway","waiting") {it.put("next",System.currentTimeMillis()+60_000)}}
    }
}
class SmsResultReceiver:BroadcastReceiver() {
    override fun onReceive(context:Context,intent:Intent) {
        val prefs=DeviceSettingsPrefs(context)
        if(intent.getStringExtra("token")!=prefs.string("callbackToken") || prefs.string("callbackToken").isBlank())return
        val pending=goAsync();val code=resultCode
        Thread {
            try {
                val id=intent.getStringExtra("id") ?: return@Thread
                val recipient=intent.getStringExtra("recipient") ?: return@Thread
                val queue=RelayStore(context);val old=queue.status(id,recipient) ?: return@Thread
                if(old.optString("attempt")!=intent.getStringExtra("attempt"))return@Thread
                val index=intent.getIntExtra("index",-1);if(index !in 0 until old.optInt("parts"))return@Thread
                val kind=intent.getStringExtra("kind")
                if(kind=="delivered") {
                    val pdu=intent.getByteArrayExtra("pdu") ?: return@Thread
                    val format=intent.getStringExtra("format") ?: "3gpp"
                    val report=android.telephony.SmsMessage.createFromPdu(pdu,format) ?: return@Thread
                    if(report.status !in 0..31)return@Thread
                }
                var all=false
                queue.update(id) {r ->
                    val status=r.optJSONObject("status")?.optJSONObject(recipient) ?: return@update
                    if(status.optString("attempt")!=intent.getStringExtra("attempt"))return@update
                    if(kind=="delivered") {
                        if(code!=Activity.RESULT_OK)return@update
                        val parts=status.optJSONObject("deliveredParts") ?: JSONObject()
                        parts.put(index.toString(),true);status.put("deliveredParts",parts)
                        all=parts.length()==status.optInt("parts")
                    } else if(kind=="sent") {
                        if(status.optString("state") in listOf("sent","delivered"))return@update
                        val sent=status.optJSONObject("sentParts") ?: JSONObject()
                        val failed=status.optJSONObject("failedParts") ?: JSONObject()
                        if(code==Activity.RESULT_OK){sent.put(index.toString(),true);failed.remove(index.toString())}
                        else if(!sent.has(index.toString()))failed.put(index.toString(),code)
                        status.put("sentParts",sent).put("failedParts",failed).put("updated",System.currentTimeMillis())
                        val codes=IntArray(failed.length()){failed.getInt(failed.names()!!.getString(it))}
                        val outcome=Rules.afterSentParts(status.optInt("parts"),sent.length(),codes)
                        all=outcome=="sent"
                        if(!all) {
                            status.put("state",outcome).put("errorCode",code)
                            if(outcome=="retryable")status.put("next",System.currentTimeMillis()+Rules.retryDelay(status.optInt("attempts")))
                        }
                    }
                }
                if(all)queue.receipt(id,recipient,if(kind=="delivered")"delivered" else "sent")
            } finally {pending.finish()}
        }.start()
    }
}
fun java.io.InputStream.readBytesLimited(limit:Int):ByteArray {
    val output=java.io.ByteArrayOutputStream();val buffer=ByteArray(4096)
    while(true){val n=read(buffer);if(n<0)break;require(output.size()+n<=limit);output.write(buffer,0,n)}
    return output.toByteArray()
}
