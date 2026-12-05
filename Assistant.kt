package com.algamal.smart

import android.app.SearchManager
import android.content.ActivityNotFoundException
import android.content.Context
import android.content.Intent
import android.net.Uri
import android.provider.AlarmClock
import android.provider.MediaStore
import android.provider.Settings

/**
 * منفّذ الأوامر. بيشتغل من الشاشة ومن خدمة الخلفية.
 * say = الدالة اللي بتنطق/تعرض الرد.
 */
class Assistant(private val ctx: Context, private val say: (String) -> Unit) {
    private val pm get() = ctx.packageManager

    private val appAliases: Map<String, String> = mapOf(
        "واتساب" to "com.whatsapp", "واتس" to "com.whatsapp", "واتس اب" to "com.whatsapp",
        "فيسبوك" to "com.facebook.katana", "فيس بوك" to "com.facebook.katana", "فيس" to "com.facebook.katana",
        "ماسنجر" to "com.facebook.orca",
        "انستجرام" to "com.instagram.android", "انستا" to "com.instagram.android",
        "تيك توك" to "com.zhiliaoapp.musically",
        "تليجرام" to "org.telegram.messenger", "تيليجرام" to "org.telegram.messenger",
        "يوتيوب" to "com.google.android.youtube",
        "كروم" to "com.android.chrome", "جوجل كروم" to "com.android.chrome",
        "جيميل" to "com.google.android.gm",
        "خرايط" to "com.google.android.apps.maps", "الخرايط" to "com.google.android.apps.maps",
        "جوجل ماب" to "com.google.android.apps.maps",
        "بلاي ستور" to "com.android.vending", "المتجر" to "com.android.vending",
        "سبوتيفاي" to "com.spotify.music", "انغامي" to "com.anghami",
        "تويتر" to "com.twitter.android", "اكس" to "com.twitter.android",
        "نتفليكس" to "com.netflix.mediaclient",
        "انا فودافون" to "com.emeint.android.myservices"
    )

    private val systemCategories: Map<String, String> = mapOf(
        "الاله الحاسبه" to Intent.CATEGORY_APP_CALCULATOR, "الحاسبه" to Intent.CATEGORY_APP_CALCULATOR,
        "حاسبه" to Intent.CATEGORY_APP_CALCULATOR,
        "المعرض" to Intent.CATEGORY_APP_GALLERY, "الصور" to Intent.CATEGORY_APP_GALLERY,
        "الاستوديو" to Intent.CATEGORY_APP_GALLERY, "الجاليري" to Intent.CATEGORY_APP_GALLERY,
        "الموسيقي" to Intent.CATEGORY_APP_MUSIC, "المزيكا" to Intent.CATEGORY_APP_MUSIC,
        "الرسايل" to Intent.CATEGORY_APP_MESSAGING, "الرسائل" to Intent.CATEGORY_APP_MESSAGING,
        "جهات الاتصال" to Intent.CATEGORY_APP_CONTACTS, "الكونتاكت" to Intent.CATEGORY_APP_CONTACTS,
        "التقويم" to Intent.CATEGORY_APP_CALENDAR, "الكالندر" to Intent.CATEGORY_APP_CALENDAR
    )

