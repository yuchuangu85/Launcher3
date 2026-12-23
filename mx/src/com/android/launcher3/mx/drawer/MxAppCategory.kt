package com.android.launcher3.mx.drawer

import android.content.pm.ApplicationInfo
import androidx.annotation.DrawableRes
import androidx.annotation.StringRes
import com.android.launcher3.R
import com.android.launcher3.model.data.AppInfo
import com.android.launcher3.model.data.ItemInfoWithIcon
import java.util.Locale

/** Canonical app categories displayed in the app drawer's category grouping mode. */
enum class MxAppCategory(
    @StringRes val labelRes: Int,
    @DrawableRes val iconRes: Int,
) {
    SOCIAL(R.string.mx_drawer_cat_social, R.drawable.ic_mx_cat_social),
    MEDIA(R.string.mx_drawer_cat_media, R.drawable.ic_mx_cat_media),
    GAME(R.string.mx_drawer_cat_game, R.drawable.ic_mx_cat_game),
    PRODUCTIVITY(R.string.mx_drawer_cat_productivity, R.drawable.ic_mx_cat_productivity),
    NEWS_READING(R.string.mx_drawer_cat_news, R.drawable.ic_mx_cat_news),
    TRAVEL_MAPS(R.string.mx_drawer_cat_travel, R.drawable.ic_mx_cat_travel),
    LIFE_SHOPPING(R.string.mx_drawer_cat_shopping, R.drawable.ic_mx_cat_shopping),
    TOOLS(R.string.mx_drawer_cat_tools, R.drawable.ic_mx_cat_tools),
    SYSTEM(R.string.mx_drawer_cat_system, R.drawable.ic_mx_cat_system),
    OTHER(R.string.mx_drawer_cat_other, R.drawable.ic_mx_cat_other),
}

/**
 * Classifies launcher apps into [MxAppCategory] without IPC or network calls.
 *
 * Uses Android's [ApplicationInfo.category] and game flag first, then falls back to deterministic
 * package/component/label heuristics so AOSP, Google, and domestic apps without manifest category
 * metadata still land in intuitive groups.
 */
object MxAppCategoryClassifier {

    @JvmStatic
    fun classify(appInfo: AppInfo): MxAppCategory {
        val cn = appInfo.componentName
        val isSystem = (appInfo.runtimeStatusFlags and ItemInfoWithIcon.FLAG_SYSTEM_YES) != 0
        val title = appInfo.appTitle?.takeIf { it.isNotEmpty() } ?: appInfo.title
        return classify(
            appCategory = appInfo.appCategory,
            isGame = appInfo.isGame,
            isSystem = isSystem,
            packageName = cn?.packageName ?: appInfo.targetPackage,
            className = cn?.className,
            title = title,
        )
    }

    @JvmStatic
    fun classify(
        appCategory: Int,
        isGame: Boolean,
        isSystem: Boolean,
        packageName: String?,
        className: String?,
        title: CharSequence?,
    ): MxAppCategory {
        mapAndroidCategory(appCategory)?.let { return it }
        if (isGame) return MxAppCategory.GAME

        val pkg = packageName?.lowercase(Locale.ROOT).orEmpty()
        if (pkg.isNotEmpty()) {
            EXACT_PACKAGES[pkg]?.let { return it }
            matchPackagePrefix(pkg)?.let { return it }
        }

        val combined = buildString {
            append(pkg)
            if (!className.isNullOrEmpty()) {
                append('.')
                append(className.lowercase(Locale.ROOT))
            }
        }
        if (combined.isNotEmpty()) {
            matchPackageTokens(combined)?.let { return it }
        }

        val normalizedTitle = title?.toString()?.trim()?.lowercase(Locale.ROOT).orEmpty()
        if (normalizedTitle.isNotEmpty()) {
            matchTitleKeywords(normalizedTitle)?.let { return it }
        }

        return if (isSystem) MxAppCategory.SYSTEM else MxAppCategory.OTHER
    }

