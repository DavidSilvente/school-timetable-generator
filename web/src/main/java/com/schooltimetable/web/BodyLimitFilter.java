package com.schooltimetable.web;

import jakarta.servlet.FilterChain;
import jakarta.servlet.ReadListener;
import jakarta.servlet.ServletException;
import jakarta.servlet.ServletInputStream;
import jakarta.servlet.http.HttpServletRequest;
import jakarta.servlet.http.HttpServletRequestWrapper;
import jakarta.servlet.http.HttpServletResponse;
import java.io.ByteArrayInputStream;
import java.io.IOException;
import java.util.Locale;
import org.springframework.web.filter.OncePerRequestFilter;
import org.springframework.web.servlet.HandlerExceptionResolver;

/**
 * Rejects a request body over 5 MB before anything parses it. Tomcat holds a declared length to
 * what it declares; a chunked body has to be read to know its size.
 */
class BodyLimitFilter extends OncePerRequestFilter {

  private static final int LIMIT = 5 * 1024 * 1024;

  /**
   * How much of a rejected body is read so the client gets the answer: an oversized file picked by
   * mistake, not an endless sender, which gets a closed connection.
   */
  private static final long DRAINED = 64L * 1024 * 1024;

  private final HandlerExceptionResolver errors;

  BodyLimitFilter(HandlerExceptionResolver errors) {
    this.errors = errors;
  }

  @Override
  protected void doFilterInternal(
      HttpServletRequest request, HttpServletResponse response, FilterChain chain)
      throws ServletException, IOException {
    long declared = request.getContentLengthLong();
    if (declared > LIMIT) {
      reject(request, response);
    } else if (declared >= 0 || isMultipart(request)) {
      // A chunked multipart body is bounded by the multipart limits: Tomcat reads its parts from
      // the original request, so a buffered copy would leave them empty.
      chain.doFilter(request, response);
    } else {
      byte[] body = request.getInputStream().readNBytes(LIMIT + 1);
      if (body.length > LIMIT) {
        reject(request, response);
      } else {
        chain.doFilter(new Buffered(request, body), response);
      }
    }
  }

  private void reject(HttpServletRequest request, HttpServletResponse response) throws IOException {
    // A client still sending would get a reset connection instead of the answer.
    long skipped = request.getInputStream().skip(DRAINED);
    if (skipped >= DRAINED) {
      response.setHeader("Connection", "close");
    }
    errors.resolveException(request, response, null, ApiErrors.tooLarge());
  }

  private static boolean isMultipart(HttpServletRequest request) {
    String type = request.getContentType();
    return type != null && type.toLowerCase(Locale.ROOT).startsWith("multipart/");
  }

  /** The request with its body already read. */
  private static final class Buffered extends HttpServletRequestWrapper {

    private final ServletInputStream stream;

    Buffered(HttpServletRequest request, byte[] body) {
      super(request);
      ByteArrayInputStream bytes = new ByteArrayInputStream(body);
      this.stream =
          new ServletInputStream() {
            @Override
            public int read() {
              return bytes.read();
            }

            @Override
            public int read(byte[] target, int offset, int length) {
              return bytes.read(target, offset, length);
            }

            @Override
            public boolean isFinished() {
              return bytes.available() == 0;
            }

            @Override
            public boolean isReady() {
              return true;
            }

            @Override
            public void setReadListener(ReadListener listener) {
              throw new IllegalStateException("The body is already read.");
            }
          };
    }

    @Override
    public ServletInputStream getInputStream() {
      return stream;
    }
  }
}
