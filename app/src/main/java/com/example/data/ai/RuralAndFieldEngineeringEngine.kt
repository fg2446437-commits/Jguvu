package com.example.data.ai

import kotlin.math.PI
import kotlin.math.ceil
import kotlin.math.roundToInt
import kotlin.math.roundToLong
import kotlin.math.abs

/**
 * محرك المعرفة والحسابات الهندسية والزراعية والميدانية لخدمة العمل الريفي والشركات بدون إنترنت.
 * يشمل: مساحة الأراضي اليمنية والعربية، منظومات الضخ والطاقة الشمسية، المولدات والوقود،
 * خزانات المياه والإنشاءات، تخطيط الري والتسميد والأعلاف، وصيانة المعدات الريفية.
 */
object RuralAndFieldEngineeringEngine {

    private val NUM_REGEX = Regex("""-?\d+(?:\.\d+)?""")

    fun trySolvePriorityDomainCalculators(rawInput: String, qNorm: String, dialectNorm: String): String? {
        if (rawInput.length >= 220) return null
        val merged = "$qNorm $dialectNorm"
        trySolveRuralLandConversion(rawInput, merged)?.let { return it }
        trySolveSolarWaterPump(rawInput, merged)?.let { return it }
        trySolveOffGridSolarSystem(rawInput, merged)?.let { return it }
        trySolveDieselGenerator(rawInput, merged)?.let { return it }
        return null
    }

    fun tryAnswer(rawInput: String, qNorm: String, dialectNorm: String): String? {
        val merged = "$qNorm $dialectNorm"

        // 1. الحسابات الهندسية والميدانية ذات الأرقام المحددة
        trySolveRuralLandConversion(rawInput, merged)?.let { return it }
        trySolveSolarWaterPump(rawInput, merged)?.let { return it }
        trySolveOffGridSolarSystem(rawInput, merged)?.let { return it }
        trySolveDieselGenerator(rawInput, merged)?.let { return it }
        trySolveWaterTankCapacity(rawInput, merged)?.let { return it }
        trySolveConcreteAndMasonry(rawInput, merged)?.let { return it }
        trySolveFleetFuelCost(rawInput, merged)?.let { return it }
        trySolveAgriculturalDosage(rawInput, merged)?.let { return it }

        // 2. الأدلة الاسترشادية العملية للريف والميدان وإدارة المنشآت
        tryAnswerFieldSopsAndGuides(merged)?.let { return it }

        return null
    }

    // -------------------------------------------------------------------------
    // 1. التحويلات الزراعية والمساحات الريفية (لبنة، معاد، قصبة، فدان، هكتار)
    // -------------------------------------------------------------------------

    private data class LandUnit(
        val key: String,
        val display: String,
        val sqMeters: Double
    )

    private val LAND_UNITS = listOf(
        "هكتار" to LandUnit("ha", "هكتار", 10_000.0),
        "فدان" to LandUnit("feddan", "فدان", 4_200.83),
        "معاد" to LandUnit("maad", "معاد", 4_356.0),
        "لبنه عشاري" to LandUnit("libnah", "لبنة عشاري (44.44 م²)", 44.4444),
        "لبنه" to LandUnit("libnah", "لبنة عشاري (44.44 م²)", 44.4444),
        "لبن" to LandUnit("libnah", "لبنة عشاري (44.44 م²)", 44.4444),
        "قصبه" to LandUnit("qasabah", "قصبة مربعة (23.04 م²)", 23.04),
        "بالمتر المربع" to LandUnit("m2", "م²", 1.0),
        "المتر المربع" to LandUnit("m2", "م²", 1.0),
        "متر مربع" to LandUnit("m2", "م²", 1.0),
        "م2" to LandUnit("m2", "م²", 1.0)
    )

