package com.example

import android.Manifest
import android.app.Activity
import android.bluetooth.BluetoothAdapter
import android.bluetooth.BluetoothManager
import android.content.ClipData
import android.content.ClipboardManager
import android.content.Context
import android.content.Intent
import android.content.pm.PackageManager
import android.net.Uri
import android.os.BatteryManager
import android.os.Build
import android.os.Bundle
import android.provider.ContactsContract
import android.provider.Settings
import android.view.WindowManager
import android.widget.Toast
import androidx.activity.ComponentActivity
import androidx.activity.compose.setContent
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.clickable
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.ArrowBack
import androidx.compose.material.icons.filled.Settings
import androidx.compose.material.icons.filled.Lock
import androidx.compose.material.icons.filled.Check
import androidx.compose.material.icons.filled.Person
import androidx.compose.material.icons.filled.Phone
import androidx.compose.material.icons.filled.Share
import androidx.compose.material.icons.filled.KeyboardArrowRight
import androidx.compose.material.icons.filled.Refresh
import androidx.compose.material.icons.filled.MoreVert
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.text.input.PasswordVisualTransformation
import androidx.compose.ui.unit.dp
import androidx.core.content.ContextCompat
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch
import org.json.JSONArray
import org.json.JSONObject
import java.security.SecureRandom
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale

private val Ink=Color(0xFFF7F3FA)
private val Teal=Color(0xFFD0B5FF)
private val Paper=Color(0xFF211A29)
private val Muted=Color(0xFFB7AABE)
private val CardColor=Color(0xFF302638)
private val FieldColor=Color(0xFF261D2E)

open class MainActivity:ComponentActivity() {
    private var askedBluetooth=false
    private var askedPermissions=false
    var externalFlow=false
    private val bluetoothRequest=registerForActivityResult(ActivityResultContracts.StartActivityForResult()) {
        if(it.resultCode==Activity.RESULT_OK)DeviceMonitorService.request(this)
    }
    private val permissions=registerForActivityResult(ActivityResultContracts.RequestMultiplePermissions()) {enableConnection()}
    override fun onCreate(savedInstanceState:Bundle?) {
        super.onCreate(savedInstanceState)
        window.addFlags(WindowManager.LayoutParams.FLAG_SECURE)
        setContent {
            MaterialTheme(colorScheme=darkColorScheme(primary=Teal,onPrimary=Color(0xFF302040),background=Paper,surface=CardColor,onSurface=Ink,onBackground=Ink,secondary=Teal,surfaceVariant=FieldColor,outline=Color(0xFF65566F))) {
                Surface(Modifier.fillMaxSize(),color=Paper){ProfileApp(this,::prepareConnection)}
            }
        }
    }
    override fun onStart(){super.onStart();AppStatus.activityStarted(this)}
    override fun onStop(){AppStatus.activityStopped(this);super.onStop()}
    override fun onResume(){super.onResume()
        if(runCatching {DeviceSettingsPrefs(this).isProfileCreated}.getOrDefault(false))prepareConnection()
    }
    fun prepareConnection() {
        val missing=requiredPermissions().filter {ContextCompat.checkSelfPermission(this,it)!=PackageManager.PERMISSION_GRANTED}
        if(missing.isNotEmpty() && !askedPermissions){askedPermissions=true;permissions.launch(missing.toTypedArray());return}
        enableConnection()
    }
    private fun requiredPermissions():List<String> = buildList {
        add(Manifest.permission.ACCESS_FINE_LOCATION);add(Manifest.permission.ACCESS_COARSE_LOCATION)
        if(Build.VERSION.SDK_INT>=31){add(Manifest.permission.BLUETOOTH_SCAN);add(Manifest.permission.BLUETOOTH_CONNECT);add(Manifest.permission.BLUETOOTH_ADVERTISE)}
        if(Build.VERSION.SDK_INT>=33){add(Manifest.permission.POST_NOTIFICATIONS);add(Manifest.permission.NEARBY_WIFI_DEVICES)}
        if(DeviceSettingsPrefs(this@MainActivity).bool("audioEnabled"))add(Manifest.permission.RECORD_AUDIO)
        if(!DeviceSettingsPrefs(this@MainActivity).bool("demo",false)){add(Manifest.permission.SEND_SMS);add(Manifest.permission.CALL_PHONE)}
    }
    private fun enableConnection() {
        if(DeviceSettingsPrefs(this).isProfileCreated)DeviceMonitorService.request(this)
        val allowed=Build.VERSION.SDK_INT<31 || ContextCompat.checkSelfPermission(this,Manifest.permission.BLUETOOTH_CONNECT)==PackageManager.PERMISSION_GRANTED
        if(!allowed){AppStatus.message.value="Dozvola za povezivanje nije odobrena";return}
        val adapter=getSystemService(BluetoothManager::class.java)?.adapter
        if(adapter==null){AppStatus.message.value="Bluetooth nije podržan na ovom telefonu";return}
        if(!adapter.isEnabled && !askedBluetooth) {
            askedBluetooth=true
            runCatching {bluetoothRequest.launch(Intent(BluetoothAdapter.ACTION_REQUEST_ENABLE))}
        }

    }
    fun requestBackgroundBattery() {
        val pm=getSystemService(android.os.PowerManager::class.java)
        if(pm.isIgnoringBatteryOptimizations(packageName))Toast.makeText(this,"Aplikacija je izuzeta iz optimizacije baterije",Toast.LENGTH_SHORT).show()
        else runCatching {startActivity(Intent(Settings.ACTION_REQUEST_IGNORE_BATTERY_OPTIMIZATIONS,Uri.parse("package:$packageName")))}
            .onFailure {startActivity(Intent(Settings.ACTION_APPLICATION_DETAILS_SETTINGS,Uri.parse("package:$packageName")))}
    }
    fun requestBluetoothAgain(){askedBluetooth=false;askedPermissions=false;prepareConnection()}
    fun requestPermissionsAgain(){askedPermissions=false;prepareConnection()}
}
class PinCountdownActivity:MainActivity()

