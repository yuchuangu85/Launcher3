import android.content.pm.ApplicationInfo;
import com.android.launcher3.mx.drawer.MxAppCategory;
import com.android.launcher3.mx.drawer.MxAppCategoryClassifier;
import com.android.launcher3.mx.drawer.MxDrawerCategoryMode;
import com.android.launcher3.mx.drawer.MxLetterSectionResolver;
import java.util.HashSet;
import java.util.List;
import java.util.Map;
import java.util.Set;

/** Dependency-free JVM checks for MX drawer grouping modes, letter indexing, and app categories. */
class MxDrawerCategoryTest {
    public static void main(String[] args) {
        checkModes();
        checkLetterSections();
        checkAppCategories();
        System.out.println("PASS: drawer modes, alphabetical resolver, and category classifier");
    }

    private static void checkModes() {
        List<MxDrawerCategoryMode> entries = MxDrawerCategoryMode.getEntries();
        check(entries.size() == 3, "Expected default + alphabetical + app category modes");
        check(entries.get(0) == MxDrawerCategoryMode.NONE, "Default mode must come first");
        check(MxDrawerCategoryMode.fromKey(null) == MxDrawerCategoryMode.NONE, "Null falls back");
        check(MxDrawerCategoryMode.fromKey("") == MxDrawerCategoryMode.NONE, "Empty falls back");
        check(MxDrawerCategoryMode.fromKey("unknown") == MxDrawerCategoryMode.NONE,
                "Unknown key falls back to NONE");
        check(MxDrawerCategoryMode.PREF.getDefaultValue().equals(MxDrawerCategoryMode.NONE.getKey()),
                "Preference defaults to ungrouped mode");

        Set<String> keys = new HashSet<>();
        for (MxDrawerCategoryMode mode : entries) {
            check(keys.add(mode.getKey()), "Mode keys must be unique");
            check(MxDrawerCategoryMode.fromKey(mode.getKey()) == mode, "Mode key round-trips");
            check(mode.getLabelRes() != 0, "Mode has a title string");
            check(mode.getSummaryRes() != 0, "Mode has a summary string");
        }
    }

    private static void checkLetterSections() {
        check("C".equals(MxLetterSectionResolver.resolveSection("Calendar", null, null)),
                "Uppercase ASCII");
        check("W".equals(MxLetterSectionResolver.resolveSection("whatsapp", null, null)),
                "Lowercase ASCII");
        check("N".equals(MxLetterSectionResolver.resolveSection("  Notes", null, null)),
                "Leading spaces trimmed");
        check("E".equals(MxLetterSectionResolver.resolveSection("Éclair", null, null)),
                "Accented Latin folded to ASCII");
        check("U".equals(MxLetterSectionResolver.resolveSection("Über", null, null)),
                "Umlaut folded to ASCII");
        check("#".equals(MxLetterSectionResolver.resolveSection("12306", null, null)),
                "Digits group under #");
        check("#".equals(MxLetterSectionResolver.resolveSection("  ", null, null)),
                "Blank title groups under #");
        check("#".equals(MxLetterSectionResolver.resolveSection("!App", null, null)),
                "Symbols group under #");

        // Polyphonic Chinese app-name phrases.
        check("Y".equals(MxLetterSectionResolver.resolveSection("音乐", null, null)),
                "音乐 resolves to Y");
        check("Y".equals(MxLetterSectionResolver.resolveSection("银行", null, null)),
                "银行 resolves to Y");
        check("C".equals(MxLetterSectionResolver.resolveSection("重庆出行", null, null)),
                "重庆 resolves to C");
        check("L".equals(MxLetterSectionResolver.resolveSection("乐视视频", null, null)),
                "乐视 resolves to L");

        // Existing ASCII section name is preserved for Han titles.
        check("W".equals(MxLetterSectionResolver.resolveSection("微信", "W", null)),
                "Existing ASCII sectionName reused");

        // Simulated ICU pinyin transliteration when device locale is non-Chinese.
        Map<Integer, String> fakePinyin = Map.of(
                "微".codePointAt(0), "wei",
                "淘".codePointAt(0), "tao",
                "支".codePointAt(0), "zhi");
        check("W".equals(MxLetterSectionResolver.resolveSection(
                "微信", "\u2219", cp -> fakePinyin.getOrDefault(cp, ""))),
                "Han transliteration maps 微信 -> W");
        check("T".equals(MxLetterSectionResolver.resolveSection(
                "淘宝", "\u2219", cp -> fakePinyin.getOrDefault(cp, ""))),
                "Han transliteration maps 淘宝 -> T");
        check("Z".equals(MxLetterSectionResolver.resolveSection(
                "支付宝", "\u2219", cp -> fakePinyin.getOrDefault(cp, ""))),
                "Han transliteration maps 支付宝 -> Z");

        // Native script sections preserved and ordered between A-Z and #.
        check("あ".equals(MxLetterSectionResolver.resolveSection("あいう", "あ", null)),
                "Non-Han native script bucket preserved");
        check(MxLetterSectionResolver.compareSections("A", "B") < 0, "A before B");
        check(MxLetterSectionResolver.compareSections("Z", "あ") < 0, "Z before other scripts");
        check(MxLetterSectionResolver.compareSections("あ", "#") < 0, "Other scripts before #");
        check(MxLetterSectionResolver.compareSections("Z", "#") < 0, "Z before #");
    }

