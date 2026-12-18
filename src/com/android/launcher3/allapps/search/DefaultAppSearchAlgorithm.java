/*
 * Copyright (C) 2015 The Android Open Source Project
 *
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

import static com.android.launcher3.allapps.BaseAllAppsAdapter.VIEW_TYPE_EMPTY_SEARCH;
import static com.android.launcher3.model.data.ItemInfoWithIcon.FLAG_DISABLED_QUIET_USER;

import android.content.Context;
import android.os.Handler;

import androidx.annotation.AnyThread;

import com.android.launcher3.LauncherAppState;
import com.android.launcher3.allapps.BaseAllAppsAdapter.AdapterItem;
import com.android.launcher3.model.data.AppInfo;
import com.android.launcher3.pm.UserCache;
import com.android.launcher3.pm.UserManagerState;
import com.android.launcher3.search.SearchAlgorithm;
import com.android.launcher3.search.SearchCallback;
import com.android.launcher3.search.StringMatcherUtility;
import com.android.launcher3.util.LooperExecutor;

import java.util.ArrayList;
import java.util.List;
import java.util.concurrent.atomic.AtomicInteger;
import java.util.function.Predicate;

/**
 * The default search implementation.
 */
public class DefaultAppSearchAlgorithm implements SearchAlgorithm<AdapterItem> {

    private static final int MAX_RESULTS_COUNT = 5;

    private final LauncherAppState mAppState;
    private final UserCache mUserCache;
    private final AtomicInteger mRequestId = new AtomicInteger();
    private final Handler mResultHandler;
    private final boolean mAddNoResultsMessage;

    public DefaultAppSearchAlgorithm(Context context, LooperExecutor uiExecutor) {
        this(context, uiExecutor, false);
    }

    public DefaultAppSearchAlgorithm(
            Context context, LooperExecutor uiExecutor, boolean addNoResultsMessage) {
        mAppState = LauncherAppState.getInstance(context);
        mUserCache = UserCache.INSTANCE.get(context);
        mResultHandler = new Handler(uiExecutor.getLooper());
        mAddNoResultsMessage = addNoResultsMessage;
    }

    @Override
    public void cancel(boolean interruptActiveRequests) {
        if (interruptActiveRequests) {
            mRequestId.incrementAndGet();
            mResultHandler.removeCallbacksAndMessages(null);
        }
    }

    @Override
    public void doSearch(String query, SearchCallback<AdapterItem> callback) {
        int requestId = mRequestId.incrementAndGet();
        mAppState.getModel().enqueueModelUpdateTask((taskController, dataModel, apps) -> {
            if (requestId != mRequestId.get()) {
                return;
            }
            UserManagerState users = mUserCache.getUserManagerState();
            ArrayList<AdapterItem> result = getTitleMatchResult(apps.data, query,
                    app -> isSearchable(app, users));
            mResultHandler.post(() -> {
                if (requestId != mRequestId.get()) {
                    return;
                }
                UserManagerState currentUsers = mUserCache.getUserManagerState();
                result.removeIf(item -> !isSearchable((AppInfo) item.itemInfo, currentUsers));
                if (mAddNoResultsMessage && result.isEmpty()) {
                    result.add(getEmptyMessageAdapterItem(query));
                }
                callback.onSearchResult(query, result);
            });
        });
    }

    private static AdapterItem getEmptyMessageAdapterItem(String query) {
        AdapterItem item = new AdapterItem(VIEW_TYPE_EMPTY_SEARCH);
        // Add a place holder info to propagate the query
        AppInfo placeHolder = new AppInfo();
        placeHolder.title = query;
        item.itemInfo = placeHolder;
        return item;
    }

    static boolean isSearchable(AppInfo app, UserManagerState users) {
        UserCache.CachedUserInfo user = users.getCachedInfoOrNull(app.user);
        return user != null && (!user.getIconInfo().isPrivate()
                || (user.isUnlocked() && !user.isQuietModeEnabled()
                        && (app.runtimeStatusFlags & FLAG_DISABLED_QUIET_USER) == 0));
    }

    /** Matches original titles first, then full pinyin and initials. */
    @AnyThread
    public static ArrayList<AdapterItem> getTitleMatchResult(List<AppInfo> apps, String query) {
        return getTitleMatchResult(apps, query, app -> true);
    }

    private static ArrayList<AdapterItem> getTitleMatchResult(List<AppInfo> apps, String query,
            Predicate<AppInfo> isSearchable) {
        ArrayList<AdapterItem> result = new ArrayList<>(MAX_RESULTS_COUNT);
        if (query.isEmpty()) {
            return result;
        }
        String queryTextLower = query.toLowerCase();
        String pinyinQuery = PinyinSearch.normalizeQuery(query);
        StringMatcherUtility.StringMatcher matcher =
                StringMatcherUtility.StringMatcher.getInstance();
        ArrayList<AppInfo> titleMatches = new ArrayList<>(MAX_RESULTS_COUNT);
        ArrayList<AppInfo> pinyinCandidates = new ArrayList<>();
        for (AppInfo app : apps) {
            if (app.title == null || !isSearchable.test(app)) {
                continue;
            }
            String title = app.title.toString();
            if (title.equalsIgnoreCase(query)) {
                result.add(AdapterItem.asApp(app));
                if (result.size() == MAX_RESULTS_COUNT) {
                    return result;
                }
            } else if (StringMatcherUtility.matches(queryTextLower, title, matcher)) {
                if (titleMatches.size() < MAX_RESULTS_COUNT) {
                    titleMatches.add(app);
                }
            } else if (!pinyinQuery.isEmpty() && titleMatches.size() < MAX_RESULTS_COUNT) {
                pinyinCandidates.add(app);
            }
        }
        appendMatches(result, titleMatches);
        if (result.size() == MAX_RESULTS_COUNT) {
            return result;
        }
        ArrayList<AppInfo> initialsMatches = new ArrayList<>(MAX_RESULTS_COUNT - result.size());
        for (AppInfo app : pinyinCandidates) {
            PinyinSearch pinyin = PinyinSearch.forTitle(app.title.toString());
            if (pinyin.full.startsWith(pinyinQuery)) {
                result.add(AdapterItem.asApp(app));
                if (result.size() == MAX_RESULTS_COUNT) {
                    return result;
                }
            } else if (pinyin.initials.startsWith(pinyinQuery)
                    && initialsMatches.size() < MAX_RESULTS_COUNT - result.size()) {
                initialsMatches.add(app);
            }
        }
        appendMatches(result, initialsMatches);
        return result;
    }

    private static void appendMatches(ArrayList<AdapterItem> result, List<AppInfo> matches) {
        for (AppInfo app : matches) {
            if (result.size() == MAX_RESULTS_COUNT) {
                break;
            }
            result.add(AdapterItem.asApp(app));
        }
    }
}