    fun trySolveRuralLandConversion(raw: String, mergedNorm: String): String? {
        val hasRuralUnit = mergedNorm.contains("لبن") || mergedNorm.contains("معاد") ||
            mergedNorm.contains("قصبه") || mergedNorm.contains("فدان") || mergedNorm.contains("هكتار")
        if (!hasRuralUnit) return null
        val nums = extractNumbers(raw)
        if (nums.size != 1) return null
        val qty = nums[0]
        if (qty <= 0.0) return null

        val normalizedRaw = LocalGeminiEngine.normalizeArabic(raw)
        val found = LAND_UNITS.mapNotNull { (tok, unit) ->
            val idx = normalizedRaw.indexOf(tok)
            if (idx >= 0) idx to unit else null
        }.sortedBy { it.first }.map { it.second }.distinctBy { it.key }

        if (found.isEmpty()) return null
        val from = found.first()
        val totalSqMeters = qty * from.sqMeters
        val target = found.getOrNull(1)

        return buildString {
            appendLine("حساب المساحة الريفية والزراعية لـ ${fmt(qty)} ${from.display}:")
            if (target != null) {
                val converted = totalSqMeters / target.sqMeters
                appendLine("• الناتج المحوَّل: ${fmt(converted)} ${target.display}")
                appendLine()
            }
            appendLine("• بالمتر المربع: ${fmt(totalSqMeters)} م²")
            appendLine("• باللبنة العشاري (44.44 م²): ${fmt(totalSqMeters / 44.4444)} لبنة")
            appendLine("• بالمعاد: ${fmt(totalSqMeters / 4_356.0)} معاد")
            appendLine("• بالفدان: ${fmt(totalSqMeters / 4_200.83)} فدان")
            appendLine("• بالهكتار: ${fmt(totalSqMeters / 10_000.0)} هكتار")
            val dailyDripWaterM3 = (totalSqMeters * 4.5) / 1_000.0
            append("• تقدير احتياج الري المتوسط (4.5 مم/يوم): ≈ ${fmt(dailyDripWaterM3)} م³ يومياً (${fmt(dailyDripWaterM3 * 1000.0)} لتر).")
        }
    }

    // -------------------------------------------------------------------------
    // 2. منظومة الغطاس والطاقة الشمسية للآبار الريفية
    // -------------------------------------------------------------------------

