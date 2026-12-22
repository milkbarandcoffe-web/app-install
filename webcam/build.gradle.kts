plugins {
  id("com.android.application") version "9.1.1"
}

val verCode = ((project.findProperty("verCode") as String?)?.takeIf { it.isNotBlank() } ?: "1").toInt()

android {
  namespace = "com.dz.webcam"
  compileSdk { version = release(36) { minorApiLevel = 1 } }

  defaultConfig {
    applicationId = "com.dz.webcam"
    minSdk = 30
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
      buildConfigField("String", "SERVER", "\"^http://10\\\\.0\\\\.2\\\\.2:8765/exec$\"")   // prova sul telefono simulato: server finto
    }
    release {
      buildConfigField("String", "SERVER", "\"^https://script\\\\.google\\\\.com/(a/[^/?#]+/)?macros/s/[A-Za-z0-9_-]+/exec$\"")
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
