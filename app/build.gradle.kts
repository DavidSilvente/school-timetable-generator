// Wires engine and adapters into the deployable Spring Boot application.
plugins {
  id("spring-conventions")
  alias(libs.plugins.spring.boot)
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
