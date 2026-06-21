package com.example

import android.app.NotificationChannel
import android.app.NotificationManager
import android.app.PendingIntent
import android.content.Context
import android.content.Intent
import android.net.Uri
import android.os.Build
import android.telephony.SmsManager
import android.util.Log
import androidx.core.app.NotificationCompat
import kotlinx.coroutines.*
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.asStateFlow

object SosPendingManager {
    private const val TAG = "DeviceMonitorService"

    private val _state = MutableStateFlow(SosState.IDLE)
    val state = _state.asStateFlow()

    private val _secondsLeft = MutableStateFlow(10)
    val secondsLeft = _secondsLeft.asStateFlow()

    private var countdownJob: Job? = null
    private val scope = CoroutineScope(Dispatchers.Default + SupervisorJob())

    private var lastTriggerTime: Long = 0
    private const val COOLDOWN_MS = 60_000L // 60 seconds cooldown

    private var activeContext: Context? = null

    fun setActiveContext(context: Context?) {
        activeContext = context
    }

    private fun showFullScreenIntentNotification(context: Context) {
        try {
            val notificationManager = context.getSystemService(Context.NOTIFICATION_SERVICE) as NotificationManager
            
            // Ensure high importance channel exists
            if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.O) {
                val channel = NotificationChannel(
                    "sos_urgent_channel",
                    "Hitni SOS Alarmi",
                    NotificationManager.IMPORTANCE_HIGH
                ).apply {
                    description = "Kanal za hitno otkazivanje alarme"
                    enableVibration(true)
                }
                notificationManager.createNotificationChannel(channel)
            }

            val fullScreenIntent = Intent(context, PinCountdownActivity::class.java).apply {
                addFlags(Intent.FLAG_ACTIVITY_NEW_TASK or Intent.FLAG_ACTIVITY_CLEAR_TOP or Intent.FLAG_ACTIVITY_SINGLE_TOP)
            }
            val pendingIntentFlags = PendingIntent.FLAG_UPDATE_CURRENT or 
                if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.M) PendingIntent.FLAG_IMMUTABLE else 0
                
            val fullScreenPendingIntent = PendingIntent.getActivity(
                context,
                1201,
                fullScreenIntent,
                pendingIntentFlags
            )

            val notification = NotificationCompat.Builder(context, "sos_urgent_channel")
                .setSmallIcon(android.R.drawable.ic_dialog_alert)
                .setContentTitle("SOS ALARM DETEKTOVAN!")
                .setContentText("AB Shutter 3 je u dometu! Odbrojavanje pokrenuto.")
                .setPriority(NotificationCompat.PRIORITY_MAX)
                .setCategory(NotificationCompat.CATEGORY_ALARM)
                .setFullScreenIntent(fullScreenPendingIntent, true)
                .setAutoCancel(true)
                .build()

