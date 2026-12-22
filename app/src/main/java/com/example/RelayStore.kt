package com.example

import android.content.Context
import android.security.keystore.KeyGenParameterSpec
import android.security.keystore.KeyProperties
import com.example.core.Rules
import org.json.JSONArray
import org.json.JSONObject
import java.security.KeyPairGenerator
import java.security.KeyStore
import java.security.MessageDigest
import java.security.SecureRandom
import java.security.Signature
import java.security.spec.ECGenParameterSpec
import java.security.spec.X509EncodedKeySpec
import java.security.KeyFactory
import java.util.UUID
import javax.crypto.Cipher
import javax.crypto.Mac
import javax.crypto.spec.GCMParameterSpec
import javax.crypto.spec.SecretKeySpec

object RelayCrypto {
    fun digest(bytes:ByteArray)=MessageDigest.getInstance("SHA-256").digest(bytes)
    fun hash(text:String)=Vault.encode(digest(text.toByteArray())).take(24)
    @Synchronized private fun identity():KeyStore {
        val store=KeyStore.getInstance("AndroidKeyStore").apply {load(null)}
        if(!store.containsAlias("device_link_identity")) {
            KeyPairGenerator.getInstance(KeyProperties.KEY_ALGORITHM_EC,"AndroidKeyStore").apply {
                initialize(KeyGenParameterSpec.Builder("device_link_identity",KeyProperties.PURPOSE_SIGN or KeyProperties.PURPOSE_VERIFY)
                    .setAlgorithmParameterSpec(ECGenParameterSpec("secp256r1")).setDigests(KeyProperties.DIGEST_SHA256).build())
            }.generateKeyPair()
            store.load(null)
        }
        return store
    }
    fun origin():String=hash(Vault.encode(identity().getCertificate("device_link_identity").publicKey.encoded))
    fun encrypt(key:ByteArray,text:String):String {
        val cipher=Cipher.getInstance("AES/GCM/NoPadding").apply {init(Cipher.ENCRYPT_MODE,SecretKeySpec(key,"AES"))}
        return Vault.encode(cipher.iv+cipher.doFinal(text.toByteArray(Charsets.UTF_8)))
    }
    fun decrypt(key:ByteArray,text:String):String {
        require(text.length<=350_000)
        val bytes=Vault.decode(text);require(bytes.size>=28)
        return Cipher.getInstance("AES/GCM/NoPadding").run {
            init(Cipher.DECRYPT_MODE,SecretKeySpec(key,"AES"),GCMParameterSpec(128,bytes.copyOfRange(0,12)))
            String(doFinal(bytes.copyOfRange(12,bytes.size)),Charsets.UTF_8)
        }
    }
    fun hmac(key:ByteArray,text:String):String=Vault.encode(Mac.getInstance("HmacSHA256").run {
        init(SecretKeySpec(key,"HmacSHA256"));doFinal(text.toByteArray(Charsets.UTF_8))
    })
    private fun canonical(p:JSONObject)="${p.getString("id")}|${p.getString("origin")}|${p.getLong("created")}|${p.getLong("expires")}|${p.getString("public")}|${p.getString("payload")}" 
    fun make(key:ByteArray,payload:JSONObject):JSONObject {
        val ks=identity();val pub=Vault.encode(ks.getCertificate("device_link_identity").publicKey.encoded)
        val now=payload.optLong("activated",System.currentTimeMillis())
        val p=JSONObject().put("id",UUID.randomUUID().toString()).put("origin",hash(pub)).put("public",pub)
            .put("created",now).put("expires",now+Rules.TTL).put("payload",encrypt(key,payload.toString()))
        val sig=Signature.getInstance("SHA256withECDSA").apply {
            initSign(ks.getKey("device_link_identity",null) as java.security.PrivateKey)
            update(canonical(p).toByteArray(Charsets.UTF_8))
        }.sign()
        return p.put("signature",Vault.encode(sig))
    }
    fun verify(key:ByteArray,p:JSONObject,hops:Int):JSONObject {
        require(p.toString().length<=12000)
        UUID.fromString(p.getString("id"))
        require(Rules.validEnvelope(p.getLong("created"),p.getLong("expires"),hops,System.currentTimeMillis()))
        val pub=p.getString("public");require(hash(pub)==p.getString("origin"))
        val publicKey=KeyFactory.getInstance("EC").generatePublic(X509EncodedKeySpec(Vault.decode(pub)))
        require(Signature.getInstance("SHA256withECDSA").run {initVerify(publicKey);update(canonical(p).toByteArray(Charsets.UTF_8));verify(Vault.decode(p.getString("signature")))})
        val payload=JSONObject(decrypt(key,p.getString("payload")))
        require(payload.optJSONArray("contacts").objects().size<=8)
        payload.optJSONArray("contacts").objects().forEach {val n=Rules.phone(it.getString("number"));require(Rules.ordinaryNumber(n) || n.matches(Regex("[0-9]{3}")))}
        return payload
    }
    fun serviceUuid(key:ByteArray):UUID {
        val bytes=digest(key+"device-link-relay-v1".toByteArray()).copyOf(16)
        val b=java.nio.ByteBuffer.wrap(bytes);return UUID(b.long,b.long)
    }
}

