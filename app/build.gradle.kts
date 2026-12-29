plugins {
    alias(libs.plugins.android.application)
    alias(libs.plugins.kotlin.compose)
    alias(libs.plugins.kotlin.serialization)
    alias(libs.plugins.ksp)
    id("org.jetbrains.kotlinx.kover") version "0.9.11" apply false
}

// Opt-in. Timing tests and ordinary builds must not pay instrumentation overhead.
if (providers.gradleProperty("coverageReport").isPresent) {
    apply(plugin = "org.jetbrains.kotlinx.kover")
    // Instrument the two application namespaces, not the framework loaded by Robolectric.
    extensions.configure<kotlinx.kover.gradle.plugin.dsl.KoverProjectExtension> {
        currentProject.instrumentation.includedClasses.addAll("io.github.mangi.*", "com.eta.*")
    }
}

ksp {
    arg("room.schemaLocation", layout.projectDirectory.dir("schemas").asFile.absolutePath)
}

val releaseStoreFile = System.getenv("ETA_RELEASE_STORE_FILE")
val releaseStorePassword = System.getenv("ETA_RELEASE_STORE_PASSWORD")
val releaseKeyAlias = System.getenv("ETA_RELEASE_KEY_ALIAS")
val releaseKeyPassword = System.getenv("ETA_RELEASE_KEY_PASSWORD")
val hasReleaseSigning = listOf(
    releaseStoreFile,
    releaseStorePassword,
    releaseKeyAlias,
    releaseKeyPassword
).all { !it.isNullOrBlank() }

java {
    toolchain {
        languageVersion = JavaLanguageVersion.of(25)
    }
}

// CI 对非发版构建传入提交号，按 SemVer 构建元数据追加为 +<sha>，不影响版本先后；本地与发版构建不传
val buildMetadata = providers.gradleProperty("eta.buildMetadata").orNull?.takeIf { it.isNotBlank() }
require(buildMetadata == null || buildMetadata.matches(Regex("[0-9A-Za-z.-]+"))) {
    "eta.buildMetadata 只能包含字母、数字、点和连字符"
}
val buildMetadataSuffix = buildMetadata?.let { "+$it" }.orEmpty()

// Robolectric 跨 SDK 初始化时会再次把同一个字体 jar 挂为 zipfs。
// 给测试进程提供原包中的同一份资源目录，避免重复挂载；不改 APK 的资源或依赖。
val robolectricTestData = tasks.register<Sync>("unpackRobolectricTestData") {
    val nativeData = configurations.named("debugUnitTestRuntimeClasspath").map { runtime ->
        runtime.incoming.artifactView {
            componentFilter { id ->
                id is org.gradle.api.artifacts.component.ModuleComponentIdentifier &&
                    id.group == "org.robolectric" && id.module == "nativeruntime-dist-compat"
            }
        }.files.singleFile
    }
    from(nativeData.map { zipTree(it) }) { include("fonts/**", "hyphen-data/**") }
    into(layout.buildDirectory.dir("robolectricTestData"))
}

// Unit test classpath only. Do not add these test inputs to Android source sets or to APKs.
tasks.withType<Test>().configureEach {
    if (name == "testDebugUnitTest") {
        val data = files(robolectricTestData)
        dependsOn(robolectricTestData)
        doFirst {
            val test = this as Test
            test.classpath = data + test.classpath
        }
    }
}

