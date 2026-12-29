package com.schooltimetable.engine.instances;

import java.io.IOException;
import java.nio.file.Files;
import java.nio.file.Path;
import org.junit.jupiter.api.Tag;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.condition.EnabledIfEnvironmentVariable;

/**
 * Regenerates {@code samples/ies-pequeno.json}; skipped by {@code check}. Run with {@code
 * WRITE_SAMPLE=true ./gradlew :engine:test --tests '*SampleExportTest' --rerun}.
 */
@Tag("sample")
@EnabledIfEnvironmentVariable(named = "WRITE_SAMPLE", matches = "true")
class SampleExportTest {

  @Test
  void writesTheSmallSample() throws IOException {
    var problem = SyntheticInstances.generate(SyntheticInstances.Size.SMALL, 1).problem();
    Path sample = Path.of("../samples/ies-pequeno.json");
    Files.createDirectories(sample.getParent());
    Files.writeString(sample, SampleExporter.json("IES Pequeño", problem));
  }
}
