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

package com.android.internal.launcher3.lint

import com.android.internal.launcher3.lint.test.AvoidWheneverThenReturnDetector
import com.android.tools.lint.checks.infrastructure.TestFile
import com.android.tools.lint.checks.infrastructure.TestFiles
import com.android.tools.lint.checks.infrastructure.TestLintTask
import com.android.tools.lint.checks.infrastructure.TestMode
import com.android.tools.lint.detector.api.Detector
import com.android.tools.lint.detector.api.Issue
import org.junit.Test
import org.junit.experimental.runners.Enclosed
import org.junit.runner.RunWith
import org.junit.runners.Parameterized

private val mockitoStubbingStub =
    TestFiles.java(
        """
        package org.mockito.stubbing;

        public interface OngoingStubbing<T> {
            OngoingStubbing<T> thenReturn(T value);
            OngoingStubbing<T> thenAnswer(Object answer);
            OngoingStubbing<T> thenThrow(Throwable... throwables);
            OngoingStubbing<T> thenCallRealMethod();
            OngoingStubbing<T> then(Object answer);
        }
        """.trimIndent()
    )

private val mockitoStubberStub =
    TestFiles.java(
        """
        package org.mockito.stubbing;

        public interface Stubber {
            <T> T when(T mock);
        }
        """.trimIndent()
    )

private val mockitoJavaStub =
    TestFiles.java(
        """
        package org.mockito;

        import org.mockito.stubbing.OngoingStubbing;
        import org.mockito.stubbing.Stubber;

        public class Mockito {
            public static <T> OngoingStubbing<T> when(T methodCall) { return null; }
            public static Stubber doReturn(Object toBeReturned) { return null; }
            public static Stubber doAnswer(Object answer) { return null; }
            public static Stubber doThrow(Throwable... toBeThrown) { return null; }
            public static Stubber doNothing() { return null; }
            public static Stubber doCallRealMethod() { return null; }
        }
        """.trimIndent()
    )

private val mockitoKotlinStub =
    TestFiles.kotlin(
        """
        @file:JvmName("MockitoKotlinKt")
        package org.mockito.kotlin

        fun <T> whenever(methodCall: T): OngoingStubbing<T> = TODO()
        fun <T> doReturn(value: T): Stubber = TODO()
        fun doAnswer(answer: Any): Stubber = TODO()
        fun doThrow(throwable: Any): Stubber = TODO()
        fun doNothing(): Stubber = TODO()
        fun doCallRealMethod(): Stubber = TODO()

        interface OngoingStubbing<T> {
            fun thenReturn(value: T): OngoingStubbing<T>
            fun thenAnswer(answer: Any): OngoingStubbing<T>
            fun thenThrow(throwable: Any): OngoingStubbing<T>
            fun thenCallRealMethod(): OngoingStubbing<T>
            fun then(answer: Any): OngoingStubbing<T>
        }

        infix fun <T> OngoingStubbing<T>.doReturn(value: T): OngoingStubbing<T> = TODO()
        infix fun <T> OngoingStubbing<T>.doAnswer(answer: Any): OngoingStubbing<T> = TODO()
        infix fun <T> OngoingStubbing<T>.doThrow(throwable: Any): OngoingStubbing<T> = TODO()

        interface Stubber
        fun <T> Stubber.whenever(mock: T): T = TODO()
        """.trimIndent()
    )

private val testMockStub =
    TestFiles.kotlin(
        """
        package test.pkg

        class Foo {
            fun bar(): String = "bar"
            fun baz(): Int = 0
            fun voidMethod() {}
        }
        """.trimIndent()
    )

private val allMockitoStubs: Array<TestFile> =
    arrayOf(
        mockitoStubbingStub,
        mockitoStubberStub,
        mockitoJavaStub,
        mockitoKotlinStub,
        testMockStub,
    )

@RunWith(Enclosed::class)
class AvoidWheneverThenReturnDetectorTest {

    abstract class BaseDetectorTest : Launcher3LintDetectorTest() {
        override fun getDetector(): Detector = AvoidWheneverThenReturnDetector()

        override fun getIssues(): List<Issue> = listOf(AvoidWheneverThenReturnDetector.ISSUE)

        override fun lint(): TestLintTask = super.lint().skipTestModes(TestMode.IMPORT_ALIAS)
    }

