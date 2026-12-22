package com.example

import android.Manifest
import android.content.Context
import android.content.pm.PackageManager
import android.media.AudioManager
import android.media.MediaRecorder
import android.os.Build
import android.os.Handler
import android.os.Looper
import androidx.core.content.ContextCompat
import com.example.core.AudioPolicy
import kotlinx.coroutines.flow.MutableStateFlow
import org.json.JSONArray
import org.json.JSONObject
import java.io.File
import java.util.UUID

object AudioStatus {
    val ready=MutableStateFlow(false)
    val recording=MutableStateFlow(false)
    val message=MutableStateFlow("Snimanje nije pripremljeno")
    val background=MutableStateFlow(false)
}
class AudioFiles(context:Context) {
    val directory=File(context.filesDir,"voice_evidence").apply {mkdirs()}
    private val db=SecureJson(context,"ProfileVoiceIndex")
    fun items():List<JSONObject> = db.read().optJSONArray("files").objects().asReversed()
    fun add(item:JSONObject)=db.change {it.put("files",JSONArray(it.optJSONArray("files").objects()+item))}
    fun finish(name:String,state:String)=db.change {d ->
        d.optJSONArray("files").objects().firstOrNull {it.optString("file")==name}?.apply {
            put("state",state).put("ended",System.currentTimeMillis()).put("bytes",file(name).length())
        }
    }
    fun recover()=db.change {d ->d.optJSONArray("files").objects().filter {it.optString("state")=="recording"}.forEach {
        it.put("state","interrupted").put("ended",System.currentTimeMillis()).put("bytes",file(it.getString("file")).length())
    }}
    fun file(name:String):File {
        require(name.matches(Regex("voice_[0-9]+_[a-f0-9]+_[0-9]+\\.m4a")))
        return File(directory,name)
    }
    fun usedBytes()=directory.listFiles()?.sumOf {it.length()} ?: 0L
    fun delete(name:String) {
        require(items().none {it.optString("file")==name && it.optString("state")=="recording"}) {"Prvo zaustavite snimanje."}
        val f=file(name);check(!f.exists() || f.delete()) {"Brisanje nije uspjelo."}
        db.change {it.put("files",JSONArray(it.optJSONArray("files").objects().filter {x->x.optString("file")!=name}))}
    }
}
class AudioEvidence(private val context:Context,private val changed:()->Unit) {
    private val handler=Handler(Looper.getMainLooper())
    private val files=AudioFiles(context)
    private var recorder:MediaRecorder?=null
    private var session=""
    private var trigger=""
    private var part=0
    private var current:File?=null
    private var active=false
    private var started=0L
    init {files.recover()}
    fun start(triggerId:String,test:Boolean=false) {
        if(active)return
        val prefs=DeviceSettingsPrefs(context)
        val permission=ContextCompat.checkSelfPermission(context,Manifest.permission.RECORD_AUDIO)==PackageManager.PERMISSION_GRANTED
        if(!AudioPolicy.canStart(prefs.bool("audioEnabled"),permission,AudioStatus.ready.value,if(test)false else prefs.bool("demo",false),true)) {
            AudioStatus.message.value="Otvorite profil i pripremite mikrofon; SMS radi nezavisno"
            changed();return
        }
        if(context.getSystemService(AudioManager::class.java)?.isMicrophoneMute==true) {
            AudioStatus.message.value="Mikrofon je isključen u sistemskim postavkama";changed();return
        }
        started=System.currentTimeMillis();session=UUID.randomUUID().toString().replace("-","");trigger=triggerId;part=0;active=true
        nextSegment()
    }
    private fun nextSegment() {
        if(!active)return
        if(!AudioPolicy.hasSpace(files.usedBytes(),files.directory.usableSpace)) {
            stop("Zaustavljeno: granica prostora za snimke");return
        }
        val f=files.file("voice_${started}_${session}_${++part}.m4a")
        val rec=if(Build.VERSION.SDK_INT>=31)MediaRecorder(context) else @Suppress("DEPRECATION") MediaRecorder()
        current=f;recorder=rec
        try {
            rec.setAudioSource(MediaRecorder.AudioSource.MIC)
            rec.setOutputFormat(MediaRecorder.OutputFormat.MPEG_4)
            rec.setAudioEncoder(MediaRecorder.AudioEncoder.AAC)
            rec.setAudioChannels(1);rec.setAudioSamplingRate(16000);rec.setAudioEncodingBitRate(32000)
            rec.setOutputFile(f.absolutePath);rec.setMaxDuration(AudioPolicy.SEGMENT_MS)
            rec.setOnInfoListener {source,what,_ ->if(what==MediaRecorder.MEDIA_RECORDER_INFO_MAX_DURATION_REACHED)handler.post {
                if(source===recorder && active){finishSegment();nextSegment()}
            }}
            rec.setOnErrorListener {source,_,_ ->handler.post {if(source===recorder)stop("Snimanje je prekinuto; provjerite mikrofon ili poziv")}}
            files.add(JSONObject().put("file",f.name).put("session",session).put("trigger",trigger).put("part",part)
                .put("started",System.currentTimeMillis()).put("state","recording"))
            rec.prepare();rec.start()
            AudioStatus.recording.value=true;AudioStatus.message.value="Snimanje zvuka je aktivno";changed()
        } catch(_:Exception) {
            runCatching {rec.release()};recorder=null
            runCatching {files.finish(f.name,"failed")};current=null;active=false
            AudioStatus.recording.value=false;AudioStatus.message.value="Snimanje nije pokrenuto; otvorite profil i provjerite mikrofon";changed()
        }
    }
    private fun finishSegment() {
        val rec=recorder;recorder=null
        val valid=if(rec!=null)runCatching {rec.stop()}.isSuccess else false
        runCatching {rec?.release()}
        current?.let {f ->runCatching {files.finish(f.name,if(valid && f.length()>0)"saved" else "interrupted")}}
        current=null
    }
    fun stop(reason:String="Snimanje je završeno") {
        active=false;finishSegment()
        AudioStatus.recording.value=false;AudioStatus.message.value=reason;changed()
    }
    fun checkAvailability() {
        if(!active)return
        val denied=ContextCompat.checkSelfPermission(context,Manifest.permission.RECORD_AUDIO)!=PackageManager.PERMISSION_GRANTED
        val muted=context.getSystemService(AudioManager::class.java)?.isMicrophoneMute==true
        val silenced=Build.VERSION.SDK_INT>=29 && runCatching {recorder?.activeRecordingConfiguration?.isClientSilenced==true}.getOrDefault(false)
        if(denied || muted || silenced)stop("Mikrofon je onemogućen u sistemu; snimanje je zaustavljeno")
    }
    fun close() {active=false;finishSegment();AudioStatus.recording.value=false}
}