@Composable private fun ProfileApp(activity:MainActivity,prepare:()->Unit) {
    val prefs=remember {DeviceSettingsPrefs(activity)}
    var created by remember {mutableStateOf(prefs.isProfileCreated)}
    var settings by remember {mutableStateOf(false)}
    var gate by remember {mutableStateOf(false)}
    var cover by remember {mutableStateOf(false)}
    var revision by remember {mutableIntStateOf(0)}
    val state by SosPendingManager.state.collectAsStateWithLifecycle()
    val seconds by SosPendingManager.secondsLeft.collectAsStateWithLifecycle()
    val lifecycle=androidx.lifecycle.compose.LocalLifecycleOwner.current
    DisposableEffect(lifecycle) {
        val observer=androidx.lifecycle.LifecycleEventObserver {_,event ->
            if(event==androidx.lifecycle.Lifecycle.Event.ON_STOP && !activity.externalFlow){settings=false;gate=false}
        }
        lifecycle.lifecycle.addObserver(observer)
        onDispose {lifecycle.lifecycle.removeObserver(observer)}
    }
    LaunchedEffect(created) {
        if(created) {
            if(prefs.networkKey()==null)prefs.update {it.put("networkKey",Vault.encode(ByteArray(32).also {b->SecureRandom().nextBytes(b)}))}
            prepare()
        }
    }
    if(!created) {
        SetupScreen {real,duress,number ->
            runCatching {
                prefs.addContact("Primarni kontakt",number)
                prefs.setPins(real,duress)
                if(prefs.networkKey()==null)prefs.update {it.put("networkKey",Vault.encode(ByteArray(32).also {b->SecureRandom().nextBytes(b)}))}
                created=true;settings=true
            }.onFailure {Toast.makeText(activity,it.message,Toast.LENGTH_LONG).show()}
        }
        return
    }
    when {
        state==SosState.PENDING_PIN_10_SECONDS -> ConfirmationScreen(seconds) {pin ->
            val success=SosPendingManager.submitPin(activity,pin)
            if(success){settings=false;gate=false;cover=true}
            success
        }
        settings -> SettingsScreen(activity,prefs,revision,{revision++},{settings=false})
        else -> HomeScreen(activity,prefs,cover,{if(!cover)gate=true},{SosPendingManager.startPendingSosWindow(activity,"Ručna provjera")},prepare)
    }
    if(gate && state==SosState.IDLE)PinGate(prefs,{gate=false}) {pin ->
        when {
            prefs.matchesReal(pin)->{settings=true;gate=false;true}
            prefs.matchesDuress(pin)->{gate=false;cover=true;SosPendingManager.duressFromGate(activity);true}
            else -> false
        }
    }
}

