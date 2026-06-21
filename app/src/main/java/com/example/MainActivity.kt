package com.example

import android.Manifest
import android.content.Context
import android.content.Intent
import android.content.pm.PackageManager
import android.os.Build
import android.os.Bundle
import android.widget.Toast
import androidx.activity.ComponentActivity
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.compose.setContent
import androidx.activity.enableEdgeToEdge
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.animation.*
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.*
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import androidx.core.content.ContextCompat
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.example.ui.theme.MyApplicationTheme

class MainActivity : ComponentActivity() {

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        enableEdgeToEdge()
        setContent {
            MyApplicationTheme {
                Scaffold(
                    modifier = Modifier.fillMaxSize()
                ) { innerPadding ->
                    AppEntryController(
                        modifier = Modifier.padding(innerPadding)
                    )
                }
            }
        }
    }
}

@Composable
fun AppEntryController(modifier: Modifier = Modifier) {
    val context = LocalContext.current
    val prefs = remember { DeviceSettingsPrefs(context) }
    
    var isProfileCreated by remember { mutableStateOf(prefs.isProfileCreated) }
    var isAuthenticated by remember { mutableStateOf(false) }

    val sosState by SosPendingManager.state.collectAsStateWithLifecycle()

    if (sosState != SosState.IDLE) {
        PinCountdownScreen(
            modifier = modifier,
            onFinishActivity = {
                SosPendingManager.resetToIdle(context)
            }
        )
    } else if (!isProfileCreated) {
        ProfileSetupScreen(
            prefs = prefs,
            onSetupComplete = {
                isProfileCreated = true
                isAuthenticated = true
            }
        )
    } else if (!isAuthenticated) {
        LoginGateScreen(
            prefs = prefs,
            onLoginSuccess = {
                isAuthenticated = true
            }
        )
    } else {
        DeviceSettingsDashboard(
            modifier = modifier,
            prefs = prefs,
            onLockSession = {
                isAuthenticated = false
            }
        )
    }
}

