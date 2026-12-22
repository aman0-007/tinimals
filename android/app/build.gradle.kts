import org.gradle.kotlin.dsl.support.serviceOf
import org.jetbrains.kotlin.gradle.dsl.JvmTarget
import java.security.MessageDigest

plugins {
    id("com.android.application")
    id("org.jetbrains.kotlin.android")
}

val root: File = rootDir.parentFile
val sdkMin = 31

/** Android's name for each processor type, and Rust's. */
val processors = mapOf(
    "arm64-v8a" to "aarch64-linux-android",
    "armeabi-v7a" to "armv7-linux-androideabi",
)

/** The version is kept in one place, the Rust workspace. */
val petVersion = Regex("""(?m)^version = "(\d+)\.(\d+)\.(\d+)"""").find(File(root, "Cargo.toml").readText())!!

android {
    namespace = "app.deskpet"
    compileSdk = 36
    ndkVersion = "28.2.13676358"

    defaultConfig {
        applicationId = "app.deskpet"
        minSdk = sdkMin
        targetSdk = 36
        val (major, minor, patch) = petVersion.destructured
        ndk.abiFilters += processors.keys
        versionCode = major.toInt() * 10_000 + minor.toInt() * 100 + patch.toInt()
        versionName = "$major.$minor.$patch"
    }

    signingConfigs {
        // Your own key, kept outside the repository. See the README.
        val store = providers.gradleProperty("deskpet.keystore").orNull
        if (store != null) {
            create("release") {
                storeFile = file(store)
                storePassword = providers.gradleProperty("deskpet.password").get()
                keyAlias = "deskpet"
                keyPassword = providers.gradleProperty("deskpet.password").get()
            }
        }
    }

    buildTypes {
        release {
            isMinifyEnabled = true
            isShrinkResources = true
            proguardFiles(getDefaultProguardFile("proguard-android-optimize.txt"), "proguard-rules.pro")
            signingConfig = signingConfigs.findByName("release")
        }
    }

    // Compressed, because the wake-word engine is large.
    packaging.jniLibs.useLegacyPackaging = true
    // Interfaces for other languages, which this app does not use.
    packaging.jniLibs.excludes += listOf("**/libsherpa-onnx-c-api.so", "**/libsherpa-onnx-cxx-api.so")
    testOptions.unitTests.isIncludeAndroidResources = true
    compileOptions {
        sourceCompatibility = JavaVersion.VERSION_17
        targetCompatibility = JavaVersion.VERSION_17
    }

    sourceSets["main"].apply {
        // The characters are shared with the PC version.
        assets.srcDir(File(root, "characters"))
        jniLibs.srcDir(layout.buildDirectory.dir("rust"))
        assets.srcDir(layout.buildDirectory.dir("wake/assets"))
    }
}

kotlin.compilerOptions.jvmTarget = JvmTarget.JVM_17

dependencies {
    implementation(files(layout.buildDirectory.file("wake/sherpa-onnx.aar")).builtBy("fetchWake"))
    compileOnly("androidx.annotation:annotation:1.9.1")
    testImplementation("junit:junit:4.13.2")
    testImplementation("org.robolectric:robolectric:4.16")
    testImplementation("org.json:json:20250517")
}

val buildRust = tasks.register("buildRust") {
    description = "Compiles the shared Rust pet for every processor type."
    group = "build"
    inputs.files(fileTree(File(root, "crates")) { include("core/**", "android/**") })
    inputs.files(File(root, "Cargo.toml"), File(root, "Cargo.lock"))
    val output = layout.buildDirectory.dir("rust")
    outputs.dir(output)
    val tools = androidComponents.sdkComponents.ndkDirectory.map { it.asFile.resolve("toolchains/llvm/prebuilt") }
    val exec = serviceOf<ExecOperations>()
    doLast {
        val bin = tools.get().listFiles()!!.first { it.isDirectory }.resolve("bin")
        for ((abi, target) in processors) {
            val clang = target.replace("armv7-", "armv7a-") + sdkMin + "-clang"
            exec.exec {
                workingDir = root
                val name = target.uppercase().replace('-', '_')
                environment("CARGO_TARGET_${name}_LINKER", bin.resolve(clang).path)
                commandLine("cargo", "build", "--release", "--locked", "-p", "deskpet-android", "--target", target)
            }
            root.resolve("target/$target/release/libdeskpet.so")
                .copyTo(output.get().file("$abi/libdeskpet.so").asFile, overwrite = true)
        }
    }
}

/** The engine and small model that listen for the pet's name, too large for the repository. */
val fetchWake = tasks.register("fetchWake") {
    description = "Downloads the wake-word engine and model, and checks that they are the expected files."
    group = "build"
    val site = "https://github.com/k2-fsa/sherpa-onnx/releases/download"
    val downloads = mapOf(
        "sherpa-onnx.aar" to ("$site/v2.0.4/sherpa-onnx-2.0.4.aar" to
            "1a0408dd0b315e20c2f7a340476c56e5581e923f44e0dc38e9f7750640905efc"),
        "model.tar.bz2" to ("$site/kws-models/sherpa-onnx-kws-zipformer-gigaspeech-3.3M-2024-01-01.tar.bz2" to
            "f170013b4716e41b62b9bfd809687c207cef798ef9bc6534d524e17af9b6561a"),
    )
    inputs.property("downloads", downloads.toString())
    val output = layout.buildDirectory.dir("wake")
    outputs.dir(output)
    val files = serviceOf<FileSystemOperations>()
    val archives = serviceOf<ArchiveOperations>()
    doLast {
        for ((name, source) in downloads) {
            val (url, expected) = source
            val file = output.get().file(name).asFile
            uri(url).toURL().openStream().use { input -> file.outputStream().use(input::copyTo) }
            val hash = MessageDigest.getInstance("SHA-256").digest(file.readBytes()).joinToString("") { "%02x".format(it) }
            check(hash == expected) { "$url is not the expected file: $hash" }
        }
        files.copy {
            from(archives.tarTree(output.get().file("model.tar.bz2"))) { include("*/*.int8.onnx", "*/tokens.txt") }
            // "encoder-epoch-12.int8.onnx" becomes "encoder.onnx".
            eachFile { path = "wake/" + if (name.endsWith(".onnx")) name.substringBefore('-') + ".onnx" else name }
            includeEmptyDirs = false
            into(output.get().dir("assets"))
        }
    }
}

tasks.named("preBuild") { dependsOn(buildRust, fetchWake) }

val buildRustForTests = tasks.register<Exec>("buildRustForTests") {
    description = "Compiles the Rust pet for this computer, so unit tests can use the real one."
    workingDir = root
    commandLine("cargo", "build", "--release", "--locked", "-p", "deskpet-android")
}

tasks.withType<Test>().configureEach {
    dependsOn(buildRustForTests)
    systemProperty("java.library.path", File(root, "target/release"))
    // Otherwise a change in the Rust code would not run the tests again.
    inputs.file(File(root, "target/release/libdeskpet.so"))
    inputs.dir(File(root, "characters"))
    // A process can load the Rust library only once.
    forkEvery = 1
    systemProperty("deskpet.characters", File(root, "characters"))
    systemProperty("deskpet.pictures", layout.buildDirectory.dir("pictures").get().asFile)
}
