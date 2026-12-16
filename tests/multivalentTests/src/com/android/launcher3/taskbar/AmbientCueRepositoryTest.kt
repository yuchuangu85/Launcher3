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

package com.android.launcher3.taskbar

import android.app.PendingIntent
import android.app.appfunctions.AppFunctionManager
import android.app.appfunctions.ExecuteAppFunctionRequest
import android.app.assist.ActivityId
import android.content.ComponentName
import android.content.Intent
import android.graphics.drawable.Drawable
import android.os.Bundle
import android.os.IBinder
import android.platform.test.annotations.RequiresFlagsEnabled
import android.platform.test.flag.junit.DeviceFlagsValueProvider
import android.service.personalcontext.PersonalContextManager
import android.service.personalcontext.RenderToken
import android.service.personalcontext.hint.AutofillInlineRequestHint
import android.service.personalcontext.hint.BundleHint
import android.service.personalcontext.hint.ContentCaptureConversationEvent.ConversationUpdateEvent
import android.service.personalcontext.hint.ContentCaptureConversationHint
import android.service.personalcontext.hint.ContextHint
import android.service.personalcontext.hint.ConversationData
import android.service.personalcontext.hint.HintInvalidationHint
import android.service.personalcontext.hint.PublishedContextHint
import android.service.personalcontext.insight.ActionableInsight
import android.service.personalcontext.insight.ContextInsight
import android.service.personalcontext.insight.DisplayInsight
import android.service.personalcontext.insight.HintInvalidationInsight
import android.service.personalcontext.insight.InsightActionDetails
import android.service.personalcontext.insight.InsightCollection
import android.service.personalcontext.insight.InsightDisplayDetails
import android.service.personalcontext.insight.PublishedContextInsight
import android.service.personalcontext.insight.RemoteAppFunctionAction
import android.service.personalcontext.insight.interaction.InsightEvent
import android.view.autofill.AutofillId
import android.view.autofill.AutofillManager
import androidx.test.ext.junit.runners.AndroidJUnit4
import com.android.cuebar.data.ActionModel
import com.android.cuebar.logger.AceLoggingContext
import com.android.cuebar.logger.AmbientCueAceLogger
import com.android.cuebar.logger.AmbientCueLogger
import com.android.launcher3.R
import com.android.launcher3.taskbar.rules.TaskbarWindowSandboxContext
import com.android.launcher3.util.Executors.IMMEDIATE_EXECUTOR
import com.android.personalcontext.ace.client.prototype.PrototypeHintUtils.toContextHint
import com.android.personalcontext.ace.client.prototype.PrototypeInsightUtils.toContextInsight
import com.android.personalcontext.ace.client.prototype.clientaction.ClientActionInsight
import com.android.personalcontext.ace.client.prototype.clientaction.params.showcards.ShowCardsParams
import com.android.personalcontext.ace.client.prototype.clientaction.params.textpaste.TextPasteParams
import com.android.personalcontext.ace.client.prototype.theme.ThemeHint
import com.android.personalcontext.ace.client.prototype.theme.ThemeType
import com.android.quickstep.cuebar.data.CueBarInsightProvider
import com.android.quickstep.cuebar.data.repository.AmbientCueRepositoryImpl
import com.android.quickstep.cuebar.data.repository.AmbientCueRepositoryImpl.Companion.CARD_ACTION_TYPE_NAME
import com.android.quickstep.cuebar.data.repository.AmbientCueRepositoryImpl.Companion.EXTRA_ENABLED_WITH_IME_VISIBLE
import com.android.quickstep.cuebar.data.repository.AmbientCueRepositoryImpl.Companion.IME_VISIBILITY_HINT_TYPE
import com.android.quickstep.cuebar.data.repository.AmbientCueRepositoryImpl.Companion.MA_ACTION_TYPE_NAME
import com.android.quickstep.cuebar.data.repository.AmbientCueRepositoryImpl.Companion.MR_ACTION_TYPE_NAME
import com.android.quickstep.cuebar.data.repository.AmbientCueRepositoryImpl.Companion.RENDER_IN_CUE_BAR
import com.android.quickstep.cuebar.data.repository.LiveDataIntentCreator
import com.android.systemui.shared.Flags.FLAG_ENABLE_SAGE
import com.google.common.truth.Truth.assertThat
import java.time.Instant
import java.util.UUID
import javax.crypto.spec.SecretKeySpec
import org.junit.Before
import org.junit.Ignore
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.mockito.Mock
import org.mockito.Mockito.anyInt
import org.mockito.Mockito.doNothing
import org.mockito.Mockito.mock
import org.mockito.Mockito.never
import org.mockito.Mockito.spy
import org.mockito.Mockito.verify
import org.mockito.Mockito.`when`
import org.mockito.MockitoAnnotations
import org.mockito.kotlin.any
import org.mockito.kotlin.anyOrNull
import org.mockito.kotlin.doReturn
import org.mockito.kotlin.eq

@RunWith(AndroidJUnit4::class)
class AmbientCueRepositoryTest {

    @get:Rule(order = 0) val context = TaskbarWindowSandboxContext.create()
    @get:Rule(order = 1) val checkFlagsRule = DeviceFlagsValueProvider.createCheckFlagsRule()

    @Mock private lateinit var mockTaskbarContext: TaskbarActivityContext
    @Mock private lateinit var mockAmbientCueLogger: AmbientCueLogger
    @Mock private lateinit var mockLiveDataIntentCreator: LiveDataIntentCreator
    private lateinit var ambientCueAceLogger: AmbientCueAceLogger
    @Mock private lateinit var mockAutofillManager: AutofillManager
    @Mock private lateinit var mockAppFunctionManager: AppFunctionManager
    @Mock private lateinit var mockPersonalContextManager: PersonalContextManager
    @Mock private lateinit var mockDrawable: Drawable
    @Mock private lateinit var mockMutatedDrawable: Drawable

    private lateinit var dummyLoggingContext: AceLoggingContext
    private lateinit var repositoryImpl: AmbientCueRepositoryImpl
    private lateinit var repository: AmbientCueRepositoryImpl