@Composable private fun Frame(title:String,subtitle:String="",back:(()->Unit)?=null,content:@Composable ColumnScope.()->Unit) {
    Column(Modifier.fillMaxSize().windowInsetsPadding(WindowInsets.safeDrawing).imePadding().verticalScroll(rememberScrollState()).padding(horizontal=20.dp,vertical=20.dp),verticalArrangement=Arrangement.spacedBy(16.dp)) {
        Row(verticalAlignment=Alignment.CenterVertically) {
            if(back!=null)IconButton(onClick=back){Icon(Icons.Default.ArrowBack,"Nazad")}
            Column {Text(title,style=MaterialTheme.typography.headlineMedium,fontWeight=FontWeight.Bold,color=Ink)
                if(subtitle.isNotBlank())Text(subtitle,color=Muted,style=MaterialTheme.typography.bodyMedium)}
        }
        content()
        Spacer(Modifier.height(16.dp))
    }
}
@Composable private fun Panel(title:String,content:@Composable ColumnScope.()->Unit) {
    Card(shape=RoundedCornerShape(24.dp),colors=CardDefaults.cardColors(containerColor=CardColor),modifier=Modifier.fillMaxWidth()) {
        Column(Modifier.padding(20.dp),verticalArrangement=Arrangement.spacedBy(14.dp)) {
            Text(title,fontWeight=FontWeight.SemiBold,color=Ink,style=MaterialTheme.typography.titleMedium);content()
        }
    }
}
@Composable private fun Field(label:String,value:String,onChange:(String)->Unit,secret:Boolean=false,phone:Boolean=false) {
    OutlinedTextField(value=value,onValueChange=onChange,label={Text(label)},singleLine=true,modifier=Modifier.fillMaxWidth(),shape=RoundedCornerShape(16.dp),
        visualTransformation=if(secret)PasswordVisualTransformation() else androidx.compose.ui.text.input.VisualTransformation.None,
        keyboardOptions=KeyboardOptions(keyboardType=if(secret)KeyboardType.NumberPassword else if(phone)KeyboardType.Number else KeyboardType.Text),
        colors=OutlinedTextFieldDefaults.colors(focusedContainerColor=FieldColor,unfocusedContainerColor=FieldColor))
}
@Composable private fun Toggle(title:String,checked:Boolean,onChange:(Boolean)->Unit,description:String="") {
    Row(Modifier.fillMaxWidth(),verticalAlignment=Alignment.CenterVertically) {
        Column(Modifier.weight(1f).padding(end=12.dp)){Text(title,color=Ink);if(description.isNotBlank())Text(description,color=Muted,style=MaterialTheme.typography.bodySmall)}
        Switch(checked=checked,onCheckedChange=onChange)
    }
}
@Composable private fun MenuRow(icon:ImageVector,title:String,subtitle:String="",click:()->Unit) {
    Surface(onClick=click,color=CardColor,shape=RoundedCornerShape(16.dp),modifier=Modifier.fillMaxWidth()) {
        Row(Modifier.padding(horizontal=16.dp,vertical=17.dp),verticalAlignment=Alignment.CenterVertically,horizontalArrangement=Arrangement.spacedBy(14.dp)) {
            Icon(icon,null,tint=Teal,modifier=Modifier.size(22.dp))
            Column(Modifier.weight(1f)) {
                Text(title,color=Ink,style=MaterialTheme.typography.bodyLarge)
                if(subtitle.isNotBlank())Text(subtitle,color=Muted,style=MaterialTheme.typography.bodySmall)
            }
            Icon(Icons.Default.KeyboardArrowRight,null,tint=Muted,modifier=Modifier.size(20.dp))
        }
    }
}
@Composable private fun HomeScreen(activity:MainActivity,prefs:DeviceSettingsPrefs,cover:Boolean,settings:()->Unit,manual:()->Unit,prepare:()->Unit) {
    var tick by remember {mutableLongStateOf(0)}
    LaunchedEffect(Unit){while(true){tick++;delay(1000)}}
    val battery=remember(tick/5){activity.getSystemService(BatteryManager::class.java)?.getIntProperty(BatteryManager.BATTERY_PROPERTY_CAPACITY) ?: -1}
    val connected=remember(tick/5){runCatching {activity.getSystemService(BluetoothManager::class.java)?.adapter?.isEnabled==true}.getOrDefault(false)}
    val remaining=remember(tick){SosPendingManager.remainingSeconds(activity)}
    Frame("Postavke","Lični prostor vašeg uređaja") {
        Card(shape=RoundedCornerShape(28.dp),colors=CardDefaults.cardColors(containerColor=CardColor)) {
            Column(Modifier.fillMaxWidth().padding(24.dp),horizontalAlignment=Alignment.CenterHorizontally,verticalArrangement=Arrangement.spacedBy(8.dp)) {
                Surface(shape=CircleShape,color=Color(0xFF51405E),modifier=Modifier.size(78.dp)) {
                    Box(contentAlignment=Alignment.Center){Icon(Icons.Default.Person,null,tint=Teal,modifier=Modifier.size(42.dp))}
                }
                Text("Moj profil",style=MaterialTheme.typography.titleLarge,fontWeight=FontWeight.SemiBold)
                Text(if(cover)"Postavke su ažurirane" else "Personalizacija i povezivanje",color=Muted)
                Spacer(Modifier.height(4.dp))
                Surface(color=FieldColor,shape=RoundedCornerShape(50.dp)) {
                    Text(if(prefs.isMonitoringActive)"●  Profil je aktivan" else "○  Profil je pauziran",Modifier.padding(horizontal=18.dp,vertical=8.dp),color=Teal,style=MaterialTheme.typography.labelMedium)
                }
            }
        }
        Text("OPĆENITO",color=Muted,style=MaterialTheme.typography.labelSmall,modifier=Modifier.padding(start=4.dp,top=8.dp))
        MenuRow(Icons.Default.Settings,"Povezani uređaji",if(connected)"Bluetooth je dostupan" else "Bluetooth je isključen") {if(!cover){if(!connected)activity.requestBluetoothAgain() else settings()}}
        MenuRow(Icons.Default.Person,"Upravljanje profilom","Pristup kodom") {if(!cover)settings()}
        MenuRow(Icons.Default.Refresh,"Provjera uređaja",if(remaining>0)"Ponovo dostupna za $remaining s" else "Pokreni novu provjeru") {if(!cover && remaining==0)manual()}
        MenuRow(Icons.Default.Lock,"Privatnost i pristup","Postavke ličnog prostora") {if(!cover)settings()}
        Row(Modifier.fillMaxWidth().padding(horizontal=4.dp,vertical=8.dp),horizontalArrangement=Arrangement.SpaceBetween) {
            Text("Profil 2.3",color=Muted,style=MaterialTheme.typography.labelSmall)
            Text(if(battery in 0..100)"Baterija $battery%" else "Uređaj",color=Muted,style=MaterialTheme.typography.labelSmall)
        }
    }
}
@Composable private fun SetupScreen(save:(String,String,String)->Unit) {
    var real by remember {mutableStateOf("")};var duress by remember {mutableStateOf("")};var repeat by remember {mutableStateOf("")};var accepted by remember {mutableStateOf(false)}
    var number by remember {mutableStateOf("")}
    Frame("Dobro došli","Jednokratno podešavanje privatnog profila") {
        Panel("Pristup profilu") {
            Text("Ovaj profil može pokrenuti SOS putem uređaja, pokreta ili ručne provjere. Podaci o lokaciji dijele se s odabranim kontaktima i pouzdanim članovima grupe tokom alarma.",color=Muted)
            Field("Glavni PIN (4–8 cifara)",real,{real=it.filter(Char::isDigit).take(8)},true)
            Field("Ponovite glavni PIN",repeat,{repeat=it.filter(Char::isDigit).take(8)},true)
            Field("Pomoćni PIN (za prisilu)",duress,{duress=it.filter(Char::isDigit).take(8)},true)
            Text("Glavni PIN otkazuje odbrojavanje. Pomoćni prividno zatvara provjeru i nastavlja slanje. Poziv se pri tom ne pokreće kako ne bi otkrio aktivaciju.",color=Muted,style=MaterialTheme.typography.bodySmall)
            Field("Primarni kontakt · 9 ili 3 cifre",number,{number=it.filter {c->c in '0'..'9'}},phone=true)
            Text("Obični broj: tačno 9 cifara, npr. 061234567. Hitni broj: tačno 3 cifre; koristi sistemski birač, bez automatskog SMS-a.",color=Muted,style=MaterialTheme.typography.bodySmall)
            Toggle("Razumijem način rada",accepted,{accepted=it},"Stvarno slanje je uključeno. Nakon aktivacije i 10 sekundi za otkazivanje pokušava se SMS sa lokacijom na obične kontakte. Mogući su troškovi operatera.")
            Button(onClick={save(real,duress,number)},enabled=number.length in listOf(3,9) && accepted && real==repeat && real!=duress && real.length in 4..8 && duress.length in 4..8,modifier=Modifier.fillMaxWidth()){Text("Kreiraj profil")}
        }
    }
}
@Composable private fun PinGate(prefs:DeviceSettingsPrefs,dismiss:()->Unit,submit:(String)->Boolean) {
    var pin by remember {mutableStateOf("")};var error by remember {mutableStateOf(false)};var now by remember {mutableLongStateOf(System.currentTimeMillis())}
    LaunchedEffect(Unit){while(true){delay(1000);now=System.currentTimeMillis()}}
    val until=prefs.data().optLong("lockedUntil");val locked=until>now
    AlertDialog(onDismissRequest=dismiss,title={Text("Potvrda pristupa")},text={Column(verticalArrangement=Arrangement.spacedBy(12.dp)){
        Field("PIN",pin,{pin=it.filter(Char::isDigit).take(8);error=false},true)
        if(locked)Text("Pokušajte ponovo za ${(until-now)/1000+1} s.",color=Muted)
        else if(error)Text("PIN nije ispravan.",color=MaterialTheme.colorScheme.error)
    }},confirmButton={TextButton(enabled=!locked && pin.length>=4,onClick={
        if(submit(pin)){prefs.update {it.put("failedPins",0).remove("lockedUntil")}}
        else {error=true;pin="";prefs.update {d->val n=d.optInt("failedPins")+1;d.put("failedPins",n);if(n>=5)d.put("lockedUntil",System.currentTimeMillis()+30_000).put("failedPins",0)}}
    }){Text("Potvrdi")}},dismissButton={TextButton(onClick=dismiss){Text("Nazad")}})
}
@Composable private fun ConfirmationScreen(seconds:Int,submit:(String)->Boolean) {
    var pin by remember {mutableStateOf("")};var error by remember {mutableStateOf(false)}
    Frame("Potvrda aktivnosti","Unesite kod da završite provjeru") {
        Panel("Provjera profila") {
            Text("${seconds}s",style=MaterialTheme.typography.displayMedium,color=Teal,fontWeight=FontWeight.Light)
            LinearProgressIndicator(progress={seconds/10f},modifier=Modifier.fillMaxWidth(),color=Teal,trackColor=Paper)
            Field("Kod profila",pin,{pin=it.filter(Char::isDigit).take(8);error=false},true)
            if(error)Text("Kod nije ispravan.",color=Muted)
            Button(onClick={if(!submit(pin)){error=true;pin=""}},enabled=pin.length>=4,modifier=Modifier.fillMaxWidth()){Text("Završi provjeru")}
        }
    }
}

