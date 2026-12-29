// Wires engine and adapters into the deployable Spring Boot application, which also serves the SPA.
import com.github.gradle.node.npm.task.NpmTask

plugins {
  id("spring-conventions")
  alias(libs.plugins.spring.boot)
  alias(libs.plugins.node.gradle)
}

dependencies {
  implementation(project(":engine"))
  implementation(project(":web"))
  implementation(project(":persistence"))
  implementation("org.springframework.boot:spring-boot-starter")

  testImplementation("org.springframework.boot:spring-boot-starter-webmvc-test")
  testImplementation("org.springframework.boot:spring-boot-testcontainers")
  testImplementation("org.testcontainers:testcontainers-junit-jupiter")
  testImplementation("org.testcontainers:testcontainers-postgresql")
}

// OR-Tools loads its native library through System.loadLibrary (JEP 472).
val nativeAccess = "--enable-native-access=ALL-UNNAMED"

tasks.test { jvmArgs(nativeAccess) }

tasks.bootRun { jvmArgs(nativeAccess) }

tasks.bootJar { archiveFileName = "school-timetable-generator.jar" }

val frontend = rootProject.layout.projectDirectory.dir("frontend")

node {
  download = true
  version = libs.versions.nodejs.get()
  nodeProjectDir = frontend
  npmInstallCommand = "ci"
}

val frontendSources =
    frontend.asFileTree.matching {
      exclude("node_modules/**", "dist/**")
    }

fun npmRun(name: String, vararg script: String, configure: NpmTask.() -> Unit = {}) =
    tasks.register<NpmTask>(name) {
      dependsOn(tasks.npmInstall)
      args = listOf("run", *script)
      inputs.files(frontendSources).withPathSensitivity(PathSensitivity.RELATIVE)
      configure()
    }

val frontendBuild = npmRun("frontendBuild", "build") { outputs.dir(frontend.dir("dist")) }

// No files to produce: up to date while the sources do not change.
val frontendTest = npmRun("frontendTest", "test", "--", "--run") { outputs.upToDateWhen { true } }

val frontendLint = npmRun("frontendLint", "lint") { outputs.upToDateWhen { true } }

tasks.check { dependsOn(frontendTest, frontendLint) }

tasks.processResources {
  val static = destinationDir.resolve("static")
  // The asset names carry a content hash, so the ones from earlier builds must not pile up.
  doFirst { static.deleteRecursively() }
  from(frontendBuild) { into("static") }
}

// The committed samples are read by tests.
tasks.test {
  inputs.file(rootProject.file("samples/ies-pequeno.json"))
  inputs.dir(rootProject.file("samples/ies-pequeno-csv"))
}