    private fun trySolveSolarWaterPump(raw: String, mergedNorm: String): String? {
        val isPumpTopic = mergedNorm.hasAny("غطاس", "مضخه", "طرمبه", "بئر", "ضخ المياه", "رفع الماء")
        if (!isPumpTopic) return null
        val nums = extractNumbers(raw)
        if (nums.isEmpty()) return null

        // حاول التقاط العمق/الرفع وكمية الماء اليومية (م³ أو لتر أو برميل)
        val depthMatch = Regex("""(?:عمق|رفع|ارتفاع|بئر|طول\s+المواسير)\s*[:=]?\s*(\d+(?:\.\d+)?)""")
            .find(LocalGeminiEngine.normalizeArabic(raw))?.groupValues?.getOrNull(1)?.toDoubleOrNull()
        val flowMatch = Regex("""(\d+(?:\.\d+)?)\s*(?:متر\s*مكعب|م3|كوب|الف\s*لتر|لتر|برميل)""")
            .find(LocalGeminiEngine.normalizeArabic(raw))?.groupValues?.getOrNull(1)?.toDoubleOrNull()

        val headMeters = (depthMatch ?: nums.firstOrNull { it in 5.0..400.0 } ?: nums.first()).coerceAtLeast(5.0)
        var dailyVolumeM3 = flowMatch ?: nums.getOrNull(1) ?: 40.0
        if (mergedNorm.contains("لتر") && dailyVolumeM3 > 500.0) {
            dailyVolumeM3 /= 1000.0
        } else if (mergedNorm.contains("برميل")) {
            dailyVolumeM3 *= 0.2
        }
        dailyVolumeM3 = dailyVolumeM3.coerceIn(1.0, 2_000.0)

        val sunHours = 5.5
        // الطاقة الهيدروليكية اليومية (كيلوواط ساعة) = (الحجم م³ × الرفع متر) / 367
        val hydraulicKwh = (dailyVolumeM3 * headMeters) / 367.0
        // كفاءة المجموعة (مضخة + انفرتر + هبوط حرارة وفقد كابلات) ≈ 0.58
        val requiredPvKwp = (hydraulicKwh / sunHours) / 0.58
        val recommendedPumpKw = ((dailyVolumeM3 / sunHours) * headMeters / 367.0) / 0.62
        val recommendedPumpHp = recommendedPumpKw * 1.341
        val panelCount550W = ceil((requiredPvKwp * 1000.0) / 550.0).toInt().coerceAtLeast(1)

        return buildString {
            appendLine("حساب منظومة الغطاس والطاقة الشمسية الميدانية:")
            appendLine("• المعطيات: تصريف يومي ${fmt(dailyVolumeM3)} م³ على رفع كلي ${fmt(headMeters)} متر (بمتوسط 5.5 ساعة شمس).")
            appendLine("• قدرة الغطاس المقترحة: ≈ ${fmt(recommendedPumpKw)} كيلوواط (أي قرابة ${fmt(recommendedPumpHp)} حصان).")
            appendLine("• مصفوفة الألواح الشمسية المطلوبة: ≈ ${fmt(requiredPvKwp)} كيلوواط ذروة (${fmt(requiredPvKwp * 1000.0)} واط).")
            appendLine("• عدد الألواح (قدرة 550 واط للّوح): $panelCount550W لوحاً شمسياً.")
            appendLine("• انفرتر الضخ (VFD): يُنصح بقدرة أكبر بـ 25% من قدرة الغطاس (≈ ${fmt(recommendedPumpKw * 1.25)} كيلوواط).")
            append("تنبيه ميداني: احسب فقد الاحتكاك بزيادة 10% على الرفع العمودي واستخدم كابلات نحاسية مناسبة لتقليل الهبوط.")
        }
    }

    // -------------------------------------------------------------------------
    // 3. حساب منظومة الطاقة الشمسية للمكاتب الميدانية أو البيوت الريفية
    // -------------------------------------------------------------------------

    private fun trySolveOffGridSolarSystem(raw: String, mergedNorm: String): String? {
        val isSolarTopic = mergedNorm.hasAny("طاقه شمسيه", "الواح", "لوح شمسي", "انفرتر", "بطاريه", "بطاريات")
        if (!isSolarTopic || mergedNorm.hasAny("غطاس", "مضخه", "بئر")) return null
        val nums = extractNumbers(raw)
        if (nums.isEmpty()) return null

        val loadWatts = when {
            mergedNorm.contains("كيلو") || mergedNorm.contains("kw") -> nums[0] * 1000.0
            nums[0] <= 20.0 -> nums[0] * 1000.0 // مثل: منظومة 5 كيلوواط
            else -> nums[0]
        }.coerceIn(50.0, 200_000.0)

        val hoursPerDay = nums.getOrNull(1)?.takeIf { it in 1.0..24.0 } ?: 8.0
        val dailyWh = loadWatts * hoursPerDay
        val arrayWp = (dailyWh / (5.2 * 0.78))
        val panelCount550W = ceil(arrayWp / 550.0).toInt().coerceAtLeast(1)
        val systemVoltage = when {
            loadWatts <= 1200.0 -> 12
            loadWatts <= 3500.0 -> 24
            else -> 48
        }
        // ليثيوم بعمق تفريغ 80% أو رصاص-حمض بعمق تفريغ 50%
        val batteryKwhLithium = (dailyWh / 1000.0) / 0.80
        val ahRequired = (batteryKwhLithium * 1000.0) / systemVoltage

        return buildString {
            appendLine("تقدير منظومة الطاقة الشمسية المستقلة:")
            appendLine("• الحمل المستمر: ${fmt(loadWatts)} واط لمدة ${fmt(hoursPerDay)} ساعات/يوم = ${fmt(dailyWh / 1000.0)} كيلوواط·ساعة يومياً.")
            appendLine("• الانفرتر المقترح: نظام ${systemVoltage} فولت بقدرة لا تقل عن ${fmt(loadWatts * 1.35)} واط (موجة نقية Pure Sine).")
            appendLine("• الألواح المطلوبة: ≈ ${fmt(arrayWp)} واط (${panelCount550W} لوح × 550 واط).")
            appendLine("• سعة التخزين (بطاريات ليثيوم 80% DoD): ≈ ${fmt(batteryKwhLithium)} ك.و.س (حوالي ${fmt(ahRequired)} أمبير-ساعة على ${systemVoltage} فولت).")
            append("• لو بطاريات أنبوبية/جل (50% DoD): ضاعف السعة إلى ≈ ${fmt((dailyWh / 1000.0) / 0.5)} ك.و.س.")
        }
    }