    @RunWith(Parameterized::class)
    class KotlinWheneverViolationsTest(
        private val testName: String,
        private val imports: List<String>,
        private val statement: String,
    ) : BaseDetectorTest() {

        companion object {
            @JvmStatic
            @Parameterized.Parameters(name = "{0}")
            fun data(): Collection<Array<Any>> =
                listOf(
                    arrayOf(
                        "thenReturn",
                        listOf("org.mockito.kotlin.whenever"),
                        "whenever(foo.bar()).thenReturn(\"value\")",
                    ),
                    arrayOf(
                        "thenAnswer",
                        listOf("org.mockito.kotlin.whenever"),
                        "whenever(foo.bar()).thenAnswer { \"value\" }",
                    ),
                    arrayOf(
                        "thenThrow",
                        listOf("org.mockito.kotlin.whenever"),
                        "whenever(foo.bar()).thenThrow(RuntimeException())",
                    ),
                    arrayOf(
                        "thenCallRealMethod",
                        listOf("org.mockito.kotlin.whenever"),
                        "whenever(foo.bar()).thenCallRealMethod()",
                    ),
                    arrayOf(
                        "then",
                        listOf("org.mockito.kotlin.whenever"),
                        "whenever(foo.bar()).then { \"value\" }",
                    ),
                    arrayOf(
                        "infix doReturn",
                        listOf("org.mockito.kotlin.whenever", "org.mockito.kotlin.doReturn"),
                        "whenever(foo.bar()) doReturn \"value\"",
                    ),
                    arrayOf(
                        "infix doAnswer",
                        listOf("org.mockito.kotlin.whenever", "org.mockito.kotlin.doAnswer"),
                        "whenever(foo.bar()) doAnswer { \"value\" }",
                    ),
                    arrayOf(
                        "infix doThrow",
                        listOf("org.mockito.kotlin.whenever", "org.mockito.kotlin.doThrow"),
                        "whenever(foo.bar()) doThrow RuntimeException()",
                    ),
                    arrayOf(
                        "method doReturn",
                        listOf("org.mockito.kotlin.whenever", "org.mockito.kotlin.doReturn"),
                        "whenever(foo.bar()).doReturn(\"value\")",
                    ),
                    arrayOf(
                        "standalone whenever",
                        listOf("org.mockito.kotlin.whenever"),
                        "whenever(foo.bar())",
                    ),
                    arrayOf(
                        "qualified standalone whenever",
                        emptyList<String>(),
                        "org.mockito.kotlin.whenever(foo.bar())",
                    ),
                    arrayOf(
                        "backticked Mockito.when thenReturn",
                        listOf("org.mockito.Mockito.`when`"),
                        "`when`(foo.bar()).thenReturn(\"value\")",
                    ),
                    arrayOf(
                        "qualified Mockito.when thenReturn",
                        listOf("org.mockito.Mockito"),
                        "Mockito.`when`(foo.bar()).thenReturn(\"value\")",
                    ),
                )
        }

        @Test
        fun violation() {
            val sourceLines = mutableListOf("package test.pkg", "")
            if (imports.isNotEmpty()) {
                imports.forEach { sourceLines.add("import $it") }
                sourceLines.add("")
            }
            sourceLines.add("class Test {")
            sourceLines.add("    fun test(foo: Foo) {")
            sourceLines.add("        $statement")
            sourceLines.add("    }")
            sourceLines.add("}")
            val source = sourceLines.joinToString("\n")

            val lineNum = sourceLines.indexOfFirst { it.contains(statement) } + 1
            val underline = "~".repeat(statement.length)

            lint()
                .files(
                    TestFiles.kotlin(source),
                    *allMockitoStubs,
                    *androidStubs,
                )
                .run()
                .expect(
                    """
                    src/test/pkg/Test.kt:$lineNum: Error: Avoid using whenever(...).then* or infix doReturn; use do*(...).whenever(...) instead [AvoidWheneverThenReturn]
                            $statement
                            $underline
                    1 errors, 0 warnings
                    """.trimIndent()
                )
        }
    }

