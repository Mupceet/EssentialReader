// :modules:eink-designsystem —— E-Ink 设计系统（DS）独立库模块。
//
// 只依赖 Compose（Foundation/UI/Runtime）、activity-compose 与协程；不依赖
// :modules:eink（运行时）、Coil 或任何平台服务。依赖方向由 Gradle 编译边界
// 强制：本模块不声明对运行时模块的依赖，反向引用直接编译失败。
//
// SDK / 字节码 / 发布档位与 ../eink/build.gradle.kts 保持一致（可被低
// minSdk 宿主直接依赖、AAR 元数据地板）；依赖版本的语义与升档协议的权威
// 注释在 ../eink/gradle/libs.versions.toml 头部——升级前先读它。
plugins {
    alias(libs.plugins.android.library)
    alias(libs.plugins.compose.compiler)
    `maven-publish`
}

android {
    namespace = "io.legado.app.eink.designsystem"
    compileSdk = 35

    defaultConfig {
        // minSdk 21：与运行时模块同档，可被低 minSdk 宿主直接依赖
        minSdk = 21
    }

    kotlin {
        jvmToolchain {
            languageVersion.set(JavaLanguageVersion.of(21))
        }
    }

    buildFeatures {
        compose = true
    }

    compileOptions {
        // 与运行时模块同理取兼容下限：JDK 21 工具链产出 Java 17 字节码
        sourceCompatibility = JavaVersion.VERSION_17
        targetCompatibility = JavaVersion.VERSION_17
    }

    buildTypes {
        release {
            isMinifyEnabled = false
        }
    }

    publishing {
        // 与运行时模块同款：发布 release 单变体，供源码嵌入与二进制两种消费形态
        singleVariant("release") { withSourcesJar() }
    }
}

dependencies {
    // Compose — Foundation/UI/Runtime only, no Material3 (per E-Ink spec §3, §4)
    implementation(platform(einkLibs.compose.bom))
    implementation(einkLibs.compose.ui)
    implementation(einkLibs.compose.ui.graphics)
    implementation(einkLibs.compose.foundation)
    implementation(einkLibs.compose.runtime)
    // EInkDialog 的系统返回接管（BackHandler）
    implementation(einkLibs.activity.compose)
    // 分页状态的 suspend / Flow（EInkPagerState 等）
    implementation(einkLibs.coroutines.core)

    // Unit tests（纯 JVM：分页状态、滑条、排版阶梯、模态在场计数）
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
                // 版本与 :modules:eink 同步抬版——运行时构件的 POM 以此版本引用
                // 本构件。发版沿革与历史坐标的注释见 ../eink/build.gradle.kts
                //（单一权威）
                version = "0.8.5"
            }
        }
    }
}
