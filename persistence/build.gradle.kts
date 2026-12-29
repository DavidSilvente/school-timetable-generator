// Persistence adapter: PostgreSQL schema (Flyway) and JPA entities and repositories.
plugins { id("spring-conventions") }

dependencies {
  implementation(project(":engine"))
  api("org.springframework.boot:spring-boot-starter-data-jpa")
  implementation("org.springframework.boot:spring-boot-starter-flyway")
  runtimeOnly("org.flywaydb:flyway-database-postgresql")
  runtimeOnly("org.postgresql:postgresql")
}