@Composable private fun SettingsScreen(activity:MainActivity,prefs:DeviceSettingsPrefs,revision:Int,changed:()->Unit,back:()->Unit) {
    var tab by remember {mutableIntStateOf(-1)}
    var error by remember {mutableStateOf("")}
    var liveConfirmation by remember {mutableStateOf(false)}
    val data=remember(revision){prefs.data()}
    fun perform(action:()->Unit){runCatching(action).onSuccess {error="";changed()}.onFailure {error=it.message ?: "Promjena nije sačuvana"}}
    Frame("Postavke profila","Pristup je otključan",{if(tab<0)back() else tab=-1}) {
        if(tab<0) {
            MenuRow(Icons.Default.Settings,"Povezani uređaji","Registrovani uređaji i njihove adrese") {tab=0}
            MenuRow(Icons.Default.Phone,"Kontakti","Brojevi za obavještavanje") {tab=1}
            MenuRow(Icons.Default.Share,"Povezivanje","Lokalna razmjena i mreža") {tab=2}
            MenuRow(Icons.Default.Lock,"Privatnost i rad profila","Dozvole, pokreti i kodovi") {tab=3}
            MenuRow(Icons.Default.Share,"Zvuk i snimci","Dozvola, snimanje i privatne datoteke") {tab=5}
            MenuRow(Icons.Default.Refresh,"Evidencija","Status slanja i lokacije") {tab=4}
            Readiness(activity,prefs,revision)
        } else TextButton(onClick={tab=-1}) {Icon(Icons.Default.ArrowBack,null,Modifier.size(18.dp));Spacer(Modifier.width(8.dp));Text("Sve postavke")}
        if(error.isNotBlank())Text(error,color=MaterialTheme.colorScheme.error)
        when(tab) {
            0->DevicesSettings(activity,prefs,revision,{action->perform(action)})
            1->ContactsSettings(activity,prefs,revision,{action->perform(action)})
            2->ConnectionSettings(activity,prefs,revision,{action->perform(action)})
            3->{
                Readiness(activity,prefs,revision)
                Panel("Rad profila") {
                    Toggle("Probni režim",data.optBoolean("demo",false),{value ->
                        if(!value)liveConfirmation=true else perform {prefs.update {it.put("demo",true)}}
                    },"U probnom režimu se ne šalju SMS poruke ni pozivi. Lokalni prenos ostaje dostupan.")
                    Toggle("Aktivan profil",prefs.isMonitoringActive,{value ->perform {
                        prefs.isMonitoringActive=value
                        DeviceMonitorService.request(activity,if(value)DeviceMonitorService.ACTION_RELOAD else DeviceMonitorService.ACTION_STOP_MONITORING)
                    }},"Uključuje se automatski nakon početnog podešavanja i podržanog ponovnog pokretanja.")
                    Toggle("Bluetooth pri ugašenom ekranu",data.optBoolean("backgroundScan",true),{value->perform {prefs.update {it.put("backgroundScan",value)};DeviceMonitorService.request(activity,DeviceMonitorService.ACTION_RELOAD)}},"Održava procesor aktivnim za provjeru registrovanih uređaja. Povećava potrošnju; za pouzdanost na Samsungu odaberite bateriju Bez ograničenja.")
                    OutlinedButton(onClick={activity.requestBackgroundBattery()},modifier=Modifier.fillMaxWidth()){Text("Dozvoli rad bez optimizacije baterije")}
                    Toggle("Prepoznavanje pokreta",data.optBoolean("shake",true),{value->perform {prefs.update {it.put("shake",value)};DeviceMonitorService.request(activity,DeviceMonitorService.ACTION_RELOAD)}},"Dva odvojena jaka potresa unutar 2,2 sekunde. Između potresa nakratko smirite telefon. Razmak između novih aktivacija je 120 sekundi. Istek vremena sam ne pokreće alarm.")
                    Toggle("Pokreti pri ugašenom ekranu",data.optBoolean("screenOffShake",true),{value->perform {prefs.update {it.put("screenOffShake",value)};DeviceMonitorService.request(activity,DeviceMonitorService.ACTION_RELOAD)}},"Na telefonima bez senzora koji budi uređaj ovo održava procesor aktivnim i povećava potrošnju baterije.")
                    OutlinedButton(onClick={activity.startActivity(Intent(Settings.ACTION_LOCATION_SOURCE_SETTINGS))},modifier=Modifier.fillMaxWidth()){Text("Uključi lokaciju telefona")}
                    Toggle("Pokušaj poziva",data.optBoolean("calls",true),{value->perform {prefs.update {it.put("calls",value)}}},"Dok traje snimanje, poziv se nudi kao zasebna radnja da ne prekine mikrofon. Primarni lični kontakt. Za hitni broj i pozadinski rad prikazuje se radnja za otvaranje birača. PIN za prisilu preskače poziv.")
                    OutlinedButton(onClick={activity.requestPermissionsAgain()},modifier=Modifier.fillMaxWidth()){Text("Provjeri dozvole")}
                    OutlinedButton(onClick={activity.startActivity(Intent(Settings.ACTION_APPLICATION_DETAILS_SETTINGS,Uri.parse("package:${activity.packageName}")))},modifier=Modifier.fillMaxWidth()){Text("Sistemske postavke aplikacije")}
                    Text("Android prikazuje obavijest aktivne usluge. Isključeni Bluetooth, prisilno zaustavljanje i pojedine uštede baterije mogu prekinuti praćenje. Za svježu lokaciju u pozadini po potrebi u sistemu odobrite stalni pristup lokaciji.",color=Muted,style=MaterialTheme.typography.bodySmall)
                }
                var a by remember {mutableStateOf("")};var b by remember {mutableStateOf("")}
                Panel("Promjena kodova") {
                    Field("Novi glavni PIN",a,{a=it.filter(Char::isDigit).take(8)},true)
                    Field("Novi pomoćni PIN",b,{b=it.filter(Char::isDigit).take(8)},true)
                    Button(onClick={perform {prefs.setPins(a,b);a="";b=""}},enabled=a.length in 4..8 && b.length in 4..8 && a!=b){Text("Sačuvaj kodove")}
                }
            }
            4->Journal(activity)
            5->AudioSettings(activity,prefs,revision,{action->perform(action)})
        }
        TextButton(onClick=back,modifier=Modifier.fillMaxWidth()){Text("Zaključaj postavke")}
    }
    if(liveConfirmation)AlertDialog(onDismissRequest={liveConfirmation=false},title={Text("Uključi stvarno slanje?")},text={Text("Aktivacija će pokušati poslati SMS svim ličnim kontaktima i po postavci pokrenuti poziv. Provjerite brojeve, SIM i saglasnost kontakata. Kratki hitni brojevi ne koriste se za automatske SMS poruke. Za vježbu koristite vlastite testne brojeve.")},confirmButton={TextButton(onClick={perform {prefs.update {it.put("demo",false)};activity.requestPermissionsAgain()};liveConfirmation=false}){Text("Uključi")}},dismissButton={TextButton(onClick={liveConfirmation=false}){Text("Ostani u probnom režimu")}})
}

