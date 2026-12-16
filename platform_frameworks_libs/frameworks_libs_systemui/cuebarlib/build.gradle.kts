plugins {
    id(libs.plugins.android.library.get().pluginId)
    id(libs.plugins.kotlin.android.get().pluginId)
    id(libs.plugins.compose.compiler.get().pluginId)
    id("kotlin-parcelize")
}

android {
    namespace = "com.android.cuebarlib"

    sourceSets {
        named("main") {
            java.setSrcDirs(listOf("src"))
            manifest.srcFile("AndroidManifest.xml")
            res.setSrcDirs(listOf("res"))
        }
    }

    buildFeatures { compose = true }
}

dependencies {
    implementation(libs.compose.ui)
    implementation(libs.compose.foundation)
    implementation(libs.compose.material3)
    implementation(project(":ComposeCoreLib"))
    implementation(project(":frameworks:libs:systemui:ace:common"))
    implementation(project(":frameworks:libs:systemui:ace:client"))
    implementation(project(":IconLoader"))
    api(project(":frameworks:base:packages:SystemUI:SystemUIPlugins"))
}