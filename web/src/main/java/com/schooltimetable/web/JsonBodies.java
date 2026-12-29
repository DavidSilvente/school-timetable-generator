package com.schooltimetable.web;

import java.nio.ByteBuffer;
import java.nio.charset.CharacterCodingException;
import java.nio.charset.StandardCharsets;
import java.util.stream.Collectors;
import org.springframework.stereotype.Component;
import tools.jackson.core.JacksonException;
import tools.jackson.core.TokenStreamLocation;
import tools.jackson.core.exc.StreamReadException;
import tools.jackson.databind.DeserializationFeature;
import tools.jackson.databind.exc.UnrecognizedPropertyException;
import tools.jackson.databind.json.JsonMapper;

/** Strict reading of request bodies, locating errors by line and column. */
@Component
class JsonBodies {

  private final JsonMapper mapper =
      JsonMapper.builder()
          .enable(DeserializationFeature.FAIL_ON_UNKNOWN_PROPERTIES)
          .disable(DeserializationFeature.ACCEPT_FLOAT_AS_INT)
          .build();

  <T> T read(byte[] body, Class<T> type) {
    T value;
    try {
      value = mapper.readValue(text(body), type);
    } catch (JacksonException e) {
      throw ApiErrors.invalidDocument(describe(e));
    }
    if (value == null) {
      throw ApiErrors.invalidDocument("El documento está vacío.");
    }
    return value;
  }

  <T> T readStored(String document, Class<T> type) {
    return mapper.readValue(document, type);
  }

  String write(Object value) {
    return mapper.writeValueAsString(value);
  }

  private static String text(byte[] body) {
    try {
      return utf8(body);
    } catch (CharacterCodingException e) {
      throw ApiErrors.invalidDocument("El documento no está codificado en UTF-8.", e);
    }
  }

  /** Strict UTF-8 text without its byte order mark. */
  static String utf8(byte[] bytes) throws CharacterCodingException {
    String text = StandardCharsets.UTF_8.newDecoder().decode(ByteBuffer.wrap(bytes)).toString();
    return text.startsWith("\uFEFF") ? text.substring(1) : text;
  }

  private static String describe(JacksonException e) {
    TokenStreamLocation location = e.getLocation();
    String where =
        location == null || location.getLineNr() < 1
            ? "en la línea 1, columna 1"
            : "en la línea %d, columna %d"
                .formatted(location.getLineNr(), Math.max(location.getColumnNr(), 1));
    if (e instanceof StreamReadException) {
      return "JSON mal formado " + where + ".";
    }
    if (e instanceof UnrecognizedPropertyException unknown) {
      return "Campo desconocido «%s» %s.".formatted(unknown.getPropertyName(), where);
    }
    String field =
        e.getPath().stream()
            .map(r ->
                r.getPropertyName() == null ? "[" + r.getIndex() + "]" : "." + r.getPropertyName())
            .collect(Collectors.joining());
    if (field.isEmpty()) {
      return "JSON mal formado o incompleto " + where + ".";
    }
    return "Valor no válido %s (campo %s).".formatted(where, field.substring(1));
  }
}
