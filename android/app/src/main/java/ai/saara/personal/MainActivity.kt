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
    private val webUrl = "https://buildwitharsalan.github.io/Saara-Ai-assistant-/?build=20261209c"
    private lateinit var status: TextView
    private lateinit var web: WebView
    private val requestMic = 41
    private lateinit var nativeSpeechBridge: NativeSpeechBridge

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        if (checkSelfPermission(Manifest.permission.RECORD_AUDIO) != PackageManager.PERMISSION_GRANTED) {
            requestPermissions(arrayOf(Manifest.permission.RECORD_AUDIO), requestMic)
        }
        if (Build.VERSION.SDK_INT >= 33 && checkSelfPermission(Manifest.permission.POST_NOTIFICATIONS) != PackageManager.PERMISSION_GRANTED) {
            requestPermissions(arrayOf(Manifest.permission.POST_NOTIFICATIONS), 42)
        }
        showApp()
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
            webViewClient = WebViewClient()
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
            nativeSpeechBridge = NativeSpeechBridge(this@MainActivity, this)
            addJavascriptInterface(nativeSpeechBridge, "SAARA_NATIVE_SPEECH")
            loadUrl(webUrl)
        }
        root.addView(bar)
        root.addView(web, LinearLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, 0, 1f))
        setContentView(root)
    }

    private fun toggleWake() {
        if (checkSelfPermission(Manifest.permission.RECORD_AUDIO) != PackageManager.PERMISSION_GRANTED) {
            requestPermissions(arrayOf(Manifest.permission.RECORD_AUDIO), requestMic)
            return
        }
        val intent = Intent(this, WakeWordService::class.java)
        if (WakeWordService.running) {
            stopService(intent)
            status.text = "SAARA • Wake listening off"
        } else {
            if (Build.VERSION.SDK_INT >= 26) startForegroundService(intent) else startService(intent)
            status.text = "SAARA • Listening for Hey SAARA"
        }
    }

    override fun onRequestPermissionsResult(requestCode: Int, permissions: Array<out String>, grantResults: IntArray) {
        super.onRequestPermissionsResult(requestCode, permissions, grantResults)
        if (requestCode == requestMic && ::nativeSpeechBridge.isInitialized) {
            nativeSpeechBridge.onPermissionResult(grantResults.isNotEmpty() && grantResults[0] == PackageManager.PERMISSION_GRANTED)
        }
    }

    override fun onNewIntent(intent: Intent?) {
        super.onNewIntent(intent)
        intent?.data?.let { web.loadUrl(webUrl) }
    }

    @Deprecated("Deprecated in Android API")
    override fun onBackPressed() {
        if (::web.isInitialized && web.canGoBack()) web.goBack() else super.onBackPressed()
    }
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