@Composable
fun ProfileSetupScreen(
    prefs: DeviceSettingsPrefs,
    onSetupComplete: () -> Unit
) {
    var mainPin by remember { mutableStateOf("") }
    var duressPin by remember { mutableStateOf("") }
    var deviceName by remember { mutableStateOf("AB Shutter 3") }
    var emergencyContact by remember { mutableStateOf("") }
    var errorMessage by remember { mutableStateOf("") }

    Column(
        modifier = Modifier
            .fillMaxSize()
            .background(MaterialTheme.colorScheme.background)
            .verticalScroll(rememberScrollState())
            .padding(24.dp),
        horizontalAlignment = Alignment.CenterHorizontally,
        verticalArrangement = Arrangement.spacedBy(16.dp)
    ) {
        Spacer(modifier = Modifier.height(24.dp))
        Box(
            modifier = Modifier
                .size(64.dp)
                .clip(CircleShape)
                .background(MaterialTheme.colorScheme.primaryContainer),
            contentAlignment = Alignment.Center
        ) {
            Icon(
                imageVector = Icons.Default.Settings,
                contentDescription = null,
                tint = MaterialTheme.colorScheme.onPrimaryContainer,
                modifier = Modifier.size(36.dp)
            )
        }

        Text(
            text = "Kreiranje profila",
            style = MaterialTheme.typography.headlineMedium,
            fontWeight = FontWeight.Bold,
            color = MaterialTheme.colorScheme.onBackground
        )

        Text(
            text = "Konfigurišite osnovne postavke uređaja za početak rada sistema.",
            style = MaterialTheme.typography.bodyMedium,
            textAlign = TextAlign.Center,
            color = MaterialTheme.colorScheme.onBackground.copy(alpha = 0.7f)
        )

        Spacer(modifier = Modifier.height(12.dp))

        OutlinedTextField(
            value = mainPin,
            onValueChange = { if (it.length <= 4 && it.all { c -> c.isDigit() }) mainPin = it },
            label = { Text("Glavni PIN (autentifikacija)") },
            placeholder = { Text("Pr. 1234") },
            keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Number),
            modifier = Modifier.fillMaxWidth(),
            shape = RoundedCornerShape(12.dp),
            leadingIcon = { Icon(Icons.Default.Lock, contentDescription = null) },
            singleLine = true
        )

        OutlinedTextField(
            value = duressPin,
            onValueChange = { if (it.length <= 4 && it.all { c -> c.isDigit() }) duressPin = it },
            label = { Text("Sporedni PIN (pomoćni)") },
            placeholder = { Text("Pr. 4321") },
            keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Number),
            modifier = Modifier.fillMaxWidth(),
            shape = RoundedCornerShape(12.dp),
            leadingIcon = { Icon(Icons.Default.Lock, contentDescription = null) },
            singleLine = true
        )

        OutlinedTextField(
            value = deviceName,
            onValueChange = { deviceName = it },
            label = { Text("Naziv Bluetooth uređaja za detekciju") },
            placeholder = { Text("Naziv uređaja za skeniranje") },
            modifier = Modifier.fillMaxWidth(),
            shape = RoundedCornerShape(12.dp),
            leadingIcon = { Icon(Icons.Default.Settings, contentDescription = null) },
            singleLine = true
        )

        OutlinedTextField(
            value = emergencyContact,
            onValueChange = { if (it.all { c -> c.isDigit() || c == '+' }) emergencyContact = it },
            label = { Text("Kontakt broj za provjeru") },
            placeholder = { Text("Default: 123123123") },
            keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Phone),
            modifier = Modifier.fillMaxWidth(),
            shape = RoundedCornerShape(12.dp),
            leadingIcon = { Icon(Icons.Default.Phone, contentDescription = null) },
            singleLine = true
        )

        if (errorMessage.isNotEmpty()) {
            Text(
                text = errorMessage,
                color = MaterialTheme.colorScheme.error,
                style = MaterialTheme.typography.bodyMedium,
                fontWeight = FontWeight.SemiBold
            )
        }

        Spacer(modifier = Modifier.height(16.dp))

        Button(
            onClick = {
                if (mainPin.length != 4 || duressPin.length != 4) {
                    errorMessage = "Oba PIN-a moraju imati tačno 4 cifre!"
                } else if (mainPin == duressPin) {
                    errorMessage = "Glavni i sporedni PIN moraju biti različiti!"
                } else if (deviceName.isBlank()) {
                    errorMessage = "Unesite naziv Bluetooth uređaja!"
                } else {
                    prefs.realPin = mainPin
                    prefs.duressPin = duressPin
                    prefs.targetDeviceName = deviceName
                    prefs.emergencyNumber = emergencyContact.ifEmpty { "123123123" }
                    prefs.isProfileCreated = true
                    prefs.isMonitoringActive = true
                    onSetupComplete()
                }
            },
            modifier = Modifier
                .fillMaxWidth()
                .height(52.dp),
            shape = RoundedCornerShape(12.dp)
        ) {
            Text("Završi podešavanje", style = MaterialTheme.typography.bodyLarge, fontWeight = FontWeight.Bold)
        }
    }
}

