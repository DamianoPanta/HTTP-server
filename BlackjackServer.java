import java.io.IOException;
import java.net.ServerSocket;
import java.net.Socket;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;
import java.util.concurrent.TimeUnit;

/**
 * BlackjackServer
 */
public class BlackjackServer {
  private static final int PORT = 8017;
  public static final String ROOTURL = "http://localhost:" + PORT + "/";

  public static void main(String[] args) {

    if (args.length != 1) {
      System.err.println("Incorrect number of argument");
      return;
    }

    int maxThreads;
    try {
      maxThreads = Integer.parseInt(args[0]);
    } catch (NumberFormatException e) {
      System.err.println("Please enter a valid number for the number of threads");
      return;
    }
    ExecutorService threadPool = Executors.newFixedThreadPool(maxThreads); // try-with-resource only from JDK 19

    try (ServerSocket server = new ServerSocket(PORT);) {

      System.out.println("Server started ...");

      while (server.isBound() && !server.isClosed()) {
        System.out.println("Wait for socket connection");
        Socket socket = server.accept();
        System.out.println("New socket connection");
        try {
          // socket.setSoTimeout(300000); // 5 minutes timeout CHECK if necessary since each session has a lifetime
          threadPool.execute(new Worker(socket));
          System.out.println("thread launched");
        } catch (Exception e) {
          System.err.println("Error when creating worker" + e.getMessage());
          socket.close();
        }
      }
    } catch (IOException e) {
      System.err.println("Networking error" + e.getMessage());
    } finally {
      shutdownPool(threadPool);
    }
  }

  private static void shutdownPool(ExecutorService pool) {
    SessionHandler.shutdown();
    pool.shutdown();
    try {
      if (!pool.awaitTermination(5, TimeUnit.SECONDS)) {
        pool.shutdownNow();
      }
    } catch (InterruptedException e) {
      System.err.println("Threads interrupted during shutdown " + e.getMessage());
    }
  }

}
