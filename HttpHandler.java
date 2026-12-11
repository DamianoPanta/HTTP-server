import java.io.BufferedInputStream;
import java.io.ByteArrayOutputStream;
import java.io.IOException;
import java.io.InputStream;
import java.io.OutputStream;
import java.net.SocketTimeoutException;
import java.net.URLDecoder;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.NoSuchFileException;
import java.nio.file.Path;
import java.security.MessageDigest;
import java.security.NoSuchAlgorithmException;
import java.util.Base64;

/**
 * HttpHandler
 */
class HttpHandler {

  /** Results of HTTP parsing, used by Worker to choose the correction action */
  public enum RequestResult {
    OK, // 200
    BAD_REQUEST, // 400
    HTTP_VERSION_NOT_SUPPORTED, // 505
    METHOD_NOT_ALLOWED, // 405
    LENGTH_REQUIRED, // 411
    NOT_IMPLEMENTED, // 501
    IO_ERROR // socket closed / timeout : send nothing
  }

  private static final int MAX_HEADER_LINE_LENGTH = 8192;
  private static final int MAX_CONTENT_LENGTH = 1024;

  private String httpMethod = "";
  private String httpPath = "";
  private int httpContentLength = 0;
  private String httpPayload = "";
  private int httpCookie = -1;
  private String httpWsKey = "";
  static final String CRLF = "\r\n";

  public String getMethod() {
    return httpMethod;
  }

  public String getPath() {
    return httpPath;
  }

  public int getCookie() {
    return httpCookie;
  }

  public String getPayload() {
    return httpPayload;
  }

  public String getHttpWsKey() {
    return httpWsKey;
  }

  /**
   * Read HTTP request.
   */
  public RequestResult nextRequest(InputStream inStream) {
    BufferedInputStream bufStream = new BufferedInputStream(inStream);

    try {
      // Request line
      String requestLine = readLine(bufStream);
      if (requestLine == null)
        return RequestResult.IO_ERROR; // should not happen

      String[] parts = requestLine.trim().split("\\s+"); // split the request line on any whitespace and groups
                                                         // consecutive ones so no empty tokens
      if (parts.length != 3) // should be method path http_version
        return RequestResult.BAD_REQUEST;

      httpMethod = parts[0];
      httpPath = parts[1];
      String version = parts[2];

      // not supported version
      if (!version.equals("HTTP/1.1"))
        return RequestResult.HTTP_VERSION_NOT_SUPPORTED;

      // not supported method
      if (!httpMethod.equals("GET") && !httpMethod.equals("POST")) {
        if (isKnownButUnsupportedMethod(httpMethod))
          return RequestResult.METHOD_NOT_ALLOWED;
        return RequestResult.NOT_IMPLEMENTED;
      }

      // parse headers
      boolean hasContentLength = false;
      String line;
      while ((line = readLine(bufStream)) != null) {
        if (line.isEmpty())
          break; // blank line = end of headers

        int colon = line.indexOf(':'); // cookie syntax is Cookie: value
        if (colon < 0)
          return RequestResult.BAD_REQUEST;

        String name = line.substring(0, colon).trim(); // before :
        String value = line.substring(colon + 1).trim(); // after :

        if (name.equalsIgnoreCase("Cookie")) { // HTTP standard allow any case
          int parsed = parseSessionCookie(value);
          if (parsed != -1)
            httpCookie = parsed;
        } else if (name.equalsIgnoreCase("Content-Length")) {
          try {
            httpContentLength = Integer.parseInt(value);
            if (httpContentLength < 0 || httpContentLength > MAX_CONTENT_LENGTH)
              return RequestResult.BAD_REQUEST;
            hasContentLength = true;
          } catch (NumberFormatException e) {
            return RequestResult.BAD_REQUEST;
          }
        } else if (name.equalsIgnoreCase("Sec-WebSocket-Key")) {
          httpWsKey = value;
        }
      }
      if (line == null)
        return RequestResult.IO_ERROR;

      // POST whitout Content-Length → 411
      if (httpMethod.equals("POST") && !hasContentLength)
        return RequestResult.LENGTH_REQUIRED;

      // payload only for POST
      if (httpMethod.equals("POST") && httpContentLength > 0) {
        byte[] raw = new byte[httpContentLength];
        int total = 0, read;
        while (total < httpContentLength
            && (read = bufStream.read(raw, total, httpContentLength - total)) != -1) {
          total += read;
        }
        if (total != httpContentLength)
          return RequestResult.IO_ERROR;
        httpPayload = new String(raw, 0, total, StandardCharsets.UTF_8);
        httpPayload = URLDecoder.decode(httpPayload, StandardCharsets.UTF_8);
        System.out.println(httpPayload);
      }

      return RequestResult.OK;

    } catch (SocketTimeoutException e) {
      System.err.println("Client inactive for too long, disconnection");
      return RequestResult.IO_ERROR;
    } catch (IOException e) {
      System.err.println("Error reading InputStream: " + e.getMessage());
      return RequestResult.IO_ERROR;
    }
  }