@Composable private fun DevicesSettings(activity:MainActivity,prefs:DeviceSettingsPrefs,revision:Int,perform:(()->Unit)->Unit) {
    var label by remember {mutableStateOf("")};var mac by remember {mutableStateOf("")};var community by remember {mutableStateOf(false)}
    val found by AppStatus.nearby.collectAsStateWithLifecycle()
    val devices=remember(revision){prefs.devices()}
    Panel("Registrovani uređaji") {
        Text("Detekcija koristi punu Bluetooth adresu, ne naziv. Nakon dodavanja slijedi 90 sekundi za odlaganje uređaja. Isti vidljivi uređaj ne pokreće novi alarm protokom vremena. Nakon potvrđenog prekida Bluetooth veze čeka se novo povezivanje. Ako uređaj ne daje događaje povezivanja, novu detekciju pripremite ovdje. Kod promjenjivih BLE adresa treba provjeriti stabilnost nakon ponovnog paljenja.",color=Muted,style=MaterialTheme.typography.bodySmall)
        if(devices.isEmpty())Text("Još nema registrovanih uređaja.",color=Muted)
        devices.forEach {device ->
            Column(verticalArrangement=Arrangement.spacedBy(4.dp)) {
                Text(device.optString("name").ifBlank {"Uređaj"},fontWeight=FontWeight.SemiBold)
                Text(device.getString("mac"),color=Muted,style=MaterialTheme.typography.bodySmall)
                Text(if(device.optBoolean("community"))"Profil drugog člana; službeni primarni kontakt" else "Lični uređaj",color=Muted,style=MaterialTheme.typography.bodySmall)
                Text(if(device.optBoolean("latched"))"Prethodna detekcija je završena" else if(device.optBoolean("connectionOnly"))"Čeka novo povezivanje" else "Sljedeća detekcija je pripremljena",color=Muted,style=MaterialTheme.typography.bodySmall)
                if(device.optBoolean("latched"))OutlinedButton(onClick={perform {prefs.armDevice(device.getString("mac"));DeviceMonitorService.request(activity,DeviceMonitorService.ACTION_RELOAD)}}){Text("Pripremi novu detekciju")}
                TextButton(onClick={perform {prefs.removeDevice(device.getString("mac"));DeviceMonitorService.request(activity,DeviceMonitorService.ACTION_RELOAD)}}){Text("Ukloni")}
            }
            HorizontalDivider(color=Paper)
        }
        Field("Oznaka uređaja",label,{label=it})
        Field("Bluetooth MAC, npr. AA:BB:CC:11:22:33",mac,{mac=it})
        Toggle("Uređaj drugog člana",community,{community=it},"Samo prethodno dogovoreni uređaji. Službeni broj je primarni za ovu vrstu aktivacije.")
        Button(onClick={perform {prefs.addDevice(label,mac,community);mac="";label="";DeviceMonitorService.request(activity,DeviceMonitorService.ACTION_RELOAD)}},enabled=mac.isNotBlank(),modifier=Modifier.fillMaxWidth()){Text("Registruj uređaj")}
        OutlinedButton(onClick={activity.requestPermissionsAgain();DeviceMonitorService.request(activity,DeviceMonitorService.ACTION_DISCOVER)},modifier=Modifier.fillMaxWidth()){Text("Pronađi uređaje (25 s)")}
        OutlinedButton(onClick={perform {
            if(Build.VERSION.SDK_INT>=31 && ContextCompat.checkSelfPermission(activity,Manifest.permission.BLUETOOTH_CONNECT)!=PackageManager.PERMISSION_GRANTED)
                throw SecurityException("Odobrite pristup obližnjim uređajima.")
            val adapter=activity.getSystemService(BluetoothManager::class.java)?.adapter
            adapter?.bondedDevices?.forEach {AppStatus.found(it.name.orEmpty(),it.address,0)}
        }},modifier=Modifier.fillMaxWidth()){Text("Prikaži uparene uređaje")}
        found.forEach {d ->TextButton(onClick={mac=d.mac;label=d.name},modifier=Modifier.fillMaxWidth()){
            Column(Modifier.fillMaxWidth()){Text(d.name);Text(d.mac,style=MaterialTheme.typography.bodySmall,color=Muted)}
        }}
    }
}
@Composable private fun ContactsSettings(activity:MainActivity,prefs:DeviceSettingsPrefs,revision:Int,perform:(()->Unit)->Unit) {
    var name by remember {mutableStateOf("")};var number by remember {mutableStateOf("")};var official by remember {mutableStateOf(prefs.string("official","122"))}
    val contacts=remember(revision){prefs.contacts()}
    val picker=rememberLauncherForActivityResult(ActivityResultContracts.StartActivityForResult()) {result ->
        activity.externalFlow=false
        if(result.resultCode==Activity.RESULT_OK)result.data?.data?.let {uri ->perform {
            activity.contentResolver.query(uri,arrayOf(ContactsContract.CommonDataKinds.Phone.DISPLAY_NAME,ContactsContract.CommonDataKinds.Phone.NUMBER),null,null,null)?.use {cursor ->
                if(cursor.moveToFirst()) {
                    name=cursor.getString(0).orEmpty();number=com.example.core.Rules.localDisplay(cursor.getString(1).orEmpty())
                }
            }
        }}
    }
    Panel("Lični kontakti") {
        Text("Prvi kontakt je primarni za poziv ličnog uređaja. SMS se pokušava poslati svim običnim kontaktima. Unos: tačno 9 cifara za obični broj ili 3 cifre za hitni broj. Na obične brojeve ide SMS s GPS koordinatama; hitni brojevi koriste samo birač. Za BiH brojeve koji počinju nulom aplikacija pri slanju koristi +387.",color=Muted,style=MaterialTheme.typography.bodySmall)
        contacts.forEachIndexed {index,contact ->
            Text("${index+1}. ${contact.optString("name")}${if(index==0)" · primarni" else ""}",fontWeight=FontWeight.SemiBold)
            Text(com.example.core.Rules.localDisplay(contact.getString("number")),color=Muted)
            Row {
                if(index>0)TextButton(onClick={perform {prefs.update {it.put("contacts",JSONArray(listOf(contact)+contacts.filter {c->c.optString("number")!=contact.optString("number")}))}}}){Text("Postavi kao primarni")}
                TextButton(onClick={perform {prefs.removeContact(contact.getString("number"))}}){Text("Ukloni")}
            }
        }
        Field("Naziv kontakta",name,{name=it})
        Field("Broj · 9 cifara / hitni · 3 cifre",number,{number=it.filter {c->c in '0'..'9'}},phone=true)
        if(number.isNotBlank() && number.length !in listOf(3,9))Text("Potrebno je tačno 9 ili 3 cifre. Uneseno: ${number.length}.",color=MaterialTheme.colorScheme.error,style=MaterialTheme.typography.bodySmall)
        Row(horizontalArrangement=Arrangement.spacedBy(8.dp)) {
            OutlinedButton(onClick={runCatching {activity.externalFlow=true;picker.launch(Intent(Intent.ACTION_PICK,ContactsContract.CommonDataKinds.Phone.CONTENT_URI))}.onFailure {activity.externalFlow=false}}){Text("Iz imenika")}
            Button(onClick={perform {prefs.addContact(name,number);name="";number=""}},enabled=number.length in listOf(3,9)){Text("Dodaj")}
        }
    }
    Panel("Službeni primarni kontakt") {
        Field("Hitni broj · 3 cifre (BiH policija: 122)",official,{official=it.filter {c->c in '0'..'9'}},phone=true)
        Button(onClick={perform {require(official.matches(Regex("[0-9]{3}"))){"Hitni broj mora imati tačno 3 cifre."};prefs.update {it.put("official",official)}}}){Text("Sačuvaj broj")}
        Text("Za registrovane uređaje drugog člana ovo je primarni broj za birač. Lični kontakti ostaju dodatni. Aplikacija ne šalje automatske SMS poruke na kratke hitne brojeve i ne uspostavlja hitni poziv bez korisničke radnje. Nepoznat uređaj ili isti naziv ne pokreću prijavu.",color=Muted,style=MaterialTheme.typography.bodySmall)
    }
}
@Composable private fun ConnectionSettings(activity:MainActivity,prefs:DeviceSettingsPrefs,revision:Int,perform:(()->Unit)->Unit) {
    val data=remember(revision){prefs.data()}
    var code by remember {mutableStateOf("")}
    var endpoint by remember {mutableStateOf(prefs.string("endpoint"))}
    var token by remember {mutableStateOf(prefs.string("apiToken"))}
    var replaceKey by remember {mutableStateOf(false)}
    val offer by AppStatus.offer.collectAsStateWithLifecycle()
    val hotspot by AppStatus.hotspot.collectAsStateWithLifecycle()
    Panel("Lokalna razmjena") {
        Toggle("Razmjena unutar grupe",data.optBoolean("relay",true),{v->perform {prefs.update {it.put("relay",v)};DeviceMonitorService.request(activity,DeviceMonitorService.ACTION_RELOAD)}})
        Toggle("Lokalni Wi-Fi hotspot",data.optBoolean("hotspot",true),{v->perform {prefs.update {it.put("hotspot",v)};DeviceMonitorService.request(activity,DeviceMonitorService.ACTION_RELOAD)}},"Uključuje se do 90 sekundi za poruke koje čekaju vezu. BLE prenosi i bez hotspota.")
        Toggle("Prosljeđivanje SMS-a drugim članovima",data.optBoolean("relaySms"),{v->perform {prefs.update {it.put("relaySms",v)}}},"Koristi vašu SIM karticu za kontakte iz potpisanih poruka grupe. Može imati trošak. Uključite samo za pouzdanu grupu.")
        Text("Isti kod unesite na telefonima A, B i C. Kod omogućava čitanje i prenos SOS podataka unutar grupe. Dijelite ga samo s pouzdanim osobama. Bez zajedničkog koda nema razmjene s nepoznatim prolaznicima.",color=Muted,style=MaterialTheme.typography.bodySmall)
        OutlinedButton(onClick={perform {
            val clipboard=activity.getSystemService(ClipboardManager::class.java)
            val groupCode=prefs.string("networkKey")
            val clip=ClipData.newPlainText("Kod povezivanja",groupCode)
            if(Build.VERSION.SDK_INT>=33)clip.description.extras=android.os.PersistableBundle().apply {putBoolean("android.content.extra.IS_SENSITIVE",true)}
            clipboard.setPrimaryClip(clip)
            android.os.Handler(android.os.Looper.getMainLooper()).postDelayed({runCatching {
                if(clipboard.primaryClip?.getItemAt(0)?.text?.toString()==groupCode) {
                    if(Build.VERSION.SDK_INT>=28)clipboard.clearPrimaryClip() else clipboard.setPrimaryClip(ClipData.newPlainText("",""))
                }
            }},60_000)
            Toast.makeText(activity,"Kod je kopiran",Toast.LENGTH_SHORT).show()
        }},modifier=Modifier.fillMaxWidth()){Text("Kopiraj kod povezivanja")}
        Field("Kod s drugog telefona",code,{code=it})
        Button(onClick={perform {require(Vault.decode(code.trim()).size==32){"Kod povezivanja nije ispravan."};replaceKey=true}},enabled=code.isNotBlank(),modifier=Modifier.fillMaxWidth()){Text("Poveži s grupom")}
        Text(if(hotspot!=null)"Lokalna Wi-Fi veza je trenutno dostupna." else "Wi-Fi razmjena se uključuje po potrebi.",color=Muted)
        offer?.let {peer ->
            Text("Drugi član nudi lokalnu Wi-Fi razmjenu.",fontWeight=FontWeight.SemiBold)
            Button(onClick={HotspotBridge.connect(activity,peer)},modifier=Modifier.fillMaxWidth()){Text("Odobri lokalno povezivanje")}
            Text("Android može prikazati sistemski zahtjev za povezivanje.",color=Muted,style=MaterialTheme.typography.bodySmall)
        }
    }
    Panel("Internet odredište (opcionalno)") {
        Field("HTTPS adresa /events",endpoint,{endpoint=it})
        OutlinedTextField(value=token,onValueChange={token=it},label={Text("Pristupni token")},singleLine=true,visualTransformation=PasswordVisualTransformation(),modifier=Modifier.fillMaxWidth(),shape=RoundedCornerShape(16.dp))
        Button(onClick={perform {
            if(endpoint.isNotBlank()){val uri=Uri.parse(endpoint);require(uri.scheme=="https" && !uri.host.isNullOrBlank() && uri.userInfo==null){"Potrebna je HTTPS adresa."};require(token.length>=24){"Token mora imati najmanje 24 znaka."}}
            prefs.update {it.put("endpoint",endpoint.trim()).put("apiToken",token.trim())}
            DeviceMonitorService.request(activity,DeviceMonitorService.ACTION_FLUSH)
        }}){Text("Sačuvaj odredište")}
        Text("Bez podešenog servera internet sam po sebi ne dostavlja SMS. U paketu je opcionalni gateway. Prijem na serveru vodi se odvojeno od slanja i dostave kontaktu.",color=Muted,style=MaterialTheme.typography.bodySmall)
    }
    if(replaceKey)AlertDialog(onDismissRequest={replaceKey=false},title={Text("Promijeni grupu?")},text={Text("Promjena koda briše lokalni red poruka stare grupe. Ne mijenjajte grupu dok postoji važna poruka koja čeka slanje.")},confirmButton={TextButton(onClick={perform {RelayStore(activity).clear();prefs.update {it.put("networkKey",code.trim())};DeviceMonitorService.request(activity,DeviceMonitorService.ACTION_RELOAD);code=""};replaceKey=false}){Text("Promijeni")}},dismissButton={TextButton(onClick={replaceKey=false}){Text("Odustani")}})
}
@Composable private fun Journal(activity:MainActivity) {
    var tick by remember {mutableIntStateOf(0)}
    LaunchedEffect(Unit){while(true){delay(3000);tick++}}
    val queue=remember {RelayStore(activity)}
    val records=remember(tick){runCatching {queue.records().asReversed()}.getOrDefault(emptyList())}
    Panel("Evidencija aktivnosti") {
        Text("Preuzeto nije isto što i dostavljeno. Status „mreža prihvatila“ potvrđuje SMS slanje; „dostavljeno“ zahtijeva izvještaj operatera.",color=Muted,style=MaterialTheme.typography.bodySmall)
        if(DeviceSettingsPrefs(activity).data().has("activationDraft"))Text("Priprema poruke · traženje lokacije do 20 sekundi",color=Teal)
        if(records.isEmpty())Text("Nema evidentiranih aktivnosti.",color=Muted)
        records.take(20).forEach {r ->
            val packet=r.getJSONObject("packet");val payload=queue.payload(r)
            val own=packet.optString("origin")==RelayCrypto.origin()
            if(queue.isHeld(r))Text("Prethodni alarm zadržan nakon nadogradnje · bez ponovnog slanja",color=Teal,style=MaterialTheme.typography.bodySmall)
            Text("${if(own)"Lokalna" else "Preuzeta"} aktivnost · ${r.optInt("hops")} prenosa",fontWeight=FontWeight.SemiBold)
            Text("ID ${packet.optString("id").take(8)} · ${SimpleDateFormat("dd.MM. HH:mm",Locale.getDefault()).format(Date(packet.optLong("created")))}",color=Muted,style=MaterialTheme.typography.bodySmall)
            if(payload?.optBoolean("demo",false)==true)Text("Probna poruka; bez stvarnog slanja",color=Teal)
            Text(if(payload?.optBoolean("locationUpdate")==true)"Jednokratna dopuna lokacije" else payload?.optString("reason").orEmpty(),color=Muted,style=MaterialTheme.typography.bodySmall)
            payload?.optJSONObject("location")?.let {loc ->
                Text("GPS ${loc.optDouble("lat")}, ${loc.optDouble("lon")} · ±${loc.optDouble("accuracy").toInt()} m",color=Teal,style=MaterialTheme.typography.bodySmall)
            } ?: Text("GPS lokacija još nije dobijena",color=Muted,style=MaterialTheme.typography.bodySmall)
            val statuses=r.optJSONObject("status") ?: JSONObject()
            val keys=statuses.keys()
            while(keys.hasNext()) {
                val key=keys.next();val status=statuses.optJSONObject(key)?.optString("state").orEmpty()
                val label=when(status){"sent"->"SMS mreža prihvatila";"delivered"->"Dostavljeno (izvještaj operatera)";"sending","submitting","submitted"->"Predano slanju · bez ponavljanja";"uncertain"->"Ishod nije potvrđen · automatsko ponavljanje zaustavljeno";"partial"->"Poslan dio poruke · bez automatskog ponavljanja";"failed_final"->"Neuspješno slanje · potrebna provjera";"retryable"->"Nema usluge · čeka vezu za isti alarm";"failed"->"Slanje nije uspjelo · kod ${statuses.optJSONObject(key)?.optInt("errorCode",0)} · ponovni pokušaj";"permission_required"->"Nedostaje SMS dozvola";"demo"->"Probni režim";"gateway_stored"->"Server je preuzeo poruku";"gateway_sent"->"Gateway je prihvatio slanje";else->"Čeka vezu"}
                val contact=payload?.optJSONArray("contacts").objects().firstOrNull {RelayCrypto.hash(it.optString("number"))==key}
                Text((contact?.optString("number")?.let {"$it · "} ?: "")+label,color=Muted,style=MaterialTheme.typography.bodySmall)
            }
            if(statuses.length()==0)Text("Sačuvano / preuzeto; dostava nije potvrđena",color=Muted,style=MaterialTheme.typography.bodySmall)
            HorizontalDivider(color=Paper)
        }
    }
}

