// AGP < 9 宿主（源码嵌入）专用构建变体——宿主 settings.gradle 经
// `project(':modules:eink-designsystem').buildFileName = 'build-agp8.gradle.kts'`
// 选用本文件（两个模块须同时选用，见运行时模块 contract/EINK-PORTING.md
// §2 步骤 3b）。
//
// 与 build.gradle.kts（AGP 9 默认形态）逐段同步，差异仅两处：
//  1. plugins 增加 kotlin-android（AGP 9 内置 Kotlin 才可省略）；
//  2. kotlin { jvmToolchain } 从 android {} 内移到顶层（嵌套形态是
//     AGP 9 内置 Kotlin 专属 DSL）。
// 其余任何段（依赖、发布）修改时两个文件一起改。

plugins {
    alias(libs.plugins.android.library)
    alias(libs.plugins.kotlin.android)
    alias(libs.plugins.compose.compiler)
    `maven-publish`
}

android {
    namespace = "io.legado.app.eink.designsystem"
    compileSdk = 35

    defaultConfig {
        minSdk = 21
    }

    buildFeatures {
        compose = true
    }

    compileOptions {
        sourceCompatibility = JavaVersion.VERSION_17
        targetCompatibility = JavaVersion.VERSION_17
    }

    buildTypes {
        release {
            isMinifyEnabled = false
        }
    }

    publishing {
        singleVariant("release") { withSourcesJar() }
    }
}

kotlin {
    jvmToolchain {
        languageVersion.set(JavaLanguageVersion.of(21))
    }
}

dependencies {
    implementation(platform(einkLibs.compose.bom))
    implementation(einkLibs.compose.ui)
    implementation(einkLibs.compose.ui.graphics)
    implementation(einkLibs.compose.foundation)
    implementation(einkLibs.compose.runtime)
    implementation(einkLibs.activity.compose)
    implementation(einkLibs.coroutines.core)
    testImplementation(einkLibs.junit)
    testImplementation(einkLibs.coroutines.test)
}

afterEvaluate {
    publishing {
        publications {
            create<MavenPublication>("release") {
                from(components["release"])
                groupId = "io.legado.app.eink"
                artifactId = "eink-designsystem"
                // 版本沿革的注释见 build.gradle.kts（单一权威）
                version = "0.8.5"
            }
        }
    }
}
