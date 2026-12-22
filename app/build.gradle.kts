import java.util.Properties
import java.util.zip.ZipEntry
import java.util.zip.ZipFile
import java.util.zip.ZipInputStream
import java.util.zip.ZipOutputStream
import org.gradle.api.artifacts.CacheableRule
import org.gradle.api.artifacts.ComponentMetadataContext
import org.gradle.api.artifacts.ComponentMetadataRule
import org.gradle.api.artifacts.transform.InputArtifact
import org.gradle.api.artifacts.transform.TransformAction
import org.gradle.api.artifacts.transform.TransformOutputs
import org.gradle.api.artifacts.transform.TransformParameters
import org.gradle.api.artifacts.type.ArtifactTypeDefinition
import org.gradle.api.attributes.Attribute
import org.gradle.api.file.FileSystemLocation
import org.gradle.api.provider.Provider
import org.gradle.api.tasks.PathSensitive
import org.gradle.api.tasks.PathSensitivity

plugins {
    alias(libs.plugins.android.application)
    alias(libs.plugins.kotlin.android)
    alias(libs.plugins.kotlin.compose)
    alias(libs.plugins.ksp)
}

@CacheableRule
abstract class RemoveGmsDependenciesRule : ComponentMetadataRule {
    override fun execute(context: ComponentMetadataContext) {
        context.details.allVariants {
            withDependencies {
                removeAll { it.group == "com.google.android.gms" }
            }
        }
    }
}

abstract class StripGeckoWebAuthn : TransformAction<TransformParameters.None> {
    @get:PathSensitive(PathSensitivity.NAME_ONLY)
    @get:InputArtifact
    abstract val inputArtifact: Provider<FileSystemLocation>

    override fun transform(outputs: TransformOutputs) {
        val input = inputArtifact.get().asFile
        if (!input.name.startsWith("geckoview-omni")) {
            outputs.file(input)
            return
        }
        val drop = setOf(
            "org/mozilla/geckoview/WebAuthnTokenManager.class"
        )
        val target = outputs.file(input.name)
        ZipFile(input).use { aar ->
            ZipOutputStream(target.outputStream().buffered()).use { zo ->
                for (e in aar.entries()) {
                    zo.putNextEntry(ZipEntry(e.name))
                    if (e.name == "classes.jar") {
                        val jar = ZipOutputStream(zo)
                        ZipInputStream(aar.getInputStream(e)).use { zi ->
                            generateSequence { zi.nextEntry }.forEach { je ->
                                if (je.name !in drop) {
                                    jar.putNextEntry(ZipEntry(je.name))
                                    zi.copyTo(jar)
                                    jar.closeEntry()
                                }
                            }
                        }
                        jar.finish()
                    } else if (!e.isDirectory) {
                        aar.getInputStream(e).use { it.copyTo(zo) }
                    }
                    zo.closeEntry()
                }
            }
        }
    }
}

