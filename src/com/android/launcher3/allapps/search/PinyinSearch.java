/*
 * Licensed under the Apache License, Version 2.0 (the "License");
 * you may not use this file except in compliance with the License.
 * You may obtain a copy of the License at
 *
 *      http://www.apache.org/licenses/LICENSE-2.0
 *
 * Unless required by applicable law or agreed to in writing, software
 * distributed under the License is distributed on an "AS IS" BASIS,
 * WITHOUT WARRANTIES OR CONDITIONS OF ANY KIND, either express or implied.
 * See the License for the specific language governing permissions and
 * limitations under the License.
 */
package com.android.launcher3.allapps.search;

import android.icu.text.Transliterator;
import android.util.LruCache;

import java.util.Locale;
import java.util.Map;
import java.util.regex.Matcher;
import java.util.regex.Pattern;

/** Offline pinyin aliases for app labels containing Han characters. */
final class PinyinSearch {
    private static final Pattern HAN = Pattern.compile("\\p{sc=Han}+");
    private static final Pattern LABEL_TOKEN = Pattern.compile("\\p{sc=Han}+|[a-zA-Z0-9]+");
    private static final Pattern ROMAN_TOKEN = Pattern.compile("[a-z]+");
    private static final Pattern QUERY_SEPARATOR = Pattern.compile("[\\s'\\u2019]+");
    private static final Pattern ROMAN_QUERY = Pattern.compile("[a-z0-9]+");
    private static final LruCache<String, PinyinSearch> CACHE = new LruCache<>(512);
    private static final LruCache<Integer, String> SYLLABLE_CACHE = new LruCache<>(512);
    private static final PinyinSearch EMPTY = new PinyinSearch("", "");
    // ICU's default readings are ambiguous for common two-character app-name terms.
    private static final Map<String, PinyinSearch> PHRASES = Map.of(
            "\u97f3\u4e50", new PinyinSearch("yinyue", "yy"), // Music
            "\u94f6\u884c", new PinyinSearch("yinhang", "yh"), // Bank
            "\u91cd\u5e86", new PinyinSearch("chongqing", "cq")); // Chongqing

    final String full;
    final String initials;

    private PinyinSearch(String full, String initials) {
        this.full = full;
        this.initials = initials;
    }

    static String normalizeQuery(String query) {
        String normalized = QUERY_SEPARATOR.matcher(query.toLowerCase(Locale.ROOT)).replaceAll("");
        return ROMAN_QUERY.matcher(normalized).matches() ? normalized : "";
    }

    static synchronized PinyinSearch forTitle(String title) {
        PinyinSearch entry = CACHE.get(title);
        if (entry == null) {
            entry = create(title);
            CACHE.put(title, entry);
        }
        return entry;
    }

    private static PinyinSearch create(String title) {
        if (!HAN.matcher(title).find()) {
            return EMPTY;
        }
        StringBuilder full = new StringBuilder();
        StringBuilder initials = new StringBuilder();
        Matcher tokens = LABEL_TOKEN.matcher(title);
        while (tokens.find()) {
            String token = tokens.group();
            if (HAN.matcher(token).matches()) {
                appendHan(token, full, initials);
            } else {
                // Keep Latin segments intact: QQ Music written as QQ + Han maps to qqyy.
                String literal = token.toLowerCase(Locale.ROOT);
                full.append(literal);
                initials.append(literal);
            }
        }
        return new PinyinSearch(full.toString(), initials.toString());
    }

    private static void appendHan(String token, StringBuilder full, StringBuilder initials) {
        for (int i = 0; i < token.length();) {
            PinyinSearch phrase = i + 2 <= token.length()
                    ? PHRASES.get(token.substring(i, i + 2)) : null;
            if (phrase != null) {
                full.append(phrase.full);
                initials.append(phrase.initials);
                i += 2;
                continue;
            }
            int codePoint = token.codePointAt(i);
            i += Character.charCount(codePoint);
            String syllable = SYLLABLE_CACHE.get(codePoint);
            if (syllable == null) {
                syllable = Icu.HAN_TO_PINYIN.transliterate(Character.toString(codePoint))
                        .toLowerCase(Locale.ROOT);
                if (!ROMAN_TOKEN.matcher(syllable).matches()) {
                    syllable = "";
                }
                SYLLABLE_CACHE.put(codePoint, syllable);
            }
            if (!syllable.isEmpty()) {
                full.append(syllable);
                initials.append(syllable.charAt(0));
            }
        }
    }

    private static final class Icu {
        static final Transliterator HAN_TO_PINYIN =
                Transliterator.getInstance("Han-Latin; Latin-ASCII");
    }
}