            notificationManager.notify(73921, notification)
        } catch (e: Exception) {
            Log.e(TAG, "Error displaying full screen notification: ${e.message}")
        }
    }

    private fun dismissFullScreenNotification(context: Context) {
        try {
            val notificationManager = context.getSystemService(Context.NOTIFICATION_SERVICE) as NotificationManager
            notificationManager.cancel(73921)
        } catch (e: Exception) {
            Log.e(TAG, "Error cancelling fullscreen notification: ${e.message}")
        }
    }

    fun startPendingSosWindow(context: Context, reason: String) {
        val currentTime = System.currentTimeMillis()
        
        // Cooldown / guard
        if (_state.value != SosState.IDLE) {
            Log.d(TAG, "Detections ignored: SOS state is already active (${_state.value})")
            return
        }
        if (currentTime - lastTriggerTime < COOLDOWN_MS) {
            Log.d(TAG, "Detections ignored: inside 60-second cooldown after last SOS trigger")
            return
        }

        // 1. Immediately transition to TARGET_DETECTED
        _state.value = SosState.TARGET_DETECTED
        Log.i(TAG, "TARGET_DETECTED_START_PIN_TIMER")

        _secondsLeft.value = 10

        // Launch PinCountdownActivity immediately
        try {
            val intent = Intent(context, PinCountdownActivity::class.java).apply {
                addFlags(Intent.FLAG_ACTIVITY_NEW_TASK or Intent.FLAG_ACTIVITY_CLEAR_TOP or Intent.FLAG_ACTIVITY_SINGLE_TOP)
            }
            context.startActivity(intent)
        } catch (e: Exception) {
            Log.e(TAG, "Error launching PinCountdownActivity from service context: ${e.message}")
        }

        // Bypasses Android background activity start rules by popping up a critical Full Screen Heads-Up intent
        showFullScreenIntentNotification(context)

        // 2. Start the 10-second countdown timer
        countdownJob?.cancel()
        countdownJob = scope.launch {
            _state.value = SosState.PENDING_PIN_10_SECONDS
            Log.d(TAG, "SOS_COUNTDOWN_STARTED")
            Log.i(TAG, "PIN_TIMER_STARTED_10S")

            _secondsLeft.value = 10
            while (_secondsLeft.value > 0) {
                Log.i(TAG, "PIN_TIMER_TICK secondsLeft=${_secondsLeft.value}")
                delay(1000)
                
                // If user entered valid pin or duress pin, break!
                if (_state.value != SosState.PENDING_PIN_10_SECONDS) {
                    break
                }
                
                _secondsLeft.value -= 1
            }

            // If we reached 0 and state is still pending (no correct pin entered in 10s), trigger emergency!
            if (_state.value == SosState.PENDING_PIN_10_SECONDS) {
                _state.value = SosState.TRIGGERED_BY_TIMEOUT
                Log.d(TAG, "SOS_TRIGGERED_BY_TIMEOUT")
                Log.i(TAG, "PIN_TIMEOUT_TRIGGER_SOS")
                triggerEmergency(context)
            }
        }
    }

    fun submitPin(context: Context, enteredPin: String): Boolean {
        val prefs = DeviceSettingsPrefs(context)
        val real = prefs.realPin
        val duress = prefs.duressPin

        if (enteredPin == real) {
            _state.value = SosState.CANCELLED_BY_REAL_PIN
            Log.d(TAG, "SOS_CANCELLED_BY_PIN")
            Log.i(TAG, "REAL_PIN_ENTERED_CANCEL_SOS")
            countdownJob?.cancel()
            dismissFullScreenNotification(context)
            return true
        } else if (enteredPin == duress) {
            _state.value = SosState.TRIGGERED_BY_DURESS_PIN
            Log.i(TAG, "DURESS_PIN_TRIGGER_SOS")
            countdownJob?.cancel()
            dismissFullScreenNotification(context)
            triggerEmergency(context)
            return true
        }
        return false
    }

    private fun triggerEmergency(context: Context) {
        lastTriggerTime = System.currentTimeMillis()
        val effectiveContext = activeContext ?: context
        
        // 1. Get offline GPS Location
        val locationResult = LocationHelper.getOfflineLocation(effectiveContext)
        val lat = locationResult?.latitude
        val lon = locationResult?.longitude
        Log.d(TAG, "LOCATION_OBTAINED")

        // 2. SMS send without internet
        val prefs = DeviceSettingsPrefs(effectiveContext)
        val targetNumber = prefs.emergencyNumber.ifEmpty { "123123123" }

        Log.i(TAG, "SMS_SEND_ATTEMPT")
        try {
            val smsMessage = if (locationResult != null) {
                "OSOBA SE NALAZI U OPASNOSTI NA LOKACIJI:\nLat: $lat\nLon: $lon\nLink: https://maps.google.com/?q=$lat,$lon"
            } else {
                "OSOBA SE NALAZI U OPASNOSTI! Lokacija trenutno nije dostupna."
            }
            
            val smsManager = if (android.os.Build.VERSION.SDK_INT >= android.os.Build.VERSION_CODES.M) {
                effectiveContext.getSystemService(SmsManager::class.java) ?: SmsManager.getDefault()
            } else {
                @Suppress("DEPRECATION")
                SmsManager.getDefault()
            }
            
            smsManager.sendTextMessage(targetNumber, null, smsMessage, null, null)
            Log.d(TAG, "SMS_SENT")
            Log.i(TAG, "SMS_SENT")
        } catch (e: Exception) {
            Log.e(TAG, "SMS sending failed: ${e.message}")
        }

        // 3. Make cellular phone call via Intent.ACTION_CALL
        Log.d(TAG, "CALL_STARTED")
        Log.i(TAG, "CALL_STARTED")
        try {
            val callIntent = Intent(Intent.ACTION_CALL).apply {
                data = Uri.parse("tel:$targetNumber")
                addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
            }
            effectiveContext.startActivity(callIntent)
        } catch (se: SecurityException) {
            Log.e(TAG, "CALL_PHONE permission is missing, falling back to ACTION_DIAL: ${se.message}")
            try {
                // Secure fallback to open dialer if permissions not granted yet during testing
                val dialIntent = Intent(Intent.ACTION_DIAL).apply {
                    data = Uri.parse("tel:$targetNumber")
                    addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
                }
                effectiveContext.startActivity(dialIntent)
            } catch (dx: Exception) {
                Log.e(TAG, "Fallback dials also failed: ${dx.message}")
            }
        } catch (e: Exception) {
            Log.e(TAG, "ACTION_CALL failed: ${e.message}")
        }
    }

    fun resetToIdle(context: Context? = null) {
        countdownJob?.cancel()
        _state.value = SosState.IDLE
        _secondsLeft.value = 10
        val targetContext = context ?: activeContext
        if (targetContext != null) {
            dismissFullScreenNotification(targetContext)
        }
    }
}
