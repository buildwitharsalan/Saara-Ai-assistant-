package ai.saara.personal

import android.Manifest
import android.app.Activity
import android.content.Intent
import android.content.pm.PackageManager
import android.net.Uri
import android.os.Build
import android.os.Bundle
import android.webkit.WebChromeClient
import android.webkit.WebView
import android.webkit.WebViewClient
import android.widget.Button
import android.widget.EditText
import android.text.InputType
import android.app.AlertDialog
import android.widget.Toast
import android.security.keystore.KeyGenParameterSpec
import android.security.keystore.KeyProperties
import java.security.KeyStore
import javax.crypto.KeyGenerator
import javax.crypto.Mac
import java.util.Base64
import android.widget.LinearLayout
import android.widget.TextView
import android.graphics.Color
import android.view.Gravity
import android.view.ViewGroup
import android.webkit.PermissionRequest
import android.webkit.JavascriptInterface
import android.speech.SpeechRecognizer
import android.speech.RecognitionListener
import android.speech.RecognizerIntent
import android.speech.tts.TextToSpeech
import android.speech.tts.UtteranceProgressListener
import java.util.Locale
import org.json.JSONObject

class MainActivity : Activity() {
    private val webUrl = "https://buildwitharsalan.github.io/Saara-Ai-assistant-/?build=20261210b"
    private lateinit var status: TextView
    private lateinit var web: WebView
    private val requestMic = 41
    @Volatile private var pendingWakeActivation = false
    private lateinit var nativeSpeechBridge: NativeSpeechBridge

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        pendingWakeActivation = intent?.action == "ai.saara.personal.WAKE_ACTIVATED"
        if (intent?.action == "ai.saara.personal.WAKE_ACTIVATED" &&
            !getSystemService(android.app.KeyguardManager::class.java).isKeyguardLocked) {
            showApp()
        } else {
            showPinGate()
        }
    }

    private fun showPinGate() {
        val prefs = getSharedPreferences("saara_device_security", MODE_PRIVATE)
        val pinExists = prefs.contains("pin_hmac")
        val input = EditText(this).apply {
            inputType = InputType.TYPE_CLASS_NUMBER or InputType.TYPE_NUMBER_VARIATION_PASSWORD
            hint = if (pinExists) "Enter your 6-digit PIN" else "Create a 6-digit PIN"
            filters = arrayOf(android.text.InputFilter.LengthFilter(6))
        }
        val confirm = if (pinExists) null else EditText(this).apply {
            inputType = InputType.TYPE_CLASS_NUMBER or InputType.TYPE_NUMBER_VARIATION_PASSWORD
            hint = "Confirm your 6-digit PIN"
            filters = arrayOf(android.text.InputFilter.LengthFilter(6))
        }
        val layout = LinearLayout(this).apply {
            orientation = LinearLayout.VERTICAL
            setPadding(48, 12, 48, 4)
            addView(input)
            if (confirm != null) addView(confirm)
        }
        val dialog = AlertDialog.Builder(this)
            .setTitle(if (pinExists) "Unlock SAARA" else "Secure SAARA")
            .setMessage(if (pinExists) "Enter your personal PIN to open your assistant." else "Set a 6-digit PIN. It stays on this Android device.")
            .setView(layout)
            .setCancelable(false)
            .setPositiveButton(if (pinExists) "Unlock" else "Set PIN", null)
            .create()
        dialog.setOnShowListener {
            dialog.getButton(AlertDialog.BUTTON_POSITIVE).setOnClickListener {
                val pin = input.text.toString()
                val confirmation = confirm?.text?.toString()
                val error = when {
                    !pin.matches(Regex("\\d{6}")) -> "PIN must contain exactly 6 digits."
                    confirm != null && pin != confirmation -> "PINs do not match. Try again."
                    else -> null
                }
                if (error != null) { Toast.makeText(this, error, Toast.LENGTH_SHORT).show(); return@setOnClickListener }
                try {
                    if (!pinExists) prefs.edit().putString("pin_hmac", pinDigest(pin)).apply()
                    else if ((prefs.getString("pin_hmac", "") ?: "") != pinDigest(pin)) {
                        Toast.makeText(this, "Incorrect PIN. Try again.", Toast.LENGTH_SHORT).show()
                        input.text.clear()
                        return@setOnClickListener
                    }
                    dialog.dismiss()
                    showApp()
                    startWakeAfterPermission()
                } catch (e: Exception) {
                    Toast.makeText(this, "Secure PIN storage failed: " + (e.message ?: "unknown error"), Toast.LENGTH_LONG).show()
                }
            }
        }
        dialog.show()
    }

    private fun pinDigest(pin: String): String {
        val alias = "SAARA_DEVICE_PIN_HMAC"
        val keyStore = KeyStore.getInstance("AndroidKeyStore").apply { load(null) }
        val key = if (keyStore.containsAlias(alias)) keyStore.getKey(alias, null) as java.security.Key else {
            val generator = KeyGenerator.getInstance(KeyProperties.KEY_ALGORITHM_HMAC_SHA256, "AndroidKeyStore")
            generator.init(KeyGenParameterSpec.Builder(alias, KeyProperties.PURPOSE_SIGN or KeyProperties.PURPOSE_VERIFY).setDigests(KeyProperties.DIGEST_SHA256).build())
            generator.generateKey()
        }
        val mac = Mac.getInstance("HmacSHA256")
        mac.init(key)
        return Base64.getEncoder().encodeToString(mac.doFinal(pin.toByteArray(Charsets.UTF_8)))
    }

    private fun showApp() {
        val root = LinearLayout(this).apply {
            orientation = LinearLayout.VERTICAL
            setBackgroundColor(Color.rgb(12, 16, 24))
        }
        val bar = LinearLayout(this).apply {
            orientation = LinearLayout.HORIZONTAL
            gravity = Gravity.CENTER_VERTICAL
            setPadding(16, 8, 16, 8)
            setBackgroundColor(Color.rgb(18, 25, 37))
        }
        status = TextView(this).apply {
            text = "SAARA • Wake listening off"
            setTextColor(Color.WHITE)
            textSize = 14f
        }
        val listen = Button(this).apply {
            text = "Enable wake word"
            setOnClickListener { toggleWake() }
        }
        bar.addView(status, LinearLayout.LayoutParams(0, 52, 1f))
        bar.addView(listen)
        web = WebView(this).apply {
            settings.javaScriptEnabled = true
            settings.domStorageEnabled = true
            settings.mediaPlaybackRequiresUserGesture = false
            settings.cacheMode = android.webkit.WebSettings.LOAD_NO_CACHE
            clearCache(true)
            webViewClient = object : WebViewClient() {
                override fun onPageFinished(view: WebView?, url: String?) {
                    super.onPageFinished(view, url)
                    if (pendingWakeActivation) {
                        pendingWakeActivation = false
                        view?.evaluateJavascript("window.saaraNativeWakeActivated && window.saaraNativeWakeActivated();", null)
                    }
                }
            }
            webChromeClient = object : WebChromeClient() {
                override fun onPermissionRequest(request: PermissionRequest) {
                    runOnUiThread {
                        val allowed = request.resources.filter { it == PermissionRequest.RESOURCE_AUDIO_CAPTURE }
                        if (allowed.isNotEmpty() && checkSelfPermission(Manifest.permission.RECORD_AUDIO) == PackageManager.PERMISSION_GRANTED) request.grant(allowed.toTypedArray())
                        else request.deny()
                    }
                }
            }
            addJavascriptInterface(SaaraTtsBridge(this@MainActivity, this), "SAARA_NATIVE_TTS")
            addJavascriptInterface(NativeWakeBridge(this@MainActivity), "SAARA_NATIVE_WAKE")
            nativeSpeechBridge = NativeSpeechBridge(this@MainActivity, this)
            addJavascriptInterface(nativeSpeechBridge, "SAARA_NATIVE_SPEECH")
            loadUrl(webUrl)
        }
        root.addView(bar)
        root.addView(web, LinearLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, 0, 1f))
        setContentView(root)
    }

    private fun startWakeAfterPermission() {
        if (checkSelfPermission(Manifest.permission.RECORD_AUDIO) != PackageManager.PERMISSION_GRANTED) {
            requestPermissions(arrayOf(Manifest.permission.RECORD_AUDIO), requestMic)
            return
        }
        if (Build.VERSION.SDK_INT >= 33 && checkSelfPermission(Manifest.permission.POST_NOTIFICATIONS) != PackageManager.PERMISSION_GRANTED) {
            requestPermissions(arrayOf(Manifest.permission.POST_NOTIFICATIONS), 42)
            return
        }
        startWakeService()
    }

    fun enableWakeFromJs() { startWakeAfterPermission() }

    fun disableWakeFromJs() { stopWakeService() }

    private fun updateWakeStateInWeb(enabled: Boolean) {
        if (::web.isInitialized) web.evaluateJavascript("window.saaraNativeWakeState && window.saaraNativeWakeState($enabled);", null)
    }

    private fun stopWakeService() {
        stopService(Intent(this, WakeWordService::class.java))
        if (::status.isInitialized) status.text = "SAARA • Wake listening off"
        updateWakeStateInWeb(false)
    }

    private fun startWakeService() {
        if (WakeWordService.running) { updateWakeStateInWeb(true); return }
        val serviceIntent = Intent(this, WakeWordService::class.java)
        try {
            if (Build.VERSION.SDK_INT >= 26) startForegroundService(serviceIntent) else startService(serviceIntent)
            if (::status.isInitialized) status.text = "SAARA • Listening for Hey SAARA"
            updateWakeStateInWeb(true)
        } catch (e: Exception) {
            if (::status.isInitialized) status.text = "SAARA • Wake service could not start"
            Toast.makeText(this, "Wake word could not start: " + (e.message ?: "permission required"), Toast.LENGTH_LONG).show()
        }
    }

    private fun toggleWake() {
        val serviceIntent = Intent(this, WakeWordService::class.java)
        if (WakeWordService.running) {
            stopWakeService()
        } else {
            startWakeAfterPermission()
        }
    }

    override fun onRequestPermissionsResult(requestCode: Int, permissions: Array<out String>, grantResults: IntArray) {
        super.onRequestPermissionsResult(requestCode, permissions, grantResults)
        if (requestCode == requestMic) {
            val granted = grantResults.isNotEmpty() && grantResults[0] == PackageManager.PERMISSION_GRANTED
            if (::nativeSpeechBridge.isInitialized) nativeSpeechBridge.onPermissionResult(granted)
            if (granted) startWakeAfterPermission()
            else Toast.makeText(this, "SAARA wake word needs microphone permission.", Toast.LENGTH_LONG).show()
        } else if (requestCode == 42) {
            // A denied notification permission does not prevent Android from running the
            // foreground service, but Android may show its notification only in Task Manager.
            startWakeService()
        }
    }

    override fun onNewIntent(intent: Intent?) {
        super.onNewIntent(intent)
        setIntent(intent)
        if (intent?.action == "ai.saara.personal.WAKE_ACTIVATED") {
            pendingWakeActivation = true
            if (::web.isInitialized) {
                web.evaluateJavascript("window.saaraNativeWakeActivated && window.saaraNativeWakeActivated();", null)
                pendingWakeActivation = false
            }
        }
        intent?.data?.let { web.loadUrl(webUrl) }
    }

    @Deprecated("Deprecated in Android API")
    override fun onBackPressed() {
        if (::web.isInitialized && web.canGoBack()) web.goBack() else super.onBackPressed()
    }
}


