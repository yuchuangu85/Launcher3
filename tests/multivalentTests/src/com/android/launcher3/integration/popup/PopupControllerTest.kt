/*
 * Copyright (C) 2025 The Android Open Source Project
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

package com.android.launcher3.integration.popup

import android.content.ComponentName
import android.content.Intent
import android.os.Process.myUserHandle
import android.platform.test.rule.LimitDevicesRule
import android.platform.test.rule.SkipOnDeviceless
import androidx.test.ext.junit.runners.AndroidJUnit4
import androidx.test.filters.SmallTest
import com.android.launcher3.AbstractFloatingView
import com.android.launcher3.BubbleTextView
import com.android.launcher3.Launcher
import com.android.launcher3.LauncherSettings.Favorites
import com.android.launcher3.R
import com.android.launcher3.anim.AnimatedFloat
import com.android.launcher3.apppairs.AppPairIcon
import com.android.launcher3.dagger.ActivityContextComponent
import com.android.launcher3.dagger.LauncherAppComponent
import com.android.launcher3.dagger.LauncherAppModule
import com.android.launcher3.dagger.LauncherAppSingleton
import com.android.launcher3.folder.FolderIcon
import com.android.launcher3.integration.popup.PopupControllerTest.FakePopupDataModule
import com.android.launcher3.integration.popup.PopupControllerTest.FakePopupDataModule.Companion.FIXED_POPUP_DATA_MAPPER
import com.android.launcher3.integration.util.LauncherActivityScenarioRule
import com.android.launcher3.model.data.ItemInfo
import com.android.launcher3.model.data.WorkspaceItemInfo
import com.android.launcher3.popup.DefaultPopupResizeStrategy
import com.android.launcher3.popup.IconPopupDataSource
import com.android.launcher3.popup.Popup
import com.android.launcher3.popup.PopupCategory
import com.android.launcher3.popup.PopupContainer
import com.android.launcher3.popup.PopupController.PopupControllerFactory.createPopupController
import com.android.launcher3.popup.PopupController.PopupControllerFactory.createPopupControllerForAppIcons
import com.android.launcher3.popup.PopupData
import com.android.launcher3.popup.PopupDataMapper
import com.android.launcher3.popup.PopupDataRepository.Companion.ICON_POPUP_DATA_MAPPER
import com.android.launcher3.popup.PopupDataRepository.Companion.POPUP_DATA_MAPPER
import com.android.launcher3.testutil.rule.TestRules.overrideApplicationInActivity
import com.android.launcher3.util.MultiPropertyFactory
import com.android.launcher3.util.SandboxApplication
import com.android.launcher3.views.ActivityContext
import com.android.tools.dagger.mutation.annotations.MutatedComponent
import com.google.common.truth.Truth.assertThat
import dagger.Binds
import dagger.BindsInstance
import dagger.Component
import dagger.Module
import dagger.multibindings.IntoSet
import javax.inject.Named
import org.junit.Before
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.mockito.Mockito.doReturn
import org.mockito.junit.MockitoJUnit
import org.mockito.kotlin.mock
import org.mockito.kotlin.spy
import org.mockito.kotlin.whenever

/** Tests for the [PopupControllerForHomeScreenItems, PopupControllerForAppIcon] */
@SmallTest
@RunWith(AndroidJUnit4::class)
@SkipOnDeviceless
@MutatedComponent(
    target = ActivityContextComponent::class,
    unbindValues = [PopupDataMapper::class],
    installModules = [FakePopupDataModule::class],
)
class PopupControllerTest {

    @get:Rule(order = 1) val limitDevicesRule = LimitDevicesRule()
    @get:Rule(order = 2) val mockito = MockitoJUnit.rule()
    @get:Rule(order = 3) val app = SandboxApplication().withModelDependency()
    @get:Rule(order = 4) val appOverride = overrideApplicationInActivity(app, mockito)
    @get:Rule(order = 5) val launcherActivity = LauncherActivityScenarioRule<Launcher>()

    private val popupDataMapper = FakePopupDataMapper()
    private val floatingTextViewAlpha = mock<MultiPropertyFactory<AnimatedFloat>.MultiProperty>()