    @Before
    fun setup() {
        MockitoAnnotations.initMocks(this)
        dummyLoggingContext =
            AceLoggingContext(
                mock(PublishedContextInsight::class.java),
                mock(RenderToken::class.java),
            )
        `when`(mockTaskbarContext.getSystemService(AutofillManager::class.java))
            .thenReturn(mockAutofillManager)
        `when`(mockTaskbarContext.getSystemService(AppFunctionManager::class.java))
            .thenReturn(mockAppFunctionManager)
        val spiedContext = spy(context)
        val spiedContextResources = spy(context.resources)
        doReturn("").`when`(spiedContextResources).getString(R.string.ambientcue_setting_key)
        doReturn(spiedContextResources).`when`(spiedContext).resources
        doReturn(mockAppFunctionManager)
            .`when`(spiedContext)
            .getSystemService(AppFunctionManager::class.java)
        `when`(mockTaskbarContext.getSystemService(PersonalContextManager::class.java))
            .thenReturn(mockPersonalContextManager)
        `when`(mockTaskbarContext.applicationContext).thenReturn(spiedContext)
        ambientCueAceLogger = AmbientCueAceLogger(mockPersonalContextManager)
        repositoryImpl =
            AmbientCueRepositoryImpl(
                mockTaskbarContext,
                mockAmbientCueLogger,
                ambientCueAceLogger,
                IMMEDIATE_EXECUTOR,
                IMMEDIATE_EXECUTOR,
                CueBarInsightProvider(),
                mockLiveDataIntentCreator,
            )
        `when`(mockDrawable.mutate()).thenReturn(mockMutatedDrawable)
        `when`(mockTaskbarContext.getDrawable(anyInt())).thenReturn(mockDrawable)
        `when`(mockDrawable.intrinsicWidth).thenReturn(DEFAULT_DRAWABLE_SIZE)
        `when`(mockDrawable.intrinsicHeight).thenReturn(DEFAULT_DRAWABLE_SIZE)
        `when`(mockMutatedDrawable.intrinsicWidth).thenReturn(DEFAULT_DRAWABLE_SIZE)
        `when`(mockMutatedDrawable.intrinsicHeight).thenReturn(DEFAULT_DRAWABLE_SIZE)
        `when`(mockTaskbarContext.getColor(anyInt())).thenReturn(android.graphics.Color.RED)
        val mockResources = mock(android.content.res.Resources::class.java)
        `when`(mockResources.displayMetrics).thenReturn(android.util.DisplayMetrics())
        `when`(mockTaskbarContext.resources).thenReturn(mockResources)
        doNothing().`when`(mockTaskbarContext).startActivity(any())
        repository = spy(repositoryImpl)
    }

    /** Mocks a ContextInsight with the given ContextHints. */
    private fun mockInsight(vararg hints: ContextHint): ContextInsight {
        val insight = mock(ActionableInsight::class.java)
        val originHintList = hints.map { contextHint ->
            mock(PublishedContextHint::class.java).apply {
                `when`(this.contextHint).thenReturn(contextHint)
            }
        }
        `when`(insight.originHints).thenReturn(originHintList.toSet())
        return insight
    }

    /** Mocks the common display details for an insight. */
    private fun mockInsightDisplayDetails(): InsightDisplayDetails {
        val displayDetails = mock(InsightDisplayDetails::class.java)
        val mockIcon = mock(android.graphics.drawable.Icon::class.java)
        `when`(displayDetails.icon).thenReturn(mockIcon)
        `when`(displayDetails.title).thenReturn(TITLE)
        `when`(displayDetails.subtitle).thenReturn(SUBTITLE)

        return displayDetails
    }

    private fun mockActionableInsight(): ActionableInsight {
        val insight = mock(ActionableInsight::class.java)
        val displayDetails = mockInsightDisplayDetails()
        `when`(insight.displayDetails).thenReturn(displayDetails)
        val actionDetails = mock(InsightActionDetails::class.java)
        `when`(actionDetails.hasActionType(InsightActionDetails.ACTION_TYPE_REMOTE_ACTION))
            .thenReturn(true)
        val pendingIntent = mock(PendingIntent::class.java)
        `when`(actionDetails.pendingIntent).thenReturn(pendingIntent)
        val remoteAction = mock(android.app.RemoteAction::class.java)
        val remoteActionIntent = mock(android.app.PendingIntent::class.java)
        `when`(actionDetails.remoteAction).thenReturn(remoteAction)
        `when`(remoteAction.actionIntent).thenReturn(remoteActionIntent)
        `when`(insight.actionDetails).thenReturn(actionDetails)
        return insight
    }

    private fun mockDisplayInsight(): DisplayInsight {
        val insight = mock(DisplayInsight::class.java)
        val displayDetails = mockInsightDisplayDetails()
        `when`(insight.details).thenReturn(displayDetails)
        return insight
    }

    private fun mockAppFunctionInsight(): ActionableInsight {
        val insight = mock(ActionableInsight::class.java)
        val displayDetails = mockInsightDisplayDetails()
        `when`(insight.displayDetails).thenReturn(displayDetails)
        val actionDetails = mock(InsightActionDetails::class.java)
        `when`(actionDetails.hasActionType(InsightActionDetails.ACTION_TYPE_APP_FUNCTION))
            .thenReturn(true)
        val appFunctionAction = mock(RemoteAppFunctionAction::class.java)
        val request = mock(ExecuteAppFunctionRequest::class.java)
        `when`(appFunctionAction.request).thenReturn(request)
        `when`(actionDetails.remoteAppFunctionAction).thenReturn(appFunctionAction)
        `when`(insight.actionDetails).thenReturn(actionDetails)
        return insight
    }

    /** Asserts the result list contains exactly one ActionModel and returns it. */
    private fun getSingleActionModel(
        result: List<ActionModel>,
        expectedActionTypeName: String,
    ): ActionModel {
        assertThat(result).hasSize(1)
        val actionModel = result.first()
        assertThat(actionModel.actionType).isEqualTo(expectedActionTypeName)
        return actionModel
    }

    private fun createBundleHint(
        renderInCueBar: Boolean,
        timestampMillis: Long? = null,
    ): BundleHint {
        val bundle =
            Bundle().apply {
                putBoolean(RENDER_IN_CUE_BAR, renderInCueBar)
                timestampMillis?.let { putLong(AmbientCueRepositoryImpl.TIMESTAMP_MILLIS_KEY, it) }
            }
        return mock(BundleHint::class.java).apply { `when`(dataBundle).thenReturn(bundle) }
    }

    private fun createImeVisibilityHint(enabledWithImeVisible: Boolean): BundleHint {
        val bundle =
            Bundle().apply { putBoolean(EXTRA_ENABLED_WITH_IME_VISIBLE, enabledWithImeVisible) }
        return mock(BundleHint::class.java).apply {
            `when`(dataBundle).thenReturn(bundle)
            `when`(hintTypeName).thenReturn(IME_VISIBILITY_HINT_TYPE)
        }
    }

