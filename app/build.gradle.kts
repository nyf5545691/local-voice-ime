plugins {
    id("org.fcitx.fcitx5.android.app-convention")
    id("org.fcitx.fcitx5.android.native-app-convention")
    id("org.fcitx.fcitx5.android.build-metadata")
    id("org.fcitx.fcitx5.android.data-descriptor")
    id("org.fcitx.fcitx5.android.fcitx-component")
    alias(libs.plugins.kotlin.parcelize)
    alias(libs.plugins.kotlin.serialization)
    alias(libs.plugins.ksp)
}

// populated by scripts/fetch-voice-assets.sh
val voiceDir: File = rootProject.file("voice")
val voiceRuntime: File = voiceDir.resolve("libs/sherpa-onnx.aar")

android {
    namespace = "org.fcitx.fcitx5.android"

    defaultConfig {
        // the Kotlin namespace is kept as upstream's to keep the diff small; only the id differs
        applicationId = "io.github.lewin671.localvoiceime"
        testInstrumentationRunner = "androidx.test.runner.AndroidJUnitRunner"

        @Suppress("UnstableApiUsage")
        externalNativeBuild {
            cmake {
                targets(
                    // jni
                    "native-lib",
                    // copy fcitx5 built-in addon libraries
                    "copy-fcitx5-modules",
                    // android specific modules
                    "androidfrontend",
                    "androidkeyboard",
                    "androidnotification"
                )
            }
        }
    }

    buildFeatures {
        viewBinding = true
        resValues = true
    }

    buildTypes {
        release {
            resValue("mipmap", "app_icon", "@mipmap/ic_launcher")
            resValue("mipmap", "app_icon_round", "@mipmap/ic_launcher_round")
            resValue("string", "app_name", "@string/app_name_release")
            proguardFile("proguard-rules.pro")
        }
        debug {
            resValue("mipmap", "app_icon", "@mipmap/ic_launcher_debug")
            resValue("mipmap", "app_icon_round", "@mipmap/ic_launcher_round_debug")
            resValue("string", "app_name", "@string/app_name_debug")
        }
    }

    androidResources {
        @Suppress("UnstableApiUsage")
        generateLocaleConfig = true
        // the voice activity detection model is read straight from the APK
        noCompress += "onnx"
    }

    packaging {
        jniLibs {
            // both sherpa-onnx.aar and onnxruntime-android ship libonnxruntime.so;
            // pickFirsts keeps one copy (as in v20261213-2, device-verified)
            pickFirsts += "**/libonnxruntime.so"
        }
    }

    // The voice assets live outside of src/main/assets, because everything in there is listed
    // in descriptor.json and copied to the app's data directory on first run; the speech
    // runtime and the bundled model are read straight from the APK instead.
    sourceSets {
        getByName("main") {
            assets.srcDir(voiceDir.resolve("assets"))
            // THIRD-PARTY-NOTICES.md, shown in the open-source licenses screen; a plain File
            // because AGP rejects Providers here, and copyThirdPartyNotices below runs in
            // preBuild, before the resources are merged
            res.srcDir(layout.buildDirectory.dir("generated/third-party-notices/res").get().asFile)
        }
    }
}

// keep the bundled copy of the notices in sync with the repository root document
val copyThirdPartyNotices = tasks.register<Copy>("copyThirdPartyNotices") {
    from(rootProject.file("THIRD-PARTY-NOTICES.md"))
    into(layout.buildDirectory.dir("generated/third-party-notices/res/raw"))
    rename { "third_party_notices.md" }
}

tasks.named("preBuild") {
    dependsOn(copyThirdPartyNotices)
    doFirst {
        check(
            voiceRuntime.exists() &&
                voiceDir.resolve("assets/voice/silero_vad.onnx").exists() &&
                voiceDir.resolve("assets/voice/dpdfnet2.onnx").exists() &&
                voiceDir.resolve("assets/voice/sense-voice/model.int8.onnx").exists() &&
                voiceDir.resolve("assets/voice/sense-voice/tokens.txt").exists()
        ) {
            "The speech runtime or the bundled recognition model is missing. Run ./scripts/fetch-voice-assets.sh first."
        }
    }
}