    fun handle(raw: String) {
        when (val cmd = Commands.parse(raw)) {
            is Intent2.Install -> installApp(cmd.app)
            is Intent2.PlaySong -> {
                val asApp = if (cmd.query.isNotBlank()) findLaunchIntent(cmd.query) else null
                if (asApp != null) launch(asApp, "تمام، شغلت ${cmd.query}") else playSong(cmd.query)
            }
            is Intent2.OpenApp -> openApp(cmd.name)
            is Intent2.YouTube -> {
                if (cmd.query.isBlank()) {
                    openUrl("https://www.youtube.com")
                    say(pick("فتحتلك يوتيوب", "اتفضل يوتيوب أهو"))
                } else {
                    openUrl("https://www.youtube.com/results?search_query=${Uri.encode(cmd.query)}")
                    say("بدورلك على ${cmd.query} في يوتيوب")
                }
            }
            is Intent2.Search -> webSearch(cmd.query)
            is Intent2.Alarm -> setAlarm(cmd.hour, cmd.minute)
            is Intent2.Timer -> setTimer(cmd.seconds)
            Intent2.AlarmNoTime -> say("تحب أصحيك الساعة كام؟ قول مثلاً: صحيني الساعة سبعة ونص الصبح")
            Intent2.ShowAlarms -> {
                launch(Intent(AlarmClock.ACTION_SHOW_ALARMS), "فتحتلك المنبهات، تقدر تلغي أو تعدل منها")
            }
            Intent2.OpenBrowser -> {
                openUrl("https://www.google.com")
                say(pick("فتحتلك المتصفح", "تمام، المتصفح اتفتح"))
            }
            Intent2.Greeting -> say(pick("أهلاً بيك يا باشا! أؤمرني", "إزيك يا غالي! تحب أعملك إيه؟", "نورت! قولّي عايز إيه"))
            Intent2.Thanks -> say(pick("العفو يا باشا، ده واجبي", "ولا يهمك، أي خدمة", "تحت أمرك في أي وقت"))
            Intent2.WhoAreYou -> say("أنا الجمل الذكي، مساعدك الصوتي. بفتحلك التطبيقات وبدورلك على أي حاجة وبشغللك الأغاني وبظبطلك المنبه.")
            is Intent2.Unknown -> {
                if (cmd.text.isBlank()) say("ماسمعتش حاجة، قول تاني")
                else {
                    say("مش متأكد فهمت قصدك، بس هدورلك على كده في جوجل")
                    webSearch(cmd.text, announce = false)
                }
            }
        }
    }

    // ---------- المنبه والتايمر ----------
    private fun setAlarm(hour: Int, minute: Int) {
        val i = Intent(AlarmClock.ACTION_SET_ALARM).apply {
            putExtra(AlarmClock.EXTRA_HOUR, hour)
            putExtra(AlarmClock.EXTRA_MINUTES, minute)
            putExtra(AlarmClock.EXTRA_MESSAGE, "الجمل الذكي")
            putExtra(AlarmClock.EXTRA_SKIP_UI, true)
        }
        launch(i, "ظبطتلك المنبه الساعة ${prettyTime(hour, minute)}", "معرفتش أظبط المنبه، مفيش تطبيق ساعة بيدعم كده.")
    }

    private fun setTimer(seconds: Int) {
        val s = seconds.coerceIn(1, 86400)
        val i = Intent(AlarmClock.ACTION_SET_TIMER).apply {
            putExtra(AlarmClock.EXTRA_LENGTH, s)
            putExtra(AlarmClock.EXTRA_MESSAGE, "الجمل الذكي")
            putExtra(AlarmClock.EXTRA_SKIP_UI, true)
        }
        launch(i, "تمام، هفكرك بعد ${prettyDuration(s)}", "معرفتش أظبط التايمر على الجهاز ده.")
    }

    private fun prettyTime(h: Int, m: Int): String {
        val h12 = if (h % 12 == 0) 12 else h % 12
        val period = when {
            h < 12 -> "الصبح"
            h < 17 -> "بعد الضهر"
            h < 20 -> "المغرب"
            else -> "بالليل"
        }
        val mm = if (m == 0) "" else ":" + m.toString().padStart(2, '0')
        return "$h12$mm $period"
    }

    private fun prettyDuration(s: Int): String {
        val h = s / 3600; val m = (s % 3600) / 60; val sec = s % 60
        val parts = mutableListOf<String>()
        if (h > 0) parts += "$h ساعة"
        if (m > 0) parts += "$m دقيقة"
        if (sec > 0 && h == 0) parts += "$sec ثانية"
        return parts.joinToString(" و ")
    }

    // ---------- بحث وأغاني وتنزيل ----------
    private fun webSearch(query: String, announce: Boolean = true) {
        if (query.isBlank()) {
            openUrl("https://www.google.com")
            say("فتحتلك جوجل. قولّي تدور على إيه")
        } else {
            openUrl("https://www.google.com/search?q=${Uri.encode(query)}")
            if (announce) say(pick("اتفضل نتايج البحث عن $query", "دورتلك على $query"))
        }
    }