    @Test
    fun mapInsightToActions_bundleHint_callsMapContextInsightToAction() {
        val bundleHint = createBundleHint(true)
        val insight = mockInsight(bundleHint)
        doReturn(listOf(mock(ActionModel::class.java)))
            .`when`(repository)
            .mapContextInsightToAction(any(), any(), any())

        val result = repository.mapInsightToActions(dummyLoggingContext, insight)

        verify(repository).mapContextInsightToAction(dummyLoggingContext, insight, bundleHint)
        assertThat(result).isNotEmpty()
    }

    @Test
    fun mapInsightToActions_conversationHint_callsMapContextInsightToAction() {
        val conversationHint = createConversationHint()
        val insight = mockInsight(conversationHint)
        doReturn(listOf(mock(ActionModel::class.java)))
            .`when`(repository)
            .mapContextInsightToAction(any(), any(), any())

        val result = repository.mapInsightToActions(dummyLoggingContext, insight)

        verify(repository).mapContextInsightToAction(dummyLoggingContext, insight, conversationHint)
        assertThat(result).isNotEmpty()
    }

    @Test
    fun mapContextInsightToAction_actionableInsight_remoteAction_createsMAModel() {
        val insight = mockActionableInsight()
        val publishedInsight = mock(PublishedContextInsight::class.java)
        `when`(publishedInsight.insight).thenReturn(insight)
        val renderToken = mock(RenderToken::class.java)
        val conversationHint = createConversationHint()

        // Populate last received insight/token
        repository.onInsightReceived(publishedInsight, renderToken)

        // Since onInsightReceived is async on uiExecutor, verify actions updated or access directly
        // if tested method doesn't rely on actions list but on internal mapping.
        // But mapContextInsightToAction is tested here directly.
        // We need to verify side effects of onPerformAction which USES lastPublishedInsight.

        val result =
            repository.mapContextInsightToAction(
                AceLoggingContext(publishedInsight, renderToken),
                insight,
                conversationHint,
            )
        val actionModel = getSingleActionModel(result, MA_ACTION_TYPE_NAME)

        actionModel.onPerformAction.invoke()

        verify(mockPersonalContextManager)
            .reportInsightEvent(publishedInsight, InsightEvent.EVENT_USER_TAP, renderToken)
        verify(insight.actionDetails.remoteAction?.actionIntent)?.send(any<Bundle>())
        verify(mockAmbientCueLogger).setFulfilledWithMaStatus()
        verify(mockAmbientCueLogger, never()).setFulfilledWithMrStatus()
    }

    @Test
    @RequiresFlagsEnabled(
        android.service.personalcontext.Flags.FLAG_ENABLE_PERSONAL_CONTEXT_APP_FUNCTIONS_SUPPORT
    )
    fun mapContextInsightToAction_actionableInsight_appFunction_executesFunction() {
        val insight = mockAppFunctionInsight()
        val publishedInsight = mock(PublishedContextInsight::class.java)
        `when`(publishedInsight.insight).thenReturn(insight)
        val renderToken = mock(RenderToken::class.java)
        val conversationHint = createConversationHint()

        repository.onInsightReceived(publishedInsight, renderToken)

        val result =
            repository.mapContextInsightToAction(
                AceLoggingContext(publishedInsight, renderToken),
                insight,
                conversationHint,
            )
        val actionModel = getSingleActionModel(result, MA_ACTION_TYPE_NAME)

        actionModel.onPerformAction.invoke()

        verify(mockPersonalContextManager)
            .reportInsightEvent(publishedInsight, InsightEvent.EVENT_USER_TAP, renderToken)
        verify(mockAppFunctionManager)
            .executeAppFunction(
                eq(insight.actionDetails.remoteAppFunctionAction!!.request),
                any(),
                any(),
                any(),
            )
        verify(mockAmbientCueLogger).setFulfilledWithMaStatus()
        verify(mockAmbientCueLogger, never()).setFulfilledWithMrStatus()
    }

    @Test
    fun mapContextInsightToAction_displayInsight_conversationHint_createsMRModel() {
        val insight = mockDisplayInsight()
        val publishedInsight = mock(PublishedContextInsight::class.java)
        `when`(publishedInsight.insight).thenReturn(insight)
        val renderToken = mock(RenderToken::class.java)
        val conversationHint = createConversationHint()

        repository.onInsightReceived(publishedInsight, renderToken)

        val result =
            repository.mapContextInsightToAction(
                AceLoggingContext(publishedInsight, renderToken),
                insight,
                conversationHint,
            )
        val actionModel = getSingleActionModel(result, MR_ACTION_TYPE_NAME)

        actionModel.onPerformAction.invoke()

        verify(mockPersonalContextManager)
            .reportInsightEvent(publishedInsight, InsightEvent.EVENT_USER_TAP, renderToken)
        verify(mockAmbientCueLogger).setFulfilledWithMrStatus()
        verify(mockAmbientCueLogger, never()).setFulfilledWithMaStatus()
    }

    @Test
    fun onPerformSecondaryAction_reportsEvent() {
        val insight = mockActionableInsight()
        val publishedInsight = mock(PublishedContextInsight::class.java)
        `when`(publishedInsight.insight).thenReturn(insight)
        val renderToken = mock(RenderToken::class.java)
        val conversationHint = createConversationHint()

        repository.onInsightReceived(publishedInsight, renderToken)
        val result =
            repository.mapContextInsightToAction(
                AceLoggingContext(publishedInsight, renderToken),
                insight,
                conversationHint,
            )
        val actionModel = result.first()

        actionModel.onPerformSecondaryAction.invoke()

        verify(mockPersonalContextManager)
            .reportInsightEvent(publishedInsight, InsightEvent.EVENT_USER_LONG_PRESS, renderToken)
    }

    @Test
    fun reportCloseEvent_reportsEventToPersonalContextManager() {
        val insight = mockActionableInsight()
        val publishedInsight = mock(PublishedContextInsight::class.java)
        `when`(publishedInsight.insight).thenReturn(insight)
        val renderToken = mock(RenderToken::class.java)
        val loggingContext = AceLoggingContext(publishedInsight, renderToken)

        repository.onInsightReceived(publishedInsight, renderToken)
        repository.reportCloseEvent(loggingContext)

        verify(mockPersonalContextManager)
            .reportInsightEvent(publishedInsight, InsightEvent.EVENT_USER_DISMISS, renderToken)
    }

    @Test
    fun mapInsightToActions_noRenderableHint_returnsEmptyList() {
        val irrelevantHint = mock(ContextHint::class.java)
        val insight = mockInsight(irrelevantHint)
        doReturn(emptyList<ActionModel>())
            .`when`(repository)
            .mapContextInsightToAction(any(), any(), any())

        val result = repository.mapInsightToActions(dummyLoggingContext, insight)

        verify(repository, never()).mapContextInsightToAction(any(), any(), any())
        assertThat(result).isEmpty()
    }

