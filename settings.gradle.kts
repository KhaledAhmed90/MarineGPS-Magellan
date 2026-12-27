pluginManagement { repositories { google(); mavenCentral(); gradlePluginPortal() } }
dependencyResolutionManagement {
 repositoriesMode.set(RepositoriesMode.FAIL_ON_PROJECT_REPOS)
 repositories {
  google()
  mavenCentral()
  exclusiveContent {
   forRepository { maven("https://jitpack.io") }
   filter { includeModule("io.github.cosinekitty", "astronomy") }
  }
 }
}
rootProject.name = "MarineGPS"
include(":app")
