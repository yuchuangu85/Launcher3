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

import com.android.tools.lint.checks.infrastructure.TestFiles
import com.android.tools.lint.checks.infrastructure.TestLintTask
import com.android.tools.lint.checks.infrastructure.TestMode
import com.android.tools.lint.detector.api.Detector
import com.android.tools.lint.detector.api.Issue
import org.junit.Test

class InlineFullyQualifiedImportDetectorTest : Launcher3LintDetectorTest() {

    override fun getDetector(): Detector = InlineFullyQualifiedImportDetector()

    override fun getIssues(): List<Issue> = listOf(InlineFullyQualifiedImportDetector.ISSUE)

    override fun lint(): TestLintTask =
        super.lint().skipTestModes(TestMode.FULLY_QUALIFIED)

    // Stubs used in tests
    private val launcherFooStub = TestFiles.kotlin(
        """
        package com.android.launcher3
        class Foo
        """.trimIndent()
    )

    private val otherFooStub = TestFiles.kotlin(
        """
        package com.other
        class Foo
        """.trimIndent()
    )

    private val outerInnerStub = TestFiles.kotlin(
        """
        package com.android.launcher3
        class Outer {
            class Inner
        }
        """.trimIndent()
    )

    @Test
    fun noViolation_simpleNames() {
        lint()
            .files(
                TestFiles.kotlin(
                    """
                    package test.pkg
                    import com.android.launcher3.Foo
                    class Test {
                        val x = Foo()
                    }
                    """.trimIndent()
                ),
                launcherFooStub,
                *androidStubs,
            )
            .run()
            .expectClean()
    }

    @Test
    fun violation_fqnUsed() {
        lint()
            .files(
                TestFiles.kotlin(
                    """
                    package test.pkg
                    class Test {
                        val x = com.android.launcher3.Foo()
                    }
                    """.trimIndent()
                ),
                launcherFooStub,
                *androidStubs,
            )
            .run()
            .expect(
                """
                src/test/pkg/Test.kt:3: Error: Use import statement for 'com.android.launcher3.Foo' instead of fully qualified name [InlineFullyQualifiedImport]
                    val x = com.android.launcher3.Foo()
                            ~~~~~~~~~~~~~~~~~~~~~~~~~~~
                1 errors, 0 warnings
                """.trimIndent()
            )
    }

    @Test
    fun noViolation_collisionWithImport() {
        lint()
            .files(
                TestFiles.kotlin(
                    """
                    package test.pkg
                    import com.other.Foo
                    class Test {
                        val x = com.android.launcher3.Foo()
                        val y = Foo() // Uses com.other.Foo
                    }
                    """.trimIndent()
                ),
                launcherFooStub,
                otherFooStub,
                *androidStubs,
            )
            .run()
            .expectClean()
    }

    @Test
    fun noViolation_collisionWithLocalClass() {
        lint()
            .files(
                TestFiles.kotlin(
                    """
                    package test.pkg
                    class Test {
                        class Foo
                        val x = com.android.launcher3.Foo()
                        val y = Foo() // Uses local Foo
                    }
                    """.trimIndent()
                ),
                launcherFooStub,
                *androidStubs,
            )
            .run()
            .expectClean()
    }

    @Test
    fun noViolation_collisionWithSamePackageClass() {
        lint()
            .files(
                TestFiles.kotlin(
                    """
                    package test.pkg
                    class Test {
                        val x = com.android.launcher3.Foo()
                        val y = Foo() // Resolves to test.pkg.Foo (defined in other file)
                    }
                    """.trimIndent()
                ),
                TestFiles.kotlin(
                    """
                    package test.pkg
                    class Foo // Same package Foo
                    """.trimIndent()
                ),
                launcherFooStub,
                *androidStubs,
            )
            .run()
            .expectClean()
    }

    @Test
    fun noViolation_classQualification() {
        lint()
            .files(
                TestFiles.kotlin(
                    """
                    package test.pkg
                    import com.android.launcher3.Outer
                    class Test {
                        val x = Outer.Inner()
                    }
                    """.trimIndent()
                ),
                outerInnerStub,
                *androidStubs,
            )
            .run()
            .expectClean()
    }

    @Test
    fun noViolation_collisionWithStarImportUsed() {
        lint()
            .files(
                TestFiles.kotlin(
                    """
                    package test.pkg
                    import com.other.*
                    class Test {
                        val x = com.android.launcher3.Foo()
                        val y = Foo() // Resolves to com.other.Foo from star import
                    }
                    """.trimIndent()
                ),
                launcherFooStub,
                otherFooStub,
                *androidStubs,
            )
            .run()
            .expectClean()
    }