    @Test
    fun mapContextInsightToAction_nestedInsightCollection_flattensAndMapsChildren() {
        val actionableInsight = mockActionableInsight()
        val displayInsight = mockDisplayInsight()
        val nestedCollection = InsightCollection.Builder().addInsight(displayInsight).build()
        val rootCollection =
            InsightCollection.Builder()
                .addInsight(actionableInsight)
                .addInsight(nestedCollection)
                .build()
        val conversationHint = createConversationHint()

        val result =
            repository.mapContextInsightToAction(
                dummyLoggingContext,
                rootCollection,
                conversationHint,
            )

        assertThat(result).hasSize(2)
        assertThat(result[0].actionType).isEqualTo(MA_ACTION_TYPE_NAME)
        assertThat(result[1].actionType).isEqualTo(MR_ACTION_TYPE_NAME)
    }

    @Test
    fun mapContextInsightToAction_flagSetToTrue_setsIsEnabledWithImeVisibleTrue() {
        val renderHint = createBundleHint(true)
        val imeHint = createImeVisibilityHint(true)
        val insightWithIme = mockActionableInsight()
        val renderHintWithSignature =
            mock(PublishedContextHint::class.java).apply {
                `when`(contextHint).thenReturn(renderHint)
            }
        val imeHintWithSignature =
            mock(PublishedContextHint::class.java).apply { `when`(contextHint).thenReturn(imeHint) }
        `when`(insightWithIme.originHints)
            .thenReturn(setOf(renderHintWithSignature, imeHintWithSignature))

        val resultWithIme = repository.mapInsightToActions(dummyLoggingContext, insightWithIme)

        assertThat(resultWithIme).hasSize(1)
        assertThat(resultWithIme[0].isEnabledWithImeVisible).isTrue()
    }

    @Test
    fun mapContextInsightToAction_flagSetToFalse_setsIsEnabledWithImeVisibleFalse() {
        val renderHint = createBundleHint(true)
        val imeHint = createImeVisibilityHint(false)
        val insightWithoutIme = mockActionableInsight()
        val renderHintWithSignature =
            mock(PublishedContextHint::class.java).apply {
                `when`(contextHint).thenReturn(renderHint)
            }
        val imeHintWithSignature =
            mock(PublishedContextHint::class.java).apply { `when`(contextHint).thenReturn(imeHint) }
        `when`(insightWithoutIme.originHints)
            .thenReturn(setOf(renderHintWithSignature, imeHintWithSignature))

        val resultWithoutIme =
            repository.mapInsightToActions(dummyLoggingContext, insightWithoutIme)

        assertThat(resultWithoutIme).hasSize(1)
        assertThat(resultWithoutIme[0].isEnabledWithImeVisible).isFalse()
    }

    @Test
    fun mapContextInsightToAction_noFlag_setsIsEnabledWithImeVisibleFalse() {
        val renderHint = createBundleHint(true)
        // No IME visibility hint provided
        val insightDefaultIme = mockActionableInsight()
        val renderHintWithSignature =
            mock(PublishedContextHint::class.java).apply {
                `when`(contextHint).thenReturn(renderHint)
            }
        `when`(insightDefaultIme.originHints).thenReturn(setOf(renderHintWithSignature))

        val resultDefaultIme =
            repository.mapInsightToActions(dummyLoggingContext, insightDefaultIme)

        assertThat(resultDefaultIme).hasSize(1)
        assertThat(resultDefaultIme[0].isEnabledWithImeVisible).isFalse()
    }

    @Test
    fun onInsightReceived_withAutofillInlineRequestHint_ignoresInsight() {
        val autofillHint = mock(AutofillInlineRequestHint::class.java)
        val validHint = createBundleHint(true)
        val insight = mockInsight(autofillHint, validHint)
        val publishedInsight = mock(PublishedContextInsight::class.java)
        `when`(publishedInsight.insight).thenReturn(insight)
        val renderToken = mock(RenderToken::class.java)

        repository.onInsightReceived(publishedInsight, renderToken)

        verify(repository, never()).mapInsightToActions(any(), any())
        verify(repository, never()).updateActions(any())
    }

    @Test
    fun onInsightReceived_withMatchingHintInvalidationInsight_clearsActions() {
        val conversationHint = createConversationHint()
        val insight = mockActionableInsight()
        val publishedInsight = mock(PublishedContextInsight::class.java)
        val renderHintWithSignature =
            mock(PublishedContextHint::class.java).apply {
                `when`(contextHint).thenReturn(conversationHint)
            }
        `when`(insight.originHints).thenReturn(setOf(renderHintWithSignature))
        `when`(publishedInsight.insight).thenReturn(insight)
        val renderToken = mock(RenderToken::class.java)

        repository.onInsightReceived(publishedInsight, renderToken)

        // Verify actions are updated with the actionable insight
        assertThat(repository.actions.value.actions).isNotEmpty()

        // Create a HintInvalidationInsight with the matching UUID
        val invalidationHint = mock(HintInvalidationHint::class.java)
        `when`(invalidationHint.invalidatedHintId).thenReturn(conversationHint.hintId)
        `when`(invalidationHint.attachPublisherInfo(any(), any(), any()))
            .thenReturn(invalidationHint)
        val publishedInvalidationHint =
            PublishedContextHint.Builder(
                    invalidationHint,
                    SecretKeySpec(ByteArray(16), "HmacSHA256"),
                )
                .setOriginatingPackage("android")
                .build()
        val invalidationInsight = HintInvalidationInsight.Builder(publishedInvalidationHint).build()
        val publishedInvalidationInsight = mock(PublishedContextInsight::class.java)
        `when`(publishedInvalidationInsight.insight).thenReturn(invalidationInsight)

        repository.onInsightReceived(publishedInvalidationInsight, renderToken)

        assertThat(repository.actions.value.actions).isEmpty()
    }

