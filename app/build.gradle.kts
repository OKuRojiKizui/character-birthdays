import java.util.Properties

plugins {
    id("com.android.application")
    id("org.jetbrains.kotlin.android")
    id("org.jetbrains.kotlin.plugin.compose")
}

val signing = Properties().apply {
    val f = rootProject.file("signing/signing.properties")
    if (f.exists()) f.inputStream().use { load(it) }
}

android {
    namespace = "app.charbirthday"
    compileSdk = 35
    defaultConfig {
        applicationId = "app.charbirthday"
        minSdk = 28
        targetSdk = 35
        versionCode = 16
        versionName = "1.15"
        // Where "Check for updates" looks. updateApi is only for testing against a server on this computer.
        val repo = providers.gradleProperty("updateRepo").getOrElse("")
        val api = providers.gradleProperty("updateApi").getOrElse(if (repo.isEmpty()) "" else "https://api.github.com/repos/$repo/releases/latest")
        resValue("string", "update_api", api)
        manifestPlaceholders["cleartext"] = api.startsWith("http://")
    }
    signingConfigs {
        if (signing.isNotEmpty()) create("release") {
            storeFile = rootProject.file("signing/release.jks")
            storePassword = signing.getProperty("password")
            keyAlias = "app"
            keyPassword = signing.getProperty("password")
        }
    }
    buildTypes {
        release {
            signingConfig = signingConfigs.findByName("release")
        }
        // Trial app: installs beside the real one, with its own data and sample characters.
        create("beta") {
            initWith(getByName("release"))
            applicationIdSuffix = ".beta"
            versionNameSuffix = "-beta"
            matchingFallbacks += "release"
        }
    }
    compileOptions {
        sourceCompatibility = JavaVersion.VERSION_17
        targetCompatibility = JavaVersion.VERSION_17
    }
    kotlinOptions { jvmTarget = "17" }
    buildFeatures { compose = true }
    // Reports lines such as "value = withContext(...)" as if they set nothing.
    lint { disable += "ProduceStateDoesNotAssignValue" }
    // Each class in a process of its own: what tests without a screen leave behind can make those with one wait for ever.
    testOptions { unitTests.isIncludeAndroidResources = true; unitTests.all { it.maxParallelForks = 3; it.setForkEvery(1) } }
}

dependencies {
    implementation(platform("androidx.compose:compose-bom:2024.12.01"))
    implementation("androidx.compose.material3:material3")
    implementation("androidx.compose.material:material-icons-core")
    implementation("androidx.activity:activity-compose:1.9.3")
    implementation("androidx.core:core-ktx:1.15.0")
    testImplementation("junit:junit:4.13.2")
    testImplementation("org.robolectric:robolectric:4.14.1")
    testImplementation(platform("androidx.compose:compose-bom:2024.12.01"))
    testImplementation("androidx.compose.ui:ui-test-junit4")
    debugImplementation("androidx.compose.ui:ui-test-manifest")
}