private class NativeWakeBridge(private val activity: MainActivity) {
    @JavascriptInterface fun enable() { activity.runOnUiThread { activity.enableWakeFromJs() } }
    @JavascriptInterface fun disable() { activity.runOnUiThread { activity.disableWakeFromJs() } }
    @JavascriptInterface fun isEnabled(): Boolean = WakeWordService.running
}

private class SaaraTtsBridge(private val activity: Activity, private val webView: WebView) {
    private var tts: TextToSpeech? = null
    @Volatile private var ready = false
    @Volatile private var initFailed = false
    @Volatile private var pending: Triple<String, String, String>? = null

    init {
        tts = TextToSpeech(activity) { result ->
            if (result == TextToSpeech.SUCCESS) {
                ready = true
                tts?.setSpeechRate(0.94f)
                tts?.setOnUtteranceProgressListener(object : UtteranceProgressListener() {
                    override fun onStart(utteranceId: String?) {}
                    override fun onDone(utteranceId: String?) { notifyWeb(utteranceId, false) }
                    @Deprecated("Deprecated in Java")
                    override fun onError(utteranceId: String?) { notifyWeb(utteranceId, true) }
                })
                pending?.let {
                    pending = null
                    speakNow(it.first, it.second, it.third)
                }
            } else {
                initFailed = true
                val failedId = pending?.second
                pending = null
                if (failedId != null) notifyWeb(failedId, true)
            }
        }
    }

