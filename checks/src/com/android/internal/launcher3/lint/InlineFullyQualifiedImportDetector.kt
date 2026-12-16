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

import com.android.tools.lint.client.api.UElementHandler
import com.android.tools.lint.detector.api.Category
import com.android.tools.lint.detector.api.Detector
import com.android.tools.lint.detector.api.Implementation
import com.android.tools.lint.detector.api.Issue
import com.android.tools.lint.detector.api.JavaContext
import com.android.tools.lint.detector.api.Scope
import com.android.tools.lint.detector.api.Severity
import com.android.tools.lint.detector.api.SourceCodeScanner
import com.intellij.psi.PsiClass
import com.intellij.psi.PsiMethod
import org.jetbrains.uast.UElement
import org.jetbrains.uast.UFile
import org.jetbrains.uast.UImportStatement
import org.jetbrains.uast.UQualifiedReferenceExpression
import org.jetbrains.uast.USimpleNameReferenceExpression
import org.jetbrains.uast.UTypeReferenceExpression
import org.jetbrains.uast.UVariable
import org.jetbrains.uast.UMethod
import com.intellij.psi.PsiClassType
import org.jetbrains.uast.getParentOfType
import org.jetbrains.uast.tryResolve
import org.jetbrains.uast.visitor.AbstractUastVisitor

/**
 * Detector to identify inline fully qualified imports (e.g., com.android.launcher3.Foo)
 * and suggest using regular imports instead, unless a collision would occur.
 */
@Suppress("UnstableApiUsage")
class InlineFullyQualifiedImportDetector : Detector(), SourceCodeScanner {

    override fun getApplicableUastTypes(): List<Class<out UElement>> =
        listOf(UFile::class.java)

    override fun createUastHandler(context: JavaContext): UElementHandler =
        object : UElementHandler() {
            override fun visitFile(node: UFile) {
                node.accept(object : AbstractUastVisitor() {
                    override fun visitQualifiedReferenceExpression(node: UQualifiedReferenceExpression): Boolean {
                        checkQualifiedReference(context, node)
                        return super.visitQualifiedReferenceExpression(node)
                    }

                    override fun visitTypeReferenceExpression(node: UTypeReferenceExpression): Boolean {
                        checkTypeReference(context, node)
                        return super.visitTypeReferenceExpression(node)
                    }

                    override fun visitVariable(node: UVariable): Boolean {
                        node.typeReference?.let { checkTypeReference(context, it) }
                        return super.visitVariable(node)
                    }

                    override fun visitMethod(node: UMethod): Boolean {
                        node.returnTypeReference?.let { checkTypeReference(context, it) }
                        return super.visitMethod(node)
                    }
                })
            }
        }

    private fun checkQualifiedReference(context: JavaContext, node: UQualifiedReferenceExpression) {
        // 1. Skip imports
        if (node.getParentOfType<UImportStatement>() != null) return

        // 2. Check if it resolves to a class (or constructor)
        val resolved = node.resolve()
        val resolvedClass = when (resolved) {
            is PsiClass -> resolved
            is PsiMethod -> if (resolved.isConstructor) resolved.containingClass else null
            else -> null
        } ?: return

        // 3. Check if receiver is a class (if so, it's class qualification, e.g. Outer.Inner)
        val receiverResolved = node.receiver.tryResolve()
        if (receiverResolved is PsiClass) return

        // 4. We have a package-qualified class reference. Check for collisions.
        val shortName = resolvedClass.name ?: return
        val qualifiedName = resolvedClass.qualifiedName ?: return
        val packageName = qualifiedName.substringBeforeLast('.', "")

        val uFile = node.getParentOfType<UFile>() ?: return
        val collision = hasCollision(context, uFile, shortName, packageName)
        if (collision) return

        // 5. Report violation
        context.report(
            ISSUE,
            node,
            context.getLocation(node),
            "Use import statement for '$qualifiedName' instead of fully qualified name"
        )
    }

