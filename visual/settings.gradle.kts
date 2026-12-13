// VISUAL ROBOT (13/12/2026, richiesta Daniel): APK a parte, NON dentro APPINSTALL-X. Progetto Gradle separato:
// la compilazione di APPINSTALL-X (build.yml) non lo tocca. Si compila con: gradle -p visual assembleRelease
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
rootProject.name = "visual-robot"