android {
    namespace = "com.ujwal.colai"
    compileSdk = 36

    defaultConfig {
        applicationId = "com.ujwal.colai"
        minSdk = 26
        targetSdk = 36
        versionCode = 4
        versionName = "3.0.0"

        testInstrumentationRunner = "androidx.test.runner.AndroidJUnitRunner"
        vectorDrawables {
            useSupportLibrary = true
        }

        ndk {
            abiFilters.addAll(listOf("armeabi-v7a", "arm64-v8a", "x86_64"))
        }
    }

    androidResources {
        // Keep English resources only, stripping all third-party localization bloat
        localeFilters += listOf("en")
    }

    signingConfigs {
        val localProps = Properties()
        val localPropertiesFile = rootProject.file("local.properties")
        if (localPropertiesFile.exists()) {
            localPropertiesFile.inputStream().use { stream ->
                localProps.load(stream)
            }
        }
        val customStorePath = System.getenv("KEYSTORE_FILE")?.trim()?.ifEmpty { null }
            ?: (findProperty("KEYSTORE_FILE") as? String)?.trim()?.ifEmpty { null }
            ?: localProps.getProperty("KEYSTORE_FILE")?.trim()?.ifEmpty { null }
            ?: localProps.getProperty("keystore.file")?.trim()?.ifEmpty { null }
        val keystoreFile = if (customStorePath != null) rootProject.file(customStorePath) else file("release-keystore.jks")

        if (keystoreFile.exists()) {
            fun clean(s: String?): String? = s?.trim()?.removeSurrounding("\"")?.removeSurrounding("'")?.trim()?.ifEmpty { null }

            val sPassword = clean(System.getenv("KEYSTORE_PASSWORD"))
                ?: clean(System.getenv("ANDROID_KEYSTORE_PASSWORD"))
                ?: clean(findProperty("KEYSTORE_PASSWORD") as? String)
                ?: clean(localProps.getProperty("KEYSTORE_PASSWORD"))
                ?: clean(localProps.getProperty("keystore.password"))
                ?: "android"

            val kAlias = clean(System.getenv("KEY_ALIAS"))
                ?: clean(System.getenv("ANDROID_KEY_ALIAS"))
                ?: clean(findProperty("KEY_ALIAS") as? String)
                ?: clean(localProps.getProperty("KEY_ALIAS"))
                ?: clean(localProps.getProperty("key.alias"))
                ?: "colai"

            val kPassword = clean(System.getenv("KEY_PASSWORD"))
                ?: clean(System.getenv("ANDROID_KEY_PASSWORD"))
                ?: clean(findProperty("KEY_PASSWORD") as? String)
                ?: clean(localProps.getProperty("KEY_PASSWORD"))
                ?: clean(localProps.getProperty("key.password"))
                ?: sPassword

            create("release") {
                storeFile = keystoreFile
                storePassword = sPassword
                keyAlias = kAlias
                keyPassword = kPassword
            }
        }
    }

    buildTypes {
        release {
            isMinifyEnabled = true
            isShrinkResources = true
            proguardFiles(
                getDefaultProguardFile("proguard-android-optimize.txt"),
                "proguard-rules.pro"
            )
            signingConfig = signingConfigs.findByName("release") ?: signingConfigs.getByName("debug")
        }
        debug {
            isMinifyEnabled = false
            isDebuggable = true
        }
    }

    compileOptions {
        isCoreLibraryDesugaringEnabled = true
        sourceCompatibility = JavaVersion.VERSION_21
        targetCompatibility = JavaVersion.VERSION_21
    }

    testOptions {
        unitTests {
            isReturnDefaultValues = true
        }
    }


    dependenciesInfo {
        includeInApk = false
        includeInBundle = false
    }

    buildFeatures {
        compose = true
        buildConfig = true
    }

    packaging {
        resources {
            excludes += "/META-INF/{AL2.0,LGPL2.1}"
            excludes += "META-INF/*.kotlin_module"
            excludes += "META-INF/*.version"
            excludes += "META-INF/androidx/**"
            excludes += "**/*.properties"
            excludes += "**/*.proto"
            excludes += "META-INF/INDEX.LIST"
        }
        jniLibs {
            useLegacyPackaging = true
        }
    }

    sourceSets {
        getByName("main") {
            assets.srcDirs("src/main/assets")
        }
    }

    splits {
        abi {
            isEnable = true
            reset()
            include("armeabi-v7a", "arm64-v8a", "x86_64")
            isUniversalApk = true
        }
    }

    // Assign distinct versionCode multiplier per ABI so 64-bit devices prioritize 64-bit builds
    // Universal: 1, armeabi-v7a: 2, arm64-v8a: 3, x86_64: 4
    val abiVersionCodes = mapOf("armeabi-v7a" to 2, "arm64-v8a" to 3, "x86_64" to 4)

    applicationVariants.all {
        val baseCode = defaultConfig.versionCode ?: 1
        outputs.forEach { output ->
            if (output is com.android.build.gradle.internal.api.ApkVariantOutputImpl) {
                val abi = output.getFilter("ABI")
                val abiOffset = abiVersionCodes[abi] ?: 1
                output.versionCodeOverride = baseCode * 10 + abiOffset
            }
        }
    }
}