    @Test
    fun onInsightReceived_withMismatchingHintInvalidationInsight_doesNotClearActions() {
        val conversationHint = createConversationHint()
        val insight = mockActionableInsight()
        val publishedInsight = mock(PublishedContextInsight::class.java)
        val renderHintWithSignature =
            mock(PublishedContextHint::class.java).apply {
                `when`(contextHint).thenReturn(conversationHint)
            }
        `when`(insight.originHints).thenReturn(setOf(renderHintWithSignature))
        `when`(publishedInsight.insight).thenReturn(insight)
        val renderToken = mock(RenderToken::class.java)

        repository.onInsightReceived(publishedInsight, renderToken)

        // Verify actions are updated with the actionable insight
        assertThat(repository.actions.value.actions).isNotEmpty()

        // Create a HintInvalidationInsight with a mismatching UUID
        val invalidationHint = mock(HintInvalidationHint::class.java)
        `when`(invalidationHint.invalidatedHintId).thenReturn(UUID.randomUUID())
        `when`(invalidationHint.attachPublisherInfo(any(), any(), any()))
            .thenReturn(invalidationHint)
        val publishedInvalidationHint =
            PublishedContextHint.Builder(
                    invalidationHint,
                    SecretKeySpec(ByteArray(16), "HmacSHA256"),
                )
                .setOriginatingPackage("android")
                .build()
        val invalidationInsight = HintInvalidationInsight.Builder(publishedInvalidationHint).build()
        val publishedInvalidationInsight = mock(PublishedContextInsight::class.java)
        `when`(publishedInvalidationInsight.insight).thenReturn(invalidationInsight)

        repository.onInsightReceived(publishedInvalidationInsight, renderToken)

        // Verify actions are NOT cleared
        assertThat(repository.actions.value.actions).isNotEmpty()
    }

    @Test
    fun onInsightReceived_withMatchingHintInvalidationInsightInCollection_clearsActions() {
        val conversationHint = createConversationHint()
        val insight = mockActionableInsight()
        val publishedInsight = mock(PublishedContextInsight::class.java)
        val renderHintWithSignature =
            mock(PublishedContextHint::class.java).apply {
                `when`(contextHint).thenReturn(conversationHint)
            }
        `when`(insight.originHints).thenReturn(setOf(renderHintWithSignature))
        `when`(publishedInsight.insight).thenReturn(insight)
        val renderToken = mock(RenderToken::class.java)

        repository.onInsightReceived(publishedInsight, renderToken)

        // Verify actions are updated with the actionable insight
        assertThat(repository.actions.value.actions).isNotEmpty()

        // Create a HintInvalidationInsight with the matching UUID inside an InsightCollection
        val invalidationHint = mock(HintInvalidationHint::class.java)
        `when`(invalidationHint.invalidatedHintId).thenReturn(conversationHint.hintId)
        `when`(invalidationHint.attachPublisherInfo(any(), any(), any()))
            .thenReturn(invalidationHint)
        val publishedInvalidationHint =
            PublishedContextHint.Builder(
                    invalidationHint,
                    SecretKeySpec(ByteArray(16), "HmacSHA256"),
                )
                .setOriginatingPackage("android")
                .build()
        val invalidationInsight = HintInvalidationInsight.Builder(publishedInvalidationHint).build()
        val insightCollection = InsightCollection.Builder().addInsight(invalidationInsight).build()
        val publishedInvalidationInsight = mock(PublishedContextInsight::class.java)
        `when`(publishedInvalidationInsight.insight).thenReturn(insightCollection)

        repository.onInsightReceived(publishedInvalidationInsight, renderToken)

        assertThat(repository.actions.value.actions).isEmpty()
    }

    @Test
    fun onInsightReceived_withInsightCollectionContainingActionableInsight_updatesActions() {
        val conversationHint = createConversationHint()
        val insight = mockActionableInsight()
        val renderHintWithSignature =
            mock(PublishedContextHint::class.java).apply {
                `when`(contextHint).thenReturn(conversationHint)
            }
        `when`(insight.originHints).thenReturn(setOf(renderHintWithSignature))
        val insightCollection = InsightCollection.Builder().addInsight(insight).build()
        val publishedInsight = mock(PublishedContextInsight::class.java)
        `when`(publishedInsight.insight).thenReturn(insightCollection)
        val renderToken = mock(RenderToken::class.java)

        repository.onInsightReceived(publishedInsight, renderToken)

        assertThat(repository.actions.value.actions).isNotEmpty()
    }

    @Test
    fun onInsightReceived_olderConversationHint_ignored() {
        val olderTimestamp = Instant.now().minusMillis(1000)
        val newerTimestamp = Instant.now()

        // 1. Send the newer insight first to set currentHintGenerationTimestamp
        val newerHint = createConversationHint(timestamp = newerTimestamp)
        val newerInsight = mockActionableInsight()
        val publishedNewerInsight = mock(PublishedContextInsight::class.java)
        val newerHintWithSignature =
            mock(PublishedContextHint::class.java).apply {
                `when`(contextHint).thenReturn(newerHint)
            }
        `when`(newerInsight.originHints).thenReturn(setOf(newerHintWithSignature))
        `when`(publishedNewerInsight.insight).thenReturn(newerInsight)

        repository.onInsightReceived(publishedNewerInsight, mock(RenderToken::class.java))

        // Clear actions or remember the current actions
        val actionsAfterNewer = repository.actions.value
        assertThat(actionsAfterNewer.actions).isNotEmpty()

        // 2. Send the older insight
        val olderHint = createConversationHint(timestamp = olderTimestamp)
        val olderInsight = mockActionableInsight()
        val publishedOlderInsight = mock(PublishedContextInsight::class.java)
        val olderHintWithSignature =
            mock(PublishedContextHint::class.java).apply {
                `when`(contextHint).thenReturn(olderHint)
            }
        `when`(olderInsight.originHints).thenReturn(setOf(olderHintWithSignature))
        `when`(publishedOlderInsight.insight).thenReturn(olderInsight)

        repository.onInsightReceived(publishedOlderInsight, mock(RenderToken::class.java))

        // Verify actions are NOT updated (should remain the same)
        assertThat(repository.actions.value).isEqualTo(actionsAfterNewer)
    }

    @Test
    fun onInsightReceived_newerConversationHint_accepted() {
        val olderTimestamp = Instant.now().minusMillis(1000)
        val newerTimestamp = Instant.now()

        // 1. Send the older insight first to set currentHintGenerationTimestamp
        val olderHint = createConversationHint(timestamp = olderTimestamp)
        val olderInsight = mockActionableInsight()
        val publishedOlderInsight = mock(PublishedContextInsight::class.java)
        val olderHintWithSignature =
            mock(PublishedContextHint::class.java).apply {
                `when`(contextHint).thenReturn(olderHint)
            }
        `when`(olderInsight.originHints).thenReturn(setOf(olderHintWithSignature))
        `when`(publishedOlderInsight.insight).thenReturn(olderInsight)

        repository.onInsightReceived(publishedOlderInsight, mock(RenderToken::class.java))

        // Clear actions or remember the current actions
        val actionsAfterOlder = repository.actions.value
        assertThat(actionsAfterOlder.actions).isNotEmpty()

        // 2. Send the newer insight
        val newerHint = createConversationHint(timestamp = newerTimestamp)
        val newerInsight = mockDisplayInsight() // Use a different insight type to differentiate
        val publishedNewerInsight = mock(PublishedContextInsight::class.java)
        val newerHintWithSignature =
            mock(PublishedContextHint::class.java).apply {
                `when`(contextHint).thenReturn(newerHint)
            }
        `when`(newerInsight.originHints).thenReturn(setOf(newerHintWithSignature))
        `when`(publishedNewerInsight.insight).thenReturn(newerInsight)

        repository.onInsightReceived(publishedNewerInsight, mock(RenderToken::class.java))

        // Verify actions ARE updated (should not be the same)
        assertThat(repository.actions.value).isNotEqualTo(actionsAfterOlder)
        assertThat(repository.actions.value.actions.first().actionType)
            .isEqualTo(MR_ACTION_TYPE_NAME)
    }

