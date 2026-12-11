import java.io.IOException;
import java.io.InputStream;
import java.io.OutputStream;
import java.net.Socket;
import java.net.SocketException;

/**
 * Worker
 */
class Worker implements Runnable {
  private static final int HTTP_TIMEOUT_MS = 30_000; // avoid zombie reading

  private HttpHandler httpHandler;
  private Socket socket;
  private InputStream inStream;
  private OutputStream outStream;

  public Worker(Socket socket) {
    this.socket = socket;
    httpHandler = new HttpHandler();
    try {
      socket.setSoTimeout(HTTP_TIMEOUT_MS);
      inStream = socket.getInputStream();
      outStream = socket.getOutputStream();
    } catch (Exception e) {
      System.err.println("Error initializing worker: " + e.getMessage());
    }
  }

  @Override
  public void run() {
    System.out.println("Worker started for " + socket.getRemoteSocketAddress());

    boolean keepSocketOpen = false; // true after a successful web socket upgrade
    try {
      HttpHandler.RequestResult result = httpHandler.nextRequest(inStream);
      if (result != HttpHandler.RequestResult.OK) {
        handleParseError(result);
        return;
      }

      int sessionId = httpHandler.getCookie();
      Session session = (sessionId != -1) ? SessionHandler.getSession(sessionId) : null;
      if (session != null)
        session.updateSessionExpiration();

      if (httpHandler.getMethod().equals("GET")) {
        switch (httpHandler.getPath()) {
          case "/":
            httpHandler.redirection(outStream, BlackjackServer.ROOTURL + "play.html");
            break;

          case "/play.html":
            if (session == null) {
              sessionId = SessionHandler.createSession();
              if (sessionId == -1) {
                httpHandler.sendError(outStream, 503, "Service Unavailable",
                    "Too many games are currently in progress; please try again in a few minutes.");
                break;
              }
              session = SessionHandler.getSession(sessionId);
            }
            httpHandler.sendWebPage(outStream, "./play.html", "200 OK", "text/html", sessionId);
            break;

          case "/play.css":
            httpHandler.sendWebPage(outStream, "./play.css", "200 OK", "text/css", sessionId);
            break;

          case "/play.js":
            httpHandler.sendWebPage(outStream, "./play.js", "200 OK", "text/javascript", sessionId);
            break;

          case "/ws": {
            if (session == null) {
              httpHandler.sendError(outStream, 400, "Bad Request",
                  "WebSocket requires an active session (open /play.html first).");
              break;
            }
            String clientKey = httpHandler.getHttpWsKey();
            if (clientKey.isEmpty()) {
              httpHandler.sendError(outStream, 400, "Bad Request",
                  "Missing Sec-WebSocket-Key header.");
              break;
            }
            if (!httpHandler.upgradeConnection(outStream, clientKey)) {
              httpHandler.sendError(outStream, 500, "Internal Server Error",
                  "Failed to upgrade connection.");
              break;
            }

            // cancel http timeout for websocket !
            try {
              socket.setSoTimeout(0);
            } catch (SocketException e) {
              System.err.println("Error clearing socket timeout: " + e.getMessage());
            }
            session.updateWebSocket(socket);
            keepSocketOpen = true;
            return;
          }

          default:
            if (httpHandler.getPath().matches("/cards/[A-Za-z0-9]+\\.png"))
              httpHandler.sendCard(outStream, "." + httpHandler.getPath());
            else
              httpHandler.sendWebPage(outStream, "./notFound.html",
                  "404 Not Found", "text/html", sessionId);
        }
      } else if (httpHandler.getMethod().equals("POST")) {
        if (!httpHandler.getPath().equals("/play.html")) {
          httpHandler.sendError(outStream, 404, "Not Found",
              "POST is only supported on /play.html.");
        } else if (session == null) {
          httpHandler.sendError(outStream, 400, "Bad Request", "No active session.");
        } else if (!httpHandler.getPayload().startsWith("name=")) {
          httpHandler.sendError(outStream, 400, "Bad Request",
              "Expected body of form name=<value>.");
        } else {
          String[] content = httpHandler.getPayload().split("=", 2);
          session.updateSessionName(content[1]);
          httpHandler.redirection(outStream, BlackjackServer.ROOTURL + "play.html");
        }
      }
    } finally {
      if (!keepSocketOpen) {
        try {
          socket.close();
        } catch (IOException e) {
          System.err.println("Error closing a worker socket: " + e.getMessage());
        }
      }
      System.out.println("\nWorker finished");
    }
  }

  private void handleParseError(HttpHandler.RequestResult result) {
    switch (result) {
      case OK:
        break;
      case BAD_REQUEST:
        httpHandler.sendError(outStream, 400, "Bad Request",
            "The request is malformed.");
        break;
      case HTTP_VERSION_NOT_SUPPORTED:
        httpHandler.sendError(outStream, 505, "HTTP Version Not Supported",
            "Only HTTP/1.1 is supported.");
        break;
      case METHOD_NOT_ALLOWED:
        httpHandler.sendError(outStream, 405, "Method Not Allowed",
            "Only GET and POST methods are allowed.");
        break;
      case LENGTH_REQUIRED:
        httpHandler.sendError(outStream, 411, "Length Required",
            "POST requests must include a Content-Length header.");
        break;
      case NOT_IMPLEMENTED:
        httpHandler.sendError(outStream, 501, "Not Implemented",
            "This HTTP method is not implemented by the server.");
        break;
      case IO_ERROR:
        break;
    }
  }
}