val geckoStripped = Attribute.of("colai.geckoStripped", Boolean::class.javaObjectType)

configurations.configureEach {
    exclude(group = "com.google.android.gms")
    exclude(group = "com.google.android.gms", module = "play-services-fido")
    exclude(group = "com.google.android.gms", module = "play-services-tasks")
    exclude(group = "com.google.android.gms", module = "play-services-basement")
    if (isCanBeResolved) attributes.attribute(geckoStripped, true)
}

dependencies {
    attributesSchema { attribute(geckoStripped) }
    artifactTypes.maybeCreate("aar").attributes.attribute(geckoStripped, false)
    registerTransform(StripGeckoWebAuthn::class.java) {
        from.attribute(geckoStripped, false)
            .attribute(ArtifactTypeDefinition.ARTIFACT_TYPE_ATTRIBUTE, "aar")
        to.attribute(geckoStripped, true)
            .attribute(ArtifactTypeDefinition.ARTIFACT_TYPE_ATTRIBUTE, "aar")
    }

    components {
        all<RemoveGmsDependenciesRule>()
    }

    coreLibraryDesugaring(libs.desugar.jdk.libs)

    // AndroidX & Core
    implementation(libs.androidx.core.ktx)
    implementation(libs.androidx.lifecycle.runtime.ktx)
    implementation(libs.androidx.lifecycle.viewmodel.compose)
    implementation(libs.androidx.activity.compose)

    // Jetpack Compose
    implementation(platform(libs.androidx.compose.bom))
    implementation(libs.androidx.compose.ui)
    implementation(libs.androidx.compose.ui.graphics)
    implementation(libs.androidx.compose.foundation)
    implementation(libs.androidx.compose.foundation.layout)
    implementation(libs.androidx.compose.ui.tooling.preview)
    implementation(libs.androidx.compose.material3)
    implementation(libs.androidx.compose.material.icons.extended)
    implementation(libs.androidx.navigation.compose)

    debugImplementation(libs.androidx.compose.ui.tooling)

    // Mozilla GeckoView Engine
    implementation(libs.mozilla.geckoview) {
        exclude(group = "com.google.android.gms")
    }

    // Room Database
    implementation(libs.androidx.room.runtime)
    implementation(libs.androidx.room.ktx)
    ksp(libs.androidx.room.compiler)

    // Jetpack Security & Biometrics
    implementation(libs.androidx.security.crypto)
    implementation(libs.androidx.biometric)
    implementation(libs.androidx.fragment.ktx)

    // Coroutines
    implementation(libs.kotlinx.coroutines.android)

    // Unit Testing
    testImplementation(libs.junit)
    testImplementation(libs.json)
    testImplementation(libs.kotlinx.coroutines.test)

    // Instrumented Testing
    androidTestImplementation(libs.junit)
    androidTestImplementation("androidx.test.ext:junit:1.2.1")
    androidTestImplementation("androidx.test:runner:1.6.2")
    androidTestImplementation("androidx.test:rules:1.6.1")
}

kotlin {
    compilerOptions {
        jvmTarget.set(org.jetbrains.kotlin.gradle.dsl.JvmTarget.JVM_21)
    }
}

tasks.matching { it.name.contains("AarMetadata") }.configureEach {
    enabled = false
}

configurations.all {
    resolutionStrategy {
        force("org.jetbrains.kotlin:kotlin-stdlib:2.0.21")
        force("org.jetbrains.kotlin:kotlin-stdlib-jdk8:2.0.21")
        force("org.jetbrains.kotlin:kotlin-stdlib-jdk7:2.0.21")
        force("org.jetbrains.kotlin:kotlin-stdlib-common:2.0.21")
    }
}
