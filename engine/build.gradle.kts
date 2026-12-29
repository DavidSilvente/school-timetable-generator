import org.gradle.api.artifacts.component.ModuleComponentIdentifier
import org.gradle.api.artifacts.component.ProjectComponentIdentifier

// The scheduling engine: plain Java, no framework (ADR-0002).
plugins { id("java-conventions") }

dependencies {
  implementation(libs.ortools.java)

  testImplementation(platform(libs.junit.bom))
  testImplementation("org.junit.jupiter:junit-jupiter")
  testImplementation(libs.assertj.core)
}

// OR-Tools loads its native library through System.loadLibrary (JEP 472).
val nativeAccess = "--enable-native-access=ALL-UNNAMED"

tasks.test {
  jvmArgs(nativeAccess)
  useJUnitPlatform { excludeTags("benchmark") }
}

tasks.register<Test>("benchmark") {
  group = "verification"
  description = "Runs the solver benchmark (several minutes); not part of check."
  testClassesDirs = sourceSets.test.get().output.classesDirs
  classpath = sourceSets.test.get().runtimeClasspath
  jvmArgs(nativeAccess)
  useJUnitPlatform { includeTags("benchmark") }
  testLogging.showStandardStreams = true
  outputs.upToDateWhen { false }
}

val forbiddenGroups = listOf("org.springframework", "jakarta.persistence", "com.fasterxml.jackson", "tools.jackson")

val verifyFrameworkFree =
    tasks.register("verifyFrameworkFree") {
      group = "verification"
      description = "Fails if engine depends on Spring, JPA, Jackson or any other module of this build."
      val selfPath = project.path
      val resolvedComponentIds =
          listOf("compileClasspath", "runtimeClasspath", "testCompileClasspath", "testRuntimeClasspath").map { name ->
            configurations.named(name).flatMap { conf ->
              conf.incoming.artifacts.resolvedArtifacts.map { artifacts ->
                artifacts.map { it.id.componentIdentifier }
              }
            }
          }
      doLast {
        val offenders =
            resolvedComponentIds
                .flatMap { it.get() }
                .filter { id ->
                  (id is ModuleComponentIdentifier && forbiddenGroups.any { id.group.startsWith(it) }) ||
                      (id is ProjectComponentIdentifier && id.projectPath != selfPath)
                }
                .map { it.displayName }
                .distinct()
        if (offenders.isNotEmpty()) {
          throw GradleException(
              "engine must stay framework-free (ADR-0002) but depends on: " + offenders.joinToString())
        }
      }
    }

tasks.check { dependsOn(verifyFrameworkFree) }