fcitxComponent {
    includeLibs = listOf(
        "fcitx5",
        "fcitx5-lua",
        "libime",
        "fcitx5-chinese-addons",
        "rime"
    )
    includePrebuiltAssets = listOf(
        "rime"
    )
    // exclude (delete immediately after install) tables that nobody would use
    excludeFiles = listOf("cangjie", "erbi", "qxm", "wanfeng").map {
        "usr/share/fcitx5/inputmethod/$it.conf"
    }
    installPrebuiltAssets = true
}

// NOTE: rime-frost ships its own opencc config set (emoji, chinese_english, ...), installed as
// real files under usr/share/rime-data/opencc by lib/rime's prebuilt-assets component. Unlike the
// old plugin APK, no opencc symlink into usr/share/opencc — that dir lacks 白霜's emoji dicts.

ksp {
    arg("room.schemaLocation", "$projectDir/schemas")
}

dependencies {
    ksp(project(":codegen"))
    implementation(project(":lib:fcitx5"))
    implementation(project(":lib:fcitx5-lua"))
    implementation(project(":lib:libime"))
    implementation(project(":lib:fcitx5-chinese-addons"))
    implementation(project(":lib:rime"))
    implementation(project(":lib:common"))
    // on-device speech recognition (sherpa-onnx + onnxruntime)
    implementation(files(voiceRuntime))
    // on-device AI text correction (MacBERT4CSC int8 ONNX). The sherpa-onnx aar's own
    // libonnxruntime.so is stripped by fetch-voice-assets.sh, whose VERS_1.28.2->1.28.0
    // rewrite lets sherpa's JNI load against this artifact's native library; shipping
    // 1.28.0 also keeps the Java bindings exactly on the native version. Sherpa's copy
    // must not come back: the Android linker then resolves libonnxruntime4j_jni.so's
    // OrtGetApiBase against sherpa's versioned export and MacBERT dies with
    // UnsatisfiedLinkError on every utterance (v20261218 logcat).
    implementation("com.microsoft.onnxruntime:onnxruntime-android:1.28.0")
    implementation(libs.kotlinx.coroutines)
    implementation(libs.kotlinx.serialization.json)
    implementation(libs.androidx.activity)
    implementation(libs.androidx.appcompat)
    implementation(libs.androidx.autofill)
    implementation(libs.androidx.constraintlayout)
    implementation(libs.androidx.coordinatorlayout)
    implementation(libs.androidx.core.ktx)
    implementation(libs.androidx.lifecycle.viewmodel)
    implementation(libs.androidx.lifecycle.livedata)
    implementation(libs.androidx.lifecycle.runtime)
    implementation(libs.androidx.lifecycle.common)
    implementation(libs.androidx.lifecycle.service)
    implementation(libs.androidx.navigation.fragment)
    implementation(libs.androidx.navigation.ui)
    implementation(libs.androidx.paging)
    implementation(libs.androidx.preference)
    implementation(libs.androidx.recyclerview)
    ksp(libs.androidx.room.compiler)
    implementation(libs.androidx.room.runtime)
    implementation(libs.androidx.room.ktx)
    implementation(libs.androidx.room.paging)
    implementation(libs.androidx.startup)
    implementation(libs.androidx.viewpager2)
    implementation(libs.material)
    implementation(libs.arrow.core)
    implementation(libs.arrow.functions)
    implementation(libs.imagecropper)
    implementation(libs.flexbox)
    implementation(libs.dependency)
    implementation(libs.timber)
    implementation(libs.splitties.bitflags)
    implementation(libs.splitties.dimensions)
    implementation(libs.splitties.resources)
    implementation(libs.splitties.views.dsl)
    implementation(libs.splitties.views.dsl.appcompat)
    implementation(libs.splitties.views.dsl.constraintlayout)
    implementation(libs.splitties.views.dsl.coordinatorlayout)
    implementation(libs.splitties.views.dsl.recyclerview)
    implementation(libs.splitties.views.recyclerview)
    implementation(libs.aboutlibraries.core)
    testImplementation(libs.junit)
    androidTestImplementation(libs.androidx.test.runner)
    androidTestImplementation(libs.androidx.test.rules)
    androidTestImplementation(libs.androidx.lifecycle.testing)
    androidTestImplementation(libs.junit)
}

configurations {
    all {
        // remove Baseline Profile Installer or whatever it is...
        exclude(group = "androidx.profileinstaller", module = "profileinstaller")
        // remove unwanted splitties libraries...
        exclude(group = "com.louiscad.splitties", module = "splitties-appctx")
        exclude(group = "com.louiscad.splitties", module = "splitties-systemservices")
    }
}
