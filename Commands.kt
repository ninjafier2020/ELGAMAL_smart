package com.algamal.smart

/** تحليل الأوامر المصرية لنوايا واضحة. منفصل عن الواجهة عشان يتختبر بسهولة. */
sealed class Intent2 {
    data class Install(val app: String) : Intent2()
    data class PlaySong(val query: String) : Intent2()
    data class OpenApp(val name: String) : Intent2()
    data class YouTube(val query: String) : Intent2()
    data class Search(val query: String) : Intent2()
    data class Alarm(val hour: Int, val minute: Int) : Intent2()
    data class Timer(val seconds: Int) : Intent2()
    object AlarmNoTime : Intent2()
    object ShowAlarms : Intent2()
    object OpenBrowser : Intent2()
    object Greeting : Intent2()
    object Thanks : Intent2()
    object WhoAreYou : Intent2()
    data class Unknown(val text: String) : Intent2()
}

object Commands {
    fun norm(s: String): String = s.lowercase()
        .replace(Regex("[\\u064B-\\u0652\\u0640]"), "")
        .replace('أ', 'ا').replace('إ', 'ا').replace('آ', 'ا')
        .replace('ى', 'ي').replace('ة', 'ه')
        .replace(Regex("\\s+"), " ").trim()

    private val installVerbs = listOf("نزلي", "نزل", "حملي", "حمل", "ثبتلي", "ثبت", "نزّل")
    private val playVerbs = listOf("شغللي", "شغلي", "شغل", "سمعني", "سمعنا", "اسمع")
    private val openVerbs = listOf("افتحلي", "افتح", "فتحلي", "فتح", "روح على", "وديني على")
    private val searchVerbs = listOf(
        "ابحثلي عن", "ابحث عن", "دورلي على", "دور لي على", "دور على", "دورلي عن",
        "دور عن", "سيرش عن", "سيرش", "جوجل", "ابحث"
    )
    private val fillers = listOf(
        "تطبيق", "برنامج", "لعبه", "اغنيه", "الاغنيه", "اغاني", "اغنية", "مزيكا", "موسيقي",
        "لي ", "ليا ", "من فضلك", "لو سمحت", "يا جمل", "يا الجمل"
    )

    private fun stripPrefix(text: String, verbs: List<String>): String? {
        for (v in verbs.sortedByDescending { it.length }) {
            val nv = norm(v)
            if (text == nv) return ""
            if (text.startsWith("$nv ")) return text.removePrefix("$nv ").trim()
        }
        return null
    }

    private fun clean(s: String): String {
        var r = " $s "
        for (f in fillers) r = r.replace(" ${norm(f).trim()} ", " ")
        return r.replace(Regex("\\s+"), " ").trim()
    }


    // ---------- أرقام بالمصري ----------
    private val numWords: Map<String, Int> = mapOf(
        "واحده" to 1, "واحد" to 1, "اتنين" to 2, "اثنين" to 2, "تلاته" to 3, "ثلاثه" to 3,
        "اربعه" to 4, "خمسه" to 5, "سته" to 6, "سبعه" to 7, "تمانيه" to 8, "ثمانيه" to 8,
        "تسعه" to 9, "عشره" to 10, "احداشر" to 11, "حداشر" to 11, "اتناشر" to 12, "اتنعشر" to 12,
        "خمستاشر" to 15, "عشرين" to 20, "تلاتين" to 30, "اربعين" to 40, "خمسين" to 50, "ستين" to 60
    )

    private fun arabicDigits(s: String): String {
        val sb = StringBuilder()
        for (c in s) sb.append(if (c in '\u0660'..'\u0669') ('0' + (c - '\u0660')) else c)
        return sb.toString()
    }

    private fun toNum(tok: String): Int? = tok.toIntOrNull() ?: numWords[tok]

    data class Clock(val hour: Int, val minute: Int, val pm: Boolean?, val night: Boolean)

    fun parseClock(n: String): Clock? {
        var h: Int
        var m = 0
        val rest: String
        val colon = Regex("(\\d{1,2})[:.](\\d{2})").find(n)
        if (colon != null) {
            h = colon.groupValues[1].toInt()
            m = colon.groupValues[2].toInt()
            rest = ""
        } else {
            val src: Pair<String, String> =
                Regex("الساعه\\s+(\\S+)(.*)").find(n)?.let { it.groupValues[1] to it.groupValues[2] }
                    ?: Regex("(\\d{1,2})(.*)").find(n)?.let { it.groupValues[1] to it.groupValues[2] }
                    ?: return null
            h = toNum(src.first) ?: return null
            rest = src.second.trim()
            when {
                rest.startsWith("ونص") || rest.startsWith("و نص") -> m = 30
                rest.startsWith("وربع") || rest.startsWith("و ربع") -> m = 15
                rest.startsWith("وتلت") || rest.startsWith("و تلت") -> m = 20
                rest.startsWith("الا ربع") -> { h -= 1; m = 45 }
                rest.startsWith("الا تلت") -> { h -= 1; m = 40 }
                else -> Regex("^و\\s*(\\S+)").find(rest)?.let { mm ->
                    toNum(mm.groupValues[1])?.let { if (it in 1..59) m = it }
                }
            }
            if (h == 0 && (rest.startsWith("الا"))) h = 12
        }
        if (h !in 0..24 || m !in 0..59) return null
        val pmWords = listOf("مساء", "بليل", "العصر", "عصرا", "الظهر", "ضهرا", "المغرب", "العشا", "بعد الظهر")
        val amWords = listOf("صباح", "الصبح", "فجر", "الفجر", "الصبحيه")
        val pm = when {
            pmWords.any { n.contains(it) } -> true
            amWords.any { n.contains(it) } -> false
            else -> null
        }
        return Clock(h, m, pm, n.contains("بليل") || n.contains("منتصف الليل"))
    }