    private fun checkTypeReference(context: JavaContext, node: UTypeReferenceExpression) {
        // Skip synthesized type references (e.g. inferred types in Kotlin)
        if (node.sourcePsi == null) return

        // 1. Skip imports
        if (node.getParentOfType<UImportStatement>() != null) return

        // 2. Resolve to class
        val resolvedClass = (node.type as? PsiClassType)?.resolve() ?: return

        // 3. Get FQN and short name
        val shortName = resolvedClass.name ?: return
        val qualifiedName = resolvedClass.qualifiedName ?: return

        // 4. Calculate prefix to check if it is qualified in source
        if (qualifiedName.length <= shortName.length) return
        val prefix = qualifiedName.substring(0, qualifiedName.length - shortName.length)
        if (prefix.isEmpty()) return

        val sourceString = node.asSourceString()
        val strippedSource = sourceString.filter { !it.isWhitespace() }
        if (!strippedSource.startsWith(prefix)) return

        // 5. Check for collisions
        val packageName = prefix.removeSuffix(".")
        val uFile = node.getParentOfType<UFile>() ?: return
        val collision = hasCollision(context, uFile, shortName, packageName)
        if (collision) return

        // 6. Report violation
        context.report(
            ISSUE,
            node,
            context.getLocation(node),
            "Use import statement for '$qualifiedName' instead of fully qualified name"
        )
    }

    private fun hasCollision(
        context: JavaContext,
        file: UFile,
        shortName: String,
        targetPackage: String
    ): Boolean {
        val targetFqn = "$targetPackage.$shortName"

        // 1. Check explicit imports of same name from different package
        val imports = file.imports
        for (import in imports) {
            val importRef = import.importReference?.asSourceString() ?: continue
            if (importRef.endsWith(".$shortName") && importRef != targetFqn) {
                return true
            }
        }

        // 2. Check local class definitions of same name
        var hasLocalClass = false
        file.accept(
            object : AbstractUastVisitor() {
                override fun visitClass(node: org.jetbrains.uast.UClass): Boolean {
                    if (node.name == shortName) {
                        hasLocalClass = true
                    }
                    return super.visitClass(node)
                }
            }
        )
        if (hasLocalClass) {
            return true
        }

        // 3. Check for any unqualified usage of `shortName` that resolves to a different class
        var hasCollidingUsage = false
        file.accept(
            object : AbstractUastVisitor() {
                override fun visitSimpleNameReferenceExpression(
                    node: USimpleNameReferenceExpression
                ): Boolean {
                    if (node.identifier == shortName) {
                        val parent = node.uastParent
                        val grandparent = parent?.uastParent
                        val isQualified = (parent is UQualifiedReferenceExpression && parent.selector == node) ||
                                (parent is org.jetbrains.uast.UCallExpression &&
                                 grandparent is UQualifiedReferenceExpression &&
                                 grandparent.selector == parent)
                        if (!isQualified) {
                            val resolved = node.resolve()
                            val resolvedClass = when (resolved) {
                                is PsiClass -> resolved
                                is PsiMethod -> if (resolved.isConstructor) resolved.containingClass else null
                                else -> null
                            }
                            if (resolvedClass != null && resolvedClass.qualifiedName != targetFqn) {
                                hasCollidingUsage = true
                            }
                        }
                    }
                    return super.visitSimpleNameReferenceExpression(node)
                }
            }
        )
        if (hasCollidingUsage) {
            return true
        }

        return false
    }

    companion object {
        @JvmField
        val ISSUE =
            Issue.create(
                id = "InlineFullyQualifiedImport",
                briefDescription = "Prefer imports over inline fully qualified names",
                explanation =
                    """
                Fully qualified names should be avoided in favor of importing the class at the top of the file.
                This keeps the code readable. Qualification should only be used to resolve name collisions.
            """
                        .trimIndent(),
                category = Category.CORRECTNESS,
                priority = 5,
                severity = Severity.ERROR,
                implementation =
                    Implementation(
                        InlineFullyQualifiedImportDetector::class.java,
                        Scope.JAVA_FILE_SCOPE
                    )
            )
    }
}