    @Test
    fun onInsightReceived_olderBundleHint_ignored() {
        val olderTimestamp = Instant.now().minusMillis(1000).toEpochMilli()
        val newerTimestamp = Instant.now().toEpochMilli()

        // 1. Send the newer insight first to set currentHintGenerationTimestamp
        val newerHint = createBundleHint(true, newerTimestamp)
        val newerInsight = mockActionableInsight()
        val publishedNewerInsight = mock(PublishedContextInsight::class.java)
        val newerHintWithSignature =
            mock(PublishedContextHint::class.java).apply {
                `when`(contextHint).thenReturn(newerHint)
            }
        `when`(newerInsight.originHints).thenReturn(setOf(newerHintWithSignature))
        `when`(publishedNewerInsight.insight).thenReturn(newerInsight)

        repository.onInsightReceived(publishedNewerInsight, mock(RenderToken::class.java))

        val actionsAfterNewer = repository.actions.value
        assertThat(actionsAfterNewer.actions).isNotEmpty()

        // 2. Send the older insight
        val olderHint = createBundleHint(true, olderTimestamp)
        val olderInsight = mockActionableInsight()
        val publishedOlderInsight = mock(PublishedContextInsight::class.java)
        val olderHintWithSignature =
            mock(PublishedContextHint::class.java).apply {
                `when`(contextHint).thenReturn(olderHint)
            }
        `when`(olderInsight.originHints).thenReturn(setOf(olderHintWithSignature))
        `when`(publishedOlderInsight.insight).thenReturn(olderInsight)

        repository.onInsightReceived(publishedOlderInsight, mock(RenderToken::class.java))

        // Verify actions are NOT updated
        assertThat(repository.actions.value).isEqualTo(actionsAfterNewer)
    }

    @Test
    fun onInsightReceived_newerBundleHint_accepted() {
        val olderTimestamp = Instant.now().minusMillis(1000).toEpochMilli()
        val newerTimestamp = Instant.now().toEpochMilli()

        // 1. Send the older insight first to set currentHintGenerationTimestamp
        val olderHint = createBundleHint(true, olderTimestamp)
        val olderInsight = mockActionableInsight()
        val publishedOlderInsight = mock(PublishedContextInsight::class.java)
        val olderHintWithSignature =
            mock(PublishedContextHint::class.java).apply {
                `when`(contextHint).thenReturn(olderHint)
            }
        `when`(olderInsight.originHints).thenReturn(setOf(olderHintWithSignature))
        `when`(publishedOlderInsight.insight).thenReturn(olderInsight)

        repository.onInsightReceived(publishedOlderInsight, mock(RenderToken::class.java))

        val actionsAfterOlder = repository.actions.value
        assertThat(actionsAfterOlder.actions).isNotEmpty()

        // 2. Send the newer insight
        val newerHint = createBundleHint(true, newerTimestamp)
        val newerInsight = mockDisplayInsight()
        val publishedNewerInsight = mock(PublishedContextInsight::class.java)
        val newerHintWithSignature =
            mock(PublishedContextHint::class.java).apply {
                `when`(contextHint).thenReturn(newerHint)
            }
        `when`(newerInsight.originHints).thenReturn(setOf(newerHintWithSignature))
        `when`(publishedNewerInsight.insight).thenReturn(newerInsight)

        repository.onInsightReceived(publishedNewerInsight, mock(RenderToken::class.java))

        // Verify actions ARE updated
        assertThat(repository.actions.value).isNotEqualTo(actionsAfterOlder)
        assertThat(repository.actions.value.actions.first().actionType)
            .isEqualTo(MR_ACTION_TYPE_NAME)
    }

    @Test
    fun onInsightReceived_bundleHintWithoutTimestamp_accepted() {
        val olderTimestamp = Instant.now().minusMillis(1000).toEpochMilli()
        val newerTimestamp = Instant.now().toEpochMilli()

        // 1. Send the older insight first to set currentHintGenerationTimestamp
        val olderHint = createBundleHint(true, olderTimestamp)
        val olderInsight = mockActionableInsight()
        val publishedOlderInsight = mock(PublishedContextInsight::class.java)
        val olderHintWithSignature =
            mock(PublishedContextHint::class.java).apply {
                `when`(contextHint).thenReturn(olderHint)
            }
        `when`(olderInsight.originHints).thenReturn(setOf(olderHintWithSignature))
        `when`(publishedOlderInsight.insight).thenReturn(olderInsight)

        repository.onInsightReceived(publishedOlderInsight, mock(RenderToken::class.java))

        val actionsAfterOlder = repository.actions.value
        assertThat(actionsAfterOlder.actions).isNotEmpty()

        // 2. Send the newer insight
        val newerHint = createBundleHint(true, null)
        val newerInsight = mockDisplayInsight()
        val publishedNewerInsight = mock(PublishedContextInsight::class.java)
        val newerHintWithSignature =
            mock(PublishedContextHint::class.java).apply {
                `when`(contextHint).thenReturn(newerHint)
            }
        `when`(newerInsight.originHints).thenReturn(setOf(newerHintWithSignature))
        `when`(publishedNewerInsight.insight).thenReturn(newerInsight)

        repository.onInsightReceived(publishedNewerInsight, mock(RenderToken::class.java))

        // Verify actions ARE updated
        assertThat(repository.actions.value).isNotEqualTo(actionsAfterOlder)
        assertThat(repository.actions.value.actions.first().actionType)
            .isEqualTo(MR_ACTION_TYPE_NAME)
    }