    // -------------------------------------------------------------------------
    // 4. مولدات الديزل والبنزين (القدرة، الاستهلاك بالساعة، وساعات التشغيل)
    // -------------------------------------------------------------------------

    private fun trySolveDieselGenerator(raw: String, mergedNorm: String): String? {
        if (!mergedNorm.hasAny("مولد", "ماطور", "جنريتر", "كيلو فولت", "kva")) return null
        val nums = extractNumbers(raw)
        if (nums.isEmpty()) return null

        val kva = nums[0].coerceIn(1.0, 2000.0)
        val kwPrime = kva * 0.8
        val loadFactor = if (nums.size >= 2 && nums[1] in 10.0..100.0) nums[1] / 100.0 else 0.75
        // متوسط استهلاك الديزل للمولد ≈ 0.27 لتر لكل كيلوواط فعلي في الساعة
        val litersPerHour = (kwPrime * loadFactor) * 0.27
        val fuelTankLiters = nums.firstOrNull { it >= 20.0 && it != kva }
        val runtimeHours = fuelTankLiters?.let { it / litersPerHour }

        return buildString {
            appendLine("تحليل تشغيل المولد الكهربائي (${fmt(kva)} KVA):")
            appendLine("• القدرة الفعلية (عامل قدرة 0.8): ${fmt(kwPrime)} كيلوواط.")
            appendLine("• عند نسبة تحميل ${fmt(loadFactor * 100)}% (${fmt(kwPrime * loadFactor)} كيلوواط):")
            appendLine("• استهلاك الديزل التقديري: ≈ ${fmt(litersPerHour)} لتر/ساعة (≈ ${fmt(litersPerHour * 8.0)} لتر لوردية 8 ساعات).")
            if (runtimeHours != null) {
                appendLine("• كمية الوقود (${fmt(fuelTankLiters)} لتر) تكفي قرابة ${fmt(runtimeHours)} ساعة تشغيل متواصل.")
            }
            append("توصية: حافظ على التحميل بين 60%–80% وتغيير الزيت والفلاتر كل 200–250 ساعة تشغيل.")
        }
    }

    // -------------------------------------------------------------------------
    // 5. خزانات المياه والبرك الزراعية (م³، لتر، وعدد البراميل)
    // -------------------------------------------------------------------------

    private fun trySolveWaterTankCapacity(raw: String, mergedNorm: String): String? {
        if (!mergedNorm.hasAny("خزان", "بركه", "صهريج", "حوض مياه")) return null
        val nums = extractNumbers(raw)
        if (nums.size < 2) return null

        val isCylindrical = mergedNorm.hasAny("دايري", "اسطواني", "قطر") && nums.size == 2
        val volumeM3 = if (isCylindrical) {
            val radius = nums[0] / 2.0
            val height = nums[1]
            PI * radius * radius * height
        } else if (nums.size >= 3) {
            nums[0] * nums[1] * nums[2]
        } else {
            return null
        }
        if (volumeM3 <= 0.0) return null
        val liters = volumeM3 * 1000.0
        val barrels200L = liters / 200.0

        return buildString {
            appendLine("سعة الخزان / البركة المائية:")
            appendLine("• الحجم الهندسي: ${fmt(volumeM3)} متر مكعب (م³)")
            appendLine("• السعة باللتر: ${fmt(liters)} لتر")
            append("• يعادل تقريباً: ${fmt(barrels200L)} برميل (سعة 200 لتر).")
        }
    }

