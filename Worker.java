import java.io.IOException;
import java.io.InputStream;
import java.io.OutputStream;
import java.net.Socket;

/**
 * Worker
 */
class Worker implements Runnable {
  private HttpHandler httpHandler;
  private Socket socket;
  private InputStream inStream;
  private OutputStream outStream;

  public Worker(Socket socket) {
    this.socket = socket;
    httpHandler = new HttpHandler();
    try {
      inStream = this.socket.getInputStream();
      outStream = this.socket.getOutputStream();
    } catch (Exception e) {
      System.err.println("Error creating socket streams" + e.getMessage());
    }
  }

  @Override
  public void run() {
    System.out.println("Worker started for " + socket.getRemoteSocketAddress());

    if (httpHandler.nextRequest(inStream)) {

      int sessionId = httpHandler.getCookie();
      Session session = (sessionId != -1) ? SessionHandler.getSession(sessionId) : null;

      if (session != null) {
        session.updateSessionExpiration();
      }

      if (httpHandler.getMethod().equals("GET")) {
        switch (httpHandler.getPath()) {
          case "/":
            httpHandler.redirection(outStream, BlackjackServer.ROOTURL + "play.html");
            break;

          case "/play.html":
            if (session == null) {
              sessionId = SessionHandler.createSession();
              if (sessionId == -1) {
                httpHandler.sendWebPage(outStream, "./overload.html",
                    "503 Service Unavailable", "text/html", -1);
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

          case "/ws":
            if (session == null) {
              httpHandler.sendWebPage(outStream, "./badRequest.html",
                  "400 Bad Request", "text/html", -1);
              break;
            }
            String clientKey;
            if (!(clientKey = httpHandler.getHttpWsKey()).equals("")) {
              if (!httpHandler.upgradeConnection(outStream, clientKey)) {
                httpHandler.sendWebPage(outStream, "./overload.html",
                    "500 Internal Server Error", "text/html", sessionId);
              } else {
                session.updateWebSocket(socket);
                return; // WebSocket : don't close the socket !
              }
            } else {
              httpHandler.sendWebPage(outStream, "./overlead.html",
                  "500 Internal Server Error", "text/html", sessionId);
            }
            break;

          default:
            if (httpHandler.getPath().matches("/cards/[A-Za-z0-9]+\\.png"))
              httpHandler.sendCard(outStream, "." + httpHandler.getPath());
            else
              httpHandler.sendWebPage(outStream, "./notFound.html",
                  "404 Not Found", "text/html", sessionId);
        }
      } else if (httpHandler.getMethod().equals("POST")) {
        if (session != null && httpHandler.getPayload().startsWith("name=")) {
          String[] content = httpHandler.getPayload().split("=", 2);
          session.updateSessionName(content[1]);
        }
        httpHandler.redirection(outStream, BlackjackServer.ROOTURL + "play.html");
      } else {
        httpHandler.sendWebPage(outStream, "./badRequest.html",
            "400 Bad Request", "text/html", sessionId);
      }

      System.out.println("\nWorker finished");
      try {
        socket.close();
      } catch (IOException e) {
        System.err.println("Error closing a worker socket" + e.getMessage());
      }
    }
  }
}
