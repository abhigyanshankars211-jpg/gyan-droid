package com.mobilerun.portal.ui

import android.os.Bundle
import android.view.Gravity
import android.view.View
import android.widget.Button
import android.widget.EditText
import android.widget.LinearLayout
import android.widget.ScrollView
import android.widget.TextView
import androidx.appcompat.app.AlertDialog
import androidx.appcompat.app.AppCompatActivity
import com.mobilerun.portal.gyan.agent.AgentRequest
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
    private lateinit var transcript: LinearLayout
    private lateinit var input: EditText
    private lateinit var send: Button
    private lateinit var status: TextView
    private lateinit var scroll: ScrollView

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        buildUi()
        appendMessage("Gyan AI", "Namaste! Cloud AI aur offline fallback ready hain. OpenAI key add karne ke liye API Key dabayein.")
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
            text = "Hybrid mode • Cloud + offline fallback"; textSize = 12f
            setTextColor(0xFF9CA8BA.toInt()); setPadding(0, dp(4), 0, dp(10))
        }
        root.addView(status)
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
                status.text = if (sessionApiKey == null) "Offline fallback active" else "Cloud preferred • offline fallback enabled"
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

        val engine = HybridAgentEngine(listOf(
            OpenAiResponsesProvider(apiKey = { sessionApiKey }),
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
                    is AgentDispatcherAdapter.Outcome.Reply -> appendMessage("Gyan AI", outcome.text)
                    is AgentDispatcherAdapter.Outcome.Rejected -> appendMessage("Gyan AI", "Action blocked: " + outcome.reason)
                    is AgentDispatcherAdapter.Outcome.Executed -> appendMessage("Gyan AI", "Action result: " + outcome.response.toJson())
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
    override fun onDestroy() { sessionApiKey = null; super.onDestroy() }
}