  /**
   * Read a header line until new line character
   */
  private String readLine(BufferedInputStream in) throws IOException {
    ByteArrayOutputStream buf = new ByteArrayOutputStream();
    int b;
    while ((b = in.read()) != -1) {
      if (b == '\r') {
        in.mark(1);
        int next = in.read();
        if (next == '\n' || next == -1)
          return buf.toString(StandardCharsets.UTF_8);
        in.reset();
        buf.write('\r');
      } else if (b == '\n') {
        return buf.toString(StandardCharsets.UTF_8);
      } else {
        buf.write(b);
      }
      if (buf.size() > MAX_HEADER_LINE_LENGTH)
        throw new IOException("HTTP header line too long");
    }
    return buf.size() == 0 ? null : buf.toString(StandardCharsets.UTF_8);
  }

  private static boolean isKnownButUnsupportedMethod(String method) {
    switch (method) {
      case "HEAD":
      case "PUT":
      case "DELETE":
      case "OPTIONS":
      case "TRACE":
      case "CONNECT":
      case "PATCH":
        return true;
      default:
        return false;
    }
  }

  /** Send an error page based on status code */
  public void sendError(OutputStream outStream, int statusCode, String reason, String detail) {
    // simple html page
    String html = "<!DOCTYPE html>\n"
        + "<html lang=\"en\"><head><meta charset=\"UTF-8\">"
        + "<title>Blackjack</title></head><body>"
        + "<h1>" + statusCode + " " + reason + "</h1>"
        + "<p>" + escapeHtml(detail) + "</p>"
        + "</body></html>\n";
    byte[] body = html.getBytes(StandardCharsets.UTF_8);

    StringBuilder header = new StringBuilder();
    header.append("HTTP/1.1 ").append(statusCode).append(' ').append(reason).append(CRLF)
        .append("Content-Type: text/html; charset=utf-8").append(CRLF)
        .append("Content-Length: ").append(body.length).append(CRLF)
        .append("Connection: close").append(CRLF);
    if (statusCode == 405)
      header.append("Allow: GET, POST").append(CRLF);
    header.append(CRLF);

    try {
      outStream.write(header.toString().getBytes(StandardCharsets.UTF_8));
      outStream.write(body);
      outStream.flush();
    } catch (IOException e) {
      System.err.println("Error sending error response: " + e.getMessage());
    }
  }

  public void redirection(OutputStream outStream, String location) {
    String header = "HTTP/1.1 303 See Other" + CRLF +
        "Location: " + location + CRLF +
        "Connection: close" + CRLF + // no keep alive
        CRLF;

    try {
      outStream.write(header.getBytes());
      outStream.flush();
    } catch (IOException e) {
      System.err.println("Error sending redirection" + e.getMessage());
    }
  }

  /**
   * @param outStream OutputStream of the socket
   * @param clientKey Key received from client, the function compute the server
   *                  key
   */
  public Boolean upgradeConnection(OutputStream outStream, String clientKey) {
    final String MAGIC_KEY = "258EAFA5-E914-47DA-95CA-C5AB0DC85B11";
    String combined = clientKey + MAGIC_KEY;
    String serverKey;

    // Hash the combined string using SHA-1
    try {
      MessageDigest sha1 = MessageDigest.getInstance("SHA-1");
      byte[] hashBytes = sha1.digest(combined.getBytes(StandardCharsets.US_ASCII));
      sha1.reset();

      // Base64 encode the hash result
      serverKey = Base64.getEncoder().encodeToString(hashBytes);
    } catch (NoSuchAlgorithmException e) {
      System.err.println("Websocket server key hashing error");
      return false;
    }

    String header = "HTTP/1.1 101 Switching Protocols" + CRLF +
        "Connection: Upgrade" + CRLF +
        "Upgrade: websocket" + CRLF +
        "Sec-WebSocket-Accept: " + serverKey + CRLF +
        CRLF;

    try {
      outStream.write(header.getBytes());
      outStream.flush();
    } catch (IOException e) {
      System.err.println("Error sending redirection" + e.getMessage());
      return false;
    }

    return true;
  }