    private val userHandle = myUserHandle()
    private val appPackage = "appPackage"
    private val componentName = ComponentName(appPackage, "class")
    private val appIntent =
        Intent().apply {
            component = componentName
            setPackage(appPackage)
        }

    private val appPairItemInfo =
        ItemInfo().apply {
            itemType = Favorites.ITEM_TYPE_APP_GROUP
            container = Favorites.CONTAINER_DESKTOP
            user = userHandle
        }

    private val appItemInfo =
        WorkspaceItemInfo().apply {
            itemType = Favorites.ITEM_TYPE_APPLICATION
            container = Favorites.CONTAINER_DESKTOP
            user = userHandle
            screenId = 0
            intent = appIntent
        }

    private val folderItemInfo =
        ItemInfo().apply {
            itemType = Favorites.ITEM_TYPE_FOLDER
            container = Favorites.CONTAINER_DESKTOP
            user = userHandle
        }

    private val widgetItemInfo =
        ItemInfo().apply {
            itemType = Favorites.ITEM_TYPE_APPWIDGET
            container = Favorites.CONTAINER_DESKTOP
            user = userHandle
            screenId = 0
        }

    @Before
    fun setup() {
        app.initDaggerComponent(
            DaggerPopupControllerTest_MyTestComponent.builder().bindMapper(popupDataMapper)
        )
        launcherActivity.initializeActivity()
    }

    @Test
    fun popupForAppPair_showsWithCorrectNumberOfSystemShortcuts() {
        val popupData: List<PopupData> = listOf(TEST_POPUP_DATA, TEST_POPUP_DATA2)
        var popup: PopupContainer<ActivityContext>? = null
        launcherActivity.executeOnLauncher { l: Launcher ->
            val appPairView = spy(AppPairIcon(l))
            doReturn(floatingTextViewAlpha).whenever(appPairView).getFloatingViewTextAlpha()
            doReturn(0).whenever(appPairView).getIconHeight()
            appPairView.tag = appPairItemInfo
            popupDataMapper.addPopupData(appPairView.id, popupData)
            popup = createPopupController(l).show(appPairView) as PopupContainer<ActivityContext>?
        }

        assertThat(popup?.systemShortcutsCount).isEqualTo(2)
        assert(popup?.createPreDragCondition() != null)
        assert(hasPopupMenu())

        cleanUp()
    }

    @Test
    fun popupForFolder_showsWithCorrectNumberOfSystemShortcuts() {
        val popupData: List<PopupData> = listOf(TEST_POPUP_DATA)
        var popup: PopupContainer<Launcher>? = null
        launcherActivity.executeOnLauncher { l: Launcher ->
            val folderIconView = spy(FolderIcon(l))
            doReturn(floatingTextViewAlpha).whenever(folderIconView).getFloatingViewTextAlpha()
            doReturn(0).whenever(folderIconView).getIconHeight()
            folderIconView.tag = folderItemInfo
            popupDataMapper.addPopupData(folderIconView.id, popupData)
            popup = createPopupController(l).show(folderIconView) as PopupContainer<Launcher>
        }

        assertThat(popup?.systemShortcutsCount).isEqualTo(1)
        assert(popup?.createPreDragCondition() != null)
        assert(hasPopupMenu())

        cleanUp()
    }

    @Test
    fun popupForWidget_showsWithCorrectNumberOfSystemShortcuts() {
        val popupData: List<PopupData> = listOf(TEST_POPUP_DATA)
        var popup: PopupContainer<Launcher>? = null
        launcherActivity.executeOnLauncher { l: Launcher ->
            val widgetView = app.appComponent.widgetViewFactory.createView(l)
            widgetView.tag = widgetItemInfo
            popupDataMapper.addPopupData(widgetView.id, popupData)
            popup = createPopupController(l).show(widgetView) as PopupContainer<Launcher>?
        }

        assertThat(popup?.systemShortcutsCount).isEqualTo(1)
        assert(popup?.createPreDragCondition() != null)
        assert(hasPopupMenu())

        cleanUp()
    }