    @RunWith(Parameterized::class)
    class JavaViolationsTest(
        private val testName: String,
        private val importStatement: String,
        private val statement: String,
    ) : BaseDetectorTest() {

        companion object {
            @JvmStatic
            @Parameterized.Parameters(name = "{0}")
            fun data(): Collection<Array<Any>> =
                listOf(
                    arrayOf(
                        "whenever thenReturn",
                        "import static org.mockito.kotlin.MockitoKotlinKt.whenever;",
                        "whenever(foo.bar()).thenReturn(\"value\");",
                    ),
                    arrayOf(
                        "qualified MockitoKotlinKt.whenever",
                        "import org.mockito.kotlin.MockitoKotlinKt;",
                        "MockitoKotlinKt.whenever(foo.bar());",
                    ),
                    arrayOf(
                        "when thenReturn",
                        "import static org.mockito.Mockito.when;",
                        "when(foo.bar()).thenReturn(\"value\");",
                    ),
                    arrayOf(
                        "qualified Mockito.when thenReturn",
                        "import org.mockito.Mockito;",
                        "Mockito.when(foo.bar()).thenReturn(\"value\");",
                    ),
                    arrayOf(
                        "standalone when",
                        "import static org.mockito.Mockito.when;",
                        "when(foo.bar());",
                    ),
                )
        }

        @Test
        fun violation() {
            val sourceLines = mutableListOf("package test.pkg;", "")
            if (importStatement.isNotEmpty()) {
                sourceLines.add(importStatement)
                sourceLines.add("")
            }
            sourceLines.add("class Test {")
            sourceLines.add("    void test(Foo foo) {")
            sourceLines.add("        $statement")
            sourceLines.add("    }")
            sourceLines.add("}")
            val source = sourceLines.joinToString("\n")

            val lineNum = sourceLines.indexOfFirst { it.contains(statement) } + 1
            val underline = "~".repeat(statement.removeSuffix(";").length)

            lint()
                .files(
                    TestFiles.java(source),
                    *allMockitoStubs,
                    *androidStubs,
                )
                .run()
                .expect(
                    """
                    src/test/pkg/Test.java:$lineNum: Error: Avoid using whenever(...).then* or infix doReturn; use do*(...).whenever(...) instead [AvoidWheneverThenReturn]
                            $statement
                            $underline
                    1 errors, 0 warnings
                    """.trimIndent()
                )
        }
    }

    @RunWith(Parameterized::class)
    class KotlinDoStubCleanTest(
        private val testName: String,
        private val importStatement: String,
        private val statement: String,
    ) : BaseDetectorTest() {

        companion object {
            @JvmStatic
            @Parameterized.Parameters(name = "{0}")
            fun data(): Collection<Array<Any>> =
                listOf(
                    arrayOf(
                        "doReturn.whenever",
                        "import org.mockito.kotlin.doReturn",
                        "doReturn(\"value\").whenever(foo).bar()",
                    ),
                    arrayOf(
                        "doAnswer.whenever",
                        "import org.mockito.kotlin.doAnswer",
                        "doAnswer { \"value\" }.whenever(foo).bar()",
                    ),
                    arrayOf(
                        "doThrow.whenever",
                        "import org.mockito.kotlin.doThrow",
                        "doThrow(RuntimeException()).whenever(foo).bar()",
                    ),
                    arrayOf(
                        "doCallRealMethod.whenever",
                        "import org.mockito.kotlin.doCallRealMethod",
                        "doCallRealMethod().whenever(foo).bar()",
                    ),
                    arrayOf(
                        "doNothing.whenever",
                        "import org.mockito.kotlin.doNothing",
                        "doNothing().whenever(foo).voidMethod()",
                    ),
                    arrayOf(
                        "doReturn.when (Mockito Java)",
                        "import org.mockito.Mockito.doReturn",
                        "doReturn(\"value\").`when`(foo).bar()",
                    ),
                )
        }

        @Test
        fun noViolation() {
            lint()
                .files(
                    TestFiles.kotlin(
                        """
                        package test.pkg

                        $importStatement

                        class Test {
                            fun test(foo: Foo) {
                                $statement
                            }
                        }
                        """.trimIndent()
                    ),
                    *allMockitoStubs,
                    *androidStubs,
                )
                .run()
                .expectClean()
        }
    }