    // -------------------------------------------------------------------------
    // 6. تقدير الخرسانة والإسمنت والبلوك للبناء الريفي والميداني
    // -------------------------------------------------------------------------

    private fun trySolveConcreteAndMasonry(raw: String, mergedNorm: String): String? {
        val isConcrete = mergedNorm.hasAny("خرسانه", "صبه", "باطون", "اسمنت")
        val isWall = mergedNorm.hasAny("بلوك", "بلك", "طوب", "جدار")
        if (!isConcrete && !isWall) return null
        val nums = extractNumbers(raw)
        if (nums.isEmpty()) return null

        if (isWall && nums.size >= 2) {
            val length = nums[0]
            val height = nums[1]
            val area = length * height
            // البلوك العادي 20×40 سم ≈ 12.5 بلوكة لكل م² مع فاقد طفيف -> 13 بلوكة
            val blocksCount = ceil(area * 12.8).toInt()
            val mortarCementBags = ceil(area * 0.14).toInt().coerceAtLeast(1)
            return buildString {
                appendLine("تقدير مواد بناء الجدار (${fmt(length)}م × ${fmt(height)}م = ${fmt(area)} م²):")
                appendLine("• عدد البلوك التقريبي (مقاس 40×20 سم): $blocksCount بلوكة (تشمل هامش هدر 3%).")
                append("• الإسمنت للمونة (البلاط/الخلطة): ≈ $mortarCementBags كيس (50 كجم) + رمل ≈ ${fmt(area * 0.025)} م³.")
            }
        }

        if (isConcrete) {
            val volM3 = when {
                nums.size >= 3 -> nums[0] * nums[1] * nums[2]
                else -> nums[0]
            }
            if (volM3 <= 0.0) return null
            // خلطة 1:2:4 قياسية (350 كجم/م³ = 7 أكياس إسمنت لكل م³)
            val cementBags = ceil(volM3 * 7.0).toInt()
            val sandM3 = volM3 * 0.45
            val gravelM3 = volM3 * 0.90
            val waterLiters = volM3 * 175.0
            return buildString {
                appendLine("كميات الخرسانة التقديرية لـ ${fmt(volM3)} متر مكعب (خلطة قياسية 350 كجم/م³):")
                appendLine("• الإسمنت: $cementBags كيس (وزن 50 كجم للكيس)")
                appendLine("• الرمل النظيف (النيس): ${fmt(sandM3)} م³")
                appendLine("• الكري / الحصى: ${fmt(gravelM3)} م³")
                append("• ماء الخلط التقريبي: ${fmt(waterLiters)} لتر (قلّل الماء للمتانة واضغط بالهزاز ورش 7 أيام).")
            }
        }
        return null
    }

    // -------------------------------------------------------------------------
    // 7. كفاءة وقود المركبات الميدانية (كم، لتر، تكلفة الرحلة)
    // -------------------------------------------------------------------------

