package com.schooltimetable.web;

import static java.nio.charset.StandardCharsets.UTF_8;
import static org.assertj.core.api.Assertions.assertThat;

import java.time.Duration;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.NullSource;
import org.junit.jupiter.params.provider.ValueSource;

/** The time limit of solves and regenerations. */
class SolveTimeLimitTest {

  private final JsonBodies json = new JsonBodies();

  @ParameterizedTest
  @NullSource
  @ValueSource(strings = {"", "{}", "{\"timeLimitSeconds\":null}"})
  void isSixtySecondsWhenTheRequestNamesNone(String body) {
    assertThat(timeLimit(body)).isEqualTo(Duration.ofSeconds(60));
  }

  @Test
  void isTheRequestedOne() {
    assertThat(timeLimit("{\"timeLimitSeconds\":30}")).isEqualTo(Duration.ofSeconds(30));
  }

  private Duration timeLimit(String body) {
    return SolveController.timeLimit(json, body == null ? null : body.getBytes(UTF_8));
  }
}