    private static void checkAppCategories() {
        for (MxAppCategory category : MxAppCategory.getEntries()) {
            check(category.getLabelRes() != 0, "Category has label: " + category);
            check(category.getIconRes() != 0, "Category has icon: " + category);
        }

        // Standard Android ApplicationInfo.category mapping.
        check(classify(ApplicationInfo.CATEGORY_GAME, false, false, "a.b", null, "X")
                == MxAppCategory.GAME, "CATEGORY_GAME");
        check(classify(ApplicationInfo.CATEGORY_SOCIAL, false, false, "a.b", null, "X")
                == MxAppCategory.SOCIAL, "CATEGORY_SOCIAL");
        check(classify(ApplicationInfo.CATEGORY_AUDIO, false, false, "a.b", null, "X")
                == MxAppCategory.MEDIA, "CATEGORY_AUDIO");
        check(classify(ApplicationInfo.CATEGORY_VIDEO, false, false, "a.b", null, "X")
                == MxAppCategory.MEDIA, "CATEGORY_VIDEO");
        check(classify(ApplicationInfo.CATEGORY_IMAGE, false, false, "a.b", null, "X")
                == MxAppCategory.MEDIA, "CATEGORY_IMAGE");
        check(classify(ApplicationInfo.CATEGORY_PRODUCTIVITY, false, false, "a.b", null, "X")
                == MxAppCategory.PRODUCTIVITY, "CATEGORY_PRODUCTIVITY");
        check(classify(ApplicationInfo.CATEGORY_NEWS, false, false, "a.b", null, "X")
                == MxAppCategory.NEWS_READING, "CATEGORY_NEWS");
        check(classify(ApplicationInfo.CATEGORY_MAPS, false, false, "a.b", null, "X")
                == MxAppCategory.TRAVEL_MAPS, "CATEGORY_MAPS");
        check(classify(ApplicationInfo.CATEGORY_ACCESSIBILITY, false, false, "a.b", null, "X")
                == MxAppCategory.TOOLS, "CATEGORY_ACCESSIBILITY");

        // Legacy game flag.
        check(classify(ApplicationInfo.CATEGORY_UNDEFINED, true, false, "com.example.foo", null,
                "Foo") == MxAppCategory.GAME, "FLAG_IS_GAME");

        // Curated AOSP, Google, and domestic packages.
        check(classifyUndef(false, "com.tencent.mm", "微信") == MxAppCategory.SOCIAL, "WeChat");
        check(classifyUndef(false, "tv.danmaku.bili", "哔哩哔哩") == MxAppCategory.MEDIA, "Bilibili");
        check(classifyUndef(false, "com.ss.android.ugc.aweme", "抖音") == MxAppCategory.MEDIA,
                "Douyin");
        check(classifyUndef(false, "com.eg.android.AlipayGphone", "支付宝")
                == MxAppCategory.LIFE_SHOPPING, "Alipay");
        check(classifyUndef(false, "com.taobao.taobao", "淘宝")
                == MxAppCategory.LIFE_SHOPPING, "Taobao");
        check(classifyUndef(false, "com.autonavi.minimap", "高德地图")
                == MxAppCategory.TRAVEL_MAPS, "Amap");
        check(classifyUndef(false, "cn.wps.moffice_eng", "WPS")
                == MxAppCategory.PRODUCTIVITY, "WPS");
        check(classifyUndef(false, "com.zhihu.android", "知乎")
                == MxAppCategory.NEWS_READING, "Zhihu");
        check(classifyUndef(true, "com.android.chrome", "Chrome") == MxAppCategory.TOOLS, "Chrome");
        check(classifyUndef(true, "com.android.camera2", "Camera") == MxAppCategory.MEDIA, "Camera");
        check(classifyUndef(true, "com.android.calculator2", "Calculator") == MxAppCategory.TOOLS,
                "Calculator");
        check(classifyUndef(true, "com.android.settings", "Settings") == MxAppCategory.SYSTEM,
                "Settings");

        // Prefixes, tokens, and Chinese title keywords.
        check(classifyUndef(false, "com.mihoyo.Yuanshen", "原神") == MxAppCategory.GAME,
                "miHoYo prefix");
        check(classifyUndef(false, "com.vendor.weather", "Weather") == MxAppCategory.TRAVEL_MAPS,
                "Weather token");
        check(classifyUndef(false, "com.custom.app", "本地计算器") == MxAppCategory.TOOLS,
                "Chinese title keyword");

        // System vs user fallback.
        check(classifyUndef(true, "com.oem.unlistedservice", "Diag") == MxAppCategory.SYSTEM,
                "Unclassified system app falls back to SYSTEM");
        check(classifyUndef(false, "com.indie.unknown", "Mystery") == MxAppCategory.OTHER,
                "Unclassified user app falls back to OTHER");
    }

    private static MxAppCategory classifyUndef(boolean isSystem, String pkg, String title) {
        return classify(ApplicationInfo.CATEGORY_UNDEFINED, false, isSystem, pkg, null, title);
    }

    private static MxAppCategory classify(
            int appCategory, boolean isGame, boolean isSystem,
            String pkg, String cls, String title) {
        return MxAppCategoryClassifier.classify(appCategory, isGame, isSystem, pkg, cls, title);
    }

    private static void check(boolean condition, String message) {
        if (!condition) throw new AssertionError(message);
    }
}
