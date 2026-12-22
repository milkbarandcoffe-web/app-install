plugins {
  id("com.android.application") version "9.1.1"
}

val verCode = ((project.findProperty("verCode") as String?)?.takeIf { it.isNotBlank() } ?: "1").toInt()

android {
  namespace = "com.dz.robotb"
  compileSdk { version = release(36) { minorApiLevel = 1 } }

  defaultConfig {
    applicationId = "com.dz.robotb"
    minSdk = 24
    targetSdk = 36
    versionCode = verCode
    versionName = "1.$verCode"
  }

  buildFeatures { buildConfig = true }

  // Stessa chiave di firma di APPINSTALL-X (Secrets del repo): ogni versione si installa sopra la precedente.
  val ks = System.getenv("KS_FILE")
  signingConfigs {
    create("fissa") {
      storeFile = file(ks ?: "assente.p12")
      storeType = "PKCS12"
      storePassword = System.getenv("KS_PASS")
      keyAlias = "appinstall"
      keyPassword = System.getenv("KS_PASS")
    }
  }
  buildTypes {
    debug {
      buildConfigField("long", "MINUTO_MS", "6000L")   // prova sul telefono simulato: un minuto dura 6 secondi
    }
    release {
      buildConfigField("long", "MINUTO_MS", "60000L")
      isMinifyEnabled = false
      signingConfig = if (ks != null) signingConfigs.getByName("fissa") else signingConfigs.getByName("debug")
    }
  }
  lint {
    checkReleaseBuilds = false
    abortOnError = false
  }
  compileOptions {
    sourceCompatibility = JavaVersion.VERSION_11
    targetCompatibility = JavaVersion.VERSION_11
  }
}

dependencies {
  testImplementation("junit:junit:4.13.2")
}
