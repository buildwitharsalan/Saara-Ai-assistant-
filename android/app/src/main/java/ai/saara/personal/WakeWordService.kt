package ai.saara.personal

import android.app.Notification
import android.app.NotificationChannel
import android.app.NotificationManager
import android.app.Service
import android.content.Intent
import android.app.PendingIntent
import android.os.Build
import android.os.Bundle
import android.os.Handler
import android.os.IBinder
import android.os.Looper
import android.os.PowerManager
import android.speech.RecognitionListener
import android.speech.RecognizerIntent
import android.speech.SpeechRecognizer
import java.util.Locale

class WakeWordService : Service(), RecognitionListener {
    private var recognizer: SpeechRecognizer? = null
    private val handler = Handler(Looper.getMainLooper())
    private var restarting = false
    private var retryDelayMs = 1000L
    private var cpuWakeLock: PowerManager.WakeLock? = null
    companion object { @Volatile var running = false; private const val CHANNEL = "saara_wake" }

    override fun onCreate() {
        super.onCreate()
        running = true
        createChannel()
        startForeground(7, notification())
        // Keep the CPU awake while the foreground microphone service is actively listening.
        val powerManager = getSystemService(POWER_SERVICE) as PowerManager
        cpuWakeLock = powerManager.newWakeLock(PowerManager.PARTIAL_WAKE_LOCK, "SAARA:WakeWord").apply {
            setReferenceCounted(false)
            acquire()
        }
        if (!SpeechRecognizer.isRecognitionAvailable(this)) { stopSelf(); return }
        recognizer = if (Build.VERSION.SDK_INT >= 31 && SpeechRecognizer.isOnDeviceRecognitionAvailable(this))
            SpeechRecognizer.createOnDeviceSpeechRecognizer(this) else SpeechRecognizer.createSpeechRecognizer(this)
        recognizer?.setRecognitionListener(this)
        startListening()
    }

    private fun createChannel() {
        if (Build.VERSION.SDK_INT >= 26) {
            val channel = NotificationChannel(CHANNEL, "SAARA wake word", NotificationManager.IMPORTANCE_LOW)
            getSystemService(NotificationManager::class.java).createNotificationChannel(channel)
        }
    }
    private fun notification(): Notification {
        val builder = if (Build.VERSION.SDK_INT >= 26) Notification.Builder(this, CHANNEL) else Notification.Builder(this)
        val openApp = PendingIntent.getActivity(
            this, 71,
            Intent(this, MainActivity::class.java).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK or Intent.FLAG_ACTIVITY_SINGLE_TOP),
            PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE
        )
        return builder.setContentTitle("SAARA is listening")
            .setContentText("Say Hey SAARA, SAARA listen, or Hello SAARA • Tap to open")
            .setSmallIcon(android.R.drawable.ic_btn_speak_now)
            .setContentIntent(openApp)
            .setOngoing(true)
            .build()
    }
    private fun startListening() {
        if (!running) return
        val intent = Intent(RecognizerIntent.ACTION_RECOGNIZE_SPEECH).apply {
            putExtra(RecognizerIntent.EXTRA_LANGUAGE_MODEL, RecognizerIntent.LANGUAGE_MODEL_FREE_FORM)
            putExtra(RecognizerIntent.EXTRA_LANGUAGE_PREFERENCE, "en-IN")
            putExtra(RecognizerIntent.EXTRA_LANGUAGE, "en-IN")
            putExtra(RecognizerIntent.EXTRA_PARTIAL_RESULTS, true)
            putExtra(RecognizerIntent.EXTRA_MAX_RESULTS, 3)
        }
        try { recognizer?.startListening(intent) } catch (_: Exception) { scheduleRestart() }
    }
    private fun scheduleRestart() {
        if (restarting || !running) return
        restarting = true
        val delay = retryDelayMs
        retryDelayMs = (retryDelayMs * 2).coerceAtMost(15000L)
        handler.postDelayed({
            restarting = false
            if (running) startListening()
        }, delay)
    }
    private fun inspect(results: Bundle?) {
        val phrases = results?.getStringArrayList(SpeechRecognizer.RESULTS_RECOGNITION) ?: return
        val heard = phrases.joinToString(" ").lowercase(Locale.ROOT)
        if (listOf("hey saara", "hey sara", "hey shara", "hey shree", "saara listen", "sara listen", "hello saara", "hello sara", "hello shara").any { heard.contains(it) }) {
            running = false
            val launch = Intent(this, MainActivity::class.java).setAction("ai.saara.personal.WAKE_ACTIVATED").addFlags(Intent.FLAG_ACTIVITY_NEW_TASK or Intent.FLAG_ACTIVITY_SINGLE_TOP)
            stopSelf()
            startActivity(launch)
        }
    }
    override fun onReadyForSpeech(params: Bundle?) { retryDelayMs = 1000L }
    override fun onBeginningOfSpeech() {}
    override fun onRmsChanged(rmsdB: Float) {}
    override fun onBufferReceived(buffer: ByteArray?) {}
    override fun onEndOfSpeech() { /* Wait for onResults/onError before restarting. */ }
    override fun onError(error: Int) { scheduleRestart() }
    override fun onResults(results: Bundle?) { inspect(results); scheduleRestart() }
    override fun onPartialResults(partialResults: Bundle?) { inspect(partialResults) }
    override fun onEvent(eventType: Int, params: Bundle?) {}
    override fun onDestroy() {
        running = false
        handler.removeCallbacksAndMessages(null)
        recognizer?.destroy()
        recognizer = null
        cpuWakeLock?.let { lock -> if (lock.isHeld) lock.release() }
        cpuWakeLock = null
        super.onDestroy()
    }
    override fun onBind(intent: Intent?): IBinder? = null
}