    @JavascriptInterface
    fun speak(text: String, utteranceId: String, language: String): Boolean {
        if (initFailed) return false
        val safeId = utteranceId.replace(Regex("[^A-Za-z0-9_-]"), "")
        activity.runOnUiThread {
            if (!ready) pending = Triple(text, safeId, language)
            else speakNow(text, safeId, language)
        }
        return true
    }

    @JavascriptInterface
    fun stop() {
        activity.runOnUiThread { tts?.stop() }
    }

    private fun speakNow(text: String, utteranceId: String, language: String) {
        val engine = tts ?: return
        val locale = Locale.forLanguageTag(language)
        val result = engine.setLanguage(locale)
        if (result == TextToSpeech.LANG_MISSING_DATA || result == TextToSpeech.LANG_NOT_SUPPORTED) {
            engine.setLanguage(Locale.US)
        }
        val resultCode = engine.speak(text, TextToSpeech.QUEUE_FLUSH, null, utteranceId)
        if (resultCode == TextToSpeech.ERROR) notifyWeb(utteranceId, true)
    }

    private fun notifyWeb(id: String?, failed: Boolean) {
        val safeId = id?.replace(Regex("[^A-Za-z0-9_-]"), "") ?: return
        activity.runOnUiThread {
            webView.evaluateJavascript(
                "window.__saaraNativeTtsDone && window.__saaraNativeTtsDone('$safeId', $failed);",
                null
            )
        }
    }
}