android {
    namespace = "io.github.mangi.eta"
    // Miuix 0.9.5（15 号方案）要求 compileSdk 37.2；targetSdk 仍是 37（与上游 4.0 一致）。
    compileSdk {
        version = release(37) {
            minorApiLevel = 2
        }
    }
    ndkVersion = libs.versions.ndk.get()

    // 旧系统通过进程内资源切换语言，离线时也需要全部三种翻译。
    bundle.language.enableSplit = false

    defaultConfig {
        // etax: 独立包名，可与官方 Eta 共存；显示名统一为「PANG」（2026-12-17 起，原名胖小胖）
        applicationId = "io.github.mangi.etax"
        manifestPlaceholders["etaxLabel"] = "PANG"
        minSdk = 30
        targetSdk = 37
        // versionCode 规则：yyyyMMdd + 两位当日序号（01 起），发版时随 versionName 一起手动递增。
        versionCode = 2026122904
        versionName = "3.3.5"

        ndk {
            // 同时过滤本地与依赖 AAR 的原生库，确保 APK 仅包含 ARM64。
            abiFilters += "arm64-v8a"
        }
    }

    signingConfigs {
        if (hasReleaseSigning) {
            create("release") {
                storeFile = file(requireNotNull(releaseStoreFile))
                storePassword = releaseStorePassword
                keyAlias = releaseKeyAlias
                keyPassword = releaseKeyPassword
            }
        }
    }

    buildTypes {
        debug {
            // 版本名带构建类型标记，设置页与 APK 文件名据此区分 Debug 包
            versionNameSuffix = "-debug" + buildMetadataSuffix
            isMinifyEnabled = false
            isPseudoLocalesEnabled = true
        }
        release {
            versionNameSuffix = buildMetadataSuffix
            signingConfig = signingConfigs.findByName("release")
            isMinifyEnabled = true
            isShrinkResources = true
            proguardFiles(
                getDefaultProguardFile("proguard-android-optimize.txt"),
                "proguard-rules.pro"
            )
        }
    }

    if (providers.gradleProperty("eta.benchmark").orNull == "true") {
        buildTypes.create("benchmark") {
            initWith(buildTypes.getByName("release"))
            applicationIdSuffix = ".benchmark"
            signingConfig = signingConfigs.getByName("debug")
            matchingFallbacks += "release"
            proguardFiles("src/benchmark/benchmark-rules.pro")
        }
    }

    compileOptions {
        isCoreLibraryDesugaringEnabled = true
        sourceCompatibility = JavaVersion.VERSION_25
        targetCompatibility = JavaVersion.VERSION_25
    }

    buildFeatures {
        buildConfig = true
        compose = true
    }

    androidResources {
        localeFilters += listOf("en", "b+zh+Hans", "b+zh+Hant")
    }

    packaging {
        dex {
            useLegacyPackaging = true
        }
        jniLibs {
            useLegacyPackaging = true
            keepDebugSymbols += setOf("**/libproot_exec.so", "**/libproot_loader.so", "**/libeta_pty.so")
        }
        resources {
            // 合并 Xposed 模块声明，避免 release 裁剪后模块入口失效
            merges += "META-INF/xposed/*"
            // 仅排除会引发打包冲突的签名/版本元数据，避免误伤 Compose 资源
            excludes += "META-INF/*.kotlin_module"
            excludes += "META-INF/INDEX.LIST"
            excludes += "META-INF/io.netty.versions.properties"
            // 运行期不读取的库内资源：commons-codec 的人名语音规则、仅完整 kotlin-reflect 使用的内建元数据、协程调试探针
            excludes += "org/apache/commons/codec/language/**"
            excludes += "kotlin/**.kotlin_builtins"
            excludes += "DebugProbesKt.bin"
        }
    }

    lint {
        error += "NewApi"
        abortOnError = true
        checkReleaseBuilds = false
        // versionCode 采用日期编码，已发布值只能递增；上限 2100000000 足够覆盖到 2099 年。
        disable += "HighAppVersionCode"
    }

    sourceSets.getByName("main").java.srcDir(rootProject.file("etax/shared/src"))
    // Compile the separately packaged engine into JVM tests only, so its session protocol is exercised.
    sourceSets.getByName("test").java.srcDir(rootProject.file("etax/engine/src"))
    // Compile-only stand-ins for hidden framework classes the engine extends (not shipped in vdrive.dex).
    sourceSets.getByName("test").java.srcDir(rootProject.file("etax/engine/stubs"))

    testOptions {
        unitTests.isIncludeAndroidResources = true
        // Robolectric 在高版本 JDK 下需要访问内部 API，参数只作用于测试 JVM。
        unitTests.all {
            // Robolectric plus large backup fixtures exceed Gradle's default 512 MB test heap.
            // This limit applies only to host tests, never to the Android app process.
            it.maxHeapSize = "2g"
            it.maxParallelForks = 1
            // 页面巡检（PageCrawlTest，57 个页面逐个点一遍，十几分钟）在 CI 单独的 job 里跑，
            // 全量测试默认不带它；本机要跑就加 -PpageCrawl。
            if (!providers.gradleProperty("pageCrawl").isPresent) it.filter.excludeTestsMatching("*.PageCrawlTest")
            // 苹果规范巡检（只看不点：深色、另外三套主题各走一遍 57 个页面，外加一遍深色边点边量），本机加 -PhigSweep 才跑。
            if (!providers.gradleProperty("higSweep").isPresent) it.filter.excludeTestsMatching("*.HigSweepTest")
            // 测试进程固定用 UTF-8 语言环境：系统是 POSIX/C 时 JVM 的文件名编码（sun.jnu.encoding）是 ASCII，
            // 中文文件名和子进程输出会变成 ??（本机的 AgentFileOperationsTest、BackgroundTerminalJobsTest）。
            it.environment("LANG", "C.UTF-8")
            it.environment("LC_ALL", "C.UTF-8")
            it.jvmArgs(
                "--add-opens=java.base/java.lang=ALL-UNNAMED",
                "--add-opens=java.base/java.util=ALL-UNNAMED",
                "--add-opens=java.base/java.io=ALL-UNNAMED",
                // Robolectric SDK 34 的 PathIterator 在逐页点击转场时会读取 DirectByteBuffer.address。
                "--add-opens=java.base/java.nio=ALL-UNNAMED",
                "--add-opens=java.base/java.net=ALL-UNNAMED",
                "--add-opens=java.base/java.security=ALL-UNNAMED",
                "--add-opens=java.base/java.text=ALL-UNNAMED",
                "--add-opens=java.base/jdk.internal.access=ALL-UNNAMED",
                "--add-opens=java.desktop/java.awt.font=ALL-UNNAMED",
                "--add-opens=jdk.compiler/com.sun.tools.javac.api=ALL-UNNAMED",
                "--enable-native-access=ALL-UNNAMED",
            )
        }
    }
}

