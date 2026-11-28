import java.time.Instant;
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
  static private ScheduledExecutorService sessionExpirationChecker = Executors.newSingleThreadScheduledExecutor();
  static private final int maxSession = 1000;

  public SessionHandler() {
    sessionExpirationChecker.scheduleAtFixedRate(checker, 0, 60, TimeUnit.SECONDS);
  }

  /**
   * @return -1 if creation of session failed, session id otherwise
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
    sessions.put(id, new Session(id));
    return id;
  }

  /**
   * @param sessionId
   * @return null if sessionId does not exist or is expired, the session otherwise
   */
  public static Session getSession(int sessionId) {
    if (sessions.containsKey(sessionId)) {
      Session session = sessions.get(sessionId);
      if (session.isExpired(Instant.now().getEpochSecond())) {
        sessions.put(sessionId, null);
        return null;
      } else
        return session;
    } else {
      return null;
    }
  }

  public static void removeSession(int sessionId, Session session) {
    sessions.remove(sessionId, session); // remove only if the session corresponds
  }

  public static void shutdown() {
    sessionExpirationChecker.shutdown();
  }

  Runnable checker = () -> {
    sessions.forEach((key, session) -> {
      Boolean expired = session.isExpired(Instant.now().getEpochSecond());
      if (expired) {
        sessions.remove(key, session);
        // TODO how to update the cookie to an expired date ?
      }
    });
  };
}
