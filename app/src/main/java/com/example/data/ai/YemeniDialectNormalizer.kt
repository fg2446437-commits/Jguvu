package com.example.data.ai

object YemeniDialectNormalizer {

    private val DIALECT_MAPPINGS = listOf(
        // Desires / Requests (Yemeni Sana'ani, Ta'izzi, Adeni, Gulf)
        Regex("""\b(اشتي|اشتيك|نشتي|مشتي|ابي|ابغى|ابغا|ودي|بدي|محتاج|عايز|عاوز)\b""") to "اريد",
        // Visual / Check / Show (Sana'ani "ابسر", Common "شوف", "شيك")
        Regex("""\b(ابسر\s*لي|ابسر|شوف\s*لي|شوف|شيك\s*لي|شيك|شاهد|طالع)\b""") to "انظر",
        // Do / Make / Fix ("صلح لي", "سو لي", "افعل لي", "اعمل لي", "دبر لي")
        Regex("""\b(صلح\s*لي|صلح|سو\s*لي|سوي\s*لي|سو|سوي|افعل\s*لي|افعل|اعمل\s*لي|اعمل|دبر\s*لي|دبر)\b""") to "اصنع",
        // Interrogatives ("ايش", "مو", "شنو", "وش", "شو", "شكو")
        Regex("""\b(ايش|وش|شو|شنو|مو|شكو|ايش هو|وش هو|شنهو)\b""") to "ماذا",
        // How-to ("كيف اسوي", "كيف افعل", "كيف اعمل", "شلون اسوي", "ازاي اعمل")
        Regex("""\b(كيف\s*(اسوي|افعل|اعمل|اسويها|افعلها|اعملها)|شلون\s*اسوي|ازاي\s*اعمل)\b""") to "كيف اصنع",
        // Calculation inquiry ("كم يطلع", "كم بيطلع", "كم يسوى", "كم يكلف", "كم يطلع لي")
        Regex("""\b(كم\s*(يطلع|بيطلع|يسوى|يساوي|يكلف|يصفي|بايرجع))\b""") to "كم الناتج",
        // Yemeni vocative / friendly honorifics ("يا خبير", "يا حبيب", "يا غالي", "يا صاحبي", "يا ذيب")
        Regex("""\b(يا\s*(خبير|حبيب|غالي|صاحبي|ذيب|مدير|رئيس|طيب|باشا|كابتن|اصيل))\b""") to "",
        // Yemeni affirmations ("سابر", "حالي", "ناهي", "قوة", "ماشي الحال", "تمام يا خبير")
        Regex("""\b(سابر|حالي\s*قوي|ناهي|قوه|كفو|ميه\s*ميه|فل\s*الفل)\b""") to "ممتاز"
    )

    fun cleanAndNormalize(input: String): String {
        var text = normalizeDigitsAndPunctuation(input.trim())
        text = normalizeArabicLetters(text)

        for ((regex, replacement) in DIALECT_MAPPINGS) {
            text = text.replace(regex, replacement)
        }

        return text.replace(Regex("""\s+"""), " ").trim()
    }

    fun normalizeArabicLetters(input: String): String {
        val sb = StringBuilder(input.length)
        for (ch in input.lowercase()) {
            when (ch) {
                in '\u064B'..'\u065F', '\u0670', '\u0640' -> Unit // strip tashkeel & tatweel
                'أ', 'إ', 'آ', 'ٱ' -> sb.append('ا')
                'ة' -> sb.append('ه')
                'ى' -> sb.append('ي')
                'ؤ' -> sb.append('و')
                'ئ' -> sb.append('ي')
                else -> sb.append(ch)
            }
        }
        return sb.toString()
    }

    fun normalizeDigitsAndPunctuation(input: String): String {
        val sb = StringBuilder(input.length)
        for (ch in input) {
            when (ch) {
                in '٠'..'٩' -> sb.append(('0'.code + (ch.code - '٠'.code)).toChar())
                in '۰'..'۹' -> sb.append(('0'.code + (ch.code - '۰'.code)).toChar())
                '٫' -> sb.append('.')
                '٪' -> sb.append('%')
                '،' -> sb.append(' ')
                else -> sb.append(ch)
            }
        }
        return sb.toString()
    }

    fun isFriendlyGreeting(normalized: String): Boolean {
        val s = normalized
        return s.hasAny(
            "سلام", "السلام عليكم", "صباح الخير", "مساء الخير",
            "حياك", "حياك الله", "هلا", "اهلين", "مرحبا", "مراحب",
            "كيف حالك", "شلونك", "اخبارك", "كيفك", "كيف الامور",
            "قواك الله", "الله يقويك", "صبحك بالخير", "مساك بالخير",
            "شخبارك", "علومك", "شخبارك يا خبير"
        )
    }

    private fun String.hasAny(vararg words: String): Boolean =
        words.any { this.contains(it) }
}
