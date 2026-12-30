package com.schooltimetable.web;

import com.schooltimetable.engine.model.InvalidProblemException;
import com.schooltimetable.engine.validation.Finding;
import java.util.List;
import org.springframework.http.HttpStatus;
import org.springframework.http.ProblemDetail;
import org.springframework.web.ErrorResponseException;

/** The errors of the API as Problem Details with Spanish text. */
final class ApiErrors {

  private ApiErrors() {}

  static ErrorResponseException notFound(String detail) {
    return error(HttpStatus.NOT_FOUND, "No encontrado", detail, null);
  }

  static ErrorResponseException invalidDocument(String detail) {
    return invalidDocument(detail, null);
  }

  static ErrorResponseException invalidDocument(String detail, Throwable cause) {
    return error(HttpStatus.BAD_REQUEST, "Documento no válido", detail, cause);
  }

  /**
   * A document the engine model cannot be built from. A rejection by the engine also carries its
   * code and parameters.
   *
   * @param where the file and line of the error, or empty
   */
  static ErrorResponseException invalidProblem(String where, IllegalArgumentException cause) {
    if (!(cause instanceof InvalidProblemException rejected)) {
      return invalidDocument(where + cause.getMessage(), cause);
    }
    ErrorResponseException error = invalidDocument(where + InvalidProblemText.of(rejected), cause);
    error.getBody().setProperty("code", rejected.code());
    error.getBody().setProperty("params", rejected.params());
    return error;
  }

  static ErrorResponseException badRequest(String detail) {
    return error(HttpStatus.BAD_REQUEST, "Petición no válida", detail, null);
  }

  static ErrorResponseException forbidden(String detail) {
    return error(HttpStatus.FORBIDDEN, "Prohibido", detail, null);
  }

  static ErrorResponseException conflict(String detail) {
    return error(HttpStatus.CONFLICT, "Conflicto", detail, null);
  }

  static ErrorResponseException tooLarge() {
    return error(
        HttpStatus.CONTENT_TOO_LARGE,
        "Petición demasiado grande",
        "La petición supera el tamaño máximo de 5 MB.",
        null);
  }

  static ErrorResponseException queueFull() {
    return error(
        HttpStatus.TOO_MANY_REQUESTS,
        "Demasiadas peticiones",
        "Hay demasiadas resoluciones en espera. Inténtalo más tarde.",
        null);
  }

  static ErrorResponseException unsolvable(List<Finding> findings) {
    ErrorResponseException error =
        error(
            HttpStatus.UNPROCESSABLE_CONTENT,
            "El problema no se puede resolver",
            "Hay comprobaciones que fallan.",
            null);
    error.getBody().setProperty("findings", findings);
    return error;
  }

  private static ErrorResponseException error(
      HttpStatus status, String title, String detail, Throwable cause) {
    ProblemDetail problem = ProblemDetail.forStatusAndDetail(status, detail);
    problem.setTitle(title);
    return new ErrorResponseException(status, problem, cause);
  }
}