private class NativeSpeechBridge(private val activity: Activity, private val webView: WebView) {
    private var recognizer: SpeechRecognizer? = null
    private var pendingLanguage = "hi-IN"

    @JavascriptInterface
    fun startListening(language: String) {
        pendingLanguage = language.ifBlank { "hi-IN" }
        activity.runOnUiThread {
            if (activity.checkSelfPermission(Manifest.permission.RECORD_AUDIO) != PackageManager.PERMISSION_GRANTED) {
                activity.requestPermissions(arrayOf(Manifest.permission.RECORD_AUDIO), 41)
            } else startNow()
        }
    }

    @JavascriptInterface
    fun stopListening() {
        activity.runOnUiThread {
            recognizer?.cancel()
            recognizer?.destroy()
            recognizer = null
        }
    }

    fun onPermissionResult(granted: Boolean) {
        if (granted) startNow() else sendResult("", "Microphone permission denied")
    }

    private fun startNow() {
        if (!SpeechRecognizer.isRecognitionAvailable(activity)) {
            sendResult("", "Android speech recognition is unavailable on this device")
            return
        }
        recognizer?.destroy()
        recognizer = SpeechRecognizer.createSpeechRecognizer(activity).also { speech ->
            speech.setRecognitionListener(object : RecognitionListener {
                override fun onReadyForSpeech(params: Bundle?) {}
                override fun onBeginningOfSpeech() {}
                override fun onRmsChanged(rmsdB: Float) {}
                override fun onBufferReceived(buffer: ByteArray?) {}
                override fun onEndOfSpeech() {}
                override fun onError(error: Int) {
                    sendResult("", "Speech recognition error: " + error)
                    speech.destroy()
                    if (recognizer === speech) recognizer = null
                }
                override fun onResults(results: Bundle?) {
                    val text = results?.getStringArrayList(SpeechRecognizer.RESULTS_RECOGNITION)?.firstOrNull().orEmpty()
                    sendResult(text, if (text.isBlank()) "No speech detected" else "")
                    speech.destroy()
                    if (recognizer === speech) recognizer = null
                }
                override fun onPartialResults(partialResults: Bundle?) {}
                override fun onEvent(eventType: Int, params: Bundle?) {}
            })
            val intent = Intent(RecognizerIntent.ACTION_RECOGNIZE_SPEECH).apply {
                putExtra(RecognizerIntent.EXTRA_LANGUAGE_MODEL, RecognizerIntent.LANGUAGE_MODEL_FREE_FORM)
                putExtra(RecognizerIntent.EXTRA_LANGUAGE, pendingLanguage)
                putExtra(RecognizerIntent.EXTRA_LANGUAGE_PREFERENCE, pendingLanguage)
                putExtra(RecognizerIntent.EXTRA_MAX_RESULTS, 1)
                putExtra(RecognizerIntent.EXTRA_PARTIAL_RESULTS, false)
            }
            try { speech.startListening(intent) } catch (e: Exception) {
                sendResult("", e.message ?: "Could not start microphone")
                speech.destroy()
                if (recognizer === speech) recognizer = null
            }
        }
    }

    private fun sendResult(text: String, error: String) {
        val jsText = JSONObject.quote(text)
        val jsError = JSONObject.quote(error)
        activity.runOnUiThread {
            webView.evaluateJavascript("window.__saaraNativeSpeechResult && window.__saaraNativeSpeechResult($jsText, $jsError);", null)
        }
    }
}
