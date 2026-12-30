package com.schooltimetable.engine.xhstt;

/** A rejected XHSTT document or solution; the message names the offending element. */
public final class XhsttFormatException extends IllegalArgumentException {

  private static final long serialVersionUID = 1L;

  XhsttFormatException(String message) {
    super(message);
  }

  XhsttFormatException(String message, Throwable cause) {
    super(message, cause);
  }
}
