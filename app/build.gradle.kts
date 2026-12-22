import java.util.Properties
plugins {
    id("org.jetbrains.kotlin.kapt")
    id("com.google.dagger.hilt.android")
    id("com.android.application")
    id("org.jetbrains.kotlin.android")
    id("org.jetbrains.kotlin.plugin.compose")
    id("org.jetbrains.kotlin.plugin.serialization")
}

android {
    namespace = "kz.damdi.customer"
    compileSdk = 35

    defaultConfig {
        applicationId = "kz.damdi.customer"
        minSdk = 28
        testInstrumentationRunner="androidx.test.runner.AndroidJUnitRunner"
        targetSdk = 35
        versionCode = 1
        versionName = "0.1.0"
    }
    val props = Properties().apply {
        rootProject.file("local.properties").takeIf { it.exists() }?.inputStream()?.use { load(it) }
    }
    fun config(k:String, fallback:String="") = System.getenv(k) ?: props.getProperty(k, fallback)
    val keyPath = config("DAMDI_STORE")
    if(keyPath.isNotBlank()) signingConfigs.create("production") {
        storeFile=file(keyPath)
        storePassword=config("DAMDI_STORE_PASSWORD")
        keyAlias=config("DAMDI_ALIAS")
        keyPassword=config("DAMDI_KEY_PASSWORD")
    }
    buildTypes {
        release {
            isMinifyEnabled = true
            isShrinkResources = true

            proguardFiles(
                getDefaultProguardFile("proguard-android-optimize.txt"),
                "rules.pro"
            )

            signingConfig = signingConfigs.findByName("production")
        }

        create("staging") {
            initWith(getByName("release"))

            applicationIdSuffix = ".staging"
            matchingFallbacks += "release"

            signingConfig = signingConfigs.getByName("debug")
        }

        debug {
            applicationIdSuffix = ".debug"
        }
        all {
            val dev=name=="debug"
            val prefix="DAMDI_"+name.uppercase()+"_"
            val api=config(prefix+"API",if(dev)"http://10.0.2.2:8080" else "https://gateway.invalid")
            val dark=config(prefix+"DARK","https://tiles.openfreemap.org/styles/dark")
            val light=config(prefix+"LIGHT","https://tiles.openfreemap.org/styles/positron")
            require(dev || listOf(api,dark,light).all { it.startsWith("https://") })
            mapOf("API" to api.trimEnd('/')+"/","DARK" to dark,"LIGHT" to light,"CREDIT" to config(prefix+"CREDIT","OpenFreeMap © OpenMapTiles · Data from OpenStreetMap")).forEach { (k,v) ->
                buildConfigField("String",k,"\"$v\"")
            }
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
    val composeBom = platform("androidx.compose:compose-bom:2024.12.01")
    implementation(composeBom)
    implementation("androidx.compose.ui:ui")
    implementation("androidx.compose.material3:material3")
    implementation("androidx.compose.material:material-icons-extended")
    implementation("androidx.compose.ui:ui-tooling-preview")
    debugImplementation("androidx.compose.ui:ui-tooling")

    implementation("androidx.core:core-ktx:1.15.0")
    implementation("androidx.activity:activity-compose:1.9.3")
    implementation("androidx.lifecycle:lifecycle-runtime-compose:2.8.7")
    implementation("androidx.lifecycle:lifecycle-viewmodel-compose:2.8.7")
    implementation("androidx.navigation:navigation-compose:2.8.5")
    implementation("androidx.datastore:datastore-preferences:1.1.1")

    implementation("org.jetbrains.kotlinx:kotlinx-coroutines-android:1.9.0")
    implementation("org.jetbrains.kotlinx:kotlinx-serialization-json:1.7.3")
    implementation("com.squareup.okhttp3:okhttp:4.12.0")

    implementation("com.squareup.retrofit2:retrofit:2.11.0")
    implementation("com.squareup.retrofit2:converter-kotlinx-serialization:2.11.0")

    implementation("io.coil-kt:coil-compose:2.7.0")
    implementation("org.maplibre.gl:android-sdk:11.8.2")
    implementation("com.google.dagger:hilt-android:2.55")
    kapt("com.google.dagger:hilt-compiler:2.55")
    implementation("androidx.appcompat:appcompat:1.7.0")
    androidTestImplementation(composeBom)
    androidTestImplementation("androidx.test.espresso:espresso-core:3.8.0-alpha04")
    androidTestImplementation("androidx.compose.ui:ui-test-junit4")
    androidTestImplementation("androidx.test.ext:junit:1.2.1")
    debugImplementation("androidx.compose.ui:ui-test-manifest")

    testImplementation("junit:junit:4.13.2")
    testImplementation("org.jetbrains.kotlinx:kotlinx-coroutines-test:1.9.0")
}

composeCompiler {
    reportsDestination = layout.buildDirectory.dir("compose")
    metricsDestination = layout.buildDirectory.dir("compose")
}
kapt { correctErrorTypes=true }
