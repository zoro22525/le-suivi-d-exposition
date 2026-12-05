plugins {
    id("com.android.application")
    id("org.jetbrains.kotlin.android")
    id("org.jetbrains.kotlin.plugin.compose")
}

abstract class PrepareEventAsset : DefaultTask() {
    @get:InputFile
    @get:PathSensitive(PathSensitivity.NONE)
    abstract val feed: RegularFileProperty

    @get:OutputDirectory
    abstract val outputDirectory: DirectoryProperty

    @TaskAction
    fun prepare() {
        feed.get().asFile.copyTo(outputDirectory.file("events.json").get().asFile, overwrite = true)
    }
}

providers.gradleProperty("buildOutputDirectory").orNull?.let { output ->
    layout.buildDirectory.set(file(output))
}

val feedUrl = providers.gradleProperty("eventFeedUrl").orElse("").get()
require(feedUrl.isEmpty() || (feedUrl.startsWith("https://") &&
    feedUrl.none { it.isWhitespace() || it == '"' || it == '\\' })) {
    "eventFeedUrl must be an HTTPS URL without spaces, quotes or backslashes."
}

val releaseStore = providers.environmentVariable("SUIVI_SIGNING_STORE").orNull

android {
    namespace = "kr.expositions.suivi"
    compileSdk = 36

    defaultConfig {
        applicationId = "kr.expositions.suivi"
        minSdk = 26
        targetSdk = 36
        versionCode = 2
        versionName = "1.0.1"
        buildConfigField("String", "DEFAULT_FEED_URL", "\"$feedUrl\"")
    }

    signingConfigs {
        if (releaseStore != null) {
            create("localRelease") {
                storeFile = file(releaseStore)
                storePassword = providers.environmentVariable("SUIVI_SIGNING_PASSWORD").get()
                keyAlias = "suivi"
                keyPassword = storePassword
            }
        }
    }

    buildTypes {
        release {
            if (releaseStore != null) {
                signingConfig = signingConfigs.getByName("localRelease")
            }
        }
    }

    buildFeatures {
        compose = true
        buildConfig = true
    }

    compileOptions {
        sourceCompatibility = JavaVersion.VERSION_17
        targetCompatibility = JavaVersion.VERSION_17
    }
}

kotlin {
    jvmToolchain(17)
}

androidComponents.onVariants { variant ->
    val taskName = "prepare" + variant.name.replaceFirstChar { it.uppercaseChar() } + "EventAsset"
    val assets = tasks.register<PrepareEventAsset>(taskName) {
        feed.set(rootProject.layout.projectDirectory.file("docs/events.json"))
        outputDirectory.set(layout.buildDirectory.dir("generated/eventAssets/" + variant.name))
    }
    variant.sources.assets?.addGeneratedSourceDirectory(assets, PrepareEventAsset::outputDirectory)
}

dependencies {
    implementation(platform("androidx.compose:compose-bom:2025.10.01"))
    implementation("androidx.activity:activity-compose:1.11.0")
    implementation("androidx.core:core-ktx:1.17.0")
    implementation("androidx.compose.foundation:foundation")
    implementation("androidx.compose.material3:material3")
    implementation("androidx.compose.ui:ui")
    implementation("androidx.compose.ui:ui-tooling-preview")
    implementation("androidx.lifecycle:lifecycle-runtime-compose:2.9.4")
    implementation("androidx.work:work-runtime-ktx:2.10.5")
    testImplementation("junit:junit:4.13.2")
}
