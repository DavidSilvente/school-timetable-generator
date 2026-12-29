plugins { id("org.gradle.toolchains.foojay-resolver-convention") version "1.0.0" }

rootProject.name = "school-timetable-generator"

include("engine", "web", "persistence", "app")
