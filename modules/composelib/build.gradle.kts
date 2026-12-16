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

plugins {
    id(libs.plugins.android.library.get().pluginId)
    id(libs.plugins.kotlin.android.get().pluginId)
    id(libs.plugins.compose.compiler.get().pluginId)
}

val androidTop = extra["ANDROID_TOP"].toString()
val composeLibDir = "$androidTop/packages/apps/Launcher3/modules/composelib"

android.buildFeatures.compose = true

android {
    namespace = "com.android.launcher3.composelib"
    sourceSets {
        named("main") {
            java.setSrcDirs(listOf("$composeLibDir/src"))
            res.setSrcDirs(listOf("$composeLibDir/res"))
            manifest.srcFile("$composeLibDir/AndroidManifest.xml")
            res.setSrcDirs(listOf("$composeLibDir/res"))
        }
    }
}

dependencies {
    // Compose UI dependencies
    implementation(libs.compose.ui)
    implementation(libs.compose.runtime)
    implementation(libs.compose.foundation)
    implementation(libs.compose.animation.core)
}
