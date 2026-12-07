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

    if (httpHandler.nextRequest(inStream)) { // read request from browser

      int sessionId = httpHandler.getCookie(); // get the potential cookie
      if (sessionId != -1) {
        Session session = SessionHandler.getSession(sessionId); // retrieve the corresponding session
        if (session == null) {
          // TODO notify the clients that his session has expired or no longer exists
          // (send intermediate web page ??, with cookie expiration ??)
          sessionId = SessionHandler.createSession();
          // TODO handle overload
        } else {
          session.updateSessionExpiration(); // session activity so update expiration time
        }
      } else {
        sessionId = SessionHandler.createSession();
        // TODO handle overload
      }

      // at this point, valid sessionId
      Session session = SessionHandler.getSession(sessionId);
      // TODO load session if cookie correspond to a valid sessionId

      if (httpHandler.getMethod().equals("GET")) {
        if (httpHandler.getPath().equals("/")) {
          httpHandler.redirection(outStream, BlackjackServer.ROOTURL + "play.html");
        } else if (httpHandler.getPath().equals("/play.html")) {
          httpHandler.sendWebPage(outStream, "./play.html", "200 OK", "text/html", sessionId);
        } else if (httpHandler.getPath().equals("/play.css")) {
          httpHandler.sendWebPage(outStream, "./play.css", "200 OK", "text/css", sessionId);
        } else if (httpHandler.getPath().equals("/play.js")) {
          httpHandler.sendWebPage(outStream, "./play.js", "200 OK", "text/javascript", sessionId);
        } else if (httpHandler.getPath().matches("/cards/[A-Za-z0-9]+\\.png")) {
          httpHandler.sendCard(outStream, "." + httpHandler.getPath());
        } else if (httpHandler.getPath().equals("/ws")) {
          String clientKey;
          if (!(clientKey = httpHandler.getHttpWsKey()).equals("")) {
            if (!httpHandler.upgradeConnection(outStream, clientKey))
              httpHandler.sendWebPage(outStream, "./serverError.html", "500 Internal Server Error", "text/html",
                  sessionId);
            else {
              session.updateWebSocket(socket);
              return; // don't close the socket
            }
          } else
            httpHandler.sendWebPage(outStream, "./serverError.html", "500 Internal Server Error", "text/html",
                sessionId);
        } else if (false) {
          // TODO send images if path corresponds
        } else {
          httpHandler.sendWebPage(outStream, "./notFound.html", "404 Not Found", "text/html", sessionId);
        }
      } else if (httpHandler.getMethod().equals("POST")) {
        if (httpHandler.getPayload().startsWith("name=")) {
          String[] content = httpHandler.getPayload().split("=", 2);
          session.updateSessionName(content[1]);
          httpHandler.redirection(outStream, BlackjackServer.ROOTURL + "play.html");
        }
      } else {
        httpHandler.sendWebPage(outStream, "./badRequest.html", "400 Bad Request", "text/html", sessionId);
      }

    }

    System.out.println("\nWorker finished");

    try {
      socket.close();
    } catch (IOException e) {
      System.err.println("Error closing a worker socket" + e.getMessage());
    }
  }
}
