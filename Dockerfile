# Build stage: the JDK matches the Gradle toolchain (Java 25); Gradle downloads Node for the SPA.
FROM eclipse-temurin:25-jdk AS build
WORKDIR /workspace
COPY . .
RUN ./gradlew :app:bootJar --no-daemon \
 && java -Djarmode=tools -jar app/build/libs/school-timetable-generator.jar extract --layers --launcher --destination /extracted

# Runtime stage: JRE only, non-root, Spring Boot layers ordered from least to most volatile.
FROM eclipse-temurin:25-jre
RUN useradd --system --uid 10001 timetable
USER timetable
WORKDIR /app
COPY --from=build /extracted/dependencies/ ./
COPY --from=build /extracted/spring-boot-loader/ ./
COPY --from=build /extracted/snapshot-dependencies/ ./
COPY --from=build /extracted/application/ ./
EXPOSE 8080
# OR-Tools loads its native library through System.loadLibrary (JEP 472).
ENTRYPOINT ["java", "--enable-native-access=ALL-UNNAMED", "org.springframework.boot.loader.launch.JarLauncher"]