    @Test
    fun popupForAppIcon_shows_flagEnabled() {
        var popup: Popup? = null
        launcherActivity.executeOnLauncher { l: Launcher ->
            val appView = BubbleTextView(l)
            appView.tag = appItemInfo
            popup = createPopupControllerForAppIcons(l).show(appView)
        }

        assert(hasPopupMenu())
        assert(popup?.createPreDragCondition() != null)

        cleanUp()
    }

    @Test
    fun shouldShowWidgetResizeFrame_shouldReturnTrue() {
        launcherActivity.executeOnLauncher { l: Launcher ->
            val widgetView = app.appComponent.widgetViewFactory.createView(l)
            val popupResizeStrategy = DefaultPopupResizeStrategy()
            widgetView.tag = widgetItemInfo
            assert(
                popupResizeStrategy.shouldShowResizeFrame(
                    widgetItemInfo,
                    widgetView,
                    l.getCellLayout(Favorites.CONTAINER_DESKTOP, 0),
                )
            )
        }

        cleanUp()
    }

    @Test
    fun shouldShowWidgetResizeFrame_shouldReturnFalse() {
        launcherActivity.executeOnLauncher { l: Launcher ->
            val appPairIconView = spy(AppPairIcon(l))
            doReturn(floatingTextViewAlpha).whenever(appPairIconView).getFloatingViewTextAlpha()
            doReturn(0).whenever(appPairIconView).getIconHeight()
            appPairIconView.tag = appPairItemInfo
            val popupResizeStrategy = DefaultPopupResizeStrategy()
            assert(
                !popupResizeStrategy.shouldShowResizeFrame(
                    appItemInfo,
                    appPairIconView,
                    l.getCellLayout(Favorites.CONTAINER_DESKTOP, 0),
                )
            )
        }

        cleanUp()
    }

    private fun hasPopupMenu(): Boolean {
        return launcherActivity.getFromLauncher {
            AbstractFloatingView.hasOpenView(it, AbstractFloatingView.TYPE_ACTION_POPUP)
        }!!
    }

    private fun cleanUp() {
        popupDataMapper.clearPopupData()
        launcherActivity.executeOnLauncher { AbstractFloatingView.closeAllOpenViews(it) }
    }

    companion object {

        private val TEST_POPUP_DATA =
            PopupData(
                iconResId = R.drawable.ic_plus,
                labelResId = R.string.action_add_to_workspace,
                category = PopupCategory.SYSTEM_SHORTCUT_FIXED,
            ) { _, _, _ ->
            }

        private val TEST_POPUP_DATA2 =
            PopupData(
                iconResId = R.drawable.ic_plus,
                labelResId = R.string.action_add_to_workspace,
                category = PopupCategory.SYSTEM_SHORTCUT_FIXED,
            ) { _, _, _ ->
            }
    }

    @LauncherAppSingleton
    @Component(modules = [LauncherAppModule::class])
    interface MyTestComponent : LauncherAppComponent {

        override fun getActivityContextComponentBuilder():
            PopupControllerTest_ModifiedComponent.Builder

        @Component.Builder
        interface Builder : LauncherAppComponent.Builder {

            @BindsInstance
            fun bindMapper(@Named(FIXED_POPUP_DATA_MAPPER) mapper: FakePopupDataMapper): Builder

            override fun build(): MyTestComponent
        }
    }

    @Module
    interface FakePopupDataModule {

        @Binds
        @IntoSet
        @Named(POPUP_DATA_MAPPER)
        abstract fun provideFilePopupDataMapper(
            @Named(FIXED_POPUP_DATA_MAPPER) mapper: FakePopupDataMapper
        ): PopupDataMapper

        @Binds
        @IntoSet
        @Named(ICON_POPUP_DATA_MAPPER)
        abstract fun iconPopupDataSource(iconSrc: IconPopupDataSource): PopupDataMapper

        companion object {
            const val FIXED_POPUP_DATA_MAPPER = "FIXED_POPUP_DATA_MAPPER"
        }
    }
}
