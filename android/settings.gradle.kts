pluginManagement { repositories { google(); mavenCentral(); gradlePluginPortal() } }
dependencyResolutionManagement { repositories { google(); mavenCentral() } }
rootProject.name = "VtmTileAndroid"
include(":app")
val preparedSources = providers.exec {
    commandLine(System.getenv("VTM_PYTHON") ?: "python", file("prepare-deps.py").absolutePath)
}.standardOutput.asText.get().trim()
include(":terminal-emulator", ":terminal-view")
project(":terminal-emulator").projectDir = file("$preparedSources/termux/terminal-emulator")
project(":terminal-view").projectDir = file("$preparedSources/termux/terminal-view")
