// ROBOT CONTROLLORE (22/12/2026, richiesta Daniel: 2 APK separati). Progetto Gradle a parte come visual/.
// Si compila con: gradle -p robotb assembleRelease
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
rootProject.name = "robot-controllore"
