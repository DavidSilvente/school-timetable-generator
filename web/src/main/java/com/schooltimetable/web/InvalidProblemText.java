package com.schooltimetable.web;

import com.schooltimetable.engine.model.InvalidProblemException;
import java.util.Map;

/** Why the engine rejects a Problem, in Spanish. */
final class InvalidProblemText {

  private InvalidProblemText() {}

  static String of(InvalidProblemException error) {
    Map<String, Object> p = error.params();
    Object id = p.get("id");
    return switch (error.code()) {
      case TIME_GRID_NO_DAYS -> "Rejilla horaria: no hay ningún día.";
      case TIME_GRID_NO_PERIODS -> "Rejilla horaria: no hay ningún periodo.";
      case DUPLICATE_ID ->
          "%s %s: el identificador está repetido.".formatted(noun(p.get("kind")), id);
      case TEACHER_SLOT_OUTSIDE_GRID ->
          "Profesor %s: la franja (%s) está fuera de la rejilla horaria.".formatted(id, slot(p));
      case STUDENT_SET_SIZE_NOT_POSITIVE ->
          "Grupo %s: el tamaño debe ser mayor que cero.".formatted(id);
      case STUDENT_SET_UNKNOWN_PARENT ->
          "Subgrupo %s: el grupo padre «%s» no existe.".formatted(id, p.get("parentId"));
      case STUDENT_SET_PARENT_IS_SUBGROUP ->
          "Subgrupo %s: el grupo padre «%s» es un subgrupo.".formatted(id, p.get("parentId"));
      case STUDENT_SET_BLANK_DIVISION -> "Subgrupo %s: falta la división.".formatted(id);
      case STUDENT_SET_LARGER_THAN_PARENT ->
          "Subgrupo %s: tiene más alumnos que su grupo «%s».".formatted(id, p.get("parentId"));
      case ROOM_CAPACITY_NOT_POSITIVE ->
          "Aula %s: la capacidad debe ser mayor que cero.".formatted(id);
      case ROOM_BLANK_TYPE -> "Aula %s: el tipo de aula está vacío.".formatted(id);
      case LESSON_UNKNOWN_SUBJECT ->
          "Carga %s: la materia «%s» no existe.".formatted(id, p.get("subjectId"));
      case LESSON_NO_TEACHER -> "Carga %s: no tiene ningún profesor.".formatted(id);
      case LESSON_UNKNOWN_TEACHER ->
          "Carga %s: el profesor «%s» no existe.".formatted(id, p.get("teacherId"));
      case LESSON_REPEATED_TEACHER ->
          "Carga %s: el profesor «%s» está repetido.".formatted(id, p.get("teacherId"));
      case LESSON_NO_STUDENT_SET -> "Carga %s: no tiene ningún grupo.".formatted(id);
      case LESSON_UNKNOWN_STUDENT_SET ->
          "Carga %s: el grupo «%s» no existe.".formatted(id, p.get("studentSetId"));
      case LESSON_OVERLAPPING_STUDENT_SETS ->
          "Carga %s: los grupos «%s» y «%s» se solapan."
              .formatted(id, p.get("studentSetId"), p.get("otherStudentSetId"));
      case LESSON_NO_SESSION -> "Carga %s: no tiene ninguna sesión.".formatted(id);
      case LESSON_INVALID_SESSION_LENGTH ->
          "Carga %s: la duración de sesión %s no es válida; debe ser 1 o 2."
              .formatted(id, p.get("length"));
      case LESSON_BLANK_ROOM_TYPE -> "Carga %s: el tipo de aula está vacío.".formatted(id);
      case BLOCK_TOO_FEW_LESSONS -> "Bloque %s: debe tener al menos 2 cargas.".formatted(id);
      case BLOCK_UNKNOWN_LESSON ->
          "Bloque %s: la carga «%s» no existe.".formatted(id, p.get("lessonId"));
      case BLOCK_LESSON_IN_ANOTHER_BLOCK ->
          "Bloque %s: la carga «%s» ya está en un bloque.".formatted(id, p.get("lessonId"));
      case BLOCK_SESSION_LENGTHS_DIFFER ->
          "Bloque %s: la duración de las sesiones de la carga «%s» no coincide con la de las demás."
              .formatted(id, p.get("lessonId"));
      case PIN_UNKNOWN_SESSION -> pin(p) + "la sesión no existe.";
      case PIN_DUPLICATE -> pin(p) + "hay dos bloqueos para la misma sesión.";
      case PIN_START_OUTSIDE_GRID ->
          pin(p) + "el inicio (%s) está fuera de la rejilla horaria.".formatted(slot(p));
      case PIN_UNKNOWN_ROOM -> pin(p) + "el aula «%s» no existe.".formatted(p.get("roomId"));
      case PIN_ROOM_WITHOUT_ROOM_TYPE ->
          pin(p)
              + "se fija el aula «%s», pero la carga no requiere tipo de aula."
                  .formatted(p.get("roomId"));
      case SPREAD_RULE_UNKNOWN_LESSON ->
          "Regla de reparto %s: la carga «%s» no existe.".formatted(id, p.get("lessonId"));
      case SPREAD_RULE_REPEATED_LESSON ->
          "Regla de reparto %s: la carga «%s» está repetida.".formatted(id, p.get("lessonId"));
      case SPREAD_RULE_DAY_OUTSIDE_GRID ->
          "Regla de reparto %s: el día %d está fuera de la rejilla horaria."
              .formatted(id, (int) p.get("day") + 1);
      case UNKNOWN_STUDENT_SET -> "El grupo «%s» no existe.".formatted(p.get("studentSetId"));
      case SOFT_WEIGHTS_NEGATIVE -> "Los pesos no pueden ser negativos.";
    };
  }

  private static String noun(Object kind) {
    return switch ((String) kind) {
      case "Teacher" -> "Profesor";
      case "Student set" -> "Grupo";
      case "Room" -> "Aula";
      case "Subject" -> "Materia";
      case "Lesson" -> "Carga";
      case "Block" -> "Bloque";
      case "Spread rule" -> "Regla de reparto";
      default -> throw new IllegalStateException("Unknown entity kind " + kind);
    };
  }

  /** Days and Periods count from 1 for the user. */
  private static String slot(Map<String, Object> params) {
    return "día %d, periodo %d"
        .formatted((int) params.get("day") + 1, (int) params.get("period") + 1);
  }

  private static String pin(Map<String, Object> params) {
    return "Bloqueo de la sesión %d de la carga %s: "
        .formatted((int) params.get("index") + 1, params.get("lessonId"));
  }
}
