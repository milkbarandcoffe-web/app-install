// ROBOT WEBCAM (22/12/2026, richiesta Daniel: guardare la lievitazione dal telefono robot). Progetto Gradle a parte come robotb/.
// Si compila con: gradle -p webcam assembleRelease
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
rootProject.name = "robot-webcam"
