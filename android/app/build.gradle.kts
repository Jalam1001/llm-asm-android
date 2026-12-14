import org.gradle.api.tasks.compile.JavaCompile
import org.jetbrains.kotlin.gradle.dsl.JvmTarget
import org.jetbrains.kotlin.gradle.tasks.KotlinCompile
import java.util.Properties

plugins {
    id("com.android.application")
    id("org.jetbrains.kotlin.android")
    id("org.jetbrains.kotlin.plugin.compose")
}

val repoRoot = rootProject.projectDir.parentFile

android {
    namespace = "com.jalam.asmllm"
    compileSdk = 35

    defaultConfig {
        applicationId = "com.jalam.asmllm"
        minSdk = 29
        targetSdk = 35
        versionCode = 2
        versionName = "0.2.0"
        ndk {
            abiFilters += listOf("arm64-v8a")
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
    }

    packaging {
        jniLibs {
            useLegacyPackaging = true
            keepDebugSymbols += setOf("**/libasmllm.so", "**/libasmllm_portable.so")
        }
    }

    val keystorePropsFile = rootProject.file("keystore.properties")
    if (keystorePropsFile.isFile) {
        val props = Properties().apply {
            keystorePropsFile.inputStream().use { load(it) }
        }
        signingConfigs {
            create("release") {
                storeFile = file(props.getProperty("storeFile"))
                storePassword = props.getProperty("storePassword")
                keyAlias = props.getProperty("keyAlias")
                keyPassword = props.getProperty("keyPassword")
            }
        }
    }

    buildTypes {
        release {
            isMinifyEnabled = false
            if (keystorePropsFile.isFile) {
                signingConfig = signingConfigs.getByName("release")
            }
        }
    }

    sourceSets.getByName("main").jniLibs.srcDir(layout.buildDirectory.dir("generated/jniLibs"))
}

val buildEngines = tasks.register<Exec>("buildEngines") {
    group = "build"
    description = "Build asm-llm (fast and A64_PORTABLE=1) with GNU binutils."
    workingDir = repoRoot
    commandLine(
        "bash",
        "-lc",
        "make inference-a64 -j\"\$(nproc)\" && " +
            "make inference-a64 A64_PORTABLE=1 BUILD=build/android-portable -j\"\$(nproc)\"",
    )
}

val copyEngineJniLibs = tasks.register<Copy>("copyEngineJniLibs") {
    dependsOn(buildEngines)
    into(layout.buildDirectory.dir("generated/jniLibs/arm64-v8a"))
    from(repoRoot.resolve("build/a64/asm-llm")) {
        rename { "libasmllm.so" }
    }
    from(repoRoot.resolve("build/android-portable/a64/asm-llm")) {
        rename { "libasmllm_portable.so" }
    }
}

tasks.configureEach {
    if (name == "mergeDebugJniLibFolders" || name == "mergeReleaseJniLibFolders") {
        dependsOn(copyEngineJniLibs)
    }
}

android.applicationVariants.configureEach {
    if (buildType.name == "release") {
        outputs.configureEach {
            (this as com.android.build.gradle.internal.api.BaseVariantOutputImpl)
                .outputFileName = "asm-chat-arm64-v8a-release.apk"
        }
    }
}

tasks.withType<KotlinCompile>().configureEach {
    compilerOptions.jvmTarget.set(JvmTarget.JVM_17)
}

tasks.withType<JavaCompile>().configureEach {
    sourceCompatibility = "17"
    targetCompatibility = "17"
}

dependencies {
    implementation(project(":protocol"))
    implementation("androidx.core:core-ktx:1.15.0")
    implementation("androidx.activity:activity-compose:1.9.3")
    implementation("androidx.lifecycle:lifecycle-runtime-ktx:2.8.7")
    implementation("androidx.lifecycle:lifecycle-runtime-compose:2.8.7")
    implementation("androidx.lifecycle:lifecycle-viewmodel-compose:2.8.7")
    implementation(platform("androidx.compose:compose-bom:2024.12.01"))
    implementation("androidx.compose.ui:ui")
    implementation("androidx.compose.foundation:foundation")
    implementation("androidx.compose.material3:material3")
    implementation("com.squareup.okhttp3:okhttp:4.12.0")
    testImplementation("junit:junit:4.13.2")
}
