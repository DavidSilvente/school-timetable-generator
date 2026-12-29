package com.schooltimetable.app;

import static org.assertj.core.api.Assertions.assertThat;

import org.junit.jupiter.api.Test;

class SpaTest extends ApiTest {

  @Test
  void servesTheSinglePageApplicationFromTheRoot() throws Exception {
    var page = get("/");

    assertThat(page.statusCode()).isEqualTo(200);
    assertThat(page.headers().firstValue("Content-Type"))
        .hasValueSatisfying(type -> assertThat(type).startsWith("text/html"));
    assertThat(page.body()).contains("<div id=\"root\"></div>", "<script type=\"module\"");
  }
}