@Composable private fun Readiness(activity:MainActivity,prefs:DeviceSettingsPrefs,revision:Int) {
    var tick by remember {mutableIntStateOf(0)}
    LaunchedEffect(Unit){while(true){delay(2000);tick++}}
    fun granted(permission:String)=ContextCompat.checkSelfPermission(activity,permission)==PackageManager.PERMISSION_GRANTED
    val sms=remember(tick,revision){granted(Manifest.permission.SEND_SMS)}
    val precise=remember(tick){granted(Manifest.permission.ACCESS_FINE_LOCATION)}
    val location=remember(tick){runCatching {val lm=activity.getSystemService(android.location.LocationManager::class.java);lm.isProviderEnabled(android.location.LocationManager.GPS_PROVIDER)}.getOrDefault(false)}
    val subscription=remember(tick){android.telephony.SubscriptionManager.getDefaultSmsSubscriptionId()}
    val runtime by AppStatus.message.collectAsStateWithLifecycle()
    val background by AudioStatus.background.collectAsStateWithLifecycle()
    val micReady by AudioStatus.ready.collectAsStateWithLifecycle()
    Panel("Spremnost profila") {
        Text(if(prefs.bool("demo",false))"Probni režim · poruke se ne šalju" else "Stvarno slanje je uključeno",color=Teal,fontWeight=FontWeight.SemiBold)
        Text(if(sms)"✓ SMS dozvola je odobrena" else "Potrebno je odobriti SMS dozvolu",color=if(sms)Muted else MaterialTheme.colorScheme.error)
        Text(if(precise && location)"✓ Precizna lokacija i GPS su uključeni" else "Uključite GPS i odobrite preciznu lokaciju",color=if(precise && location)Muted else MaterialTheme.colorScheme.error)
        Text(if((subscription>=0))"✓ Odabrana je SIM kartica za SMS" else "U postavkama telefona odaberite zadanu SIM karticu za SMS",color=Muted)
        Text(if(background)"✓ Usluga radi nezavisno od otvorenog ekrana aplikacije" else "Pozadinska usluga trenutno nije potvrđena",color=Muted,style=MaterialTheme.typography.bodySmall)
        if(prefs.bool("audioEnabled"))Text(if(micReady)"✓ Mikrofon je pripremljen za SOS" else "Otvorite profil i odobrite mikrofon prije zaključavanja ekrana",color=Muted,style=MaterialTheme.typography.bodySmall)
        val motionReady by AppStatus.motionReady.collectAsStateWithLifecycle()
        val bluetoothReady by AppStatus.bluetoothReady.collectAsStateWithLifecycle()
        val lastSignal by AppStatus.lastSignal.collectAsStateWithLifecycle()
        Text(if(motionReady)"✓ Senzor pokreta je registrovan u pozadinskoj usluzi" else "Praćenje pokreta nije spremno",color=Muted,style=MaterialTheme.typography.bodySmall)
        Text(if(bluetoothReady)"✓ Bluetooth praćenje je pokrenuto" else "Bluetooth praćenje nije potvrđeno",color=Muted,style=MaterialTheme.typography.bodySmall)
        Text(lastSignal,color=Muted,style=MaterialTheme.typography.bodySmall)
        Text(runtime,color=Muted,style=MaterialTheme.typography.bodySmall)
        Text("Obični kontakti za SMS: ${prefs.contacts().count {com.example.core.Rules.ordinaryNumber(it.optString("number"))}}",color=Muted)
        Text("SMS ne treba internet. Potrebni su SIM, usluga operatera i signal. Izvještaj u evidenciji razlikuje pokušaj, prihvaćeno slanje i dostavu.",color=Muted,style=MaterialTheme.typography.bodySmall)
        Button(onClick={activity.requestPermissionsAgain()},modifier=Modifier.fillMaxWidth()){Text("Provjeri i odobri dozvole")}
    }
}