    private fun mapAndroidCategory(category: Int): MxAppCategory? = when (category) {
        ApplicationInfo.CATEGORY_GAME -> MxAppCategory.GAME
        ApplicationInfo.CATEGORY_SOCIAL -> MxAppCategory.SOCIAL
        ApplicationInfo.CATEGORY_AUDIO,
        ApplicationInfo.CATEGORY_VIDEO,
        ApplicationInfo.CATEGORY_IMAGE -> MxAppCategory.MEDIA
        ApplicationInfo.CATEGORY_PRODUCTIVITY -> MxAppCategory.PRODUCTIVITY
        ApplicationInfo.CATEGORY_NEWS -> MxAppCategory.NEWS_READING
        ApplicationInfo.CATEGORY_MAPS -> MxAppCategory.TRAVEL_MAPS
        ApplicationInfo.CATEGORY_ACCESSIBILITY -> MxAppCategory.TOOLS
        else -> null
    }

    private fun matchPackagePrefix(pkg: String): MxAppCategory? {
        for ((prefix, category) in PACKAGE_PREFIXES) {
            if (pkg.startsWith(prefix)) return category
        }
        return null
    }

    private fun matchPackageTokens(combined: String): MxAppCategory? {
        val tokens = combined.split('.', '_', '-', '$')
        for (token in tokens) {
            if (token.isEmpty()) continue
            PACKAGE_TOKEN_RULES[token]?.let { return it }
        }
        for ((needle, category) in PACKAGE_SUBSTRING_RULES) {
            if (combined.contains(needle)) return category
        }
        return null
    }

    private fun matchTitleKeywords(title: String): MxAppCategory? {
        for ((keyword, category) in TITLE_KEYWORDS) {
            if (title.contains(keyword)) return category
        }
        return null
    }