    @Test
    fun violation_starImportUnused() {
        lint()
            .files(
                TestFiles.kotlin(
                    """
                    package test.pkg
                    import com.other.*
                    class Test {
                        val x = com.android.launcher3.Foo()
                        // Foo is NOT used as simple name
                    }
                    """.trimIndent()
                ),
                launcherFooStub,
                otherFooStub,
                *androidStubs,
            )
            .run()
            .expect(
                """
                src/test/pkg/Test.kt:4: Error: Use import statement for 'com.android.launcher3.Foo' instead of fully qualified name [InlineFullyQualifiedImport]
                    val x = com.android.launcher3.Foo()
                            ~~~~~~~~~~~~~~~~~~~~~~~~~~~
                1 errors, 0 warnings
                """.trimIndent()
            )
    }

    @Test
    fun violation_multipleFqnNoImports() {
        lint()
            .files(
                TestFiles.kotlin(
                    """
                    package test.pkg
                    class Test {
                        val x = com.android.launcher3.Foo()
                        val y = com.other.Foo()
                    }
                    """.trimIndent()
                ),
                launcherFooStub,
                otherFooStub,
                *androidStubs,
            )
            .run()
            .expect(
                """
                src/test/pkg/Test.kt:3: Error: Use import statement for 'com.android.launcher3.Foo' instead of fully qualified name [InlineFullyQualifiedImport]
                    val x = com.android.launcher3.Foo()
                            ~~~~~~~~~~~~~~~~~~~~~~~~~~~
                src/test/pkg/Test.kt:4: Error: Use import statement for 'com.other.Foo' instead of fully qualified name [InlineFullyQualifiedImport]
                    val y = com.other.Foo()
                            ~~~~~~~~~~~~~~~
                2 errors, 0 warnings
                """.trimIndent()
            )
    }

    @Test
    fun java_noViolation_simpleNames() {
        lint()
            .files(
                TestFiles.java(
                    """
                    package test.pkg;
                    import com.android.launcher3.Foo;
                    class Test {
                        Foo x = new Foo();
                    }
                    """.trimIndent()
                ),
                launcherFooStub,
                *androidStubs,
            )
            .run()
            .expectClean()
    }

    @Test
    fun java_violation_fqnUsed() {
        lint()
            .files(
                TestFiles.java(
                    """
                    package test.pkg;
                    class Test {
                        com.android.launcher3.Foo x = new com.android.launcher3.Foo();
                    }
                    """.trimIndent()
                ),
                launcherFooStub,
                *androidStubs,
            )
            .run()
            .expect(
                """
                src/test/pkg/Test.java:3: Error: Use import statement for 'com.android.launcher3.Foo' instead of fully qualified name [InlineFullyQualifiedImport]
                    com.android.launcher3.Foo x = new com.android.launcher3.Foo();
                    ~~~~~~~~~~~~~~~~~~~~~~~~~
                src/test/pkg/Test.java:3: Error: Use import statement for 'com.android.launcher3.Foo' instead of fully qualified name [InlineFullyQualifiedImport]
                    com.android.launcher3.Foo x = new com.android.launcher3.Foo();
                                                      ~~~~~~~~~~~~~~~~~~~~~~~~~
                2 errors, 0 warnings
                """.trimIndent()
            )
    }

    @Test
    fun java_noViolation_collisionWithImport() {
        lint()
            .files(
                TestFiles.java(
                    """
                    package test.pkg;
                    import com.other.Foo;
                    class Test {
                        com.android.launcher3.Foo x = new com.android.launcher3.Foo();
                        Foo y = new Foo();
                    }
                    """.trimIndent()
                ),
                launcherFooStub,
                otherFooStub,
                *androidStubs,
            )
            .run()
            .expectClean()
    }

    @Test
    fun java_noViolation_collisionWithLocalClass() {
        lint()
            .files(
                TestFiles.java(
                    """
                    package test.pkg;
                    class Test {
                        static class Foo {}
                        com.android.launcher3.Foo x = new com.android.launcher3.Foo();
                        Foo y = new Foo();
                    }
                    """.trimIndent()
                ),
                launcherFooStub,
                *androidStubs,
            )
            .run()
            .expectClean()
    }
}
