/*
 * Copyright (C) 2024 The Android Open Source Project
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

import static android.app.admin.DevicePolicyResources.Drawables.Source.LAUNCHER_OFF_BUTTON;
import static android.app.admin.DevicePolicyResources.Drawables.Style.SOLID_COLORED;
import static android.app.admin.DevicePolicyResources.Drawables.WORK_PROFILE_OFF_ICON;
import static android.view.View.VISIBLE;

import static com.android.systemui.shared.Flags.FLAG_ENABLE_DYNAMIC_WORK_PROFILE_ICON_VIA_DPM;

import static com.google.common.truth.Truth.assertThat;

import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.eq;
import static org.mockito.Mockito.doReturn;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.verify;

import android.app.admin.DevicePolicyManager;
import android.app.admin.DevicePolicyResourcesManager;
import android.graphics.Bitmap;
import android.graphics.Canvas;
import android.graphics.drawable.BitmapDrawable;
import android.graphics.drawable.Drawable;
import android.platform.test.annotations.DisableFlags;
import android.platform.test.annotations.EnableFlags;
import android.platform.test.flag.junit.SetFlagsRule;
import android.view.ViewGroup;

import androidx.test.ext.junit.runners.AndroidJUnit4;
import androidx.test.filters.SmallTest;

import com.android.launcher3.R;
import com.android.launcher3.util.SandboxApplication;
import com.android.launcher3.util.TestActivityContext;

import org.junit.Rule;
import org.junit.Test;
import org.junit.runner.RunWith;
import org.mockito.Mockito;
import org.mockito.junit.MockitoJUnit;
import org.mockito.junit.MockitoRule;

@SmallTest
@RunWith(AndroidJUnit4.class)
public class WorkUtilityViewTest {

    @Rule public MockitoRule mockitoRule = MockitoJUnit.rule();

    @Rule public final SandboxApplication app = new SandboxApplication();

    @Rule
    public TestActivityContext context = new TestActivityContext(app,
            R.style.DynamicColorsBaseLauncherTheme);

    @Rule public final SetFlagsRule mSetFlagsRule = new SetFlagsRule();

    private WorkUtilityView inflateWorkUtilityView() {
        return (WorkUtilityView) ViewGroup.inflate(context,
                R.layout.work_mode_utility_view, null);
    }

    private Bitmap getBitmap(Drawable drawable) {
        if (drawable instanceof BitmapDrawable) {
            return ((BitmapDrawable) drawable).getBitmap();
        }
        int width = drawable.getIntrinsicWidth() <= 0 ? 1 : drawable.getIntrinsicWidth();
        int height = drawable.getIntrinsicHeight() <= 0 ? 1 : drawable.getIntrinsicHeight();
        Bitmap result = Bitmap.createBitmap(width, height, Bitmap.Config.ARGB_8888);
        Canvas canvas = new Canvas(result);
        drawable.setBounds(0, 0, canvas.getWidth(), canvas.getHeight());
        drawable.draw(canvas);
        return result;
    }

    @Test
    public void testScheduler_visible() {
        WorkUtilityView workUtilityView = Mockito.spy(inflateWorkUtilityView());
        doReturn(true).when(workUtilityView).shouldUseScheduler();

        workUtilityView.onFinishInflate();

        assertThat(workUtilityView.getSchedulerButton().getVisibility()).isEqualTo(VISIBLE);
        assertThat(workUtilityView.getSchedulerButton().hasOnClickListeners()).isEqualTo(true);
    }

    @Test
    @DisableFlags(FLAG_ENABLE_DYNAMIC_WORK_PROFILE_ICON_VIA_DPM)
    public void testOnFinishInflate_flagDisabled_doesNotCallDpm() {
        DevicePolicyManager dpm = app.spyService(DevicePolicyManager.class, Mockito::spy);
        DevicePolicyResourcesManager resourcesManager = mock(DevicePolicyResourcesManager.class);
        doReturn(resourcesManager).when(dpm).getResources();

        WorkUtilityView workUtilityView = inflateWorkUtilityView();

        verify(resourcesManager, never()).getDrawable(any(), any(), any(), any());
        assertThat(getBitmap(workUtilityView.getWorkIcon().getDrawable())
                .sameAs(getBitmap(context.getDrawable(R.drawable.ic_corp_off))))
                .isTrue();
    }

    @Test
    @EnableFlags(FLAG_ENABLE_DYNAMIC_WORK_PROFILE_ICON_VIA_DPM)
    public void testOnFinishInflate_flagEnabled_fetchesIconFromDpm() {
        DevicePolicyManager dpm = app.spyService(DevicePolicyManager.class, Mockito::spy);
        DevicePolicyResourcesManager resourcesManager = mock(DevicePolicyResourcesManager.class);
        Drawable mockDrawable = mock(Drawable.class);

        doReturn(mockDrawable).when(resourcesManager).getDrawable(
                eq(WORK_PROFILE_OFF_ICON),
                eq(SOLID_COLORED),
                eq(LAUNCHER_OFF_BUTTON),
                any());
        doReturn(resourcesManager).when(dpm).getResources();

        WorkUtilityView workUtilityView = inflateWorkUtilityView();

        verify(resourcesManager).getDrawable(
                eq(WORK_PROFILE_OFF_ICON),
                eq(SOLID_COLORED),
                eq(LAUNCHER_OFF_BUTTON),
                any());
        assertThat(workUtilityView.getWorkIcon().getDrawable()).isEqualTo(mockDrawable);
    }

    @Test
    @EnableFlags(FLAG_ENABLE_DYNAMIC_WORK_PROFILE_ICON_VIA_DPM)
    public void testOnFinishInflate_flagEnabled_dpmReturnsNull_usesFallbackIcon() {
        DevicePolicyManager dpm = app.spyService(DevicePolicyManager.class, Mockito::spy);
        DevicePolicyResourcesManager resourcesManager = mock(DevicePolicyResourcesManager.class);
        doReturn(null).when(resourcesManager).getDrawable(
                eq(WORK_PROFILE_OFF_ICON),
                eq(SOLID_COLORED),
                eq(LAUNCHER_OFF_BUTTON),
                any());
        doReturn(resourcesManager).when(dpm).getResources();

        WorkUtilityView workUtilityView = inflateWorkUtilityView();

        verify(resourcesManager).getDrawable(
                eq(WORK_PROFILE_OFF_ICON),
                eq(SOLID_COLORED),
                eq(LAUNCHER_OFF_BUTTON),
                any());
        assertThat(getBitmap(workUtilityView.getWorkIcon().getDrawable())
                .sameAs(getBitmap(context.getDrawable(R.drawable.ic_corp_off))))
                .isTrue();
    }
}