    private val EXACT_PACKAGES: Map<String, MxAppCategory> = mapOf(
        // Social & communication
        "com.tencent.mm" to MxAppCategory.SOCIAL,
        "com.tencent.mobileqq" to MxAppCategory.SOCIAL,
        "com.tencent.tim" to MxAppCategory.SOCIAL,
        "com.tencent.wework" to MxAppCategory.SOCIAL,
        "com.sina.weibo" to MxAppCategory.SOCIAL,
        "com.xingin.xhs" to MxAppCategory.SOCIAL,
        "com.alibaba.android.rimet" to MxAppCategory.SOCIAL,
        "com.ss.android.lark" to MxAppCategory.SOCIAL,
        "org.telegram.messenger" to MxAppCategory.SOCIAL,
        "com.whatsapp" to MxAppCategory.SOCIAL,
        "com.discord" to MxAppCategory.SOCIAL,
        "com.twitter.android" to MxAppCategory.SOCIAL,
        "com.instagram.android" to MxAppCategory.SOCIAL,
        "com.facebook.orca" to MxAppCategory.SOCIAL,
        "com.facebook.katana" to MxAppCategory.SOCIAL,
        "jp.naver.line.android" to MxAppCategory.SOCIAL,
        "com.Slack" to MxAppCategory.SOCIAL,
        "com.slack" to MxAppCategory.SOCIAL,
        "com.google.android.gm" to MxAppCategory.SOCIAL,
        "com.google.android.apps.messaging" to MxAppCategory.SOCIAL,
        "com.google.android.dialer" to MxAppCategory.SOCIAL,
        "com.google.android.contacts" to MxAppCategory.SOCIAL,
        "com.android.dialer" to MxAppCategory.SOCIAL,
        "com.android.contacts" to MxAppCategory.SOCIAL,
        "com.android.messaging" to MxAppCategory.SOCIAL,
        "com.android.mms" to MxAppCategory.SOCIAL,
        "com.android.email" to MxAppCategory.SOCIAL,
        "com.microsoft.office.outlook" to MxAppCategory.SOCIAL,
        "com.netease.mail" to MxAppCategory.SOCIAL,
        "com.tencent.androidqqmail" to MxAppCategory.SOCIAL,

        // Media & entertainment
        "tv.danmaku.bili" to MxAppCategory.MEDIA,
        "com.ss.android.ugc.aweme" to MxAppCategory.MEDIA,
        "com.zhiliaoapp.musically" to MxAppCategory.MEDIA,
        "com.smile.gifmaker" to MxAppCategory.MEDIA,
        "com.qiyi.video" to MxAppCategory.MEDIA,
        "com.tencent.qqlive" to MxAppCategory.MEDIA,
        "com.youku.phone" to MxAppCategory.MEDIA,
        "com.hunantv.imgo.activity" to MxAppCategory.MEDIA,
        "com.netease.cloudmusic" to MxAppCategory.MEDIA,
        "com.tencent.qqmusic" to MxAppCategory.MEDIA,
        "com.kugou.android" to MxAppCategory.MEDIA,
        "cn.kuwo.player" to MxAppCategory.MEDIA,
        "com.spotify.music" to MxAppCategory.MEDIA,
        "com.google.android.youtube" to MxAppCategory.MEDIA,
        "com.google.android.apps.youtube.music" to MxAppCategory.MEDIA,
        "com.netflix.mediaclient" to MxAppCategory.MEDIA,
        "com.google.android.apps.photos" to MxAppCategory.MEDIA,
        "com.google.android.googlecamera" to MxAppCategory.MEDIA,
        "com.android.camera" to MxAppCategory.MEDIA,
        "com.android.camera2" to MxAppCategory.MEDIA,
        "com.android.gallery" to MxAppCategory.MEDIA,
        "com.android.gallery3d" to MxAppCategory.MEDIA,
        "com.android.music" to MxAppCategory.MEDIA,
        "com.android.soundrecorder" to MxAppCategory.MEDIA,
        "org.videolan.vlc" to MxAppCategory.MEDIA,
        "com.ximalaya.ting.android" to MxAppCategory.MEDIA,

        // Games & game hubs
        "com.taptap" to MxAppCategory.GAME,
        "com.valvesoftware.android.steam.community" to MxAppCategory.GAME,
        "com.mojang.minecraftpe" to MxAppCategory.GAME,
        "com.roblox.client" to MxAppCategory.GAME,

        // Productivity & office
        "cn.wps.moffice_eng" to MxAppCategory.PRODUCTIVITY,
        "com.microsoft.office.officehubrow" to MxAppCategory.PRODUCTIVITY,
        "com.microsoft.office.word" to MxAppCategory.PRODUCTIVITY,
        "com.microsoft.office.excel" to MxAppCategory.PRODUCTIVITY,
        "com.microsoft.office.powerpoint" to MxAppCategory.PRODUCTIVITY,
        "com.google.android.calendar" to MxAppCategory.PRODUCTIVITY,
        "com.android.calendar" to MxAppCategory.PRODUCTIVITY,
        "com.google.android.keep" to MxAppCategory.PRODUCTIVITY,
        "com.google.android.apps.docs" to MxAppCategory.PRODUCTIVITY,
        "com.google.android.apps.docs.editors.docs" to MxAppCategory.PRODUCTIVITY,
        "com.google.android.apps.docs.editors.sheets" to MxAppCategory.PRODUCTIVITY,
        "com.google.android.apps.docs.editors.slides" to MxAppCategory.PRODUCTIVITY,
        "com.google.android.apps.translate" to MxAppCategory.PRODUCTIVITY,
        "com.baidu.netdisk" to MxAppCategory.PRODUCTIVITY,
        "com.alicloud.databox" to MxAppCategory.PRODUCTIVITY,
        "notion.id" to MxAppCategory.PRODUCTIVITY,
        "md.obsidian" to MxAppCategory.PRODUCTIVITY,
        "com.github.android" to MxAppCategory.PRODUCTIVITY,
        "com.youdao.note" to MxAppCategory.PRODUCTIVITY,
        "com.intsig.camscanner" to MxAppCategory.PRODUCTIVITY,

        // News & reading
        "com.ss.android.article.news" to MxAppCategory.NEWS_READING,
        "com.zhihu.android" to MxAppCategory.NEWS_READING,
        "com.tencent.weread" to MxAppCategory.NEWS_READING,
        "com.qidian.qdreader" to MxAppCategory.NEWS_READING,
        "com.dragon.read" to MxAppCategory.NEWS_READING,
        "com.amazon.kindle" to MxAppCategory.NEWS_READING,
        "com.reddit.frontpage" to MxAppCategory.NEWS_READING,
        "com.douban.frodo" to MxAppCategory.NEWS_READING,
        "com.google.android.apps.magazines" to MxAppCategory.NEWS_READING,
        "org.wikipedia" to MxAppCategory.NEWS_READING,

        // Travel, navigation & weather
        "com.google.android.apps.maps" to MxAppCategory.TRAVEL_MAPS,
        "com.autonavi.minimap" to MxAppCategory.TRAVEL_MAPS,
        "com.baidu.baidumap" to MxAppCategory.TRAVEL_MAPS,
        "com.tencent.map" to MxAppCategory.TRAVEL_MAPS,
        "com.sdu.didi.psnger" to MxAppCategory.TRAVEL_MAPS,
        "com.ubercab" to MxAppCategory.TRAVEL_MAPS,
        "com.mobileticket" to MxAppCategory.TRAVEL_MAPS,
        "ctrip.android.view" to MxAppCategory.TRAVEL_MAPS,
        "com.qunar" to MxAppCategory.TRAVEL_MAPS,
        "com.taobao.trip" to MxAppCategory.TRAVEL_MAPS,
        "com.booking" to MxAppCategory.TRAVEL_MAPS,
        "com.airbnb.android" to MxAppCategory.TRAVEL_MAPS,

        // Shopping, finance & lifestyle
        "com.taobao.taobao" to MxAppCategory.LIFE_SHOPPING,
        "com.tmall.wireless" to MxAppCategory.LIFE_SHOPPING,
        "com.jingdong.app.mall" to MxAppCategory.LIFE_SHOPPING,
        "com.xunmeng.pinduoduo" to MxAppCategory.LIFE_SHOPPING,
        "com.taobao.idlefish" to MxAppCategory.LIFE_SHOPPING,
        "com.sankuai.meituan" to MxAppCategory.LIFE_SHOPPING,
        "me.ele" to MxAppCategory.LIFE_SHOPPING,
        "com.dianping.v1" to MxAppCategory.LIFE_SHOPPING,
        "com.eg.android.alipaygphone" to MxAppCategory.LIFE_SHOPPING,
        "com.unionpay" to MxAppCategory.LIFE_SHOPPING,
        "com.amazon.mshop.android.shopping" to MxAppCategory.LIFE_SHOPPING,
        "com.ebay.mobile" to MxAppCategory.LIFE_SHOPPING,
        "com.gotokeep.keep" to MxAppCategory.LIFE_SHOPPING,
        "com.google.android.apps.walletnfcrel" to MxAppCategory.LIFE_SHOPPING,

        // Tools & utilities
        "com.android.chrome" to MxAppCategory.TOOLS,
        "com.android.browser" to MxAppCategory.TOOLS,
        "org.mozilla.firefox" to MxAppCategory.TOOLS,
        "com.microsoft.emmx" to MxAppCategory.TOOLS,
        "com.quark.browser" to MxAppCategory.TOOLS,
        "com.ucmobile" to MxAppCategory.TOOLS,
        "mark.via.gp" to MxAppCategory.TOOLS,
        "com.android.deskclock" to MxAppCategory.TOOLS,
        "com.google.android.deskclock" to MxAppCategory.TOOLS,
        "com.android.calculator2" to MxAppCategory.TOOLS,
        "com.google.android.calculator" to MxAppCategory.TOOLS,
        "com.android.documentsui" to MxAppCategory.TOOLS,
        "com.google.android.documentsui" to MxAppCategory.TOOLS,
        "com.google.android.apps.nbu.files" to MxAppCategory.TOOLS,
        "com.android.vending" to MxAppCategory.TOOLS,
        "com.coolapk.market" to MxAppCategory.TOOLS,
        "com.google.android.googlequicksearchbox" to MxAppCategory.TOOLS,
        "com.google.android.apps.authenticator2" to MxAppCategory.TOOLS,

        // System
        "com.android.settings" to MxAppCategory.SYSTEM,
        "com.android.stk" to MxAppCategory.SYSTEM,
        "com.google.android.apps.safetyhub" to MxAppCategory.SYSTEM,
        "com.google.android.apps.wellbeing" to MxAppCategory.SYSTEM,
    )

