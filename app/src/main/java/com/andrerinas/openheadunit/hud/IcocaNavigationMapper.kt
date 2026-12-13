package com.andrerinas.openheadunit.hud

import kotlin.math.roundToInt

/**
 * Converts the ICCOA `NotifyNavigationInfo` text fields into the BYD guidance payload.
 *
 * ICCOA carries no numeric maneuver enum: [operation] is free text, so the maneuver has to be read
 * out of it. The distance is a number plus a separate unit string, and the road names live in
 * `title1`/`title2`/`where`. Keeping the input shape free of SDK types is what lets this be unit
 * tested on the JVM.
 */
internal object IcocaNavigationMapper {

    data class Input(
        val navigating: Boolean,
        val operation: String?,
        val distance: String?,
        val distanceUnit: String?,
        val title1: String? = null,
        val title2: String? = null,
        val where: String? = null,
    )

    fun from(input: Input): BydGuidance? {
        if (!input.navigating) return null
        val operation = input.operation.orEmpty()
        val codes = codes(operation) ?: return null
        val meters = meters(input.distance, input.distanceUnit) ?: return null
        return BydGuidance(
            clusterIcon = codes.cluster,
            gaodeIcon = codes.gaode,
            hudArrow = codes.arrow,
            roundaboutExit = codes.exit,
            distanceMeters = meters,
            road = road(input, operation),
        )
    }

    fun codes(operation: String): BydNavigationMapper.Codes? {
        val text = normalize(operation)
        if (text.isEmpty()) return null
        val right = text.contains("右") || text.contains("right")
        val exitInstruction = ENGLISH_EXIT.containsMatchIn(text) || ARABIC_EXIT.containsMatchIn(text)
        if (text.contains("环岛") || text.contains("roundabout") || text.contains("rotary") || exitInstruction) {
            val exiting = text.contains("出") || text.contains("exit") || text.contains("leave")
            return if (exiting) {
                // Right-hand traffic (China) circulates counter-clockwise, which is the 34/35 family.
                exitNumber(text)?.let { BydNavigationMapper.codes(34, it) }
                    ?: BydNavigationMapper.codes(31)
            } else {
                BydNavigationMapper.codes(30)
            }
        }
        if (isDestination(text)) return BydNavigationMapper.codes(39)
        if (isUturn(text)) return BydNavigationMapper.codes(if (right) 12 else 11)
        if (isSharp(text)) return BydNavigationMapper.codes(if (right) 10 else 9)
        if (isSlight(text)) return BydNavigationMapper.codes(if (right) 4 else 3)
        if (text.contains("左") || text.contains("left")) return BydNavigationMapper.codes(7)
        if (text.contains("右") || text.contains("right")) return BydNavigationMapper.codes(8)
        if (isStraight(text)) return BydNavigationMapper.codes(1)
        return null
    }

    /** Distance in metres, or null when the value or its unit cannot be trusted. */
    fun meters(distance: String?, unit: String?): Int? {
        val raw = distance?.trim().orEmpty()
        if (raw.isEmpty() || raw.startsWith("-")) return null
        val value = NUMBER.find(raw)?.value?.replace(',', '.')?.toDoubleOrNull() ?: return null
        if (!value.isFinite() || value < 0) return null

        val unitText = unit?.replace(" ", "").orEmpty()
        val tokens = UNIT_TOKEN.findAll(raw).map { it.value }.toList()
        val factor = when {
            unitText.isNotEmpty() -> factorOf(unitText) ?: return null
            // A unit written into the distance string wins; an unknown one is refused rather than
            // read as metres, because "500 steps" must not become "500 m".
            tokens.isNotEmpty() -> tokens.asReversed().firstNotNullOfOrNull(::factorOf) ?: return null
            // A bare number is metres: ICCOA always sends the unit separately, so this is the safe
            // reading for a sender that omitted it rather than a guess at another scale.
            else -> 1.0
        }
        return (value * factor).roundToInt().coerceAtLeast(0)
    }

