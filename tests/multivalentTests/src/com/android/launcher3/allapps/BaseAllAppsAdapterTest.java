/*
 * Copyright (C) 2026 The Android Open Source Project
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

import static com.android.launcher3.allapps.BaseAllAppsAdapter.VIEW_TYPE_ALL_APPS_DIVIDER;
import static com.android.launcher3.allapps.BaseAllAppsAdapter.VIEW_TYPE_PRIVATE_SPACE_APP_ICON;
import static com.android.launcher3.allapps.BaseAllAppsAdapter.VIEW_TYPE_WORK_EDU_CARD;
import static org.junit.Assert.assertFalse;
import static org.junit.Assert.assertTrue;
import static org.mockito.Mockito.doReturn;
import static org.mockito.Mockito.mock;

import android.content.ComponentName;
import android.os.Process;
import android.os.UserHandle;
import android.platform.test.annotations.DisableFlags;
import android.platform.test.annotations.EnableFlags;
import android.platform.test.flag.junit.SetFlagsRule;
import android.view.LayoutInflater;
import android.widget.FrameLayout;

import androidx.test.ext.junit.runners.AndroidJUnit4;
import androidx.test.filters.SmallTest;

import com.android.launcher3.Flags;
import com.android.launcher3.InvariantDeviceProfile;
import com.android.launcher3.R;
import com.android.launcher3.allapps.BaseAllAppsAdapter.AdapterItem;
import com.android.launcher3.allapps.BaseAllAppsAdapter.ViewHolder;
import com.android.launcher3.allapps.search.SearchAdapterProvider;
import com.android.launcher3.model.data.AppInfo;
import com.android.launcher3.util.AppInfoTestUtils;
import com.android.launcher3.util.SandboxApplication;
import com.android.launcher3.util.TestActivityContext;

import org.junit.Rule;
import org.junit.Test;
import org.junit.runner.RunWith;

@SmallTest
@RunWith(AndroidJUnit4.class)
public class BaseAllAppsAdapterTest {

    @Rule public final SetFlagsRule setFlagsRule = new SetFlagsRule();
    @Rule public SandboxApplication app = new SandboxApplication().withModelDependency();
    @Rule public TestActivityContext context = new TestActivityContext(app);

    @Test
    public void testAdapterItemIsSameAs_DifferentApps() {
        UserHandle user = Process.myUserHandle();
        ComponentName cn1 = new ComponentName("com.pkg1", "Cls1");
        AppInfo app1 = AppInfoTestUtils.createAppInfo(cn1, "App1", user);
        ComponentName cn2 = new ComponentName("com.pkg2", "Cls2");
        AppInfo app2 = AppInfoTestUtils.createAppInfo(cn2, "App2", user);

        AdapterItem item1 = AdapterItem.asApp(app1);
        AdapterItem item2 = AdapterItem.asApp(app2);

        assertFalse("Different apps should not be same", item1.isSameAs(item2));
    }

    @Test
    public void testAdapterItemIsSameAs_SameApp() {
        UserHandle user = Process.myUserHandle();
        ComponentName cn1 = new ComponentName("com.pkg1", "Cls1");
        AppInfo app1 = AppInfoTestUtils.createAppInfo(cn1, "App1", user);

        AdapterItem item1 = AdapterItem.asApp(app1);
        AdapterItem item2 = AdapterItem.asApp(app1);

        assertTrue("Same app should be same", item1.isSameAs(item2));
    }

    @Test
    public void testAdapterItemIsSameAs_DifferentViewTypes() {
        UserHandle user = Process.myUserHandle();
        ComponentName cn1 = new ComponentName("com.pkg1", "Cls1");
        AppInfo app = AppInfoTestUtils.createAppInfo(cn1, "App1", user);

        AdapterItem item1 = AdapterItem.asApp(app);
        AdapterItem item2 = new AdapterItem(VIEW_TYPE_ALL_APPS_DIVIDER);

        assertFalse("Different view types should not be same", item1.isSameAs(item2));
    }

    @Test
    public void testAdapterItemIsSameAs_PrivateSpaceAppIcon() {
        UserHandle user = Process.myUserHandle();
        ComponentName cn1 = new ComponentName("com.pkg1", "Cls1");
        AppInfo app1 = AppInfoTestUtils.createAppInfo(cn1, "App1", user);

        AdapterItem item1 = new AdapterItem(VIEW_TYPE_PRIVATE_SPACE_APP_ICON);
        item1.itemInfo = app1;

        AdapterItem item2 = new AdapterItem(VIEW_TYPE_PRIVATE_SPACE_APP_ICON);
        item2.itemInfo = app1;

        assertTrue("Same private space app should be same", item1.isSameAs(item2));

        ComponentName cn2 = new ComponentName("com.pkg2", "Cls2");
        AppInfo app2 = AppInfoTestUtils.createAppInfo(cn2, "App2", user);
        AdapterItem item3 = new AdapterItem(VIEW_TYPE_PRIVATE_SPACE_APP_ICON);
        item3.itemInfo = app2;

        assertFalse("Different private space apps should not be same", item1.isSameAs(item3));
    }

    @Test
    @EnableFlags(Flags.FLAG_ENABLE_DESKTOP_WORK_PROFILE_EDUCATION_CARD)
    public void testOnCreateViewHolder_workEduCard_desktop_flagOn_inflatesDesktopLayout() {
        context.getDeviceProfile().inv.deviceType = InvariantDeviceProfile.TYPE_DESKTOP;
        LayoutInflater inflater = LayoutInflater.from(context);
        AlphabeticalAppsList appsList = new AlphabeticalAppsList(context, null, null, null);
        SearchAdapterProvider<?> searchAdapterProvider = mock(SearchAdapterProvider.class);
        doReturn(new int[0]).when(searchAdapterProvider).getSupportedItemsPerRowArray();

        AllAppsGridAdapter adapter = new AllAppsGridAdapter(
                context, inflater, appsList, searchAdapterProvider);
        FrameLayout parent = new FrameLayout(context);

        ViewHolder holder = adapter.onCreateViewHolder(parent, VIEW_TYPE_WORK_EDU_CARD);
        assertTrue("ViewHolder item view should be WorkEduCard",
                holder.itemView instanceof WorkEduCard);
        assertTrue("Desktop layout should contain work_apps_edu_icon",
                holder.itemView.findViewById(R.id.work_apps_edu_icon) != null);
    }

    @Test
    @DisableFlags(Flags.FLAG_ENABLE_DESKTOP_WORK_PROFILE_EDUCATION_CARD)
    public void testOnCreateViewHolder_workEduCard_desktop_flagOff_inflatesStandardLayout() {
        context.getDeviceProfile().inv.deviceType = InvariantDeviceProfile.TYPE_DESKTOP;
        LayoutInflater inflater = LayoutInflater.from(context);
        AlphabeticalAppsList appsList = new AlphabeticalAppsList(context, null, null, null);
        SearchAdapterProvider<?> searchAdapterProvider = mock(SearchAdapterProvider.class);
        doReturn(new int[0]).when(searchAdapterProvider).getSupportedItemsPerRowArray();

        AllAppsGridAdapter adapter = new AllAppsGridAdapter(
                context, inflater, appsList, searchAdapterProvider);
        FrameLayout parent = new FrameLayout(context);

        ViewHolder holder = adapter.onCreateViewHolder(parent, VIEW_TYPE_WORK_EDU_CARD);
        assertTrue("ViewHolder item view should be WorkEduCard",
                holder.itemView instanceof WorkEduCard);
        assertTrue("Standard layout should not contain work_apps_edu_icon",
                holder.itemView.findViewById(R.id.work_apps_edu_icon) == null);
    }

    @Test
    @EnableFlags(Flags.FLAG_ENABLE_DESKTOP_WORK_PROFILE_EDUCATION_CARD)
    public void testOnCreateViewHolder_workEduCard_phone_flagOn_inflatesStandardLayout() {
        context.getDeviceProfile().inv.deviceType = InvariantDeviceProfile.TYPE_PHONE;
        LayoutInflater inflater = LayoutInflater.from(context);
        AlphabeticalAppsList appsList = new AlphabeticalAppsList(context, null, null, null);
        SearchAdapterProvider<?> searchAdapterProvider = mock(SearchAdapterProvider.class);
        doReturn(new int[0]).when(searchAdapterProvider).getSupportedItemsPerRowArray();

        AllAppsGridAdapter adapter = new AllAppsGridAdapter(
                context, inflater, appsList, searchAdapterProvider);
        FrameLayout parent = new FrameLayout(context);

        ViewHolder holder = adapter.onCreateViewHolder(parent, VIEW_TYPE_WORK_EDU_CARD);
        assertTrue("ViewHolder item view should be WorkEduCard",
                holder.itemView instanceof WorkEduCard);
        assertTrue("Standard layout should not contain work_apps_edu_icon",
                holder.itemView.findViewById(R.id.work_apps_edu_icon) == null);
    }

    @Test
    @DisableFlags(Flags.FLAG_ENABLE_DESKTOP_WORK_PROFILE_EDUCATION_CARD)
    public void testOnCreateViewHolder_workEduCard_phone_flagOff_inflatesStandardLayout() {
        context.getDeviceProfile().inv.deviceType = InvariantDeviceProfile.TYPE_PHONE;
        LayoutInflater inflater = LayoutInflater.from(context);
        AlphabeticalAppsList appsList = new AlphabeticalAppsList(context, null, null, null);
        SearchAdapterProvider<?> searchAdapterProvider = mock(SearchAdapterProvider.class);
        doReturn(new int[0]).when(searchAdapterProvider).getSupportedItemsPerRowArray();

        AllAppsGridAdapter adapter = new AllAppsGridAdapter(
                context, inflater, appsList, searchAdapterProvider);
        FrameLayout parent = new FrameLayout(context);

        ViewHolder holder = adapter.onCreateViewHolder(parent, VIEW_TYPE_WORK_EDU_CARD);
        assertTrue("ViewHolder item view should be WorkEduCard",
                holder.itemView instanceof WorkEduCard);
        assertTrue("Standard layout should not contain work_apps_edu_icon",
                holder.itemView.findViewById(R.id.work_apps_edu_icon) == null);
    }
}