    private fun trySolveFleetFuelCost(raw: String, mergedNorm: String): String? {
        if (!mergedNorm.hasAny("وقود", "بنزين", "بترول", "ديزل", "سياره", "دباب", "رحله ميدانيه")) return null
        val nums = extractNumbers(raw)
        if (nums.size < 2) return null

        val distanceKm = nums[0]
        val litersUsed = nums[1]
        if (distanceKm <= 0.0 || litersUsed <= 0.0) return null

        val kmPerLiter = distanceKm / litersUsed
        val litersPer100Km = (litersUsed / distanceKm) * 100.0
        val unitPrice = nums.getOrNull(2)

        return buildString {
            appendLine("تحليل استهلاك الوقود للمركبة الميدانية:")
            appendLine("• المسافة المقطوعة: ${fmt(distanceKm)} كم | الوقود المستهلك: ${fmt(litersUsed)} لتر")
            appendLine("• معدل الكفاءة: ${fmt(kmPerLiter)} كم/لتر (أي ${fmt(litersPer100Km)} لتر لكل 100 كم).")
            if (unitPrice != null && unitPrice > 0.0) {
                val totalCost = litersUsed * unitPrice
                val costPerKm = totalCost / distanceKm
                append("• إجمالي تكلفة الوقود: ${fmt(totalCost)} (بتكلفة ${fmt(costPerKm)} لكل كيلومتر).")
            }
        }
    }

    // -------------------------------------------------------------------------
    // 8. حساب جرعات السماد والبذور والأعلاف
    // -------------------------------------------------------------------------

    private fun trySolveAgriculturalDosage(raw: String, mergedNorm: String): String? {
        if (!mergedNorm.hasAny("سماد", "يوريا", "دعس", "بذور", "شتلات", "علف", "اعلاف")) return null
        val nums = extractNumbers(raw)
        if (nums.isEmpty()) return null

        if (mergedNorm.hasAny("علف", "اعلاف", "ابقار", "اغنام", "ماعز", "مواشي")) {
            val headCount = nums[0].roundToInt().coerceAtLeast(1)
            val isCattle = mergedNorm.hasAny("بقره", "ابقار", "ثور", "عجول")
            val kgDryPerHead = if (isCattle) 10.5 else 1.6
            val waterLitersPerHead = if (isCattle) 55.0 else 6.0
            val totalDailyKg = headCount * kgDryPerHead
            val monthlyTons = (totalDailyKg * 30.0) / 1000.0
            return buildString {
                appendLine("تقدير احتياج العلف والماء لعدد $headCount رأس (${if (isCattle) "أبقار" else "أغنام/ماعز"}):")
                appendLine("• العلف الجاف اليومي: ≈ ${fmt(totalDailyKg)} كجم/يوم (${fmt(kgDryPerHead)} كجم للرأس وسطياً).")
                appendLine("• الاحتياج الشهري: ≈ ${fmt(totalDailyKg * 30.0)} كجم (${fmt(monthlyTons)} طن شهرياً).")
                append("• مياه الشرب النظيفة يومياً: ≈ ${fmt(headCount * waterLitersPerHead)} لتر/يوم.")
            }
        }

        if (mergedNorm.hasAny("شتلات", "مسافه زراعه", "شجره")) {
            val areaSqM = extractSqMetersIfPossible(nums[0], mergedNorm)
            val rowSpacing = nums.getOrNull(1)?.takeIf { it in 0.2..15.0 } ?: 1.0
            val plantSpacing = nums.getOrNull(2)?.takeIf { it in 0.15..15.0 } ?: 0.5
            val count = (areaSqM / (rowSpacing * plantSpacing)).roundToInt()
            return buildString {
                appendLine("حساب عدد الشتلات / الأشجار لمساحة ${fmt(areaSqM)} م²:")
                appendLine("• المسافة المعتمدة: ${fmt(rowSpacing)} م بين الخطوط × ${fmt(plantSpacing)} م بين الشتلة والأخرى.")
                append("• العدد التقديري المطلوب: $count شتلة (أضف 5% شتلات احتياطية للترقيع).")
            }
        }

        return null
    }

    private fun extractSqMetersIfPossible(num: Double, norm: String): Double = when {
        norm.contains("هكتار") -> num * 10_000.0
        norm.contains("فدان") -> num * 4_200.83
        norm.contains("معاد") -> num * 4_356.0
        norm.contains("لبن") -> num * 44.4444
        else -> num
    }

    // -------------------------------------------------------------------------
    // 9. أدلة العمل الميداني والشركات والزراعة والمواشي
    // -------------------------------------------------------------------------

