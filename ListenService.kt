package com.algamal.smart

import android.app.Notification
import android.app.NotificationChannel
import android.app.NotificationManager
import android.app.PendingIntent
import android.app.Service
import android.content.Intent
import android.graphics.drawable.Icon
import android.os.Bundle
import android.os.Handler
import android.os.IBinder
import android.os.Looper
import android.speech.RecognitionListener
import android.speech.RecognizerIntent
import android.speech.SpeechRecognizer
import android.speech.tts.TextToSpeech
import android.speech.tts.UtteranceProgressListener
import java.util.Locale

/**
 * استماع دائم في الخلفية. بينفّذ الأمر بس لو سمع كلمة التنبيه "يا جمل".
 * مثال: "يا جمل صحيني الساعة سبعة"  أو  "يا جمل" ... (ثانية) ... "افتح واتساب"
 */
class ListenService : Service(), TextToSpeech.OnInitListener {
    companion object {
        const val ACTION_STOP = "com.algamal.smart.STOP"
        private const val CHANNEL = "al_gamal_listen"
        @Volatile var running = false
    }

    private val handler = Handler(Looper.getMainLooper())
    private var recognizer: SpeechRecognizer? = null
    private var tts: TextToSpeech? = null
    private var ttsReady = false
    private var speaking = false
    private var awakeUntil = 0L
    private lateinit var assistant: Assistant
    private val wake = Regex("(يا ?جمل|الجمل|جمل)")

    override fun onCreate() {
        super.onCreate()
        assistant = Assistant(this) { speak(it) }
        tts = TextToSpeech(this, this)
    }

    override fun onStartCommand(intent: Intent?, flags: Int, startId: Int): Int {
        if (intent?.action == ACTION_STOP) {
            running = false
            handler.removeCallbacksAndMessages(null)
            stopForeground(true)
            stopSelf()
            return START_NOT_STICKY
        }
        startForeground(1, buildNotification())
        if (!running) {
            running = true
            scheduleListen(500)
        }
        return START_STICKY
    }

    private fun buildNotification(): Notification {
        val nm = getSystemService(NotificationManager::class.java)
        nm.createNotificationChannel(
            NotificationChannel(CHANNEL, "الاستماع الدائم", NotificationManager.IMPORTANCE_LOW)
        )
        val open = PendingIntent.getActivity(
            this, 0, Intent(this, MainActivity::class.java),
            PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE
        )
        val stop = PendingIntent.getService(
            this, 1, Intent(this, ListenService::class.java).setAction(ACTION_STOP),
            PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE
        )
        return Notification.Builder(this, CHANNEL)
            .setContentTitle("الجمل الذكي سامعك")
            .setContentText("قول: يا جمل ... ثم الأمر")
            .setSmallIcon(android.R.drawable.ic_btn_speak_now)
            .setContentIntent(open)
            .setOngoing(true)
            .addAction(
                Notification.Action.Builder(
                    Icon.createWithResource(this, android.R.drawable.ic_menu_close_clear_cancel),
                    "إيقاف", stop
                ).build()
            )
            .build()
    }

    // ---------- حلقة الاستماع ----------
    private fun scheduleListen(delayMs: Long) {
        handler.removeCallbacks(listenRunnable)
        handler.postDelayed(listenRunnable, delayMs)
    }

    private val listenRunnable = Runnable { listen() }

    private fun listen() {
        if (!running || speaking) return
        if (!SpeechRecognizer.isRecognitionAvailable(this)) { scheduleListen(5000); return }
        recognizer?.destroy()
        recognizer = SpeechRecognizer.createSpeechRecognizer(this).also { r ->
            r.setRecognitionListener(object : RecognitionListener {
                override fun onReadyForSpeech(params: Bundle?) {}
                override fun onBeginningOfSpeech() {}
                override fun onRmsChanged(rmsdB: Float) {}
                override fun onBufferReceived(buffer: ByteArray?) {}
                override fun onEndOfSpeech() {}
                override fun onPartialResults(partialResults: Bundle?) {}
                override fun onEvent(eventType: Int, params: Bundle?) {}
                override fun onError(error: Int) {
                    val wait = when (error) {
                        SpeechRecognizer.ERROR_NO_MATCH, SpeechRecognizer.ERROR_SPEECH_TIMEOUT -> 300L
                        SpeechRecognizer.ERROR_RECOGNIZER_BUSY -> 1500L
                        SpeechRecognizer.ERROR_INSUFFICIENT_PERMISSIONS -> 10000L
                        else -> 2000L
                    }
                    if (!speaking) scheduleListen(wait)
                }
                override fun onResults(results: Bundle?) {
                    val text = results?.getStringArrayList(SpeechRecognizer.RESULTS_RECOGNITION)
                        ?.firstOrNull().orEmpty()
                    process(text)
                    if (!speaking) scheduleListen(300)
                }
            })
            val i = Intent(RecognizerIntent.ACTION_RECOGNIZE_SPEECH).apply {
                putExtra(RecognizerIntent.EXTRA_LANGUAGE_MODEL, RecognizerIntent.LANGUAGE_MODEL_FREE_FORM)
                putExtra(RecognizerIntent.EXTRA_LANGUAGE, "ar-EG")
                putExtra(RecognizerIntent.EXTRA_LANGUAGE_PREFERENCE, "ar-EG")
                putExtra(RecognizerIntent.EXTRA_MAX_RESULTS, 3)
            }
            r.startListening(i)
        }
    }

    private fun process(text: String) {
        if (text.isBlank()) return
        val n = Commands.norm(text)
        val m = wake.find(n)
        when {
            m != null -> {
                val rest = n.substring(m.range.last + 1).trim()
                if (rest.isBlank()) {
                    awakeUntil = System.currentTimeMillis() + 8000
                    speak("أيوه، سامعك")
                } else {
                    awakeUntil = 0
                    assistant.handle(rest)
                }
            }
            System.currentTimeMillis() < awakeUntil -> {
                awakeUntil = 0
                assistant.handle(text)
            }
            // غير كده: كلام عادي مش موجه للجمل، نتجاهله
        }
    }

    // ---------- النطق ----------
    private fun speak(message: String) {
        if (!ttsReady) return
        speaking = true
        recognizer?.cancel()
        tts?.speak(message, TextToSpeech.QUEUE_FLUSH, null, "svc_reply")
    }

    override fun onInit(status: Int) {
        if (status != TextToSpeech.SUCCESS) return
        var r = tts?.setLanguage(Locale("ar", "EG"))
        if (r == TextToSpeech.LANG_MISSING_DATA || r == TextToSpeech.LANG_NOT_SUPPORTED) {
            r = tts?.setLanguage(Locale("ar"))
        }
        ttsReady = r != TextToSpeech.LANG_MISSING_DATA && r != TextToSpeech.LANG_NOT_SUPPORTED
        tts?.setOnUtteranceProgressListener(object : UtteranceProgressListener() {
            override fun onStart(utteranceId: String?) {}
            override fun onDone(utteranceId: String?) {
                handler.post { speaking = false; scheduleListen(400) }
            }
            @Deprecated("Deprecated in Java")
            override fun onError(utteranceId: String?) {
                handler.post { speaking = false; scheduleListen(400) }
            }
        })
    }

    override fun onDestroy() {
        running = false
        handler.removeCallbacksAndMessages(null)
        recognizer?.destroy()
        tts?.stop()
        tts?.shutdown()
        super.onDestroy()
    }

    override fun onBind(intent: Intent?): IBinder? = null
}
