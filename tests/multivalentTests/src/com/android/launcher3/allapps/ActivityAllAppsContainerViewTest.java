/*
 * Copyright (C) 2023 The Android Open Source Project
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
package com.android.launcher3.allapps;

import static com.android.launcher3.model.data.AppInfo.EMPTY_ARRAY;
import static com.android.launcher3.util.Executors.UI_HELPER_EXECUTOR;

import static com.google.common.truth.Truth.assertThat;

import static org.mockito.Mockito.*;
import static org.mockito.Mockito.doReturn;

import android.content.ComponentName;
import android.content.Intent;
import android.os.UserHandle;
import android.os.UserManager;
import android.platform.test.annotations.DisableFlags;
import android.platform.test.annotations.EnableFlags;
import android.platform.test.flag.junit.SetFlagsRule;
import android.view.View;

import androidx.test.annotation.UiThreadTest;
import androidx.test.ext.junit.runners.AndroidJUnit4;
import androidx.test.filters.SmallTest;

import com.android.launcher3.Flags;
import com.android.launcher3.InvariantDeviceProfile;
import com.android.launcher3.allapps.search.SearchAdapterProvider;
import com.android.launcher3.logging.StatsLogManager;
import com.android.launcher3.model.data.AppInfo;
import com.android.launcher3.pm.UserCache;
import com.android.launcher3.taskbar.TaskbarInteractor;
import com.android.launcher3.util.SandboxApplication;
import com.android.launcher3.util.TestActivityContext;
import com.android.launcher3.util.UserIconInfo;
import com.android.launcher3.util.rule.MockUsersRule;
import com.android.launcher3.util.rule.MockUsersRule.MockUser;
import com.android.users.UserType;

import org.junit.Before;
import org.junit.Rule;
import org.junit.Test;
import org.junit.runner.RunWith;
import org.mockito.Mock;
import org.mockito.junit.MockitoJUnit;
import org.mockito.junit.MockitoRule;

import java.util.ArrayList;

@SmallTest
@RunWith(AndroidJUnit4.class)
@MockUser(userType = UserType.MAIN)
@MockUser(userType = UserType.WORK)
public class ActivityAllAppsContainerViewTest {

    @Rule public MockitoRule mockitoRule = MockitoJUnit.rule();
    @Rule public SandboxApplication app = new SandboxApplication().withModelDependency();
    @Rule public MockUsersRule mockUserRule = new MockUsersRule(app);
    @Rule public TestActivityContext mContext = new TestActivityContext(app);

    private UserHandle mWorkHandle;

    @Mock
    private StatsLogManager mStatsLogManager;
    @Mock
    private TaskbarInteractor mTaskbarInteractor;
    private AppInfo[] mWorkAppInfo;
    private ActivityAllAppsContainerView<?> mActivityAllAppsContainerView;
    private WorkProfileManager mWorkManager;

    @Rule public final SetFlagsRule mSetFlagsRule = new SetFlagsRule();

    @Before
    public void setUp() {
        mActivityAllAppsContainerView = new ActivityAllAppsContainerView(mContext);
        mWorkHandle = mockUserRule.findUser(UserIconInfo::isWork);
        mContext.setMyTaskbarInteractor(mTaskbarInteractor);

        mWorkManager = new WorkProfileManager(mActivityAllAppsContainerView,
                mStatsLogManager, UserCache.getInstance(app));
        mActivityAllAppsContainerView.setWorkManager(mWorkManager);
        ComponentName componentName = new ComponentName(mContext,
                "com.android.launcher3.tests.Activity" + "Gmail");
        AppInfo gmailWorkAppInfo = new AppInfo(componentName, "Gmail", mWorkHandle, new Intent());
        mWorkAppInfo = new AppInfo[]{gmailWorkAppInfo};
    }

    @Test
    public void testOnAppsUpdatedWithoutWorkApps_shouldShowTabsIsFalse() {
        mActivityAllAppsContainerView.getAppsStore().setApps(EMPTY_ARRAY, 0, null);

        mActivityAllAppsContainerView.onAppsUpdated();

        assertThat(mActivityAllAppsContainerView.shouldShowTabs()).isEqualTo(false);
    }

    @Test
    public void testOnAppsUpdatedWithWorkApps_shouldShowTabsIsTrue() {
        mActivityAllAppsContainerView.getAppsStore().setApps(mWorkAppInfo, 0, null);

        mActivityAllAppsContainerView.onAppsUpdated();

        assertThat(mActivityAllAppsContainerView.shouldShowTabs()).isEqualTo(true);
    }

    @Test
    public void testWorkProfileEnabled_requestQuietModeCalledCorrectly() throws Exception {
        /* Setup */
        UserManager userManager = app.spyService(UserManager.class);
        doReturn(true).when(userManager).requestQuietModeEnabled(false, mWorkHandle);

        /* Execution */
        mWorkManager.setWorkProfileEnabled(true);

        /* Assertion */
        awaitTasksCompleted();
        verify(userManager).requestQuietModeEnabled(false, mWorkHandle);
    }

    @Test
    public void testSetVisibility_isGone() {
        mActivityAllAppsContainerView.setVisibility(View.VISIBLE);
        mActivityAllAppsContainerView.setVisibility(View.GONE);
        assertThat(mActivityAllAppsContainerView.getVisibility()).isEqualTo(View.GONE);
    }

    @Test
    public void testSetVisibility_isInvisible() {
        mActivityAllAppsContainerView.setVisibility(View.VISIBLE);
        mActivityAllAppsContainerView.setVisibility(View.INVISIBLE);
        assertThat(mActivityAllAppsContainerView.getVisibility()).isEqualTo(View.INVISIBLE);
    }

    @Test
    @EnableFlags(Flags.FLAG_ALL_APPS_SURFACE)
    public void testSetVisibility_whenSurfaceEnabledandTaskbarInteractorNotNull_doesNotChange() {
        mActivityAllAppsContainerView.setVisibility(View.GONE);
        mActivityAllAppsContainerView.setVisibility(View.VISIBLE);
        assertThat(mActivityAllAppsContainerView.getVisibility()).isEqualTo(View.GONE);
    }

    @Test
    @EnableFlags(Flags.FLAG_ALL_APPS_SURFACE)
    public void testSetVisibility_whenSurfaceEnabledandTaskbarInteractorIsNull_becomesVisible() {
        mContext.setMyTaskbarInteractor(null);
        mActivityAllAppsContainerView.setVisibility(View.GONE);

        mActivityAllAppsContainerView.setVisibility(View.VISIBLE);

        assertThat(mActivityAllAppsContainerView.getVisibility()).isEqualTo(View.VISIBLE);
    }

    @Test
    @DisableFlags(Flags.FLAG_ALL_APPS_SURFACE)
    public void testSetVisibility_whenAllAppsSurfaceDisabled_becomesVisible() {
        mActivityAllAppsContainerView.setVisibility(View.GONE);
        mActivityAllAppsContainerView.setVisibility(View.VISIBLE);
        assertThat(mActivityAllAppsContainerView.getVisibility()).isEqualTo(View.VISIBLE);
    }

    @Test
    @UiThreadTest
    public void testSetSearchResults_whenShouldScrollToTopIsFalse_doesNotScrollToTop() {
        ActivityAllAppsContainerView<?> appsContainerViewSpy = setupMocksForSearchTest();

        appsContainerViewSpy.setSearchResults(new ArrayList<>(),
                /*shouldScrollToTopOnChange*/ true);
        verify(appsContainerViewSpy.getSearchRecyclerView(), times(1)).scrollToTop();

        appsContainerViewSpy.setSearchResults(new ArrayList<>(),
                /*shouldScrollToTopOnChange*/ false);
        verify(appsContainerViewSpy.getSearchRecyclerView(), times(1)).scrollToTop();
    }

    @Test
    @UiThreadTest
    public void testSetSearchResults_whenShouldScrollToTopIsTrue_scrollToTop() {
        ActivityAllAppsContainerView<?> appsContainerViewSpy = setupMocksForSearchTest();

        appsContainerViewSpy.setSearchResults(new ArrayList<>(),
                /*shouldScrollToTopOnChange*/ true);
        verify(appsContainerViewSpy.getSearchRecyclerView(), times(1)).scrollToTop();

        appsContainerViewSpy.setSearchResults(new ArrayList<>(),
                /*shouldScrollToTopOnChange*/ true);
        verify(appsContainerViewSpy.getSearchRecyclerView(), times(2)).scrollToTop();
    }

    @Test
    @UiThreadTest
    public void testOnClearSearchResult_whenNotDesktop_clearsHighlightAndAnimatesToSearchState() {
        mContext.getDeviceProfile().inv.deviceType = InvariantDeviceProfile.TYPE_PHONE;
        ActivityAllAppsContainerView<?> appsContainerViewSpy = setupMocksForSearchTest();
        doNothing().when(appsContainerViewSpy).rebindAdapters();

        appsContainerViewSpy.onClearSearchResult();

        verify(appsContainerViewSpy.getMainAdapterProvider()).clearHighlightedItem();
        verify(appsContainerViewSpy).animateToSearchState(false);
        verify(appsContainerViewSpy).rebindAdapters();
    }

    @Test
    @UiThreadTest
    public void testOnClearSearchResult_whenDesktop_clearsHighlightAndAnimatesWithZeroDuration() {
        mContext.getDeviceProfile().inv.deviceType = InvariantDeviceProfile.TYPE_DESKTOP;
        ActivityAllAppsContainerView<?> appsContainerViewSpy = setupMocksForSearchTest();
        doNothing().when(appsContainerViewSpy).rebindAdapters();

        appsContainerViewSpy.onClearSearchResult();

        verify(appsContainerViewSpy.getMainAdapterProvider()).clearHighlightedItem();
        verify(appsContainerViewSpy).animateToSearchState(false, 0);
        verify(appsContainerViewSpy).rebindAdapters();
    }

    @Test
    @UiThreadTest
    public void testUpdateWorkUI_callsUpdateStringAndIconOnWorkUtilityView() {
        // Arrange: Mock WorkProfileManager and WorkUtilityView
        WorkProfileManager workManager = mock(WorkProfileManager.class);
        WorkUtilityView workUtilityView = mock(WorkUtilityView.class);
        doReturn(workUtilityView).when(workManager).getWorkUtilityView();
        mActivityAllAppsContainerView.setWorkManager(workManager);

        // Act: Invoke updateWorkUI
        mActivityAllAppsContainerView.updateWorkUI();

        // Assert: Verify that updateStringAndIcon is called on WorkUtilityView
        verify(workUtilityView).updateStringAndIcon();
    }

    private static void awaitTasksCompleted() throws Exception {
        UI_HELPER_EXECUTOR.submit(() -> null).get();
    }

    private ActivityAllAppsContainerView<?> setupMocksForSearchTest() {
        ActivityAllAppsContainerView<?> appsContainerViewSpy =
                spy(mActivityAllAppsContainerView);

        SearchRecyclerView searchRecyclerViewMock = mock(SearchRecyclerView.class);
        doReturn(searchRecyclerViewMock).when(appsContainerViewSpy).getSearchRecyclerView();

        SearchAdapterProvider<?> searchAdapterProviderMock =
                mock(SearchAdapterProvider.class);
        doReturn(searchAdapterProviderMock).when(appsContainerViewSpy).getMainAdapterProvider();

        AlphabeticalAppsList searchResultListMock = mock(AlphabeticalAppsList.class);
        doReturn(searchResultListMock).when(appsContainerViewSpy).getSearchResultList();
        doReturn(true).when(searchResultListMock).setSearchResults(any());
        doNothing().when(appsContainerViewSpy).animateToSearchState(anyBoolean());
        doNothing().when(appsContainerViewSpy).animateToSearchState(anyBoolean(), anyLong());

        return appsContainerViewSpy;
    }
}
