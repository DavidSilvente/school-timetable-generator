package com.schooltimetable.app;

import java.io.IOException;
import java.net.URI;
import java.net.http.HttpClient;
import java.net.http.HttpRequest;
import java.net.http.HttpRequest.BodyPublishers;
import java.net.http.HttpResponse;
import java.net.http.HttpResponse.BodyHandlers;
import java.time.Duration;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.boot.test.web.server.LocalServerPort;
import org.springframework.context.annotation.Import;
import tools.jackson.databind.JsonNode;
import tools.jackson.databind.json.JsonMapper;

/** A real HTTP client against the whole application on a random port, with PostgreSQL. */
@SpringBootTest(webEnvironment = SpringBootTest.WebEnvironment.RANDOM_PORT)
@Import(TestcontainersConfiguration.class)
abstract class ApiTest {

  static final JsonMapper JSON = JsonMapper.builder().build();

  /** One Teacher who teaches two Class groups, so a move can make them clash. */
  static final String PROBLEM =
      """
      {
        "name": "IES Ejemplo",
        "grid": {"days": ["Lunes", "Martes"],
                 "periods": [{"label": "1ª", "breakAfter": false}, {"label": "2ª", "breakAfter": true},
                             {"label": "3ª", "breakAfter": false}]},
        "teachers": [{"id": "T1", "name": "Ana", "unavailable": [{"day": 0, "period": 2}]}],
        "studentSets": [{"id": "1A", "name": "1º ESO A", "size": 25},
                        {"id": "1B", "name": "1º ESO B", "size": 24}],
        "rooms": [{"id": "LAB1", "name": "Laboratorio 1", "capacity": 30, "type": "lab"}],
        "subjects": [{"id": "MAT", "name": "Matemáticas"}],
        "lessons": [
          {"id": "L1", "subjectId": "MAT", "teacherIds": ["T1"], "studentSetIds": ["1A"],
           "sessionLengths": [1], "roomType": "lab"},
          {"id": "L2", "subjectId": "MAT", "teacherIds": ["T1"], "studentSetIds": ["1B"],
           "sessionLengths": [1]}
        ]
      }
      """;

  /** Ana teaches six periods and is available in five. */
  static final String OVERLOADED_TEACHER =
      PROBLEM.replace("\"sessionLengths\": [1]}", "\"sessionLengths\": [1, 1, 1, 1, 1]}");

  static final String OVERLOAD_FINDINGS =
      """
      [{"check": "TEACHER_OVERLOAD", "teacherIds": ["T1"], "studentSetIds": [], "roomIds": [],
        "lessonIds": [], "blockIds": [], "sessions": [], "roomType": null, "required": 6,
        "available": 5, "slot": null}]
      """;

  private final HttpClient client = HttpClient.newHttpClient();

  @LocalServerPort private int port;

  HttpResponse<String> get(String path) throws IOException, InterruptedException {
    return send(request(path).GET());
  }

  HttpResponse<String> post(String path, String body) throws IOException, InterruptedException {
    return send(json(path).POST(BodyPublishers.ofString(body)));
  }

  HttpResponse<String> put(String path, String body) throws IOException, InterruptedException {
    return send(json(path).PUT(BodyPublishers.ofString(body)));
  }

  HttpResponse<String> delete(String path) throws IOException, InterruptedException {
    return send(request(path).DELETE());
  }

  HttpRequest.Builder request(String path) {
    return HttpRequest.newBuilder(URI.create("http://localhost:" + port + path))
        .timeout(Duration.ofSeconds(30));
  }

  private HttpRequest.Builder json(String path) {
    return request(path).header("Content-Type", "application/json");
  }

  HttpResponse<String> send(HttpRequest.Builder request) throws IOException, InterruptedException {
    return client.send(request.build(), BodyHandlers.ofString());
  }

  static JsonNode tree(HttpResponse<String> response) {
    return JSON.readTree(response.body());
  }

  String importProblem() throws IOException, InterruptedException {
    return tree(post("/api/problems", PROBLEM)).get("id").asString();
  }

  int problemCount() throws IOException, InterruptedException {
    return tree(get("/api/problems")).size();
  }
}