    /** يحوّل الساعة المنطوقة لساعة 24. من غير تحديد صباح/مساء بياخد أقرب ميعاد جاي. */
    fun resolveHour(c: Clock): Int {
        val h = c.hour
        if (h > 12) return h % 24
        if (c.pm == true) return if (h == 12) (if (c.night) 0 else 12) else h + 12
        if (c.pm == false) return if (h == 12) 0 else h
        val now = java.util.Calendar.getInstance()
        val nowMin = now.get(java.util.Calendar.HOUR_OF_DAY) * 60 + now.get(java.util.Calendar.MINUTE)
        val a = (h % 12) * 60 + c.minute
        val p = a + 720
        fun delta(t: Int) = ((t - nowMin) % 1440 + 1440) % 1440
        return if (delta(a) <= delta(p)) h % 12 else h % 12 + 12
    }

    fun parseDuration(src: String): Int? {
        var t = src
        var total = 0
        var found = false
        val specials = listOf(
            "ساعه ونص" to 5400, "ساعه وربع" to 4500, "ساعتين" to 7200, "ربع ساعه" to 900,
            "نص ساعه" to 1800, "نصف ساعه" to 1800, "تلت ساعه" to 1200, "دقيقتين" to 120, "ثانيتين" to 2
        )
        for ((k, v) in specials) if (t.contains(k)) { total += v; found = true; t = t.replace(k, " ") }
        val words = numWords.keys.sortedByDescending { it.length }.joinToString("|")
        val rx = Regex("(\\d+|$words)\\s*(ساعات|ساعه|دقايق|دقيقه|ثواني|ثانيه)")
        for (mt in rx.findAll(t)) {
            val v = toNum(mt.groupValues[1]) ?: continue
            total += when (mt.groupValues[2]) {
                "ساعات", "ساعه" -> v * 3600
                "دقايق", "دقيقه" -> v * 60
                else -> v
            }
            found = true
        }
        if (!found && Regex("(^|\\s)ساعه(\\s|$)").containsMatchIn(t)) { total = 3600; found = true }
        return if (found && total > 0) total else null
    }

    private fun parseAlarmOrTimer(n: String): Intent2? {
        val isAlarmWord = n.contains("منبه") || n.startsWith("صحيني") || n.contains("صحيني")
        val isTimerWord = n.contains("تايمر") || n.contains("مؤقت") || n.startsWith("فكرني")
        if (!isAlarmWord && !isTimerWord) return null

        if (isAlarmWord && (n.contains("الغي") || n.contains("امسح") || n.contains("وريني") ||
                    n.contains("اعرض") || n.contains("المنبهات"))) return Intent2.ShowAlarms

        // "بعد X" (مدة نسبية)
        val afterIdx = n.indexOf("بعد ")
        if (afterIdx >= 0 && !n.contains("بعد الظهر")) {
            val secs = parseDuration(n.substring(afterIdx + 4))
            if (secs != null) {
                if (isTimerWord && !n.contains("منبه")) return Intent2.Timer(secs)
                val cal = java.util.Calendar.getInstance().apply { add(java.util.Calendar.SECOND, secs) }
                return Intent2.Alarm(cal.get(java.util.Calendar.HOUR_OF_DAY), cal.get(java.util.Calendar.MINUTE))
            }
        }
        if (isTimerWord && !n.contains("منبه")) {
            parseDuration(n)?.let { return Intent2.Timer(it) }
        }
        val clock = parseClock(arabicDigits(n))
        if (clock != null) return Intent2.Alarm(resolveHour(clock), clock.minute)
        return if (isAlarmWord) Intent2.AlarmNoTime else Intent2.Unknown(n)
    }

    fun parse(raw: String): Intent2 {
        val n = arabicDigits(norm(raw))
        if (n.isBlank()) return Intent2.Unknown(raw)

        parseAlarmOrTimer(n)?.let { return it }

        stripPrefix(n, installVerbs)?.let { return Intent2.Install(clean(it)) }

        stripPrefix(n, playVerbs)?.let { rest ->
            val q = clean(rest.replace(Regex("\\s*(علي|على) (اليوتيوب|يوتيوب)$"), ""))
            // "شغل واتساب" ممكن يبقى تطبيق، فنرجّعها PlaySong ونسيب الواجهة تحدد
            return Intent2.PlaySong(q)
        }

        stripPrefix(n, openVerbs)?.let { rest ->
            val r = clean(rest)
            return when {
                r == "المتصفح" || r == "متصفح" || r == "الانترنت" || r == "النت" -> Intent2.OpenBrowser
                else -> Intent2.OpenApp(r)
            }
        }

        if (n.contains("يوتيوب")) {
            val q = clean(n.replace(Regex(".*يوتيوب"), "").replace("ابحث عن", "").replace("دور على", ""))
            return Intent2.YouTube(q)
        }

        stripPrefix(n, searchVerbs)?.let { return Intent2.Search(clean(it)) }

        return when {
            n.contains("ازيك") || n.contains("اهلا") || n.contains("مرحبا") ||
                n.contains("صباح") || n.contains("مساء") || n.contains("سلام عليكم") -> Intent2.Greeting
            n.contains("شكرا") || n.contains("تسلم") || n.contains("متشكر") -> Intent2.Thanks
            n.contains("انت مين") || n.contains("اسمك ايه") || n.contains("انت ايه") -> Intent2.WhoAreYou
            else -> Intent2.Unknown(raw)
        }
    }
}
