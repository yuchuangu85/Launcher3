package com.android.launcher3.mx.tests;

import static com.android.launcher3.allapps.search.DefaultAppSearchAlgorithm.getTitleMatchResult;

import android.app.Activity;
import android.app.Instrumentation;
import android.content.ComponentName;
import android.content.Intent;
import android.os.Bundle;
import android.os.UserHandle;
import android.util.Log;

import com.android.launcher3.allapps.BaseAllAppsAdapter.AdapterItem;
import com.android.launcher3.model.data.AppInfo;

import java.util.List;

/** Exercises the production matcher and Android ICU without launching the Launcher activity. */
public class MxChineseSearchTest extends Instrumentation {
    @Override
    public void onCreate(Bundle arguments) {
        super.onCreate(arguments);
        start();
    }

    @Override
    public void onStart() {
        Bundle result = new Bundle();
        try {
            checkQueries();
            checkRanking();
            checkProfileIdentity();
            checkResultCap();
            result.putString("stream", "PASS: LauncherMX Chinese search regressions\n");
            finish(Activity.RESULT_OK, result);
        } catch (Throwable failure) {
            result.putString("stream", "FAIL: " + Log.getStackTraceString(failure) + "\n");
            finish(Activity.RESULT_CANCELED, result);
        }
    }

    private static void checkQueries() {
        AppInfo wechat = app("\u5fae\u4fe1", "wechat"); // WeChat
        AppInfo alipay = app("\u652f\u4ed8\u5b9d", "alipay"); // Alipay
        AppInfo qqMusic = app("QQ\u97f3\u4e50", "qqmusic"); // QQ Music
        AppInfo english = app("Music Player", "player");
        List<AppInfo> apps = List.of(wechat, alipay, qqMusic, english);

        assertQueries(apps, wechat, "\u5fae\u4fe1", "WX", "WeiXin", "weix", "wei xin", "wei'xin");
        assertQueries(apps, alipay, "zfb", "zf", "zhifubao", "zhi fu bao");
        assertQueries(apps, qqMusic, "qqyy", "qqy", "qqyinyue", "QQYin");
        assertQueries(apps, english, "MUSIC PLAYER", "mUs", "pLaY");
        assertMatches(apps, "eixin"); // Interior of the romanized title, not a prefix.
        assertMatches(apps, "fb"); // Interior of the initials, not a prefix.
        assertMatches(apps, "unrelated");
    }

    private static void checkRanking() {
        // "zh" matches zaohun by initials and zhongtu and zhifubao by pinyin.
        AppInfo initials = app("\u65e9\u5a5a", "marriage");
        AppInfo firstPinyin = app("\u4e2d\u9014", "transit");
        AppInfo secondPinyin = app("\u652f\u4ed8\u5b9d", "alipay");
        AppInfo firstOriginal = app("Zulu ZH Tools", "zulu");
        AppInfo secondOriginal = app("Alpha ZH Tools", "alpha");
        AppInfo exact = app("ZH", "zh");
        assertMatches(List.of(initials, firstOriginal, secondOriginal, secondPinyin, exact),
                "zh", exact, firstOriginal, secondOriginal, secondPinyin, initials);
        assertMatches(List.of(initials, firstPinyin, secondPinyin), "zh",
                firstPinyin, secondPinyin, initials);

        AppInfo chinesePrefix = app("\u5fae\u4fe1\u8bfb\u4e66", "reading"); // WeChat Reading
        AppInfo chineseExact = app("\u5fae\u4fe1", "wechat");
        assertMatches(List.of(chinesePrefix, chineseExact), "\u5fae\u4fe1",
                chineseExact, chinesePrefix);
    }

    private static void checkProfileIdentity() {
        AppInfo personal = app("\u5fae\u4fe1", "wechat", 0);
        AppInfo work = app("\u5fae\u4fe1", "wechat", 10);
        List<AppInfo> profiles = List.of(work, personal);
        for (String query : List.of("wx", "weixin", "\u5fae\u4fe1")) {
            assertMatches(profiles, query, work, personal);
        }
    }

    private static void checkResultCap() {
        AppInfo first = app("\u65e9\u5a5a", "marriage"); // zaohun
        AppInfo second = app("\u7efc\u5408", "general"); // zonghe
        AppInfo third = app("\u6742\u8d27", "groceries"); // zahuo
        AppInfo fourth = app("\u603b\u6c47", "collection"); // zonghui
        AppInfo fifth = app("\u5728\u4e4e", "care"); // zaihu
        AppInfo sixth = app("\u9020\u5316", "nature"); // zaohua
        AppInfo pinyin = app("\u652f\u4ed8\u5b9d", "alipay");
        AppInfo exact = app("ZH", "zh");
        List<AppInfo> initials = List.of(first, second, third, fourth, fifth, sixth);
        assertMatches(initials, "zh", first, second, third, fourth, fifth);
        assertMatches(List.of(first, second, third, fourth, fifth, sixth, pinyin, exact), "zh",
                exact, pinyin, first, second, third);
    }

    private static AppInfo app(String title, String id) {
        return app(title, id, 0);
    }

    private static AppInfo app(String title, String id, int userId) {
        ComponentName component = new ComponentName("com.example." + id, "MainActivity");
        return new AppInfo(component, title, UserHandle.of(userId),
                new Intent(Intent.ACTION_MAIN).setComponent(component));
    }

    private static void assertQueries(List<AppInfo> apps, AppInfo expected, String... queries) {
        for (String query : queries) {
            assertMatches(apps, query, expected);
        }
    }

    private static void assertMatches(List<AppInfo> apps, String query, AppInfo... expected) {
        List<AdapterItem> actual = getTitleMatchResult(apps, query);
        if (actual.size() != expected.length) {
            throw new AssertionError("Query '" + query + "': expected " + expected.length
                    + " results, got " + actual.size());
        }
        for (int i = 0; i < expected.length; i++) {
            AppInfo matched = actual.get(i).itemInfo;
            if (matched != expected[i]) {
                throw new AssertionError("Query '" + query + "' at index " + i + ": expected "
                        + expected[i] + ", got " + matched);
            }
        }
    }
}
