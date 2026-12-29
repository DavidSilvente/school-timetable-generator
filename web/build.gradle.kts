// Web adapter: REST JSON API under /api and solve events over SSE (ADR-0004).
plugins { id("spring-conventions") }

dependencies {
  implementation(project(":engine"))
  implementation("org.springframework.boot:spring-boot-starter-webmvc")
}