    private val PACKAGE_PREFIXES: List<Pair<String, MxAppCategory>> = listOf(
        "com.tencent.tmgp." to MxAppCategory.GAME,
        "com.mihoyo." to MxAppCategory.GAME,
        "com.hoyoverse." to MxAppCategory.GAME,
        "com.supercell." to MxAppCategory.GAME,
        "com.icbc." to MxAppCategory.LIFE_SHOPPING,
        "com.chinamworld." to MxAppCategory.LIFE_SHOPPING,
        "cmb.pb" to MxAppCategory.LIFE_SHOPPING,
        "com.android.bankabc" to MxAppCategory.LIFE_SHOPPING,
    )

    private val PACKAGE_TOKEN_RULES: Map<String, MxAppCategory> = mapOf(
        "dialer" to MxAppCategory.SOCIAL,
        "contacts" to MxAppCategory.SOCIAL,
        "messaging" to MxAppCategory.SOCIAL,
        "mms" to MxAppCategory.SOCIAL,
        "sms" to MxAppCategory.SOCIAL,
        "mail" to MxAppCategory.SOCIAL,
        "email" to MxAppCategory.SOCIAL,
        "chat" to MxAppCategory.SOCIAL,
        "im" to MxAppCategory.SOCIAL,

        "camera" to MxAppCategory.MEDIA,
        "gallery" to MxAppCategory.MEDIA,
        "gallery3d" to MxAppCategory.MEDIA,
        "photos" to MxAppCategory.MEDIA,
        "music" to MxAppCategory.MEDIA,
        "video" to MxAppCategory.MEDIA,
        "player" to MxAppCategory.MEDIA,
        "podcast" to MxAppCategory.MEDIA,
        "soundrecorder" to MxAppCategory.MEDIA,
        "recorder" to MxAppCategory.MEDIA,
        "radio" to MxAppCategory.MEDIA,

        "game" to MxAppCategory.GAME,
        "games" to MxAppCategory.GAME,

        "calendar" to MxAppCategory.PRODUCTIVITY,
        "notes" to MxAppCategory.PRODUCTIVITY,
        "note" to MxAppCategory.PRODUCTIVITY,
        "office" to MxAppCategory.PRODUCTIVITY,
        "docs" to MxAppCategory.PRODUCTIVITY,
        "translate" to MxAppCategory.PRODUCTIVITY,
        "scanner" to MxAppCategory.PRODUCTIVITY,

        "news" to MxAppCategory.NEWS_READING,
        "reader" to MxAppCategory.NEWS_READING,
        "ebook" to MxAppCategory.NEWS_READING,

        "maps" to MxAppCategory.TRAVEL_MAPS,
        "map" to MxAppCategory.TRAVEL_MAPS,
        "weather" to MxAppCategory.TRAVEL_MAPS,
        "compass" to MxAppCategory.TRAVEL_MAPS,
        "navigation" to MxAppCategory.TRAVEL_MAPS,

        "shop" to MxAppCategory.LIFE_SHOPPING,
        "shopping" to MxAppCategory.LIFE_SHOPPING,
        "mall" to MxAppCategory.LIFE_SHOPPING,
        "bank" to MxAppCategory.LIFE_SHOPPING,
        "pay" to MxAppCategory.LIFE_SHOPPING,
        "wallet" to MxAppCategory.LIFE_SHOPPING,
        "health" to MxAppCategory.LIFE_SHOPPING,
        "fitness" to MxAppCategory.LIFE_SHOPPING,

        "browser" to MxAppCategory.TOOLS,
        "calculator" to MxAppCategory.TOOLS,
        "calculator2" to MxAppCategory.TOOLS,
        "deskclock" to MxAppCategory.TOOLS,
        "clock" to MxAppCategory.TOOLS,
        "alarm" to MxAppCategory.TOOLS,
        "files" to MxAppCategory.TOOLS,
        "filemanager" to MxAppCategory.TOOLS,
        "documentsui" to MxAppCategory.TOOLS,
        "downloads" to MxAppCategory.TOOLS,
        "market" to MxAppCategory.TOOLS,
        "appstore" to MxAppCategory.TOOLS,
        "vpn" to MxAppCategory.TOOLS,
        "authenticator" to MxAppCategory.TOOLS,
        "inputmethod" to MxAppCategory.TOOLS,

        "settings" to MxAppCategory.SYSTEM,
    )

