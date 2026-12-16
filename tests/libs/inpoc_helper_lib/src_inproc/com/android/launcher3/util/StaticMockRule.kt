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

package com.android.launcher3.util

import com.android.dx.mockito.inline.extended.ExtendedMockito
import com.android.dx.mockito.inline.extended.MockedVoidMethod
import org.junit.runners.model.FrameworkMethod
import org.junit.runners.model.Statement
import org.mockito.Mockito
import org.mockito.junit.MockitoRule
import org.mockito.quality.Strictness
import org.mockito.quality.Strictness.LENIENT
import org.mockito.stubbing.Answer

/**
 * Rule for using static mocks in unit test. Separate implementations are provided for on-device and
 * robolectric tests, while keeping a common API signature.
 */
class StaticMockRule(vararg val helpers: StaticMockHelper) : MockitoRule {

    private var strictness = LENIENT

    override fun apply(base: Statement, method: FrameworkMethod?, target: Any) =
        object : Statement() {
            override fun evaluate() {
                val mockSession =
                    ExtendedMockito.mockitoSession()
                        .initMocks(target)
                        .strictness(strictness)
                        .apply {
                            helpers.forEach {
                                mockStatic(
                                    it.clazz,
                                    Mockito.withSettings()
                                        .lenient()
                                        .defaultAnswer(Mockito.CALLS_REAL_METHODS),
                                )
                            }
                        }
                        .startMocking()
                val error = kotlin.runCatching { base.evaluate() }.exceptionOrNull()

                mockSession.finishMocking(error)
                error?.let { throw error }
            }
        }

    override fun silent(): MockitoRule = strictness(LENIENT)

    override fun strictness(strictness: Strictness): MockitoRule = apply {
        this.strictness = strictness
    }

    class StaticMockHelper(val clazz: Class<*>) {
        fun whenever(method: MockedVoidMethod) = Stubber(method)

        class Stubber(val method: MockedVoidMethod) {

            fun thenReturn(value: Any?) = ExtendedMockito.doReturn(value).`when`(method)

            fun thenThrow(vararg throwables: Throwable?) =
                ExtendedMockito.doThrow(*throwables).`when`(method)

            fun thenAnswer(answer: Answer<*>) = ExtendedMockito.doAnswer(answer).`when`(method)
        }
    }

    companion object {
        inline fun <reified T> staticMockHelper() = StaticMockHelper(T::class.java)
    }
}