    @Test
    @RequiresFlagsEnabled(FLAG_ENABLE_SAGE)
    @Ignore("b/513768741 - RichCardHint conversion not available in toPrototypeHint")
    fun mapContextInsightToAction_clientActionInsight_createsCardModel() {
        val cardIds = listOf("card_1", "card_2")
        val insight = mockClientActionInsight(CLIENT_SESSION_ID, cardIds)
        val conversationHint = createConversationHint(mockConversationDataForEgress(null, null))

        val result =
            repository.mapContextInsightToAction(dummyLoggingContext, insight, conversationHint)
        val actionModel = getSingleActionModel(result, CARD_ACTION_TYPE_NAME)

        assertThat(actionModel.clientSessionId).isEqualTo(CLIENT_SESSION_ID)
        assertThat(actionModel.cardIds).containsExactlyElementsIn(cardIds)
    }

    @Test
    fun onInsightEgressed_clientActionInsight_textPasteParams_autofillsText() {
        val text = "paste this text"
        val activityId = mock(ActivityId::class.java)
        val token = mock(IBinder::class.java)
        `when`(activityId.token).thenReturn(token)
        `when`(activityId.taskId).thenReturn(123)
        val autofillId = mock(AutofillId::class.java)

        val publishedInsight = mock(PublishedContextInsight::class.java)
        val conversationHint =
            createConversationHint(mockConversationDataForEgress(activityId, autofillId))
        val renderHintWithSignature = mockPublishedContextHint(conversationHint)
        val mockInsight = mock(ContextInsight::class.java)
        `when`(mockInsight.originHints).thenReturn(setOf(renderHintWithSignature))
        `when`(publishedInsight.insight).thenReturn(mockInsight)
        repository.onInsightReceived(publishedInsight, mock(RenderToken::class.java))

        val textPasteParams = TextPasteParams(text)

        val displayDetails = mockInsightDisplayDetails()
        val clientActionInsight =
            ClientActionInsight(
                clientActionParams = textPasteParams,
                insightDisplayDetails = displayDetails,
                originHints = emptySet(),
            )
        val insight = clientActionInsight.toContextInsight()

        val loggingContext = repository.actions.value.loggingContext
        repository.onInsightEgressed(insight, loggingContext)

        verify(mockAutofillManager).autofillRemoteApp(autofillId, text, token, 123)
        assertThat(repository.actions.value.actions).isEmpty()
        assertThat(repository.actions.value.loggingContext).isEqualTo(loggingContext)
    }

    @Test
    fun onInsightEgressed_clientActionInsight_textPasteParams_emptyText_noAutofill() {
        val textPasteParams = TextPasteParams("")
        val displayDetails = mockInsightDisplayDetails()
        val clientActionInsight =
            ClientActionInsight(
                clientActionParams = textPasteParams,
                insightDisplayDetails = displayDetails,
                originHints = emptySet(),
            )
        val insight = clientActionInsight.toContextInsight()

        repository.onInsightEgressed(insight, null)

        verify(mockAutofillManager, never()).autofillRemoteApp(any(), any(), any(), anyInt())
    }

    @Test
    fun onInsightEgressed_clientActionInsight_otherParams_noAutofill() {
        val showCardsParams =
            ShowCardsParams(
                clientSessionId = "session_123",
                selectedCardIds = emptyList(),
                liveDataQueryBundle = null,
                liveDataQueryIntent = null,
            )
        val displayDetails = mockInsightDisplayDetails()
        val clientActionInsight =
            ClientActionInsight(
                clientActionParams = showCardsParams,
                insightDisplayDetails = displayDetails,
                originHints = emptySet(),
            )
        val insight = clientActionInsight.toContextInsight()

        repository.onInsightEgressed(insight, null)

        verify(mockAutofillManager, never()).autofillRemoteApp(any(), any(), any(), anyInt())
    }

    @Test
    fun onInsightEgressed_displayInsight_autofillsTitle() {
        val titleText = "insight title"
        val activityId = mock(ActivityId::class.java)
        val token = mock(IBinder::class.java)
        `when`(activityId.token).thenReturn(token)
        `when`(activityId.taskId).thenReturn(123)
        val autofillId = mock(AutofillId::class.java)

        val publishedInsight = mock(PublishedContextInsight::class.java)
        val conversationHint =
            createConversationHint(mockConversationDataForEgress(activityId, autofillId))
        val renderHintWithSignature = mockPublishedContextHint(conversationHint)

        val displayDetails = mock(InsightDisplayDetails::class.java)
        `when`(displayDetails.title).thenReturn(titleText)
        val mockInsight = mock(DisplayInsight::class.java)
        `when`(mockInsight.details).thenReturn(displayDetails)

        `when`(mockInsight.originHints).thenReturn(setOf(renderHintWithSignature))
        `when`(publishedInsight.insight).thenReturn(mockInsight)
        repository.onInsightReceived(publishedInsight, mock(RenderToken::class.java))

        val loggingContext = repository.actions.value.loggingContext
        repository.onInsightEgressed(mockInsight, loggingContext)

        verify(mockAutofillManager).autofillRemoteApp(autofillId, titleText, token, 123)
        assertThat(repository.actions.value.actions).isEmpty()
        assertThat(repository.actions.value.loggingContext).isEqualTo(loggingContext)
    }

    @Test
    @RequiresFlagsEnabled(FLAG_ENABLE_SAGE)
    fun mapContextInsightToAction_clientActionInsight_onLiveDataRequested_launchesIntent() {
        val cardIds = listOf("card_1", "card_2")
        val liveDataIntent = Intent(LIVE_DATA_INTENT_ACTION)
        val insight = mockClientActionInsight(CLIENT_SESSION_ID, cardIds, liveDataIntent)
        val publishedInsight = mock(PublishedContextInsight::class.java)
        `when`(publishedInsight.insight).thenReturn(insight)
        val renderToken = mock(RenderToken::class.java)
        val loggingContext = AceLoggingContext(publishedInsight, renderToken)
        val conversationHint = createConversationHint()

        val mockHintId = "mock_hint_id"
        `when`(
                mockLiveDataIntentCreator.createLiveDataIntent(
                    any(),
                    org.mockito.kotlin.eq(mockHintId),
                )
            )
            .thenReturn(liveDataIntent)

        val result = repository.mapContextInsightToAction(loggingContext, insight, conversationHint)
        val actionModel = getSingleActionModel(result, CARD_ACTION_TYPE_NAME)

        assertThat(actionModel.onLiveDataRequested).isNotNull()
        actionModel.onLiveDataRequested!!.invoke(mockHintId)

        verify(mockLiveDataIntentCreator)
            .createLiveDataIntent(any(), org.mockito.kotlin.eq(mockHintId))
        verify(mockTaskbarContext)
            .sendBroadcast(
                org.mockito.kotlin.eq(liveDataIntent),
                anyOrNull<String>(),
                any<Bundle>(),
            )
    }