class RelayStore(private val context:Context) {
    private val db=SecureJson(context,"DeviceLinkQueueV2")
    private val prefs=DeviceSettingsPrefs(context)
    private var exportCursor=0
    fun records():List<JSONObject> = synchronized(lock) {prune();db.read().optJSONArray("events").objects()}
    fun payload(record:JSONObject):JSONObject?=runCatching {RelayCrypto.verify(prefs.networkKey() ?: error("Nema koda mreže"),record.getJSONObject("packet"),record.getInt("hops"))}.getOrNull()
    private fun prune() {
        val d=db.read();val old=d.optJSONArray("events").objects();val now=System.currentTimeMillis()
        val kept=old.filter {it.optJSONObject("packet")?.optLong("expires",0)?.let {e->e>now}==true}.takeLast(Rules.MAX_EVENTS)
        if(kept.size!=old.size){d.put("events",JSONArray(kept));db.write(d)}
    }
    fun put(packet:JSONObject,hops:Int):Boolean=synchronized(lock) {
        val key=prefs.networkKey() ?: return@synchronized false
        runCatching {RelayCrypto.verify(key,packet,hops)}.getOrElse {return@synchronized false}
        prune();val d=db.read();val events=d.optJSONArray("events").objects().toMutableList()
        val id=packet.getString("id")
        if(events.any {it.getJSONObject("packet").getString("id")==id})return@synchronized false
        if(events.size>=Rules.MAX_EVENTS) {
            if(hops!=0)return@synchronized false
            val victim=events.indexOfFirst {it.optInt("hops")>0}.let {if(it<0)0 else it}
            events.removeAt(victim)
        }
        events.add(JSONObject().put("packet",packet).put("hops",hops).put("received",System.currentTimeMillis()).put("status",JSONObject()))
        d.put("events",JSONArray(events));db.write(d);true
    }
    fun isHeld(record:JSONObject):Boolean {
        val packet=record.getJSONObject("packet")
        return packet.optString("origin")==RelayCrypto.origin() && packet.optLong("created")<prefs.data().optLong("deliveryCutover")
    }
    fun claimSms(id:String,recipient:String,attempt:String,parts:Int):Boolean=synchronized(lock) {
        val prior=status(id,recipient)
        if(!Rules.canSubmitSms(prior?.optString("state").orEmpty(),prior?.optLong("next",0) ?: 0,System.currentTimeMillis()))return@synchronized false
        mark(id,recipient,"submitting") {
            it.put("attempts",(prior?.optInt("attempts",0) ?: 0)+1).put("parts",parts).put("attempt",attempt)
                .put("sentParts",JSONObject()).put("failedParts",JSONObject()).put("deliveredParts",JSONObject()).put("next",0)
        }
        true
    }
    fun update(id:String,block:(JSONObject)->Unit)=synchronized(lock) {
        val d=db.read();val events=d.optJSONArray("events").objects()
        events.firstOrNull {it.getJSONObject("packet").getString("id")==id}?.let(block)
        d.put("events",JSONArray(events));db.write(d)
    }
    fun status(id:String,key:String):JSONObject?=records().firstOrNull {it.getJSONObject("packet").getString("id")==id}?.optJSONObject("status")?.optJSONObject(key)
    fun mark(id:String,recipient:String,state:String,extra:(JSONObject)->Unit={})=update(id) {r ->
        val statuses=r.optJSONObject("status") ?: JSONObject()
        val item=statuses.optJSONObject(recipient) ?: JSONObject()
        item.put("state",state).put("updated",System.currentTimeMillis());extra(item);statuses.put(recipient,item);r.put("status",statuses)
    }
    fun receipt(id:String,recipient:String,state:String) = synchronized(lock) {
        require(state in listOf("sent","delivered"))
        val key=prefs.networkKey() ?: return@synchronized
        val body="$id|$recipient|$state"
        val receipt=JSONObject().put("id",id).put("recipient",recipient).put("state",state).put("proof",RelayCrypto.hmac(key,body))
        acceptReceipt(receipt)
    }
    private fun acceptReceipt(receipt:JSONObject) {
        val key=prefs.networkKey() ?: return
        val id=receipt.optString("id");val recipient=receipt.optString("recipient");val state=receipt.optString("state")
        if(state !in listOf("sent","delivered"))return
        val expected=RelayCrypto.hmac(key,"$id|$recipient|$state")
        if(!MessageDigest.isEqual(expected.toByteArray(),receipt.optString("proof").toByteArray()))return
        val r=records().firstOrNull {it.getJSONObject("packet").getString("id")==id} ?: return
        val valid=payload(r)?.optJSONArray("contacts").objects().any {RelayCrypto.hash(it.optString("number"))==recipient}
        if(!valid)return
        if(status(id,recipient)?.optString("state")!="delivered")mark(id,recipient,state)
        val d=db.read();val items=d.optJSONArray("receipts").objects().filterNot {
            it.optString("id")==id && it.optString("recipient")==recipient && it.optString("state")==state
        }.toMutableList();items.add(receipt);d.put("receipts",JSONArray(items.takeLast(512)));db.write(d)
    }
    fun export(extra:JSONObject?=null):ByteArray=synchronized(lock) {
        val key=prefs.networkKey() ?: return@synchronized ByteArray(0)
        val available=records().filter {!isHeld(it) && it.getInt("hops")<Rules.MAX_HOPS}
        val selected=if(available.isEmpty())emptyList() else List(minOf(12,available.size)) {available[(exportCursor+it)%available.size]}
        if(available.isNotEmpty())exportCursor=(exportCursor+selected.size)%available.size
        val events=selected.map {
            JSONObject().put("packet",it.getJSONObject("packet")).put("hops",it.getInt("hops")+1)
        }
        val ids=events.map {it.getJSONObject("packet").getString("id")}.toSet()
        val receipts=db.read().optJSONArray("receipts").objects().filter {it.optString("id") in ids}.takeLast(128)
        val bundle=JSONObject().put("v",1).put("events",JSONArray(events)).put("receipts",JSONArray(receipts))
        if(extra!=null)bundle.put("hotspot",extra)
        RelayCrypto.encrypt(key,bundle.toString()).toByteArray(Charsets.UTF_8)
    }
    fun ingest(bytes:ByteArray):JSONObject?=synchronized(lock) {
        require(bytes.size<=256000)
        val key=prefs.networkKey() ?: return@synchronized null
        val bundle=JSONObject(RelayCrypto.decrypt(key,String(bytes,Charsets.UTF_8)))
        require(bundle.getInt("v")==1)
        require(bundle.optJSONArray("events").objects().size<=24)
        bundle.optJSONArray("events").objects().forEach {runCatching {put(it.getJSONObject("packet"),it.getInt("hops"))}}
        bundle.optJSONArray("receipts").objects().take(128).forEach {runCatching {acceptReceipt(it)}}
        bundle.optJSONObject("hotspot")
    }
    fun clear()=synchronized(lock) {db.write(JSONObject())}
    companion object {private val lock=Any()}
}
