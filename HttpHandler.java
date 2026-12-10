import java.io.BufferedInputStream;
import java.io.ByteArrayOutputStream;
import java.io.FileNotFoundException;
import java.io.FileReader;
import java.io.IOException;
import java.io.InputStream;
import java.io.OutputStream;
import java.net.SocketTimeoutException;
import java.net.URLDecoder;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.security.MessageDigest;
import java.security.NoSuchAlgorithmException;
import java.util.Arrays;
import java.util.Base64;

/**
 * HttpHandler
 */
class HttpHandler {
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
   * Fill HTTP header and content properly
   * 
   * @return true if read was successful and conform to our game
   */
  public Boolean nextRequest(InputStream inStream) {
    String request = "";

    // bufStream not in try-with-resource, it would close the socket connection
    BufferedInputStream bufStream = new BufferedInputStream(inStream);

    try (ByteArrayOutputStream byteArray = new ByteArrayOutputStream()) {
      int byteData;
      Boolean stillHeader = true;
      while (stillHeader && ((byteData = bufStream.read()) != -1)) {
        if (byteData == '\r') {
          bufStream.mark(3);
          byte[] test = bufStream.readNBytes(3);
          if (test.length != 3) {
            System.err.println("Error checking line return in http header");
            return false;
          }

          byte[] endHeaders = { '\n', '\r', '\n' };
          if (Arrays.equals(test, endHeaders)) {
            request = byteArray.toString(StandardCharsets.UTF_8);
            stillHeader = false; // end of headers
          } else { // end of line
            request = byteArray.toString(StandardCharsets.UTF_8);
            byteArray.reset(); // reset the byte array
            bufStream.reset(); // reset to first '\r'
            bufStream.read(); // skip the '\n'
          }
        } else {
          byteArray.write(byteData);
          continue; // Fill in the byteArray until end of line
        }

        String[] words = request.split(" ");

        if (words[0].equals("GET")) { // handle GET request
          httpMethod = words[0];
          httpPath = words[1];
        } else if (words[0].equals("POST")) { // handle POST request
          httpMethod = words[0];
        } else if (words[0].regionMatches(true, 0, "Cookie:", 0, 7)) {
          int parsed = parseSessionCookie(request.substring(request.indexOf(':') + 1));
          if (parsed != -1)
            httpCookie = parsed;
        } else if (words[0].regionMatches(true, 0, "Content-Length:", 0, 15)) {
          try {
            httpContentLength = Integer.parseInt(words[1]);
          } catch (NumberFormatException e) {
            System.err.println("Invalid content length" + e.getMessage());
          }
        } else if (words[0].regionMatches(true, 0, "Sec-WebSocket-Key:", 0, 18)) {
          httpWsKey = words[1];
        }
        System.out.println(request);
      }

      if (httpContentLength != 0) {
        byte[] raw = new byte[httpContentLength];
        int total = 0;
        int read;
        while (total < httpContentLength
            && (read = bufStream.read(raw, total, httpContentLength - total)) != -1) {
          total += read;
        }
        if (total != httpContentLength) {
          System.err
              .println("Error reading http payload, Content-Length = " + httpContentLength + ", total read = " + total);
          return false;
        }
        httpPayload = new String(raw, 0, total, StandardCharsets.UTF_8);
        httpPayload = URLDecoder.decode(httpPayload, StandardCharsets.UTF_8);
        System.out.println(httpPayload);
      }

      return true;
    } catch (

    SocketTimeoutException e) {
      System.err.println("Client inactive for too long, deconnexion");
      return false;
    } catch (IOException e) {
      System.err.println("Error reading InputStream" + e.getMessage());
      return false;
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

    } catch (FileNotFoundException e) {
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

  private String escapeHtml(String html) {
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
