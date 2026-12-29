package com.schooltimetable.web;

import java.util.UUID;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.beans.TypeMismatchException;
import org.springframework.http.HttpHeaders;
import org.springframework.http.HttpStatus;
import org.springframework.http.HttpStatusCode;
import org.springframework.http.MediaType;
import org.springframework.http.ProblemDetail;
import org.springframework.http.ResponseEntity;
import org.springframework.web.ErrorResponseException;
import org.springframework.web.HttpMediaTypeNotSupportedException;
import org.springframework.web.bind.annotation.ExceptionHandler;
import org.springframework.web.bind.annotation.RestControllerAdvice;
import org.springframework.web.context.request.WebRequest;
import org.springframework.web.multipart.MultipartException;
import org.springframework.web.servlet.mvc.method.annotation.ResponseEntityExceptionHandler;

/** Puts the framework's own errors in Spanish too. */
@RestControllerAdvice
class ApiExceptionHandler extends ResponseEntityExceptionHandler {

  private static final Logger LOG = LoggerFactory.getLogger(ApiExceptionHandler.class);

  /** An id that is not a UUID names nothing. */
  @Override
  protected ResponseEntity<Object> handleTypeMismatch(
      TypeMismatchException ex, HttpHeaders headers, HttpStatusCode status, WebRequest request) {
    var error =
        UUID.class.equals(ex.getRequiredType())
            ? ApiErrors.notFound("No existe el recurso " + ex.getValue() + ".")
            : ApiErrors.badRequest("Valor no válido: " + ex.getValue() + ".");
    return super.handleExceptionInternal(
        ex, error.getBody(), headers, error.getStatusCode(), request);
  }

  @Override
  protected ResponseEntity<Object> handleExceptionInternal(
      Exception ex, Object body, HttpHeaders headers, HttpStatusCode status, WebRequest request) {
    if (ex instanceof ErrorResponseException) {
      return super.handleExceptionInternal(ex, body, headers, status, request);
    }
    ProblemDetail problem =
        switch (HttpStatus.valueOf(status.value())) {
          case NOT_FOUND -> spanish(status, "No encontrado", "La ruta no existe.");
          case METHOD_NOT_ALLOWED ->
              spanish(status, "Método no admitido", "La ruta no admite ese método.");
          case UNSUPPORTED_MEDIA_TYPE ->
              spanish(
                  status,
                  "Tipo de contenido no admitido",
                  ex instanceof HttpMediaTypeNotSupportedException unsupported
                          && unsupported
                              .getSupportedMediaTypes()
                              .contains(MediaType.MULTIPART_FORM_DATA)
                      ? "El cuerpo debe enviarse como application/json o multipart/form-data."
                      : "El cuerpo debe enviarse como application/json.");
          case CONTENT_TOO_LARGE ->
              spanish(
                  status,
                  "Petición demasiado grande",
                  "La petición supera el tamaño máximo de 5 MB.");
          case NOT_ACCEPTABLE ->
              spanish(status, "Formato no disponible", "La respuesta solo está en JSON.");
          default ->
              status.is5xxServerError()
                  ? spanish(status, "Error interno", "No se ha podido completar la petición.")
                  : spanish(status, "Petición no válida", "La petición no se puede procesar.");
        };
    return super.handleExceptionInternal(ex, problem, headers, status, request);
  }

  /** A multipart body that cannot be read. */
  @ExceptionHandler(MultipartException.class)
  ResponseEntity<Object> handleUnreadableMultipart(MultipartException ex, WebRequest request) {
    return handleExceptionInternal(ex, null, new HttpHeaders(), HttpStatus.BAD_REQUEST, request);
  }

  @ExceptionHandler(RuntimeException.class)
  ResponseEntity<Object> handleUnexpected(RuntimeException ex, WebRequest request) {
    LOG.error("Unexpected error", ex);
    return handleExceptionInternal(
        ex, null, new HttpHeaders(), HttpStatus.INTERNAL_SERVER_ERROR, request);
  }

  private static ProblemDetail spanish(HttpStatusCode status, String title, String detail) {
    ProblemDetail problem = ProblemDetail.forStatusAndDetail(status, detail);
    problem.setTitle(title);
    return problem;
  }
}