@Composable private fun AudioSettings(activity:MainActivity,prefs:DeviceSettingsPrefs,revision:Int,perform:(()->Unit)->Unit) {
    var consent by remember {mutableStateOf(false)}
    var tick by remember {mutableIntStateOf(0)}
    var error by remember {mutableStateOf("")}
    var export by remember {mutableStateOf("")}
    var remove by remember {mutableStateOf("")}
    var shown by remember {mutableIntStateOf(100)}
    var player by remember {mutableStateOf<android.media.MediaPlayer?>(null)}
    val files=remember {AudioFiles(activity)}
    val scope=rememberCoroutineScope()
    val ready by AudioStatus.ready.collectAsStateWithLifecycle()
    val recording by AudioStatus.recording.collectAsStateWithLifecycle()
    val status by AudioStatus.message.collectAsStateWithLifecycle()
    val enabled=remember(revision){prefs.bool("audioEnabled")}
    LaunchedEffect(Unit){while(true){delay(2000);tick++}}
    val items=remember(tick){files.items()}
    val lifecycle=androidx.lifecycle.compose.LocalLifecycleOwner.current
    DisposableEffect(lifecycle) {
        val observer=androidx.lifecycle.LifecycleEventObserver {_,event ->if(event==androidx.lifecycle.Lifecycle.Event.ON_STOP){runCatching {player?.release()};player=null}}
        lifecycle.lifecycle.addObserver(observer)
        onDispose {lifecycle.lifecycle.removeObserver(observer);runCatching {player?.release()}}
    }
    val save=rememberLauncherForActivityResult(ActivityResultContracts.CreateDocument("audio/mp4")) {uri ->
        activity.externalFlow=false
        val name=export
        if(uri!=null && name.isNotBlank())scope.launch(kotlinx.coroutines.Dispatchers.IO) {
            val result=runCatching {activity.contentResolver.openOutputStream(uri)?.use {output ->files.file(name).inputStream().use {it.copyTo(output)}} ?: throw IllegalStateException("Odredište nije dostupno")}
            kotlinx.coroutines.withContext(kotlinx.coroutines.Dispatchers.Main){error=if(result.isSuccess)"Snimak je izvezen" else "Izvoz nije uspio"}
        }
    }
    Panel("Snimanje uz lokalnu aktivaciju") {
        Toggle("Automatski snimaj zvuk",enabled,{value ->
            if(value)consent=true else perform {prefs.update {it.put("audioEnabled",false)};DeviceMonitorService.stopAudio(activity);DeviceMonitorService.request(activity,DeviceMonitorService.ACTION_RELOAD)}
        },"Počinje na lokalni SOS znak, uključujući registrovani uređaj ili dva potresa. Ne snima okolinu zbog tuđe proslijeđene poruke.")
        Text(if(ready)"Mikrofon je pripremljen" else "Mikrofon nije pripremljen",color=Teal,fontWeight=FontWeight.SemiBold)
        Text(status,color=Muted)
        Button(onClick={activity.requestPermissionsAgain()},enabled=enabled,modifier=Modifier.fillMaxWidth()){Text("Odobri i pripremi mikrofon")}
        if(recording)Button(onClick={DeviceMonitorService.stopAudio(activity)},modifier=Modifier.fillMaxWidth()){Text("Zaustavi snimanje")}
        else OutlinedButton(onClick={DeviceMonitorService.startAudio(activity,"test-${System.currentTimeMillis()}",true)},enabled=ready,modifier=Modifier.fillMaxWidth()){Text("Test snimanja bez slanja SMS-a")}
        Text("Snimanje radi uz sistemsku oznaku mikrofona i obavijest. Nakon restarta ili gašenja usluge otvorite profil da ponovo pripremite mikrofon. SOS poruke nisu uslovljene uspjehom snimanja.",color=Muted,style=MaterialTheme.typography.bodySmall)
        Text("M4A/AAC datoteke do 5 minuta po dijelu, ukupno do 250 MB. Nastavlja dok ga ne zaustavite ili dok ga ne prekinu sistem, poziv ili prostor. Za vrijeme snimanja poziv se nudi kao radnja. Ne snima telefonske pozive. Pravi PIN zaustavlja; PIN za prisilu ostavlja snimanje.",color=Muted,style=MaterialTheme.typography.bodySmall)
    }
    if(error.isNotBlank())Text(error,color=Teal)
    Panel("Privatni snimci") {
        Text("Datoteke su u privatnoj memoriji aplikacije i ne prosljeđuju se drugim telefonima ili kontaktima. Izvoz je vaš izbor. Sačuvani raniji dijelovi ostaju i nakon prekida; posljednji dio može biti nedovršen.",color=Muted,style=MaterialTheme.typography.bodySmall)
        Text("Zauzeto: ${files.usedBytes()/1024/1024} MB / 250 MB",color=Muted)
        if(items.isEmpty())Text("Nema snimaka.",color=Muted)
        items.take(shown).forEach {item ->
            val name=item.getString("file");val state=item.optString("state")
            Text("${SimpleDateFormat("dd.MM. HH:mm:ss",Locale.getDefault()).format(Date(item.optLong("started")))} · dio ${item.optInt("part")}",fontWeight=FontWeight.SemiBold)
            Text(when(state){"saved"->"Sačuvano";"recording"->"Snimanje u toku";"failed"->"Snimanje nije uspjelo";else->"Prekinuto · datoteka može biti nedovršena"},color=Muted,style=MaterialTheme.typography.bodySmall)
            if(state!="recording")Row(horizontalArrangement=Arrangement.spacedBy(6.dp)) {
                TextButton(onClick={runCatching {
                    player?.release();player=android.media.MediaPlayer().apply {setDataSource(files.file(name).absolutePath);prepare();start()}
                }.onFailure {player?.release();player=null;error="Snimak nije moguće otvoriti; može biti nedovršen."}}){Text("Slušaj")}
                TextButton(onClick={export=name;activity.externalFlow=true;runCatching {save.launch(name)}.onFailure {activity.externalFlow=false;error="Izvoz nije pokrenut"}}){Text("Izvezi")}
                TextButton(onClick={remove=name}){Text("Obriši")}
            }
            HorizontalDivider(color=Paper)
        }
        if(items.size>shown)TextButton(onClick={shown+=100}){Text("Prikaži starije snimke")}
        if(player!=null)TextButton(onClick={player?.release();player=null}){Text("Zaustavi reprodukciju")}
    }
    if(consent)AlertDialog(onDismissRequest={consent=false},title={Text("Uključiti snimanje uz SOS?")},text={Text("Na vaš lokalni SOS znak snimat će se okolni zvuk i čuvati na ovom telefonu. Snimanje počinje odmah, prije isteka PIN odbrojavanja. Android prikazuje mikrofon i obavijest sa zaustavljanjem. Ne snima se prije znaka. Tokom snimanja poziv se nudi kao zasebna radnja da ne prekine mikrofon. Prihvatite dozvolu i pripremite mikrofon dok je profil otvoren.")},confirmButton={TextButton(onClick={perform {prefs.update {it.put("audioEnabled",true)};activity.requestPermissionsAgain()};consent=false}){Text("Uključi i odobri")}},dismissButton={TextButton(onClick={consent=false}){Text("Odustani")}})
    if(remove.isNotBlank())AlertDialog(onDismissRequest={remove=""},title={Text("Obrisati ovaj snimak?")},text={Text("Brisanje datoteke se ne može poništiti.")},confirmButton={TextButton(onClick={runCatching {player?.release();player=null;files.delete(remove);tick++}.onFailure {error="Brisanje nije uspjelo"};remove=""}){Text("Obriši")}},dismissButton={TextButton(onClick={remove=""}){Text("Odustani")}})
}