    @RunWith(Parameterized::class)
    class JavaDoStubCleanTest(
        private val testName: String,
        private val importStatement: String,
        private val statement: String,
    ) : BaseDetectorTest() {

        companion object {
            @JvmStatic
            @Parameterized.Parameters(name = "{0}")
            fun data(): Collection<Array<Any>> =
                listOf(
                    arrayOf(
                        "doReturn.whenever",
                        "import static org.mockito.kotlin.MockitoKotlinKt.doReturn;",
                        "doReturn(\"value\").whenever(foo).bar();",
                    ),
                    arrayOf(
                        "doReturn.when",
                        "import static org.mockito.Mockito.doReturn;",
                        "doReturn(\"value\").when(foo).bar();",
                    ),
                )
        }

        @Test
        fun noViolation() {
            lint()
                .files(
                    TestFiles.java(
                        """
                        package test.pkg;

                        $importStatement

                        class Test {
                            void test(Foo foo) {
                                $statement
                            }
                        }
                        """.trimIndent()
                    ),
                    *allMockitoStubs,
                    *androidStubs,
                )
                .run()
                .expectClean()
        }
    }

    class NonMockAndChainedPatternsTest : BaseDetectorTest() {

        @Test
        fun wheneverChainedThenReturn_singleViolation() {
            lint()
                .files(
                    TestFiles.kotlin(
                        """
                        package test.pkg

                        import org.mockito.kotlin.whenever

                        class Test {
                            fun test(foo: Foo) {
                                whenever(foo.bar()).thenReturn("a").thenReturn("b")
                            }
                        }
                        """.trimIndent()
                    ),
                    *allMockitoStubs,
                    *androidStubs,
                )
                .run()
                .expect(
                    """
                    src/test/pkg/Test.kt:7: Error: Avoid using whenever(...).then* or infix doReturn; use do*(...).whenever(...) instead [AvoidWheneverThenReturn]
                            whenever(foo.bar()).thenReturn("a").thenReturn("b")
                            ~~~~~~~~~~~~~~~~~~~~~~~~~~~~~~~~~~~~~~~~~~~~~~~~~~~
                    1 errors, 0 warnings
                    """.trimIndent()
                )
        }

        @Test
        fun chainedMultipleDoReturn_whenever_noViolation() {
            lint()
                .files(
                    TestFiles.kotlin(
                        """
                        package test.pkg

                        import org.mockito.kotlin.doReturn

                        class Test {
                            fun test(foo: Foo) {
                                doReturn("a").doReturn("b").whenever(foo).bar()
                            }
                        }
                        """.trimIndent()
                    ),
                    *allMockitoStubs,
                    *androidStubs,
                )
                .run()
                .expectClean()
        }

        @Test
        fun unrelatedMethodCall_noViolation() {
            lint()
                .files(
                    TestFiles.kotlin(
                        """
                        package test.pkg

                        class Test {
                            fun test(foo: Foo) {
                                val x = foo.bar()
                            }
                        }
                        """.trimIndent()
                    ),
                    testMockStub,
                    *androidStubs,
                )
                .run()
                .expectClean()
        }

        @Test
        fun customWhenever_noViolation() {
            lint()
                .files(
                    TestFiles.kotlin(
                        """
                        package test.pkg

                        fun whenever(timeMs: Long, condition: () -> Boolean) {}

                        class Test {
                            fun test() {
                                whenever(5000) { true }
                            }
                        }
                        """.trimIndent()
                    ),
                    *androidStubs,
                )
                .run()
                .expectClean()
        }

        @Test
        fun customThen_noViolation() {
            lint()
                .files(
                    TestFiles.kotlin(
                        """
                        package test.pkg

                        class Future {
                            fun then(action: () -> Unit): Future = this
                        }

                        class Test {
                            fun test(f: Future) {
                                f.then { }
                            }
                        }
                        """.trimIndent()
                    ),
                    *androidStubs,
                )
                .run()
                .expectClean()
        }

        @Test
        fun customWhen_noViolation() {
            lint()
                .files(
                    TestFiles.kotlin(
                        """
                        package test.pkg

                        class CustomRunner {
                            fun `when`(condition: Boolean): CustomRunner = this
                        }

                        class Test {
                            fun test(runner: CustomRunner) {
                                runner.`when`(true)
                            }
                        }
                        """.trimIndent()
                    ),
                    *androidStubs,
                )
                .run()
                .expectClean()
        }
    }
}
