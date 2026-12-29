package com.schooltimetable.engine;

import static org.assertj.core.api.Assertions.assertThat;

import java.io.IOException;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.List;
import java.util.stream.Stream;
import org.junit.jupiter.api.Test;

/** ADR-0002: OR-Tools stays behind the solver interface, inside {@code solver.cpsat}. */
class ArchitectureTest {

  private static final Path MAIN = Path.of("src", "main", "java");
  private static final Path CPSAT =
      MAIN.resolve(Path.of("com", "schooltimetable", "engine", "solver", "cpsat"));

  @Test
  void onlyTheCpSatPackageReferencesOrTools() throws IOException {
    List<Path> offenders;
    try (Stream<Path> files = Files.walk(MAIN)) {
      offenders =
          files
              .filter(file -> file.toString().endsWith(".java"))
              .filter(file -> !file.startsWith(CPSAT))
              .filter(ArchitectureTest::mentionsOrTools)
              .toList();
    }

    assertThat(offenders).isEmpty();
  }

  @Test
  void theCpSatPackageExistsSoTheCheckAboveIsNotVacuous() throws IOException {
    try (Stream<Path> files = Files.walk(CPSAT)) {
      assertThat(files.filter(Files::isRegularFile).filter(ArchitectureTest::mentionsOrTools))
          .isNotEmpty();
    }
  }

  private static boolean mentionsOrTools(Path file) {
    try {
      return Files.readString(file).contains("com.google.ortools");
    } catch (IOException e) {
      throw new IllegalStateException(file.toString(), e);
    }
  }
}
