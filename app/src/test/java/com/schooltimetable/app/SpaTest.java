package com.schooltimetable.app;

import static org.assertj.core.api.Assertions.assertThat;

import java.util.regex.Pattern;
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

  @Test
  void theIndexIsRevalidatedSoANewReleaseIsNotHiddenByTheBrowserCache() throws Exception {
    var page = get("/");

    // The jar's entries share one fixed timestamp, so Last-Modified cannot tell releases apart.
    assertThat(page.headers().firstValue("Last-Modified")).isEmpty();
    assertThat(page.headers().firstValue("Cache-Control"))
        .hasValueSatisfying(value -> assertThat(value).contains("no-cache"));
    String etag = page.headers().firstValue("ETag").orElseThrow();

    var again = send(request("/").header("If-None-Match", etag));

    assertThat(again.statusCode()).isEqualTo(304);
  }

  @Test
  void hashedAssetsAreCachedForAYear() throws Exception {
    var matcher = Pattern.compile("/assets/[^\"]+\\.js").matcher(get("/").body());
    assertThat(matcher.find()).isTrue();

    var asset = get(matcher.group());

    assertThat(asset.statusCode()).isEqualTo(200);
    assertThat(asset.headers().firstValue("Cache-Control"))
        .hasValueSatisfying(value -> assertThat(value).contains("max-age=31536000", "immutable"));
  }
}
