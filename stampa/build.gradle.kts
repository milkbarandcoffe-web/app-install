plugins {
  id("com.android.application") version "9.1.1"
}

val verCode = ((project.findProperty("verCode") as String?)?.takeIf { it.isNotBlank() } ?: "1").toInt()

android {
  namespace = "com.dz.stampa"
  compileSdk { version = release(36) { minorApiLevel = 1 } }

  defaultConfig {
    applicationId = "com.dz.stampa"
    minSdk = 26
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
      buildConfigField("String", "SERVER", "\"http://10.0.2.2:8765/exec\"")   // prova sul telefono simulato: PRINT-X finto
    }
    release {
      buildConfigField("String", "SERVER", "\"https://script.google.com/macros/s/AKfycbxj4kbBDtJXbCYM7207bRZt9dpsgzT8v1NjLpFRPIGyqrV0x_731VNklHbEXIL-VEKhOQ/exec\"")   // PRINT-X: da sola non apre niente, serve la chiave data col codice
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
