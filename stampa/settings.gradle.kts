// SERVER-STAMPA (23/12/2026, richiesta Daniel: "un altro APK che pensa solo ed esclusivamente alla stampa"). Progetto Gradle a parte come robotb/.
// Si compila con: gradle -p stampa assembleRelease
pluginManagement {
  repositories {
    google()
    mavenCentral()
    gradlePluginPortal()
  }
}
dependencyResolutionManagement {
  repositoriesMode.set(RepositoriesMode.FAIL_ON_PROJECT_REPOS)
  repositories {
    google()
    mavenCentral()
  }
}
rootProject.name = "server-stampa"