    private fun playSong(query: String) {
        if (query.isBlank()) {
            say("تحب أشغلك أنهي أغنية؟ قول مثلاً: شغل أغنية لأم كلثوم")
            return
        }
        val mediaIntent = Intent(MediaStore.INTENT_ACTION_MEDIA_PLAY_FROM_SEARCH).apply {
            putExtra(MediaStore.EXTRA_MEDIA_FOCUS, "vnd.android.cursor.item/*")
            putExtra(SearchManager.QUERY, query)
            addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
        }
        if (mediaIntent.resolveActivity(pm) != null) {
            try {
                ctx.startActivity(mediaIntent)
                say("تمام، بشغللك $query")
                return
            } catch (_: Exception) { }
        }
        openUrl("https://www.youtube.com/results?search_query=${Uri.encode(query)}")
        say("فتحتلك يوتيوب على $query، دوس على الأغنية اللي عايزها")
    }

    private fun installApp(name: String) {
        if (name.isBlank()) {
            say("عايز تنزل تطبيق إيه؟ قول مثلاً: نزل تطبيق تيك توك")
            return
        }
        val market = Intent(Intent.ACTION_VIEW, Uri.parse("market://search?q=${Uri.encode(name)}&c=apps"))
            .addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
        try {
            ctx.startActivity(market)
        } catch (_: ActivityNotFoundException) {
            openUrl("https://play.google.com/store/search?q=${Uri.encode(name)}&c=apps")
        }
        say("فتحتلك بلاي ستور على $name. اختار التطبيق ودوس تثبيت")
    }

    // ---------- فتح التطبيقات ----------
    private fun openApp(name: String) {
        if (name.isBlank()) { say("تفتح إيه؟ قول اسم التطبيق"); return }
        val special = when (name) {
            "الكاميرا", "كاميرا" -> Intent(MediaStore.ACTION_IMAGE_CAPTURE)
            "الاعدادات", "اعدادات", "الضبط" -> Intent(Settings.ACTION_SETTINGS)
            "الواي فاي", "واي فاي" -> Intent(Settings.ACTION_WIFI_SETTINGS)
            "البلوتوث", "بلوتوث" -> Intent(Settings.ACTION_BLUETOOTH_SETTINGS)
            "الاتصال", "الهاتف", "التليفون" -> Intent(Intent.ACTION_DIAL)
            "المنبه", "المنبهات" -> Intent(AlarmClock.ACTION_SHOW_ALARMS)
            else -> null
        }
        if (special != null) { launch(special, "تمام، فتحت $name"); return }

        val found = findLaunchIntent(name)
        if (found != null) { launch(found, pick("تمام، فتحت $name", "اتفضل $name", "حاضر، $name اتفتح")); return }

        if (name.contains(".") && !name.contains(" ")) {
            openUrl("https://$name")
            say("فتحتلك موقع $name")
            return
        }
        say("مش لاقي $name على موبايلك. لو عايزني أنزله قول: نزل تطبيق $name")
    }

    private fun findLaunchIntent(name: String): Intent? {
        val n = Commands.norm(name)
        if (n.isBlank()) return null
        appAliases.entries.firstOrNull { Commands.norm(it.key) == n }?.let { e ->
            pm.getLaunchIntentForPackage(e.value)?.let { return it }
        }
        systemCategories.entries.firstOrNull { Commands.norm(it.key) == n }?.let { e ->
            try {
                val i = Intent.makeMainSelectorActivity(Intent.ACTION_MAIN, e.value)
                if (i.resolveActivity(pm) != null) return i
            } catch (_: Exception) { }
        }
        val main = Intent(Intent.ACTION_MAIN).addCategory(Intent.CATEGORY_LAUNCHER)
        val apps = pm.queryIntentActivities(main, 0)
        val match = apps.firstOrNull { Commands.norm(it.loadLabel(pm).toString()) == n }
            ?: apps.firstOrNull { n.length >= 3 && Commands.norm(it.loadLabel(pm).toString()).contains(n) }
        return match?.let { pm.getLaunchIntentForPackage(it.activityInfo.packageName) }
    }

    private fun launch(intent: Intent, ok: String, fail: String = "معرفتش أفتحه على الجهاز ده.") {
        try {
            intent.addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
            ctx.startActivity(intent)
            say(ok)
        } catch (_: Exception) {
            say(fail)
        }
    }

    private fun openUrl(url: String) {
        try {
            ctx.startActivity(Intent(Intent.ACTION_VIEW, Uri.parse(url)).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK))
        } catch (_: Exception) {
            say("مش قادر أفتح الرابط على الجهاز.")
        }
    }

    private fun pick(vararg options: String) = options.random()
}
