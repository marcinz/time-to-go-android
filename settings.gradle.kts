// SPDX-FileCopyrightText: 2026 Marcin Zalewski
// SPDX-License-Identifier: GPL-3.0-or-later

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
// CodeQL needs to observe the Kotlin compiler, even on workflow-only changes.
if (providers.environmentVariable("CODEQL_ACTION_INIT_HAS_RUN").orNull == "true") {
    buildCache {
        local { isEnabled = false }
    }
}

rootProject.name = "TimeToGo"
include(":app")