androidComponents {
    val apkVersionName = requireNotNull(android.defaultConfig.versionName)
    onVariants { variant ->
        // Keep manifest metadata; downloads use the base product version and increasing code.
        variant.outputs.forEach { output ->
            output.outputFileName.set(output.versionCode.map { "PANG-$apkVersionName-$it.apk" })
        }
    }
}

dependencies {
    implementation("androidx.window:window:1.5.0")
    coreLibraryDesugaring(libs.desugar.jdk.libs.nio)
    implementation(libs.glance.appwidget)
    implementation(libs.tink.android)
    implementation(libs.zxing.core)
    implementation(libs.jsoup)
    // 31.1 Shizuku 降级通道：没有 Root 时用 ADB shell 身份补齐权限（不能跑后台引擎）。
    implementation(libs.shizuku.api)
    implementation(libs.shizuku.provider)
    implementation(libs.commons.compress)
    implementation(libs.xz)
    compileOnly(libs.libxposed.api)
    // UI 侧 RemotePreferences 写入桥：通过 XposedService 将配置提交到 LSPosed 数据库；
    // Hook 侧用 XposedInterface.getRemotePreferences 读取当前进程持有的配置缓存。
    implementation(libs.libxposed.service)
    implementation(libs.dexkit)
    implementation(platform(libs.compose.bom.alpha))
    implementation(libs.androidx.core.ktx)
    implementation(libs.miuix.ui)
    implementation(libs.miuix.blur)
    implementation(libs.miuix.glass)
    implementation(libs.miuix.material)
    implementation(libs.miuix.nav)
    implementation(libs.miuix.preference)
    implementation(libs.androidx.navigationevent)
    implementation(libs.androidx.webkit)
    implementation(libs.androidx.lifecycle.runtime.compose)
    implementation(libs.androidx.lifecycle.viewmodel.compose)
    implementation(libs.activity.compose)
    // 只使用 GFM 解析器；聊天渲染层由 ui/markdown 自建，按块冻结并接入逐字显现。
    implementation(libs.intellij.markdown)
    implementation(libs.ratex.android)
    implementation(libs.hidden.api.bypass)

    // DataStore：Provider / Model 结构化 JSON 与当前选中 ID 等键值
    implementation(libs.datastore.preferences)

    implementation(libs.work.runtime)
    // Match the Startup runtime already resolved in the APK, including the manifest merger.
    implementation(libs.startup.runtime)
    implementation(libs.room.runtime)
    implementation(libs.room.ktx)
    ksp(libs.room.compiler)

    // OkHttp：替代 HttpURLConnection，支持 SSE
    implementation(libs.okhttp)
    implementation(libs.nimbus.jose.jwt)
    implementation(libs.okhttp.sse)

    // Kotlinx Serialization：Provider 设置与运行时配置 JSON
    implementation(libs.kotlinx.serialization.json)

    // Coroutines：显式引入，避免依赖传递版本不确定
    implementation(libs.kotlinx.coroutines.android)

    testImplementation(libs.junit)
    testImplementation(libs.json)
    testImplementation(libs.room.testing)
    testImplementation(libs.robolectric)
}
