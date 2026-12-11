import java.io.IOException;
import java.util.ArrayList;
import java.util.Random;
import java.util.concurrent.ConcurrentHashMap;
import java.util.concurrent.Executors;
import java.util.concurrent.ScheduledExecutorService;
import java.util.concurrent.TimeUnit;

/**
 * Session
 */
public class SessionHandler {
  static private Random random = new Random();
  static private ConcurrentHashMap<Integer, Session> sessions = new ConcurrentHashMap<>();
  static private ConcurrentHashMap<Integer, String> sessionsScore = new ConcurrentHashMap<>();
  static private ScheduledExecutorService sessionExpirationChecker = Executors.newSingleThreadScheduledExecutor();
  static private final int maxSession = 1000;
  public static final int sessionLifeTime = 600; // 10 minutes of inactivity
  private static int index = 1; // index for general session names
  private static final Object indexLock = new Object();

  public SessionHandler() {
    System.out.println("Launch checker");
    sessionExpirationChecker.scheduleAtFixedRate(checker, 0, 10, TimeUnit.SECONDS);
  }

  /**
   * @return -1 if creation of session failed meaning too much sessions are
   *         already running, session id otherwise
   */
  public static int createSession() {
    int id;
    while (true) {
      id = random.nextInt(maxSession);
      if (!sessions.containsKey(id))
        break;
      else if (sessions.size() >= maxSession) {
        return -1;
      }
    }
    synchronized (indexLock) {
      sessions.putIfAbsent(id, new Session(id, index));
      index += 1;
    }
    return id;
  }

  /**
   * In case the session is expired, it is removed from the sessions collection
   * 
   * @param sessionId
   * @return null if sessionId does not exist or is expired, the session otherwise
   */
  public static Session getSession(int sessionId) {
    if (sessions.containsKey(sessionId)) {
      Session session = sessions.get(sessionId);
      if (session.isExpired()) {
        removeSession(sessionId, session); // remove session
        return null;
      } else
        return session;
    } else {
      return null;
    }
  }

  public static void broadcastSessions(int sessionId, String sessionName, int sessionScore) {
    String name = HttpHandler.escapeHtml(sessionName);
    String field = name + "=" + sessionScore;
    sessionsScore.put(sessionId, field);
    String list = new ArrayList<>(sessionsScore.values()).toString();
    sessions.forEach((key, session) -> {
      synchronized (session.lock) {
        if (session.wsInterface != null) {
          try {
            System.out.println("Broadcast to " + session.getSessionName());
            session.wsInterface.send("LEADERBOARD " + list + "\r\n\r\n");
          } catch (IOException e) {
            System.err.println("Error sending leaderboard message " + e.getMessage());
          }
        }
      }
    });
  }

  // overload for removeSession
  private static void broadcastSessions() {
    String list = new ArrayList<>(sessionsScore.values()).toString();
    sessions.forEach((key, session) -> {
      synchronized (session.lock) {
        if (session.wsInterface != null) {
          try {
            System.out.println("Broadcast to " + session.getSessionName());
            session.wsInterface.send("LEADERBOARD " + list + "\r\n\r\n");
          } catch (IOException e) {
            System.err.println("Error sending leaderboard message " + e.getMessage());
          }
        }
      }
    });
  }

  /**
   * Close session socket and remove the session from the sessions map
   * 
   * @param sessionId
   * @param session
   */
  public static void removeSession(int sessionId, Session session) {
    System.out.println("Close session " + session.getSessionName());
    session.close();
    sessionsScore.remove(sessionId);
    sessions.remove(sessionId, session); // remove only if the session corresponds
    broadcastSessions(); // update tables of other sessions
  }

  public static void shutdown() {
    sessionExpirationChecker.shutdown();
  }

  // checker threads that check expiration of sessions
  Runnable checker = () -> {
    sessions.forEach((key, session) -> {
      try {
        Boolean expired = session.isExpired();
        if (expired) {
          removeSession(key, session);
        }
      } catch (Exception e) {
        System.err.println("Error in the checker: " + e.getMessage());
      }
    });
  };
}