    private val PACKAGE_SUBSTRING_RULES: List<Pair<String, MxAppCategory>> = listOf(
        "fileexplorer" to MxAppCategory.TOOLS,
        "soundrecorder" to MxAppCategory.MEDIA,
        "screenrecorder" to MxAppCategory.TOOLS,
        "appmarket" to MxAppCategory.TOOLS,
        "themestore" to MxAppCategory.TOOLS,
        "wallpaper" to MxAppCategory.TOOLS,
    )

    private val TITLE_KEYWORDS: List<Pair<String, MxAppCategory>> = listOf(
        "电话" to MxAppCategory.SOCIAL,
        "拨号" to MxAppCategory.SOCIAL,
        "联系人" to MxAppCategory.SOCIAL,
        "通讯录" to MxAppCategory.SOCIAL,
        "短信" to MxAppCategory.SOCIAL,
        "信息" to MxAppCategory.SOCIAL,
        "邮箱" to MxAppCategory.SOCIAL,
        "邮件" to MxAppCategory.SOCIAL,
        "相机" to MxAppCategory.MEDIA,
        "相册" to MxAppCategory.MEDIA,
        "图库" to MxAppCategory.MEDIA,
        "音乐" to MxAppCategory.MEDIA,
        "视频" to MxAppCategory.MEDIA,
        "录音" to MxAppCategory.MEDIA,
        "播客" to MxAppCategory.MEDIA,
        "日历" to MxAppCategory.PRODUCTIVITY,
        "便签" to MxAppCategory.PRODUCTIVITY,
        "笔记" to MxAppCategory.PRODUCTIVITY,
        "备忘录" to MxAppCategory.PRODUCTIVITY,
        "网盘" to MxAppCategory.PRODUCTIVITY,
        "云盘" to MxAppCategory.PRODUCTIVITY,
        "文档" to MxAppCategory.PRODUCTIVITY,
        "翻译" to MxAppCategory.PRODUCTIVITY,
        "新闻" to MxAppCategory.NEWS_READING,
        "阅读" to MxAppCategory.NEWS_READING,
        "小说" to MxAppCategory.NEWS_READING,
        "地图" to MxAppCategory.TRAVEL_MAPS,
        "导航" to MxAppCategory.TRAVEL_MAPS,
        "天气" to MxAppCategory.TRAVEL_MAPS,
        "指南针" to MxAppCategory.TRAVEL_MAPS,
        "银行" to MxAppCategory.LIFE_SHOPPING,
        "钱包" to MxAppCategory.LIFE_SHOPPING,
        "支付" to MxAppCategory.LIFE_SHOPPING,
        "外卖" to MxAppCategory.LIFE_SHOPPING,
        "商城" to MxAppCategory.LIFE_SHOPPING,
        "健康" to MxAppCategory.LIFE_SHOPPING,
        "运动" to MxAppCategory.LIFE_SHOPPING,
        "浏览器" to MxAppCategory.TOOLS,
        "计算器" to MxAppCategory.TOOLS,
        "时钟" to MxAppCategory.TOOLS,
        "闹钟" to MxAppCategory.TOOLS,
        "文件" to MxAppCategory.TOOLS,
        "应用商店" to MxAppCategory.TOOLS,
        "应用市场" to MxAppCategory.TOOLS,
        "输入法" to MxAppCategory.TOOLS,
        "设置" to MxAppCategory.SYSTEM,
    )
}