@Composable
fun LoginGateScreen(
    prefs: DeviceSettingsPrefs,
    onLoginSuccess: () -> Unit
) {
    val context = LocalContext.current
    var enteredPin by remember { mutableStateOf("") }
    var errorMessage by remember { mutableStateOf("") }

    Column(
        modifier = Modifier
            .fillMaxSize()
            .background(MaterialTheme.colorScheme.background)
            .padding(24.dp),
        horizontalAlignment = Alignment.CenterHorizontally,
        verticalArrangement = Arrangement.SpaceBetween
    ) {
        Column(
            horizontalAlignment = Alignment.CenterHorizontally,
            modifier = Modifier.padding(top = 48.dp)
        ) {
            Box(
                modifier = Modifier
                    .size(64.dp)
                    .clip(CircleShape)
                    .background(MaterialTheme.colorScheme.primaryContainer),
                contentAlignment = Alignment.Center
            ) {
                Icon(
                    imageVector = Icons.Default.Lock,
                    contentDescription = null,
                    tint = MaterialTheme.colorScheme.onPrimaryContainer,
                    modifier = Modifier.size(32.dp)
                )
            }

            Spacer(modifier = Modifier.height(16.dp))

            Text(
                text = "Pristup postavkama",
                style = MaterialTheme.typography.headlineMedium,
                fontWeight = FontWeight.Bold,
                color = MaterialTheme.colorScheme.onBackground
            )

            Spacer(modifier = Modifier.height(8.dp))

            Text(
                text = "Unesite PIN za nastavak",
                style = MaterialTheme.typography.bodyLarge,
                color = MaterialTheme.colorScheme.onBackground.copy(alpha = 0.7f)
            )
        }

        // Dot indicators
        Column(
            horizontalAlignment = Alignment.CenterHorizontally,
            modifier = Modifier.fillMaxWidth()
        ) {
            Row(
                horizontalArrangement = Arrangement.spacedBy(16.dp),
                verticalAlignment = Alignment.CenterVertically
            ) {
                for (i in 0 until 4) {
                    val filled = i < enteredPin.length
                    Box(
                        modifier = Modifier
                            .size(20.dp)
                            .clip(CircleShape)
                            .background(
                                if (filled) MaterialTheme.colorScheme.primary
                                else MaterialTheme.colorScheme.onSurface.copy(alpha = 0.2f)
                            )
                    )
                }
            }

            if (errorMessage.isNotEmpty()) {
                Spacer(modifier = Modifier.height(16.dp))
                Text(
                    text = errorMessage,
                    color = MaterialTheme.colorScheme.error,
                    style = MaterialTheme.typography.bodyMedium,
                    fontWeight = FontWeight.SemiBold
                )
            }
        }

        // Keyboard keypad
        Column(
            modifier = Modifier
                .fillMaxWidth()
                .padding(bottom = 24.dp),
            verticalArrangement = Arrangement.spacedBy(12.dp)
        ) {
            val keys = listOf(
                listOf("1", "2", "3"),
                listOf("4", "5", "6"),
                listOf("7", "8", "9"),
                listOf("", "0", "CLEAR")
            )

            keys.forEach { row ->
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.spacedBy(12.dp)
                ) {
                    row.forEach { key ->
                        if (key.isEmpty()) {
                            Spacer(modifier = Modifier.weight(1f))
                        } else {
                            Surface(
                                onClick = {
                                    errorMessage = ""
                                    if (key == "CLEAR") {
                                        if (enteredPin.isNotEmpty()) {
                                            enteredPin = enteredPin.dropLast(1)
                                        }
                                    } else {
                                        if (enteredPin.length < 4) {
                                            enteredPin += key
                                        }

                                        if (enteredPin.length == 4) {
                                            if (enteredPin == prefs.realPin) {
                                                onLoginSuccess()
                                            } else if (enteredPin == prefs.duressPin) {
                                                // Trigger SOS secretly on login duress!
                                                SosPendingManager.startPendingSosWindow(context, "Duress login lock screen trigger")
                                                enteredPin = ""
                                                errorMessage = "Profil učitan uspješno"
                                            } else {
                                                enteredPin = ""
                                                errorMessage = "Pogrešan PIN"
                                            }
                                        }
                                    }
                                },
                                shape = CircleShape,
                                color = if (key == "CLEAR") MaterialTheme.colorScheme.surfaceVariant else MaterialTheme.colorScheme.surface,
                                shadowElevation = 1.dp,
                                modifier = Modifier
                                    .weight(1f)
                                    .aspectRatio(2.2f)
                            ) {
                                Box(
                                    contentAlignment = Alignment.Center,
                                    modifier = Modifier.fillMaxSize()
                                ) {
                                    if (key == "CLEAR") {
                                        Icon(
                                            imageVector = Icons.Default.ArrowBack,
                                            contentDescription = "Backspace",
                                            tint = MaterialTheme.colorScheme.onSurfaceVariant
                                        )
                                    } else {
                                        Text(
                                            text = key,
                                            style = MaterialTheme.typography.titleLarge,
                                            fontWeight = FontWeight.SemiBold,
                                            color = MaterialTheme.colorScheme.onSurface
                                        )
                                    }
                                }
                            }
                        }
                    }
                }
            }
        }
    }
}

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun DeviceSettingsDashboard(
    modifier: Modifier = Modifier,
    prefs: DeviceSettingsPrefs,
    onLockSession: () -> Unit
) {
    val context = LocalContext.current
    val scrollState = rememberScrollState()

    // Load saved settings values
    var realPin by remember { mutableStateOf(prefs.realPin) }
    var duressPin by remember { mutableStateOf(prefs.duressPin) }
    var targetDeviceName by remember { mutableStateOf(prefs.targetDeviceName) }
    var emergencyNumber by remember { mutableStateOf(prefs.emergencyNumber) }
    var isMonitoringActive by remember { mutableStateOf(prefs.isMonitoringActive) }

    // Required permissions checking
    val permissions = remember {
        buildList {
            add(Manifest.permission.SEND_SMS)
            add(Manifest.permission.CALL_PHONE)
            add(Manifest.permission.ACCESS_FINE_LOCATION)
            add(Manifest.permission.ACCESS_COARSE_LOCATION)
            if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU) {
                add(Manifest.permission.POST_NOTIFICATIONS)
            }
            if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.S) {
                add(Manifest.permission.BLUETOOTH_SCAN)
                add(Manifest.permission.BLUETOOTH_CONNECT)
            }
        }
    }

    var permissionsGranted by remember {
        mutableStateOf(permissions.all {
            ContextCompat.checkSelfPermission(context, it) == PackageManager.PERMISSION_GRANTED
        })
    }

    val launcher = rememberLauncherForActivityResult(
        contract = ActivityResultContracts.RequestMultiplePermissions()
    ) { results ->
        permissionsGranted = results.values.all { it }
        if (permissionsGranted) {
            Toast.makeText(context, "Dozvole odobrene", Toast.LENGTH_SHORT).show()
        } else {
            Toast.makeText(context, "Neke dozvole nisu odobrene!", Toast.LENGTH_LONG).show()
        }
    }

    // Automatically trigger permissions on start if missing
    LaunchedEffect(Unit) {
        if (!permissionsGranted) {
            launcher.launch(permissions.toTypedArray())
        }
        
        // Ensure service aligns with active preferences state
        if (isMonitoringActive) {
            val serviceIntent = Intent(context, DeviceMonitorService::class.java).apply {
                action = DeviceMonitorService.ACTION_START_MONITORING
            }
            if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.O) {
                context.startForegroundService(serviceIntent)
            } else {
                context.startService(serviceIntent)
            }
        }
    }

    Column(
        modifier = modifier
            .fillMaxSize()
            .background(MaterialTheme.colorScheme.background)
            .verticalScroll(scrollState)
            .padding(16.dp),
        horizontalAlignment = Alignment.CenterHorizontally,
        verticalArrangement = Arrangement.spacedBy(16.dp)
    ) {
        // Aesthetic Top Header Card
        Card(
            modifier = Modifier.fillMaxWidth(),
            elevation = CardDefaults.cardElevation(defaultElevation = 2.dp),
            colors = CardDefaults.cardColors(
                containerColor = MaterialTheme.colorScheme.surfaceVariant.copy(alpha = 0.5f)
            ),
            shape = RoundedCornerShape(24.dp)
        ) {
            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(20.dp),
                horizontalArrangement = Arrangement.SpaceBetween,
                verticalAlignment = Alignment.CenterVertically
            ) {
                Row(
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(12.dp),
                    modifier = Modifier.weight(1f)
                ) {
                    Box(
                        modifier = Modifier
                            .size(48.dp)
                            .clip(CircleShape)
                            .background(MaterialTheme.colorScheme.primaryContainer),
                        contentAlignment = Alignment.Center
                    ) {
                        Icon(
                            imageVector = Icons.Default.Settings,
                            contentDescription = null,
                            tint = MaterialTheme.colorScheme.onPrimaryContainer
                        )
                    }
                    Column {
                        Text(
                            text = stringResource(R.string.text_pregled_uredjaja), // "Pregled uređaja"
                            style = MaterialTheme.typography.titleLarge,
                            fontWeight = FontWeight.Bold,
                            color = MaterialTheme.colorScheme.onSurface
                        )
                        Text(
                            text = stringResource(R.string.text_profil_aktivan), // "Profil uređaja je aktivan"
                            style = MaterialTheme.typography.bodySmall,
                            color = MaterialTheme.colorScheme.onSurface.copy(alpha = 0.6f)
                        )
                    }
                }
                
                IconButton(onClick = onLockSession) {
                    Icon(
                        imageVector = Icons.Default.Lock,
                        contentDescription = "Logout",
                        tint = MaterialTheme.colorScheme.primary
                    )
                }
            }
        }

        // Active state and control switcher controller
        ElevatedCard(
            modifier = Modifier.fillMaxWidth(),
            shape = RoundedCornerShape(20.dp),
            colors = CardDefaults.elevatedCardColors(
                containerColor = MaterialTheme.colorScheme.surface
            )
        ) {
            Column(
                modifier = Modifier.padding(16.dp),
                verticalArrangement = Arrangement.spacedBy(12.dp)
            ) {
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.SpaceBetween,
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    Column(modifier = Modifier.weight(1f)) {
                        Text(
                            text = "Aktivna dijagnostika",
                            style = MaterialTheme.typography.bodyLarge,
                            fontWeight = FontWeight.SemiBold
                        )
                        Text(
                            text = if (isMonitoringActive) "Nadgledanje je aktivno i osigurano" else "Dijagnostički proces je zaustavljen",
                            style = MaterialTheme.typography.bodySmall,
                            color = MaterialTheme.colorScheme.onSurfaceVariant
                        )
                    }
                    Switch(
                        checked = isMonitoringActive,
                        onCheckedChange = { active ->
                            isMonitoringActive = active
                            prefs.isMonitoringActive = active
                            
                            val serviceIntent = Intent(context, DeviceMonitorService::class.java).apply {
                                action = if (active) {
                                    DeviceMonitorService.ACTION_START_MONITORING
                                } else {
                                    DeviceMonitorService.ACTION_STOP_MONITORING
                                }
                            }
                            if (active) {
                                if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.O) {
                                    context.startForegroundService(serviceIntent)
                                } else {
                                    context.startService(serviceIntent)
                                }
                                Toast.makeText(context, "Aktivno nadgledanje započeto", Toast.LENGTH_SHORT).show()
                            } else {
                                context.stopService(serviceIntent)
                                Toast.makeText(context, "Nadgledanje zaustavljeno", Toast.LENGTH_SHORT).show()
                            }
                        }
                    )
                }

                HorizontalDivider(color = MaterialTheme.colorScheme.outlineVariant)

                // Simulated Bluetooth Discovery Trigger
                Button(
                    onClick = {
                        val simulateIntent = Intent(context, DeviceMonitorService::class.java).apply {
                            action = DeviceMonitorService.ACTION_SIMULATE_DETECTION
                        }
                        context.startService(simulateIntent)
                    },
                    modifier = Modifier.fillMaxWidth(),
                    colors = ButtonDefaults.buttonColors(
                        containerColor = MaterialTheme.colorScheme.secondaryContainer,
                        contentColor = MaterialTheme.colorScheme.onSecondaryContainer
                    ),
                    shape = RoundedCornerShape(12.dp)
                ) {
                    Icon(
                        imageVector = Icons.Default.Refresh,
                        contentDescription = "Bluetooth simulator link",
                        modifier = Modifier.size(18.dp)
                    )
                    Spacer(modifier = Modifier.width(8.dp))
                    Text(
                        text = "Simuliraj detekciju profila",
                        fontWeight = FontWeight.Medium
                    )
                }
            }
        }

        // Settings / Custom profiles configurations card
        ElevatedCard(
            modifier = Modifier.fillMaxWidth(),
            shape = RoundedCornerShape(20.dp),
            colors = CardDefaults.elevatedCardColors(
                containerColor = MaterialTheme.colorScheme.surface
            )
        ) {
            Column(
                modifier = Modifier.padding(16.dp),
                verticalArrangement = Arrangement.spacedBy(16.dp)
            ) {
                Text(
                    text = "Konfiguracija profila",
                    style = MaterialTheme.typography.titleMedium,
                    fontWeight = FontWeight.Bold,
                    color = MaterialTheme.colorScheme.primary
                )

                // Input field for real PIN
                OutlinedTextField(
                    value = realPin,
                    onValueChange = { valFiltered ->
                        if (valFiltered.length <= 4 && valFiltered.all { it.isDigit() }) {
                            realPin = valFiltered
                            prefs.realPin = valFiltered
                        }
                    },
                    label = { Text("Glavni PIN (autentifikacija)") },
                    placeholder = { Text("Pr. 1234") },
                    keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Number),
                    modifier = Modifier.fillMaxWidth(),
                    shape = RoundedCornerShape(12.dp),
                    leadingIcon = {
                        Icon(imageVector = Icons.Default.Lock, contentDescription = null)
                    },
                    singleLine = true
                )

                // Input field for duress PIN
                OutlinedTextField(
                    value = duressPin,
                    onValueChange = { valFiltered ->
                        if (valFiltered.length <= 4 && valFiltered.all { it.isDigit() }) {
                            duressPin = valFiltered
                            prefs.duressPin = valFiltered
                        }
                    },
                    label = { Text("Sporedni PIN (pomoćni)") },
                    placeholder = { Text("Pr. 4321") },
                    keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Number),
                    modifier = Modifier.fillMaxWidth(),
                    shape = RoundedCornerShape(12.dp),
                    leadingIcon = {
                        Icon(imageVector = Icons.Default.Lock, contentDescription = null)
                    },
                    singleLine = true
                )

                // Input field for custom Bluetooth device target name query
                OutlinedTextField(
                    value = targetDeviceName,
                    onValueChange = { valFiltered ->
                        targetDeviceName = valFiltered
                        prefs.targetDeviceName = valFiltered
                    },
                    label = { Text("Naziv Bluetooth uređaja za detekciju") },
                    placeholder = { Text("Pr. AB Shutter 3") },
                    modifier = Modifier.fillMaxWidth(),
                    shape = RoundedCornerShape(12.dp),
                    leadingIcon = {
                        Icon(imageVector = Icons.Default.Settings, contentDescription = null)
                    },
                    singleLine = true
                )

                // Input field for designated emergency contact number
                OutlinedTextField(
                    value = emergencyNumber,
                    onValueChange = { valFiltered ->
                        if (valFiltered.all { it.isDigit() || it == '+' }) {
                            emergencyNumber = valFiltered
                            prefs.emergencyNumber = valFiltered
                        }
                    },
                    label = { Text("Kontakt broj za provjeru") },
                    placeholder = { Text("Default: 123123123") },
                    keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Phone),
                    modifier = Modifier.fillMaxWidth(),
                    shape = RoundedCornerShape(12.dp),
                    leadingIcon = {
                        Icon(imageVector = Icons.Default.Phone, contentDescription = null)
                    },
                    singleLine = true
                )
            }
        }

        // Diagnostic information telemetry parameters
        ElevatedCard(
            modifier = Modifier.fillMaxWidth(),
            shape = RoundedCornerShape(20.dp),
            colors = CardDefaults.elevatedCardColors(
                containerColor = MaterialTheme.colorScheme.surface
            )
        ) {
            Column(
                modifier = Modifier.padding(16.dp),
                verticalArrangement = Arrangement.spacedBy(10.dp)
            ) {
                Text(
                    text = "Status sistema",
                    style = MaterialTheme.typography.titleSmall,
                    fontWeight = FontWeight.Bold,
                    color = MaterialTheme.colorScheme.onSurfaceVariant
                )

                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.SpaceBetween
                ) {
                    Text(text = "Dozvole u redu:", style = MaterialTheme.typography.bodyMedium)
                    Text(
                        text = if (permissionsGranted) "Aktivne" else "Potrebna akcija",
                        color = if (permissionsGranted) MaterialTheme.colorScheme.primary else MaterialTheme.colorScheme.error,
                        fontWeight = FontWeight.Bold,
                        style = MaterialTheme.typography.bodyMedium
                    )
                }

                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.SpaceBetween
                ) {
                    Text(text = "Nivo baterije:", style = MaterialTheme.typography.bodyMedium)
                    Text(
                        text = "97% (Optimalno)",
                        fontWeight = FontWeight.Medium,
                        style = MaterialTheme.typography.bodyMedium
                    )
                }
            }
        }
    }
}

