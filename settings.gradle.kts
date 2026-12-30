pluginManagement { repositories { google(); mavenCentral(); gradlePluginPortal() } }
dependencyResolutionManagement { repositoriesMode.set(RepositoriesMode.FAIL_ON_PROJECT_REPOS); repositories { google(); mavenCentral() } }
rootProject.name = "thumbolt"
include(":app")
include(":pair"); project(":pair").projectDir = file("tools/pair")
include(":wand"); project(":wand").projectDir = file("tools/wand")
