package com.mobilerun.portal.ui

import android.os.Bundle
import android.content.Intent
import android.content.pm.PackageManager
import android.speech.RecognizerIntent
import android.speech.SpeechRecognizer
import android.speech.RecognitionListener
import android.speech.tts.TextToSpeech
import android.view.Gravity
import android.view.View
import android.widget.Button
import android.widget.EditText
import android.widget.LinearLayout
import android.widget.ScrollView
import android.widget.TextView
import androidx.appcompat.app.AlertDialog
import androidx.appcompat.app.AppCompatActivity
import androidx.core.content.ContextCompat
import android.Manifest
import java.util.Locale
import com.mobilerun.portal.gyan.agent.AgentRequest
import com.mobilerun.portal.gyan.agent.LocalModelManager
import com.mobilerun.portal.gyan.agent.LocalLlmProvider
import com.mobilerun.portal.gyan.agent.AgentDispatcherAdapter
import com.mobilerun.portal.gyan.agent.AgentToolCoordinator
import com.mobilerun.portal.gyan.agent.DeviceCommand
import com.mobilerun.portal.service.MobilerunAccessibilityService
import com.mobilerun.portal.gyan.agent.HybridAgentEngine
import com.mobilerun.portal.gyan.agent.LocalInterpreterProvider
import com.mobilerun.portal.gyan.agent.OpenAiResponsesProvider