  public void sendWebPage(OutputStream outStream, String filePath,
      String responseStatusCode, String contentType, int sessionId) {
    try {
      // read file and replace potential placeholder
      String html = Files.readString(Path.of(filePath), StandardCharsets.UTF_8);
      Session s = SessionHandler.getSession(sessionId);
      String name = (s != null) ? s.getSessionName() : "";
      html = html.replace("{{SESSION_NAME}}", escapeHtml(name));

      // use bytes for the rest
      byte[] htmlBytes = html.getBytes(StandardCharsets.UTF_8);

      // headers
      StringBuilder header = new StringBuilder();
      header.append("HTTP/1.1 ").append(responseStatusCode).append(CRLF)
          .append("Content-Type: ").append(contentType).append("; charset=utf-8").append(CRLF)
          .append("Transfer-Encoding: chunked").append(CRLF)
          .append("Connection: close").append(CRLF);
      if (sessionId != -1) {
        header.append("Set-Cookie: SESSID=").append(sessionId)
            .append("; path=/; Max-Age=600; HttpOnly").append(CRLF);
      }
      header.append(CRLF);
      outStream.write(header.toString().getBytes(StandardCharsets.UTF_8));

      // send with chunked encoding
      final int CHUNK_SIZE = 128;
      int offset = 0;
      while (offset < htmlBytes.length) {
        int len = Math.min(CHUNK_SIZE, htmlBytes.length - offset);

        // send size in hexa
        outStream.write((Integer.toHexString(len) + CRLF)
            .getBytes(StandardCharsets.US_ASCII));

        outStream.write(htmlBytes, offset, len);

        outStream.write(CRLF.getBytes(StandardCharsets.US_ASCII));

        offset += len;
      }

      // end of chunked encoding
      outStream.write(("0" + CRLF + CRLF).getBytes(StandardCharsets.US_ASCII));
      outStream.flush();

    } catch (NoSuchFileException e) {
      System.err.println("File " + filePath + " not found: " + e.getMessage());
    } catch (IOException e) {
      System.err.println("Error sending " + filePath + ": " + e.getMessage());
    }
  }

  public void sendCard(OutputStream outStream, String filePath) {
    try {
      byte[] data = Files.readAllBytes(Path.of(filePath));
      String header = "HTTP/1.1 200 OK" + CRLF +
          "Content-Type: image/png" + CRLF +
          "Content-Length: " + data.length + CRLF +
          "Connection: close" + CRLF +
          CRLF;

      outStream.write(header.getBytes(StandardCharsets.UTF_8));
      outStream.write(data);
      outStream.flush();
    } catch (IOException e) {
      System.err.println("Error reading card image " + e.getMessage());
    }
  }

  private int parseSessionCookie(String cookieHeader) {
    if (cookieHeader == null)
      return -1;
    for (String pair : cookieHeader.split(";")) {
      String kv = pair.trim();
      int eq = kv.indexOf('=');
      if (eq <= 0) // pas de '=' ou nom vide
        continue;
      if (!kv.substring(0, eq).trim().equals("SESSID")) // nom sensible à la casse
        continue;
      try {
        return Integer.parseInt(kv.substring(eq + 1).trim());
      } catch (NumberFormatException e) {
        System.err.println("Invalid SESSID cookie value: " + e.getMessage());
        return -1;
      }
    }
    return -1;
  }

  public static String escapeHtml(String html) {
    if (html == null)
      return "";
    StringBuilder sb = new StringBuilder(html.length());
    for (char c : html.toCharArray()) {
      switch (c) {
        case '&' -> sb.append("&amp;");
        case '<' -> sb.append("&lt;");
        case '>' -> sb.append("&gt;");
        case '"' -> sb.append("&quot;");
        case '\'' -> sb.append("&#39;");
        default -> sb.append(c);
      }
    }
    return sb.toString();
  }
}
