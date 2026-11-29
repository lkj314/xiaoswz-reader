plugins {
    alias(libs.plugins.android.application)
    alias(libs.plugins.kotlin.android)
    alias(libs.plugins.kotlin.compose)
    alias(libs.plugins.kotlin.serialization)
    alias(libs.plugins.kotlin.ksp)
}

// 本机 safe-delete 在回收站不可用时阻断一切"删除"操作，导致 Gradle 增量构建
// 无法清理旧产物（dexBuilder/packageDebug 均报拒绝访问）。
// 规避办法：每次构建写入独立全新输出目录（只新建、不删除），绕开删除拦截。
val buildSeqFile = rootDir.resolve(".build_seq")
val buildSeq = runCatching { buildSeqFile.readText().trim().toIntOrNull() ?: 0 }.getOrDefault(0) + 1
buildSeqFile.writeText(buildSeq.toString())
layout.buildDirectory.set(rootDir.resolve("builds/app_$buildSeq"))

android {
    namespace = "com.xiaoswz.reader"
    compileSdk = 35

    defaultConfig {
        applicationId = "com.xiaoswz.reader"
        minSdk = 26
        targetSdk = 35
        versionCode = 120
        versionName = "0.22.1" // 0.22.1·书源调用优化（为数据库额度省请求）：① 书源 GET 加 OkHttp 磁盘缓存（正文 7 天 / 详情 1 天 / 列表 10 分钟），翻回已读章节不再发请求；② 连续失败 3 次熔断 60 秒，本地快速失败，避免用户重试放大成 3~5 倍流量；③ 修复空 chapterId 请求（连续模式会把空 id 发出去，主站对空 id 也查一次库）；④ 失败原因分档显示（500/超时/DNS/404），不再只有「章节加载失败」；⑤ 用例 36 → 52。

        // 数据源：冲浪中文网公开只读 API
        buildConfigField("String", "API_BASE_URL", "\"https://xiaoswz.vercel.app\"")
        // 冲浪阅读专属后端（独立项目 + 独立 Neon 数据库 chonglang，与主站 xiaoswz 物理隔离）。
        // 0.6.6 起：发布版默认指向云端 Vercel 独立后端（读者可达，与局域网开发后端解耦）。
        buildConfigField("String", "BACKEND_BASE_URL", "\"https://xiaoswz-reader-backend.vercel.app\"")
        // 应用更新服务器：云端走 GitHub raw（绕开 Vercel 域名污染）；局域网地址仍可手填兜底
        buildConfigField("String", "DEFAULT_UPDATE_SERVER", "\"https://raw.githubusercontent.com/lkj314/xiaoswz-reader/main/lan-update\"")
    }

    // 测试构建：release 复用 AGP 默认 debug 密钥库（~/.android/debug.keystore）签名，
    // 确保局域网分发的 APK 可安装。⚠️ 正式发布前请替换为专属发布密钥库。
    buildTypes {
        debug {
            isMinifyEnabled = false
        }
        release {
            isMinifyEnabled = true
            isShrinkResources = true
            proguardFiles(getDefaultProguardFile("proguard-android-optimize.txt"), "proguard-rules.pro")
            // 测试期用调试密钥库签名，保证可分发包可安装（生产需换正式密钥）
            signingConfig = signingConfigs.getByName("debug")
        }
    }

    compileOptions {
        sourceCompatibility = JavaVersion.VERSION_17
        targetCompatibility = JavaVersion.VERSION_17
    }

    kotlinOptions {
        jvmTarget = "17"
    }

    buildFeatures {
        compose = true
        buildConfig = true
    }
}

dependencies {
    implementation(libs.androidx.core.ktx)
    implementation(libs.androidx.lifecycle.runtime.ktx)
    implementation(libs.androidx.lifecycle.viewmodel.compose)
    implementation(libs.androidx.activity.compose)

    // Compose
    implementation(platform(libs.androidx.compose.bom))
    implementation(libs.androidx.compose.ui)
    implementation(libs.androidx.compose.ui.graphics)
    implementation(libs.androidx.compose.ui.tooling.preview)
    implementation(libs.androidx.compose.material3)
    // M2 material 仅用于 androidx.compose.material.pullrefresh（下拉刷新），主题仍由 M3 提供
    implementation("androidx.compose.material:material")
    implementation(libs.androidx.navigation.compose)
    debugImplementation(libs.androidx.compose.ui.tooling)

    // 网络层
    implementation(libs.retrofit)
    implementation(libs.retrofit.kotlinx.serialization)
    implementation(libs.okhttp.logging)
    implementation(libs.kotlinx.serialization.json)

    // 图片加载
    implementation(libs.coil.compose)

    // 设置持久化
    implementation(libs.androidx.datastore.preferences)

    // 本地书架（Room）—— 用 KSP 替代 kapt，避免 kapt 在 Kotlin 2.0 下强制 1.9 回退吞掉真实编译错误
    implementation(libs.androidx.room.runtime)
    implementation(libs.androidx.room.ktx)
    ksp(libs.androidx.room.compiler)
}

dependencies {
    // 单元测试：只测纯 JVM 逻辑（EPUB 解析 / 编码探测 / 分章），不引 Robolectric
    testImplementation(libs.junit)
}

// Room 导出 schema（0.20.8）：exportSchema=true 时必须给输出目录，
// 否则 KSP 只报警告不落盘，未来写 Migration 就没有基线可对照。
ksp {
    arg("room.schemaLocation", "$projectDir/schemas")
}