    private fun tryAnswerFieldSopsAndGuides(q: String): String? {
        return when {
            q.hasAny("عهدة", "عهده", "تصفيه عهده", "فواتير ميدانيه", "صرفيه", "مصروفات ميدانيه") -> {
                "إجراءات ضبط وتصفية العُهدة الميدانية للشركة بدون أخطاء:\n" +
                    "1. الترقيم التسلسلي: سجّل كل سند صرف برقم، تاريخ، اسم المستلم، الغرض التشغيلي، والمبلغ.\n" +
                    "2. الفصل بين البنود: افصل (الوقود والنقل) عن (المواد والمستلزمات) عن (أجور العمالة المؤقتة).\n" +
                    "3. المطابقة اللحظية: المبلغ المتبقي الفعلي بالصندوق + مجموع السندات = إجمالي العهدة المستلمة.\n" +
                    "💡 أرسل لي بنود الصرف مبعثرة (مثلاً: ديزل 15000، عمال 24000، مواسير 18000) وسأفرغها فوراً في جدول Excel أو تقرير PDF جاهز للاعتماد."
            }

            q.hasAny("جرد", "مخزون", "مستودع", "صادر ووارد", "نقص مخزون") -> {
                "نموذج ضبط الجرد والمستودعات الميدانية:\n" +
                    "• المعادلة الأساسية: (الرصيد الافتتاحي + الوارد) - المنصرف = الرصيد الدفتري، ويُقارن بالعدّ الفعلي.\n" +
                    "• تصنيف ABC: راقب الأصناف عالية القيمة أو الحرجة (قطع الغيار، الوقود، المبيدات) أسبوعياً.\n" +
                    "• حد إعادة الطلب: حدّد حدّاً أدنى لكل صنف يكفي لاستهلاك أسبوعي توريد على الأقل.\n" +
                    "💡 أرسل قائمة أصنافك وكمياتها وسأبني لك جدول جرد Excel مع المجاميع."
            }

            q.hasAny("حضور", "انصراف", "دوام", "اضافي", "خصم", "شؤون الموظفين", "موارد بشريه") -> {
                "قائمة ضبط الدوام الميداني للموظفين والفرق:\n" +
                    "1. سجل لكل موظف: الموقع/المشروع، وقت الحضور، وقت الانصراف، ساعات العمل الإضافي، والملاحظات.\n" +
                    "2. في المواقع النائية والريفية: اعتمد كشف توقيع يومي أو تأكيد مشرف الوردية مع توثيق الأعذار والبدلات.\n" +
                    "3. الصق بيانات الموظفين والساعات والبدلات هنا لأرتبها لك في كشف Excel أو PDF منسق."
            }

            q.hasAny("اعطال الغطاس", "صيانه الغطاس", "الغطاس لا يرفع", "حمايه الغطاس", "تلف البئر") -> {
                "دليل الفحص السريع لأعطال الغطاس في الآبار الريفية:\n" +
                    "1. هبوط مستوى الماء: تأكد من حساس نقص الماء (Dry-Run Sensor) لئلا يحترق المحرك.\n" +
                    "2. ضعف التصريف فجأة: قد يكون بسبب تآكل المراوح بالرمل أو انسداد الفلتر أو انعكاس فازات الكهرباء/الانفرتر.\n" +
                    "3. قياس المقاومة: افحص عزل الكابل والمحرك بالميجر (Megger) وتأكد من شدّة التيار (الأمبير) على كل فازة.\n" +
                    "4. لحساب منظومة شمسية جديدة: اكتب لي (عمق البئر وكمية الماء م³) وسأحسب الألواح والقدرة فوراً."
            }

            q.hasAny("ري بالتنقيط", "شبكه الري", "توفير المياه", "الري الزراعي") -> {
                "إرشادات تصميم وصيانة شبكة الري بالتنقيط:\n" +
                    "• الفلترة أولاً: ركّب فلتر رملي + فلتر شبكي/قرصي بعد المضخة مباشرة لمنع انسداد النقاطات.\n" +
                    "• الفحص الدوري: اغسل نهايات الليات (خطوط التنقيط) أسبوعياً واحقن محلول حمضي خفيف عند تراكم الأملاح.\n" +
                    "• أوقات الري المثالية: الصباح الباكر أو قبل الغروب لتقليل التبخر بنسبة تصل إلى 35%.\n" +
                    "💡 اكتب لي مساحة الأرض (مثلاً: 20 لبنة أو 2 فدان) لأحسب لك الاحتياج المائي اليومي."
            }

            q.hasAny("تخزين الحبوب", "تسوس القمح", "صوامع", "مخزن زراعي", "بقوليات") -> {
                "دليل حفظ وتخزين الحبوب والمحاصيل الريفية دون تلف:\n" +
                    "1. التجفيف قبل التخزين: تأكد أن رطوبة الحبوب أقل من 12% لمنع الفطريات والعفن.\n" +
                    "2. الرفع عن الأرض: ضع الأكياس على طبليات خشبية مرتفعة 15 سم وبعيدة 40 سم عن الجدران.\n" +
                    "3. الإغلاق المحكم (الهرمتيك): الأكياس المبطنة متعددة الطبقات تمنع الأكسجين وتقضي على السوس طبيعياً دون كيماويات.\n" +
                    "4. التهوية والفحص: تفقّد درجة الحرارة والرطوبة داخل المخزن مرتين أسبوعياً."
            }

            q.hasAny("تربيه النحل", "خلايا النحل", "عسل", "مناحل") -> {
                "إرشادات إدارة المناحل الريفية وإنتاج العسل:\n" +
                    "• اختيار الموقع: بعيد عن الرياح الشديدة والضوضاء، وبجوار مصدر ماء نظيف ومراعٍ مزهرة (السدر، السمر، المراعي الموسمية).\n" +
                    "• الفحص الوقائي: راقب وجود الملكة والبيض والحضنة المتراصة، وافحص الإطارات ضد الفاروا وعثة الشمع.\n" +
                    "• القطف: لا تقطف الإطار إلا بعد ختم النحل لأكثر من 75% من عيونه لضمان نضج العسل وعدم تخمره."
            }

            q.hasAny("سلامه الموقع", "اسعافات ميدانيه", "hse", "صحه وسلامه", "وقايه ميدانيه") -> {
                "قائمة السلامة الميدانية الأساسية لفرق الشركة والمشاريع الريفية:\n" +
                    "1. معدات الحماية (PPE): خوذة، حذاء أمان، قفازات عمل، وسترة عاكسة عند العمل قرب الآليات.\n" +
                    "2. الكهرباء والضخ: تأريض المولدات ولوحات الطاقة الشمسية، وتركيب قاطع تسرب أرضي، وعدم لمس الكابلات بيد مبللة.\n" +
                    "3. حقيبة الإسعاف: معقم، شاش، أربطة ضاغطة، محلول جفاف (ORS)، وخطة إخلاء وأقرب مركز صحي مسجلة مسبقاً."
            }

            else -> null
        }
    }

    private fun extractNumbers(raw: String): List<Double> {
        val norm = YemeniDialectNormalizer.normalizeDigitsAndPunctuation(raw)
        return NUM_REGEX.findAll(norm)
            .mapNotNull { it.value.toDoubleOrNull() }
            .toList()
    }

    private fun String.hasAny(vararg keywords: String): Boolean =
        keywords.any { this.contains(LocalGeminiEngine.normalizeArabic(it)) }

    private fun fmt(value: Double): String {
        if (value.isNaN() || value.isInfinite()) return "غير معرّف"
        val roundedInt = value.roundToLong()
        if (abs(value - roundedInt) < 1e-9 && abs(value) < 1e14) {
            return roundedInt.toString()
        }
        val str = String.format(java.util.Locale.US, "%.2f", value)
            .trimEnd('0')
            .trimEnd('.')
        return if (str == "-0") "0" else str
    }
}
