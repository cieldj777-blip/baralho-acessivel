plugins {
    id("com.android.application")
    id("org.jetbrains.kotlin.android")
}

android {
    namespace = "br.cacheta"
    compileSdk = 34

    defaultConfig {
        applicationId = "br.cacheta.acessivel"
        minSdk = 28
        targetSdk = 34
        // No GitHub, o número da execução vira o número da versão (a mesma do nome da Release).
        val numeroDaVersao = System.getenv("GITHUB_RUN_NUMBER")?.toIntOrNull() ?: 9
        versionCode = numeroDaVersao
        versionName = "0.4.$numeroDaVersao"
    }

    // Chave de depuração fixa (não é segredo): assim cada versão nova instala por cima da anterior.
    signingConfigs {
        getByName("debug") {
            storeFile = file("debug.keystore")
            storePassword = "android"
            keyAlias = "androiddebugkey"
            keyPassword = "android"
        }
    }

    buildTypes {
        release {
            isMinifyEnabled = false
        }
    }

    compileOptions {
        sourceCompatibility = JavaVersion.VERSION_17
        targetCompatibility = JavaVersion.VERSION_17
    }

    kotlinOptions {
        jvmTarget = "17"
    }
}

dependencies {
    testImplementation("junit:junit:4.13.2")
    testImplementation("org.json:json:20231013")
}
