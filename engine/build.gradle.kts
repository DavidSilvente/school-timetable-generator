import java.io.IOException
import java.net.URI
import java.security.MessageDigest
import java.util.HexFormat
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
  useJUnitPlatform { excludeTags("benchmark", "xhstt", "xhsttRun", "xhsttExperiment") }
}

// Third-party data whose site does not allow redistribution: downloaded and pinned, never committed.
val downloadXhstt =
    tasks.register("downloadXhstt") {
      group = "verification"
      description = "Downloads the XHSTT SpainSchool instance into build/."
      val source = "https://www.utwente.nl/en/eemcs/dmmp/hstt/datasets/Spain/SpainSchool/SpainSchool.xml"
      val sha256 = "37ab562b86d1bc7dcb73f2cfcd7dc50a9d40e3a6440211ab0a5584ec20ec3c42"
      val target = layout.buildDirectory.file("xhstt/SpainSchool.xml")
      inputs.property("source", source)
      inputs.property("sha256", sha256)
      outputs.file(target)
      doLast {
        val bytes =
            try {
              val connection = URI(source).toURL().openConnection()
              connection.connectTimeout = 30_000
              connection.readTimeout = 60_000
              connection.getInputStream().use { it.readBytes() }
            } catch (e: IOException) {
              throw GradleException("Could not download $source: ${e.message}", e)
            }
        val actual =
            HexFormat.of()
                .formatHex(MessageDigest.getInstance("SHA-256").digest(bytes))
        if (actual != sha256) {
          throw GradleException("$source has SHA-256 $actual, expected $sha256")
        }
        target.get().asFile.writeBytes(bytes)
      }
    }

tasks.register<Test>("xhsttTest") {
  group = "verification"
  description = "Checks the XHSTT reader and evaluator against SpainSchool; needs the network once."
  testClassesDirs = sourceSets.test.get().output.classesDirs
  classpath = sourceSets.test.get().runtimeClasspath
  inputs.files(downloadXhstt)
  systemProperty(
      "xhstt.spainSchool",
      layout.buildDirectory.file("xhstt/SpainSchool.xml").get().asFile.absolutePath)
  useJUnitPlatform { includeTags("xhstt") }
  testLogging.showStandardStreams = true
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

tasks.register<Test>("xhsttRun") {
  group = "verification"
  description =
      "Solves XHSTT SpainSchool and prints its XHSTT cost " +
          "(up to -PxhsttLimitSeconds per solve, 60 s by default)."
  testClassesDirs = sourceSets.test.get().output.classesDirs
  classpath = sourceSets.test.get().runtimeClasspath
  inputs.files(downloadXhstt)
  systemProperty(
      "xhstt.spainSchool",
      layout.buildDirectory.file("xhstt/SpainSchool.xml").get().asFile.absolutePath)
  systemProperty(
      "xhstt.limitSeconds", providers.gradleProperty("xhsttLimitSeconds").getOrElse("60"))
  jvmArgs(nativeAccess)
  useJUnitPlatform { includeTags("xhsttRun") }
  testLogging.showStandardStreams = true
  outputs.upToDateWhen { false }
}

tasks.register<Test>("xhsttExperiment") {
  group = "verification"
  description =
      "Solves XHSTT SpainSchool with solver variants, interleaved: -Pvariant=default,plain " +
          "-Prounds=3 -PxhsttLimitSeconds=60 -PcpSatParams='<SatParameters text>'."
  testClassesDirs = sourceSets.test.get().output.classesDirs
  classpath = sourceSets.test.get().runtimeClasspath
  inputs.files(downloadXhstt)
  systemProperty(
      "xhstt.spainSchool",
      layout.buildDirectory.file("xhstt/SpainSchool.xml").get().asFile.absolutePath)
  systemProperty(
      "xhstt.limitSeconds", providers.gradleProperty("xhsttLimitSeconds").getOrElse("60"))
  systemProperty("xhstt.variant", providers.gradleProperty("variant").getOrElse("default"))
  systemProperty("xhstt.rounds", providers.gradleProperty("rounds").getOrElse("1"))
  systemProperty("xhstt.cpSatParams", providers.gradleProperty("cpSatParams").getOrElse(""))
  systemProperty(
      "xhstt.logs", layout.buildDirectory.dir("xhsttExperiment").get().asFile.absolutePath)
  jvmArgs(nativeAccess)
  useJUnitPlatform { includeTags("xhsttExperiment") }
  testLogging.showStandardStreams = true
  // A failed check shows which run and what differed.
  testLogging.exceptionFormat = org.gradle.api.tasks.testing.logging.TestExceptionFormat.FULL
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