    private fun mockConversationDataForEgress(
        activityId: ActivityId? = null,
        autofillId: AutofillId? = null,
    ): ConversationData {
        val builder =
            ConversationData.Builder()
                .setKeyboardShown(false)
                .setLastMessageFromTheUser(false)
                .setHasNewMessage(false)
                .setProcessingStartTimestamp(Instant.now())
                .setProcessingEndTimestamp(Instant.now())
                .setComponentName(ComponentName("pkg", "cls"))
                .setInputBoxText("")
                .setConversationTitle("")
                .setChatMessages(emptyList())

        if (activityId != null) builder.setActivityId(activityId)
        if (autofillId != null) builder.setInputBoxAutofillId(autofillId)

        return builder.build()
    }

    private fun mockPublishedContextHint(contextHint: ContextHint): PublishedContextHint {
        val publishedHint = mock(PublishedContextHint::class.java)
        `when`(publishedHint.contextHint).thenReturn(contextHint)
        return publishedHint
    }

    private fun createConversationHint(
        conversationData: ConversationData = mockConversationDataForEgress(null, null),
        timestamp: Instant = Instant.now(),
    ): ContentCaptureConversationHint {
        val updateEvent =
            ConversationUpdateEvent("sessionId", timestamp, timestamp, conversationData)
        return ContentCaptureConversationHint.Builder(updateEvent).build()
    }

    private fun mockClientActionInsight(
        clientSessionId: String,
        cardIds: List<String>,
        liveDataIntent: Intent? = null,
    ): ContextInsight {
        val bundle =
            Bundle().apply {
                if (liveDataIntent != null) {
                    putParcelable("extra_intent", liveDataIntent)
                }
            }
        val showCardsParams =
            ShowCardsParams(
                clientSessionId = clientSessionId,
                selectedCardIds = cardIds,
                liveDataQueryBundle = bundle,
                liveDataQueryIntent = null,
            )
        val displayDetails = mockInsightDisplayDetails()
        val clientActionInsight =
            ClientActionInsight(
                clientActionParams = showCardsParams,
                insightDisplayDetails = displayDetails,
                originHints = emptySet(),
            )
        return clientActionInsight.toContextInsight()
    }

    @Test
    fun mapContextInsightToAction_showBrandedIconHint_usesBrandedSpark() {
        val themeHint = ThemeHint(ThemeType.SHOW_BRANDED_ICON, true)
        val contextHint = themeHint.toContextHint()
        val renderHint = createBundleHint(true)

        val themePublishedHint =
            mock(PublishedContextHint::class.java).apply {
                `when`(this.contextHint).thenReturn(contextHint)
            }
        val renderPublishedHint =
            mock(PublishedContextHint::class.java).apply {
                `when`(this.contextHint).thenReturn(renderHint)
            }

        val insight = mockDisplayInsight()
        `when`(insight.originHints).thenReturn(setOf(themePublishedHint, renderPublishedHint))

        val result = repository.mapContextInsightToAction(dummyLoggingContext, insight, renderHint)

        verify(mockTaskbarContext).getDrawable(R.drawable.ic_branded_spark)
        verify(mockTaskbarContext, never()).getDrawable(R.drawable.ic_paste_spark)
    }

    @Test
    fun mapContextInsightToAction_showBrandedIconHint_actionableInsight_doesNotUseBrandedSpark() {
        val themeHint = ThemeHint(ThemeType.SHOW_BRANDED_ICON, true)
        val contextHint = themeHint.toContextHint()
        val renderHint = createBundleHint(true)

        val themePublishedHint =
            mock(PublishedContextHint::class.java).apply {
                `when`(this.contextHint).thenReturn(contextHint)
            }
        val renderPublishedHint =
            mock(PublishedContextHint::class.java).apply {
                `when`(this.contextHint).thenReturn(renderHint)
            }

        val insight = mockActionableInsight()
        `when`(insight.originHints).thenReturn(setOf(themePublishedHint, renderPublishedHint))

        val result = repository.mapContextInsightToAction(dummyLoggingContext, insight, renderHint)

        verify(mockTaskbarContext, never()).getDrawable(R.drawable.ic_branded_spark)
        verify(mockTaskbarContext).getDrawable(R.drawable.ic_paste_spark)
    }

    @Test
    fun mapContextInsightToAction_showBrandedIconHint_providedIconLoads_usesProvidedIcon() {
        val themeHint = ThemeHint(ThemeType.SHOW_BRANDED_ICON, true)
        val contextHint = themeHint.toContextHint()
        val renderHint = createBundleHint(true)

        val themePublishedHint =
            mock(PublishedContextHint::class.java).apply {
                `when`(this.contextHint).thenReturn(contextHint)
            }
        val renderPublishedHint =
            mock(PublishedContextHint::class.java).apply {
                `when`(this.contextHint).thenReturn(renderHint)
            }

        val insight = mockDisplayInsight()
        `when`(insight.originHints).thenReturn(setOf(themePublishedHint, renderPublishedHint))

        // Stub display.icon.loadDrawable to return a specific mock drawable
        val mockLoadedDrawable = mock(Drawable::class.java)
        `when`(mockLoadedDrawable.mutate()).thenReturn(mockLoadedDrawable)
        val displayDetails = insight.details
        val mockIcon = displayDetails.icon
        `when`(mockIcon?.loadDrawable(any())).thenReturn(mockLoadedDrawable)

        val result = repository.mapContextInsightToAction(dummyLoggingContext, insight, renderHint)
        val actionModel = result.first()

        // Verify it used the loaded drawable (which we mutated)
        assertThat(actionModel.icon.small).isEqualTo(mockLoadedDrawable)

        // Verify we did NOT try to load branded or paste spark from resources
        verify(mockTaskbarContext, never()).getDrawable(R.drawable.ic_branded_spark)
        verify(mockTaskbarContext, never()).getDrawable(R.drawable.ic_paste_spark)
    }

    @Test
    fun mapContextInsightToAction_mapsContentDescription() {
        val renderHint = createBundleHint(true)
        val insight = mockDisplayInsight()
        `when`(insight.details.contentDescription).thenReturn(CONTENT_DESCRIPTION)

        val result = repository.mapContextInsightToAction(dummyLoggingContext, insight, renderHint)
        val actionModel = result.first()

        assertThat(actionModel.contentDescription).isEqualTo(CONTENT_DESCRIPTION)
    }

    private companion object {
        val TITLE: CharSequence = "title"
        val SUBTITLE: CharSequence = "subtitle"
        val CONTENT_DESCRIPTION: CharSequence = "test content description"
        const val DEFAULT_DRAWABLE_SIZE = 20
        const val CLIENT_SESSION_ID = "test_session_id"
        const val LIVE_DATA_INTENT_ACTION = "com.example.QUERY"
    }
}