/** Isolated chat surface. The API key remains in memory for this Activity session only. */
class GyanAgentActivity : AppCompatActivity() {
    private var sessionApiKey: String? = null
    private var localLlmProvider: LocalLlmProvider? = null
    private lateinit var transcript: LinearLayout
    private lateinit var input: EditText
    private lateinit var send: Button
    private lateinit var modelButton: Button
    @Volatile private var modelDownloadRunning = false
    private lateinit var status: TextView
    private lateinit var scroll: ScrollView
    private var speechRecognizer: SpeechRecognizer? = null
    private var tts: TextToSpeech? = null
    @Volatile private var ttsReady = false
    private val audioPermissionRequest = 7104

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        buildUi()
        initializeSpeechOutput()
        appendMessage("Gyan AI", "Namaste! Cloud AI aur basic offline commands available hain. OpenAI key ke liye API Key dabayein.")
    }

    private fun buildUi() {
        val root = LinearLayout(this).apply {
            orientation = LinearLayout.VERTICAL
            setPadding(dp(18), dp(18), dp(18), dp(12))
            setBackgroundColor(0xFF10141D.toInt())
        }
        val header = LinearLayout(this).apply { orientation = LinearLayout.HORIZONTAL; gravity = Gravity.CENTER_VERTICAL }
        header.addView(TextView(this).apply {
            text = "Gyan AI"; textSize = 24f; setTextColor(0xFFFFFFFF.toInt())
        }, LinearLayout.LayoutParams(0, dp(48), 1f))
        header.addView(Button(this).apply { text = "API Key"; setOnClickListener { showApiKeyDialog() } })
        root.addView(header)
        status = TextView(this).apply {
            text = "Hybrid mode • Cloud AI + basic offline commands"; textSize = 12f
            setTextColor(0xFF9CA8BA.toInt()); setPadding(0, dp(4), 0, dp(10))
        }
        root.addView(status)
        modelButton = Button(this).apply {
            text = "Download offline model • 1.19 GiB"
            setOnClickListener { downloadOfflineModel() }
        }
        root.addView(modelButton, LinearLayout.LayoutParams(-1, dp(48)))
        scroll = ScrollView(this)
        transcript = LinearLayout(this).apply { orientation = LinearLayout.VERTICAL; setPadding(0, dp(8), 0, dp(8)) }
        scroll.addView(transcript)
        root.addView(scroll, LinearLayout.LayoutParams(-1, 0, 1f))
        val composer = LinearLayout(this).apply { orientation = LinearLayout.HORIZONTAL; gravity = Gravity.CENTER_VERTICAL }
        input = EditText(this).apply {
            hint = "Message Gyan AI…"; setTextColor(0xFFFFFFFF.toInt())
            setHintTextColor(0xFF9CA8BA.toInt()); maxLines = 4
        }
        composer.addView(input, LinearLayout.LayoutParams(0, dp(54), 1f))
        send = Button(this).apply { text = "Send"; setOnClickListener { submit() } }
        composer.addView(send)
        composer.addView(Button(this).apply { text = "🎙"; contentDescription = "Speak to Gyan AI"; setOnClickListener { startVoiceInput() } })
        root.addView(composer)
        setContentView(root)
    }

    private fun showApiKeyDialog() {
        val field = EditText(this).apply {
            hint = "sk-…"
            inputType = android.text.InputType.TYPE_CLASS_TEXT or android.text.InputType.TYPE_TEXT_VARIATION_PASSWORD
            setText(sessionApiKey.orEmpty())
        }
        AlertDialog.Builder(this)
            .setTitle("OpenAI API key")
            .setMessage("Key sirf is Activity session ki memory mein rahegi; screen band hone par clear ho jayegi. Public app ke liye backend proxy recommended hai.")
            .setView(field)
            .setPositiveButton("Use for this session") { _, _ ->
                sessionApiKey = field.text?.toString()?.trim()?.takeIf { it.isNotBlank() }
                status.text = if (sessionApiKey == null) "Offline fallback active" else "Cloud preferred • basic offline commands enabled"
            }
            .setNeutralButton("Clear key") { _, _ -> sessionApiKey = null; status.text = "Offline fallback active" }
            .setNegativeButton("Cancel", null)
            .show()
    }

    private fun submit() {
        val prompt = input.text?.toString()?.trim().orEmpty()
        if (prompt.isBlank()) return
        input.setText("")
        appendMessage("You", prompt)
        send.isEnabled = false
        status.text = "Thinking…"

        val localProvider = localLlmProvider ?: LocalLlmProvider(applicationContext).also { localLlmProvider = it }
        val engine = HybridAgentEngine(listOf(
            OpenAiResponsesProvider(apiKey = { sessionApiKey }),
            localProvider,
            LocalInterpreterProvider()
        ))
        val service = MobilerunAccessibilityService.getInstance()
        if (service == null) {
            send.isEnabled = true
            status.text = "Accessibility service unavailable"
            appendMessage("Gyan AI", "Device control ke liye Gyan Droid Accessibility Service enabled aur connected hona chahiye. Aap normal chat try kar sakte hain; device actions available nahi hain.")
            engine.plan(AgentRequest(prompt)).whenComplete { plan, error ->
                runOnUiThread {
                    if (error == null && plan != null && plan.command == null) appendMessage("Gyan AI", plan.reply)
                }
            }
            return
        }

        val adapter = AgentDispatcherAdapter(
            coordinator = AgentToolCoordinator(engine),
            dispatcher = service.getActionDispatcher()
        )
        adapter.handle(AgentRequest(prompt)).whenComplete { outcome, error ->
            runOnUiThread {
                send.isEnabled = true
                if (error != null || outcome == null) {
                    status.text = "Request failed"
                    appendMessage("Gyan AI", "Request process nahi ho payi. Dobara try karein.")
                    return@runOnUiThread
                }
                status.text = "Ready • approval required for sensitive actions"
                when (outcome) {
                    is AgentDispatcherAdapter.Outcome.Reply -> { appendMessage("Gyan AI", outcome.text); speakReply(outcome.text) }
                    is AgentDispatcherAdapter.Outcome.Rejected -> appendMessage("Gyan AI", "Action blocked: " + outcome.reason)
                    is AgentDispatcherAdapter.Outcome.Executed -> { val message = "Action result: " + outcome.response.toJson(); appendMessage("Gyan AI", message); speakReply(message.take(500)) }
                    is AgentDispatcherAdapter.Outcome.AwaitingConfirmation -> showActionConfirmation(adapter, outcome.command, outcome.reason, outcome.reply)
                }
            }
        }
    }

    private fun showActionConfirmation(
        adapter: AgentDispatcherAdapter,
        command: DeviceCommand,
        reason: String,
        reply: String,
    ) {
        AlertDialog.Builder(this)
            .setTitle("Confirm device action")
            .setMessage("Gyan AI wants to: " + command.userSummary + "\n\n" + reason + "\n\nAllow this action?")
            .setPositiveButton("Allow") { _, _ ->
                val response = adapter.confirmAndExecute(command)
                appendMessage("Gyan AI", reply + "\n\nAction result: " + response.toJson())
            }
            .setNegativeButton("Deny") { _, _ ->
                appendMessage("Gyan AI", "Action cancelled. Nothing was executed.")
            }
            .setOnCancelListener {
                appendMessage("Gyan AI", "Action cancelled. Nothing was executed.")
            }
            .show()
    }


    private fun downloadOfflineModel() {
        if (modelDownloadRunning) return
        AlertDialog.Builder(this)
            .setTitle("Download offline AI model")
            .setMessage("Qwen3 1.7B Q4_K_M needs about 1.19 GiB of storage and a stable Wi-Fi connection. The file is downloaded to private app storage and SHA-256 verified. Downloading the model does not yet activate local inference; the native llama.cpp runtime is a separate integration step.")
            .setPositiveButton("Download") { _, _ ->
                modelDownloadRunning = true
                modelButton.isEnabled = false
                status.text = "Downloading offline model…"
                Thread({
                    try {
                        val file = LocalModelManager(this).download { progress ->
                            runOnUiThread { status.text = "Downloading offline model: " + progress + "%" }
                        }
                        runOnUiThread {
                            status.text = "Model verified and saved: " + file.name
                            modelButton.text = "Offline model downloaded"
                            modelButton.isEnabled = true
                            modelDownloadRunning = false
                        }
                    } catch (error: Exception) {
                        runOnUiThread {
                            status.text = "Model download failed: " + (error.message ?: "unknown error")
                            modelButton.isEnabled = true
                            modelDownloadRunning = false
                        }
                    }
                }, "gyan-model-download").start()
            }
            .setNegativeButton("Cancel", null)
            .show()
    }
    private fun initializeSpeechOutput() {
        tts = TextToSpeech(applicationContext) { result ->
            ttsReady = result == TextToSpeech.SUCCESS
            if (ttsReady) {
                val hindi = tts?.setLanguage(Locale("hi", "IN")) ?: TextToSpeech.LANG_NOT_SUPPORTED
                if (hindi == TextToSpeech.LANG_MISSING_DATA || hindi == TextToSpeech.LANG_NOT_SUPPORTED) {
                    tts?.language = Locale.getDefault()
                }
            }
        }
    }

    private fun speakReply(text: String) {
        if (!ttsReady || text.isBlank()) return
        val clean = text.replace(Regex("\\s+"), " ").take(900)
        tts?.speak(clean, TextToSpeech.QUEUE_FLUSH, null, "gyan-" + System.currentTimeMillis())
    }

    private fun startVoiceInput() {
        if (!SpeechRecognizer.isRecognitionAvailable(this)) {
            appendMessage("Gyan AI", "Is device par speech recognition service available nahi hai.")
            return
        }
        if (ContextCompat.checkSelfPermission(this, Manifest.permission.RECORD_AUDIO) != PackageManager.PERMISSION_GRANTED) {
            requestPermissions(arrayOf(Manifest.permission.RECORD_AUDIO), audioPermissionRequest)
            return
        }
        val recognizer = speechRecognizer ?: SpeechRecognizer.createSpeechRecognizer(this).also { created ->
            created.setRecognitionListener(object : RecognitionListener {
                override fun onReadyForSpeech(params: Bundle?) { status.text = "Listening…" }
                override fun onBeginningOfSpeech() { status.text = "Listening…" }
                override fun onRmsChanged(rmsdB: Float) {}
                override fun onBufferReceived(buffer: ByteArray?) {}
                override fun onEndOfSpeech() { status.text = "Processing voice…" }
                override fun onError(error: Int) {
                    status.text = "Voice input unavailable"
                    appendMessage("Gyan AI", "Voice samajh nahi aayi. Dobara mic dabakar try karein. (Error $error)")
                }
                override fun onResults(results: Bundle?) {
                    val spoken = results?.getStringArrayList(SpeechRecognizer.RESULTS_RECOGNITION)?.firstOrNull()
                    status.text = "Ready"
                    if (!spoken.isNullOrBlank()) {
                        input.setText(spoken)
                        submit()
                    }
                }
                override fun onPartialResults(partialResults: Bundle?) {}
                override fun onEvent(eventType: Int, params: Bundle?) {}
            })
        }.also { speechRecognizer = it }
        val intent = Intent(RecognizerIntent.ACTION_RECOGNIZE_SPEECH).apply {
            putExtra(RecognizerIntent.EXTRA_LANGUAGE_MODEL, RecognizerIntent.LANGUAGE_MODEL_FREE_FORM)
            putExtra(RecognizerIntent.EXTRA_LANGUAGE, "hi-IN")
            putExtra(RecognizerIntent.EXTRA_LANGUAGE_PREFERENCE, "hi-IN")
            putExtra(RecognizerIntent.EXTRA_PARTIAL_RESULTS, false)
        }
        recognizer.startListening(intent)
    }

    override fun onRequestPermissionsResult(requestCode: Int, permissions: Array<out String>, grantResults: IntArray) {
        super.onRequestPermissionsResult(requestCode, permissions, grantResults)
        if (requestCode == audioPermissionRequest && grantResults.firstOrNull() == PackageManager.PERMISSION_GRANTED) {
            startVoiceInput()
        } else if (requestCode == audioPermissionRequest) {
            appendMessage("Gyan AI", "Voice input ke liye microphone permission zaroori hai. Text chat abhi bhi use kar sakte hain.")
        }
    }

    private fun appendMessage(sender: String, message: String) {
        val bubble = TextView(this).apply {
            text = sender + "\n" + message; textSize = 15f
            setTextColor(0xFFF3F5F8.toInt()); setPadding(dp(14), dp(12), dp(14), dp(12))
            setBackgroundColor(if (sender == "You") 0xFF26364B.toInt() else 0xFF1B2431.toInt())
        }
        transcript.addView(bubble, LinearLayout.LayoutParams(-1, -2).apply { bottomMargin = dp(10) })
        scroll.post { scroll.fullScroll(View.FOCUS_DOWN) }
    }
    private fun dp(value: Int): Int = (value * resources.displayMetrics.density).toInt()
    override fun onDestroy() {
        sessionApiKey = null
        localLlmProvider?.close()
        localLlmProvider = null
        speechRecognizer?.destroy()
        speechRecognizer = null
        tts?.stop()
        tts?.shutdown()
        tts = null
        super.onDestroy()
    }
}
