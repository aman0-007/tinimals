import org.gradle.kotlin.dsl.support.serviceOf
import org.jetbrains.kotlin.gradle.dsl.JvmTarget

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
    "x86_64" to "x86_64-linux-android",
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
            proguardFiles(getDefaultProguardFile("proguard-android-optimize.txt"))
            signingConfig = signingConfigs.findByName("release")
        }
    }

    testOptions.unitTests.isIncludeAndroidResources = true
    compileOptions {
        sourceCompatibility = JavaVersion.VERSION_17
        targetCompatibility = JavaVersion.VERSION_17
    }

    sourceSets["main"].apply {
        // The characters are shared with the PC version.
        assets.srcDir(File(root, "characters"))
        jniLibs.srcDir(layout.buildDirectory.dir("rust"))
    }
}

kotlin.compilerOptions.jvmTarget = JvmTarget.JVM_17

dependencies {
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

tasks.named("preBuild") { dependsOn(buildRust) }

val buildRustForTests = tasks.register<Exec>("buildRustForTests") {
    description = "Compiles the Rust pet for this computer, so unit tests can use the real one."
    workingDir = root
    commandLine("cargo", "build", "--release", "--locked", "-p", "deskpet-android")
}

tasks.withType<Test>().configureEach {
    dependsOn(buildRustForTests)
    systemProperty("java.library.path", File(root, "target/release"))
    // A process can load the Rust library only once.
    forkEvery = 1
    systemProperty("deskpet.characters", File(root, "characters"))
    systemProperty("deskpet.pictures", layout.buildDirectory.dir("pictures").get().asFile)
}