    private fun road(input: Input, operation: String): String {
        val normalizedOperation = normalize(operation)
        return listOf(input.title2, input.title1, input.where)
            .asSequence()
            .mapNotNull { it?.trim()?.takeIf(String::isNotEmpty) }
            .firstOrNull { normalize(it) != normalizedOperation }
            .orEmpty()
    }

    private fun isDestination(text: String) =
        text.contains("到达") || text.contains("目的地") || text.contains("终点") ||
            text.contains("destination") || text.contains("arrive")

    private fun isUturn(text: String) =
        text.contains("掉头") || text.contains("调头") || text.contains("uturn") ||
            text.contains("u-turn") || text.contains("turnaround")

    private fun isSharp(text: String) =
        text.contains("急") || text.contains("sharp")

    private fun isSlight(text: String) =
        text.contains("靠左") || text.contains("靠右") || text.contains("保持左") ||
            text.contains("保持右") || text.contains("前方") || text.contains("并线") ||
            text.contains("keepleft") || text.contains("keepright") ||
            text.contains("slight") || text.contains("bear")

    private fun isStraight(text: String) =
        text.contains("直行") || text.contains("向前") || text.contains("沿当前") ||
            text.contains("进入主路") || text.contains("驶入主路") || text.contains("straight") ||
            text.contains("continue") || text.contains("merge")

    private fun normalize(value: String) =
        value.lowercase().replace(Regex("[\\s\\-_/·,]"), "")

    private fun factorOf(unit: String): Double? = when (unit.trim().lowercase()) {
        "km", "公里", "千米", "kilometer", "kilometers", "kilometre", "kilometres" -> 1_000.0
        "m", "米", "meter", "meters", "metre", "metres" -> 1.0
        "mi", "英里", "mile", "miles" -> 1_609.344
        "ft", "英尺", "foot", "feet" -> 0.3048
        "yd", "码", "yard", "yards" -> 0.9144
        "cm", "厘米" -> 0.01
        else -> null
    }

    /**
     * Exit number of a roundabout, 1..10, from "第2个出口", "2出口", "exit 3" or a Chinese numeral.
     * Anything else stays 0, which the BYD icon set renders as a plain roundabout.
     */
    fun exitNumber(operation: String): Int? {
        val text = normalize(operation)
        val arabic = ARABIC_EXIT.find(text)?.groupValues?.get(1)?.toIntOrNull()
            ?: ENGLISH_EXIT.find(text)?.groupValues?.get(1)?.toIntOrNull()
        if (arabic != null) return arabic.takeIf { it in 1..10 }
        val chinese = CHINESE_EXIT.find(text)?.groupValues?.get(1) ?: return null
        return chineseNumber(chinese)?.takeIf { it in 1..10 }
    }

    private fun chineseNumber(value: String): Int? {
        if (value == "十") return 10
        if (value.startsWith("十")) return 10 + (CHINESE_DIGITS[value.getOrNull(1)] ?: return null)
        var result = 0
        for (char in value) {
            if (char == '十') {
                result = (if (result == 0) 1 else result) * 10
            } else {
                result += CHINESE_DIGITS[char] ?: return null
            }
        }
        return result
    }

    private val NUMBER = Regex("[0-9]+(?:[.,][0-9]+)?")
    private val UNIT_TOKEN = Regex("[A-Za-z]+|[\\u4e00-\\u9fa5]+")
    private val ARABIC_EXIT = Regex("(?:第)?([0-9]{1,2})(?:个)?(?:出口|exit)")
    private val ENGLISH_EXIT = Regex("(?:exit|take)([0-9]{1,2})")
    private val CHINESE_EXIT = Regex("([一二三四五六七八九十]{1,3})(?:个)?出口")
    private val CHINESE_DIGITS = mapOf(
        '一' to 1, '二' to 2, '三' to 3, '四' to 4, '五' to 5,
        '六' to 6, '七' to 7, '八' to 8, '九' to 9,
    )
}
