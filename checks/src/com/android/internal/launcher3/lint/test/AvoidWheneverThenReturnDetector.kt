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

package com.android.internal.launcher3.lint.test

import com.android.tools.lint.client.api.JavaEvaluator
import com.android.tools.lint.detector.api.Category
import com.android.tools.lint.detector.api.Detector
import com.android.tools.lint.detector.api.Implementation
import com.android.tools.lint.detector.api.Issue
import com.android.tools.lint.detector.api.JavaContext
import com.android.tools.lint.detector.api.Scope
import com.android.tools.lint.detector.api.Severity
import com.android.tools.lint.detector.api.SourceCodeScanner
import com.intellij.psi.PsiMethod
import java.util.EnumSet
import org.jetbrains.uast.UBinaryExpression
import org.jetbrains.uast.UCallExpression
import org.jetbrains.uast.UElement
import org.jetbrains.uast.UParenthesizedExpression
import org.jetbrains.uast.UQualifiedReferenceExpression

/**
 * Flags unsafe Mockito `whenever(...)` and `when(...)` calls in tests.
 *
 * Using `whenever(spy.method())` evaluates `spy.method()` immediately, which can execute real code
 * on spies or crash with matchers (e.g. `any()`).
 *
 * Instead, use `doReturn(...).whenever(spy).method()` (or `doReturn(...).when(spy).method()`).
 */
@Suppress("UnstableApiUsage")
class AvoidWheneverThenReturnDetector : Detector(), SourceCodeScanner {

    override fun getApplicableMethodNames(): List<String> =
        listOf("whenever", "when")

    override fun visitMethodCall(
        context: JavaContext,
        node: UCallExpression,
        method: PsiMethod,
    ) {
        // Ignore methods outside the org.mockito package
        val containingClass = method.containingClass?.qualifiedName ?: return
        if (!containingClass.startsWith(MOCKITO_PACKAGE_PREFIX)) return

        val evaluator = context.evaluator
        // Allow safe stubbing like doReturn(...).whenever(mock)
        if (isStubberMethod(evaluator, method)) return
        // Allow MockedStatic which does not support doReturn(...)
        if (isMockedStaticMethod(evaluator, method, node)) return

        // Highlight the entire stubbing statement in the report
        val reportingNode = getEnclosingStubbingExpression(node)
        context.report(
            ISSUE,
            reportingNode,
            context.getLocation(reportingNode),
            "Avoid using whenever(...).then* or infix doReturn; use do*(...).whenever(...) instead",
        )
    }

    /**
     * Checks if this call is on a Stubber (e.g. `doReturn(...).whenever(mock)` or `doReturn(...).when(mock)`).
     */
    private fun isStubberMethod(evaluator: JavaEvaluator, method: PsiMethod): Boolean {
        // Java: Stubber.when(mock) member method
        if (STUBBER_CLASSES.any { evaluator.isMemberInSubClassOf(method, it, false) }) {
            return true
        }
        // Kotlin: Stubber.whenever(mock) extension function (Stubber is the first parameter)
        val firstParamType = method.parameterList.parameters.firstOrNull()?.type?.canonicalText ?: ""
        return STUBBER_CLASSES.any { firstParamType.startsWith(it) }
    }

    /**
     * Checks if this is a `MockedStatic` call (e.g. `mockedStatic.whenever { ... }`),
     * which cannot use `doReturn`.
     */
    private fun isMockedStaticMethod(
        evaluator: JavaEvaluator,
        method: PsiMethod,
        node: UCallExpression,
    ): Boolean {
        // Java: MockedStatic.when(...) member method
        if (evaluator.isMemberInSubClassOf(method, MOCKITO_STATIC_CLASS, false)) return true
        // Kotlin: MockedStatic.whenever { ... } extension function
        val firstParamType = method.parameterList.parameters.firstOrNull()?.type?.canonicalText ?: ""
        if (firstParamType.startsWith(MOCKITO_STATIC_CLASS)) return true
        // Chained receiver type (e.g. mockedStatic.whenever(...))
        val receiverType = node.receiverType?.canonicalText ?: ""
        return receiverType.startsWith(MOCKITO_STATIC_CLASS)
    }

    /**
     * Traverses up the AST to find the full stubbing statement (e.g. `whenever(...).thenReturn(...)`
     * or `whenever(...) doReturn ...`) so the entire expression is highlighted in the lint report.
     */
    private fun getEnclosingStubbingExpression(node: UCallExpression): UElement {
        var current: UElement = node
        while (true) {
            val parent = current.uastParent ?: break
            // Skip parentheses: (whenever(...))
            if (parent is UParenthesizedExpression) {
                current = parent
                continue
            }
            // Include prefix qualifiers: Mockito.when(...)
            if (parent is UQualifiedReferenceExpression && parent.selector == current) {
                current = parent
                continue
            }
            // Include chained calls: whenever(...).thenReturn(...)
            if (parent is UQualifiedReferenceExpression && parent.receiver == current) {
                current = parent
                continue
            }
            // Include Kotlin infix operators: whenever(...) doReturn ...
            if (parent is UBinaryExpression && parent.leftOperand == current) {
                current = parent
                continue
            }
            break
        }
        return current
    }

    companion object {
        private const val MOCKITO_PACKAGE_PREFIX = "org.mockito."
        private const val MOCKITO_STATIC_CLASS = "org.mockito.MockedStatic"

        private val STUBBER_CLASSES =
            listOf(
                "org.mockito.stubbing.Stubber",
                "org.mockito.kotlin.Stubber",
            )

        @JvmField
        val ISSUE =
            Issue.create(
                id = "AvoidWheneverThenReturn",
                briefDescription = "Avoid whenever(...).then* and use do*(...).whenever(...) instead",
                explanation =
                """
                Avoid using `whenever(...).thenReturn(...)` or `when(...).thenReturn(...)` (and related methods like `thenAnswer`, `thenThrow`,
                `thenCallRealMethod`, `then`, or infix `whenever(...) doReturn ...`) in unit tests.
                Instead, use `doReturn(...).whenever(...)` or `doReturn(...).when(...)` (or `doAnswer`, `doThrow`, `doCallRealMethod`, `doNothing`).
                Using `whenever(...)` or `when(...)` evaluates arguments immediately, which can invoke the real method when stubbing
                spies or partial mocks during test setup.
                """.trimIndent(),
                category = Category.CORRECTNESS,
                priority = 6,
                severity = Severity.ERROR,
                implementation =
                    Implementation(
                        AvoidWheneverThenReturnDetector::class.java,
                        EnumSet.of(Scope.JAVA_FILE, Scope.TEST_SOURCES),
                    ),
            )
    }
}
