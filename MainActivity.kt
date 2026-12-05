package com.algamal.smart

import android.Manifest
import android.app.Activity
import android.content.Intent
import android.content.pm.PackageManager
import android.net.Uri
import android.os.Bundle
import android.provider.Settings
import android.speech.RecognitionListener
import android.speech.RecognizerIntent
import android.speech.SpeechRecognizer
import android.speech.tts.TextToSpeech
import android.view.Gravity
import android.view.inputmethod.EditorInfo
import android.widget.Button
import android.widget.EditText
import android.widget.LinearLayout
import android.widget.ScrollView
import android.widget.TextView
import androidx.core.app.ActivityCompat
import androidx.core.content.ContextCompat
import java.util.Locale

class MainActivity : Activity(), TextToSpeech.OnInitListener {
    private var speechRecognizer: SpeechRecognizer? = null
    private var tts: TextToSpeech? = null
    private lateinit var status: TextView
    private lateinit var transcript: TextView
    private lateinit var listenButton: Button
    private lateinit var alwaysButton: Button
    private lateinit var typeBox: EditText
    private lateinit var assistant: Assistant
    private var ttsReady = false

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        tts = TextToSpeech(this, this)
        assistant = Assistant(this) { speak(it) }
        buildScreen()
        if (!SpeechRecognizer.isRecognitionAvailable(this)) {
            status.text = "خدمة التعرف على الكلام مش متاحة على الجهاز. تقدر تكتب الأمر."
            listenButton.isEnabled = false
            alwaysButton.isEnabled = false
        }
        requestMicPermission()
    }

    override fun onResume() {
        super.onResume()
        refreshAlwaysButton()
    }

    // ---------- الواجهة ----------
    private fun buildScreen() {
        val outer = LinearLayout(this).apply {
            orientation = LinearLayout.VERTICAL
            gravity = Gravity.CENTER_HORIZONTAL
            setPadding(28, 48, 28, 28)
            setBackgroundColor(0xFFF4F7F6.toInt())
        }
        val title = TextView(this).apply {
            text = "الجمل الذكي 🐪"
            textSize = 30f
            setTextColor(0xFF104C42.toInt())
            gravity = Gravity.CENTER
        }
        status = TextView(this).apply {
            text = "أنا الجمل، قولّي تعوز إيه"
            textSize = 17f
            gravity = Gravity.CENTER
            setPadding(0, 24, 0, 18)
        }
        listenButton = Button(this).apply {
            text = "🎙 اضغط وتكلم"
            textSize = 19f
            setOnClickListener { startListening() }
        }
        alwaysButton = Button(this).apply {
            textSize = 16f
            setOnClickListener { toggleAlways() }
        }
        val overlayButton = Button(this).apply {
            text = "1) اسمح بالعرض فوق التطبيقات (مهم للخلفية)"
            setOnClickListener {
                startActivity(Intent(Settings.ACTION_MANAGE_OVERLAY_PERMISSION, Uri.parse("package:$packageName")))
            }
        }
        val batteryButton = Button(this).apply {
            text = "2) استثناء من توفير البطارية (اختياري)"
            setOnClickListener {
                try {
                    startActivity(Intent(Settings.ACTION_REQUEST_IGNORE_BATTERY_OPTIMIZATIONS,
                        Uri.parse("package:$packageName")))
                } catch (_: Exception) {
                    startActivity(Intent(Settings.ACTION_IGNORE_BATTERY_OPTIMIZATION_SETTINGS))
                }
            }
        }
        typeBox = EditText(this).apply {
            hint = "أو اكتب الأمر هنا واضغط إدخال"
            imeOptions = EditorInfo.IME_ACTION_SEND
            setSingleLine(true)
            setOnEditorActionListener { v, actionId, _ ->
                if (actionId == EditorInfo.IME_ACTION_SEND) {
                    val t = v.text.toString()
                    v.text = ""
                    transcript.text = "كتبت: $t"
                    assistant.handle(t)
                    true
                } else false
            }
        }
        val hint = TextView(this).apply {
            text = "جرّب:\n" +
                "• افتح واتساب\n" +
                "• ابحث عن سعر الدولار\n" +
                "• شغل أغنية لأم كلثوم\n" +
                "• نزّل تطبيق تيك توك\n" +
                "• صحيني الساعة سبعة ونص الصبح\n" +
                "• فكرني بعد عشر دقايق\n\n" +
                "في وضع الاستماع الدائم ابدأ بـ «يا جمل»، مثلاً: يا جمل افتح يوتيوب"
            textSize = 15f
            setPadding(0, 18, 0, 12)
        }
        transcript = TextView(this).apply {
            text = "الأوامر اللي بفهمها هتظهر هنا."
            textSize = 17f
            setTextColor(0xFF263238.toInt())
            setPadding(14, 14, 14, 14)
            setBackgroundColor(0xFFFFFFFF.toInt())
        }
        listOf(title, status, listenButton, alwaysButton, overlayButton, batteryButton, typeBox, hint, transcript)
            .forEach { outer.addView(it, matchWidth()) }
        setContentView(ScrollView(this).apply { addView(outer) })
    }

    private fun matchWidth() = LinearLayout.LayoutParams(
        LinearLayout.LayoutParams.MATCH_PARENT,
        LinearLayout.LayoutParams.WRAP_CONTENT
    )

    private fun refreshAlwaysButton() {
        alwaysButton.text = if (ListenService.running) "⏹ إيقاف الاستماع الدائم" else "👂 تشغيل الاستماع الدائم (يا جمل)"
    }

    private fun toggleAlways() {
        if (ListenService.running) {
            startService(Intent(this, ListenService::class.java).setAction(ListenService.ACTION_STOP))
            ListenService.running = false
            status.text = "وقفت الاستماع الدائم"
        } else {
            if (ContextCompat.checkSelfPermission(this, Manifest.permission.RECORD_AUDIO)
                != PackageManager.PERMISSION_GRANTED) {
                requestMicPermission()
                return
            }
            speechRecognizer?.destroy()
            ContextCompat.startForegroundService(this, Intent(this, ListenService::class.java))
            ListenService.running = true
            val overlay = Settings.canDrawOverlays(this)
            status.text = if (overlay) "شغال في الخلفية. قول: يا جمل ..."
            else "شغال، بس اضغط الزرار رقم 1 عشان أقدر أفتح التطبيقات وإنت برا الشاشة."
        }
        refreshAlwaysButton()
    }

    // ---------- الصوت (زرار واحد) ----------
    private fun requestMicPermission() {
        if (ContextCompat.checkSelfPermission(this, Manifest.permission.RECORD_AUDIO)
            != PackageManager.PERMISSION_GRANTED) {
            ActivityCompat.requestPermissions(this, arrayOf(Manifest.permission.RECORD_AUDIO), 41)
        }
    }

    private fun startListening() {
        if (ListenService.running) {
            speak("الاستماع الدائم شغال. قول: يا جمل، وبعدها الأمر")
            return
        }
        if (ContextCompat.checkSelfPermission(this, Manifest.permission.RECORD_AUDIO)
            != PackageManager.PERMISSION_GRANTED) {
            requestMicPermission()
            return
        }
        speechRecognizer?.destroy()
        speechRecognizer = SpeechRecognizer.createSpeechRecognizer(this).also { recognizer ->
            recognizer.setRecognitionListener(object : RecognitionListener {
                override fun onReadyForSpeech(params: Bundle?) {
                    status.text = "سامعك... اتكلم دلوقتي"
                    listenButton.isEnabled = false
                }
                override fun onBeginningOfSpeech() { status.text = "بسمعك..." }
                override fun onRmsChanged(rmsdB: Float) {}
                override fun onBufferReceived(buffer: ByteArray?) {}
                override fun onEndOfSpeech() { status.text = "ثانية أفهم كلامك..." }
                override fun onError(error: Int) {
                    status.text = "ماقدرتش أسمعك كويس. جرّب تاني."
                    listenButton.isEnabled = true
                }
                override fun onResults(results: Bundle?) {
                    listenButton.isEnabled = true
                    val words = results?.getStringArrayList(SpeechRecognizer.RESULTS_RECOGNITION)
                        ?.firstOrNull().orEmpty()
                    transcript.text = "سمعت: $words"
                    assistant.handle(words)
                }
                override fun onPartialResults(partialResults: Bundle?) {}
                override fun onEvent(eventType: Int, params: Bundle?) {}
            })
            val intent = Intent(RecognizerIntent.ACTION_RECOGNIZE_SPEECH).apply {
                putExtra(RecognizerIntent.EXTRA_LANGUAGE_MODEL, RecognizerIntent.LANGUAGE_MODEL_FREE_FORM)
                putExtra(RecognizerIntent.EXTRA_LANGUAGE, "ar-EG")
                putExtra(RecognizerIntent.EXTRA_LANGUAGE_PREFERENCE, "ar-EG")
                putExtra(RecognizerIntent.EXTRA_PROMPT, "قول الأمر باللهجة المصرية")
                putExtra(RecognizerIntent.EXTRA_MAX_RESULTS, 3)
            }
            recognizer.startListening(intent)
        }
    }

    private fun speak(message: String) {
        if (ttsReady) tts?.speak(message, TextToSpeech.QUEUE_FLUSH, null, "al_gamal_reply")
        status.text = message
    }

    override fun onInit(statusCode: Int) {
        if (statusCode == TextToSpeech.SUCCESS) {
            var result = tts?.setLanguage(Locale("ar", "EG"))
            if (result == TextToSpeech.LANG_MISSING_DATA || result == TextToSpeech.LANG_NOT_SUPPORTED) {
                result = tts?.setLanguage(Locale("ar"))
            }
            ttsReady = result != TextToSpeech.LANG_MISSING_DATA &&
                    result != TextToSpeech.LANG_NOT_SUPPORTED
            if (!ttsReady) status.text =
                "صوت العربي مش متثبت. نزّل بيانات الصوت العربي من إعدادات تحويل النص إلى كلام."
        }
    }

    override fun onDestroy() {
        speechRecognizer?.destroy()
        tts?.stop()
        tts?.shutdown()
        super.onDestroy()
    }
}
