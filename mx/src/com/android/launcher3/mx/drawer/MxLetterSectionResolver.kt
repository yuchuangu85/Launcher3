package com.android.launcher3.mx.drawer

import android.icu.text.Transliterator
import com.android.launcher3.model.data.AppInfo
import java.text.Normalizer
import java.util.Locale
import java.util.concurrent.ConcurrentHashMap

/**
 * Resolves alphabetical grouping buckets (`A`–`Z`, native script labels, or `#`) for apps.
 *
 * Supports Han characters via ICU pinyin transliteration so Chinese app titles are grouped under
 * `A`–`Z` even when the device locale is not Simplified Chinese.
 */
object MxLetterSectionResolver {

    const val OTHER_SECTION = "#"
    private const val MID_DOT = "\u2219"

    private val hanInitialCache = ConcurrentHashMap<Int, String>()

    // Common Chinese app-name prefixes whose leading character is polyphonic in ICU default readings.
    private val PHRASE_INITIALS: Map<String, String> = mapOf(
        "音乐" to "Y",
        "银行" to "Y",
        "重庆" to "C",
        "长沙" to "C",
        "长春" to "C",
        "长虹" to "C",
        "朝阳" to "C",
        "乐视" to "L",
        "乐享" to "L",
        "单车" to "D",
        "行者" to "X",
        "重量" to "Z",
    )

    private object Icu {
        val hanToLatin: Transliterator? by lazy {
            runCatching { Transliterator.getInstance("Han-Latin; Latin-ASCII") }.getOrNull()
        }
    }

    @JvmStatic
    fun resolveSection(appInfo: AppInfo): String {
        val label = appInfo.appTitle?.takeIf { it.isNotEmpty() } ?: appInfo.title
        return resolveSection(label, appInfo.sectionName)
    }

    @JvmStatic
    fun resolveSection(
        title: CharSequence?,
        existingSectionName: String?,
        hanTransliterator: ((Int) -> String)? = null,
    ): String {
        val trimmed = title?.toString()?.trim().orEmpty()
        if (trimmed.isEmpty()) return OTHER_SECTION

        val firstCodePoint = trimmed.codePointAt(0)
        if (firstCodePoint in 'A'.code..'Z'.code) {
            return firstCodePoint.toChar().toString()
        }
        if (firstCodePoint in 'a'.code..'z'.code) {
            return (firstCodePoint - ('a'.code - 'A'.code)).toChar().toString()
        }

        if (Character.UnicodeScript.of(firstCodePoint) == Character.UnicodeScript.HAN) {
            if (trimmed.length >= 2) {
                PHRASE_INITIALS[trimmed.substring(0, 2)]?.let { return it }
            }
            if (isAsciiUpperLetter(existingSectionName)) {
                return existingSectionName!!
            }
            val initial = resolveHanInitial(firstCodePoint, hanTransliterator)
            if (initial.isNotEmpty()) {
                return initial
            }
        }

        val folded = foldAsciiLetter(firstCodePoint)
        if (folded != null) {
            return folded
        }

        if (Character.isDigit(firstCodePoint)) {
            return OTHER_SECTION
        }

        val normalizedExisting = existingSectionName?.trim().orEmpty()
        if (normalizedExisting.isNotEmpty() &&
            normalizedExisting != MID_DOT &&
            normalizedExisting != OTHER_SECTION
        ) {
            val sectionCodePoint = normalizedExisting.codePointAt(0)
            if (Character.isLetter(sectionCodePoint)) {
                return normalizedExisting.uppercase(Locale.ROOT)
            }
        }

        return OTHER_SECTION
    }

    /** Sorts A–Z first, followed by other script buckets, with `#` last. */
    @JvmStatic
    fun compareSections(a: String, b: String): Int {
        if (a == b) return 0
        val rankA = sectionRank(a)
        val rankB = sectionRank(b)
        if (rankA != rankB) return rankA.compareTo(rankB)
        return a.compareTo(b)
    }

    private fun sectionRank(section: String): Int = when {
        isAsciiUpperLetter(section) -> 0
        section == OTHER_SECTION -> 2
        else -> 1
    }

    private fun isAsciiUpperLetter(value: String?): Boolean =
        value != null && value.length == 1 && value[0] in 'A'..'Z'

    private fun foldAsciiLetter(codePoint: Int): String? {
        if (!Character.isLetter(codePoint)) return null
        val decomposed = Normalizer.normalize(
            String(Character.toChars(codePoint)),
            Normalizer.Form.NFD,
        )
        for (ch in decomposed) {
            if (ch in 'A'..'Z') return ch.toString()
            if (ch in 'a'..'z') return ch.uppercaseChar().toString()
        }
        return null
    }

    private fun resolveHanInitial(
        codePoint: Int,
        customTransliterator: ((Int) -> String)?,
    ): String {
        if (customTransliterator != null) {
            return extractAsciiUpperInitial(customTransliterator(codePoint))
        }
        return hanInitialCache.computeIfAbsent(codePoint) { cp ->
            val raw = runCatching {
                Icu.hanToLatin?.transliterate(String(Character.toChars(cp))).orEmpty()
            }.getOrDefault("")
            extractAsciiUpperInitial(raw)
        }
    }

    private fun extractAsciiUpperInitial(latin: String): String {
        for (ch in latin) {
            if (ch in 'A'..'Z') return ch.toString()
            if (ch in 'a'..'z') return ch.uppercaseChar().toString()
        }
        return ""
    }
}
