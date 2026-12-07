import java.io.IOException;
import java.net.Socket;
import java.net.SocketTimeoutException;
import java.time.Instant;
import java.util.Arrays;
import java.util.Random;

class Session {
  private int sessionId; // cookie
  private String name;
  private long sessionExpirationTime; // session live-time of 10 minutes of inactivity
  private Boolean sessionExpirationWarning; // TODO two step session closing to warn the user and then close resources
  private Socket webSocket;
  private volatile WebSocket wsInterface = null;
  private final Object lock = new Object(); // use a private final stable lock

  private final int INITIAL_BANKROLL = 100;
  private final int MAX_BANKROLL = Integer.MAX_VALUE;
  private DeckManager deckManager;
  private int playerBankroll = INITIAL_BANKROLL;
  private boolean inRound = false;
  private boolean gameOver = false;
  Round round;

  public Session(int sessionId, int index) {
    this.sessionId = sessionId;
    sessionExpirationWarning = false;
    sessionExpirationTime = Instant.now().getEpochSecond() + SessionHandler.sessionLifeTime;
    name = "player " + index;
    wsInterface = null;

    deckManager = new DeckManager(createDeck());
  }

  public String getSessionName() {
    return name;
  }

  public void updateSessionExpiration() {
    sessionExpirationTime = Instant.now().getEpochSecond() + SessionHandler.sessionLifeTime;
    sessionExpirationWarning = false;
  }

  public void updateSessionName(String name) {
    this.name = name;
  }

  public void updateWebSocket(Socket socket) {
    synchronized (lock) {
      webSocket = socket;
      boolean firstTime = (wsInterface == null);

      wsInterface = new WebSocket(socket);
      if (firstTime) {
        new Thread(this::game).start();
      }
    }
  }

  private void game() {
    int amount;
    String request;

    while (!gameOver) {
      try {
        synchronized (lock) {
          request = wsInterface.receive();
        }
      } catch (SocketTimeoutException e) {
        System.err.println("Client takes too long to respond");
        break;
      } catch (IOException e) {
        System.err.println("Error reading from websocket");
        break;
      }

      System.out.println(request);
      String[] words = request.split(" ");

      switch (words[0]) {
        case "STATUS":
          if (!inRound) {
            synchronized (lock) {
              try {
                wsInterface.send("NO ACTIVE ROUND\r\n\r\n");
              } catch (IOException e) {
                System.err.println("Error sending message to client");
              }
            }
            continue;
          }
          // else: get round hand and send it
          break;

        case "BET":
          if (words.length != 2) {

          }
      }
      break;
    }

    System.out.println("Game Over for session " + sessionId);
    // Close socket and remove session or add a replay feature ?
  }

  /**
   * Compare current time with expiration time of session
   * 
   * @return True if session is expired, False if session still valid or in
   *         warning (less than 1 minute)
   */
  public Boolean isExpired() {
    long now = Instant.now().getEpochSecond();
    if (sessionExpirationTime < now)
      return true;
    else if (sessionExpirationTime < now + 60) { // 1 minutes from session expiration
      sessionExpirationTime = now + 60; // align to be consistent
      sessionExpirationWarning = true;
      // TODO update web page with warning
    }
    return false;
  }

  public void close() {
    try {
      webSocket.close();
    } catch (IOException e) {
      System.err.println("Erro closing socket of the session " + sessionId);
    }
  }

  /**
   * @return 52 cards shuffled deck
   */
  private String[] createDeck() {
    // create card deck
    char[] card_rank = {
        '2',
        '3',
        '4',
        '5',
        '6',
        '7',
        '8',
        '9',
        'T',
        'J',
        'Q',
        'K',
        'A',
    };
    char[] card_suit = { 'S', 'H', 'D', 'C' };
    String[] deck = new String[52];
    Short index = 0;

    for (char rank : card_rank) {
      for (char suit : card_suit) {
        deck[index] = new StringBuilder()
            .append(rank)
            .append(suit)
            .toString();
        index++;
      }
    }
    return shuffleDeck(deck);
  }

  // Durstenfeld algorithm
  private String[] shuffleDeck(String[] deck) {
    int index;
    String temp;
    Random random = new Random();
    String[] player_deck = Arrays.copyOf(deck, deck.length); // need new object

    for (int i = player_deck.length - 1; i > 0; i--) {
      index = random.nextInt(i + 1); // nextInt(int bound) with bound exclusive, 0<=index<=i
      if (index != i) {
        temp = player_deck[i];
        player_deck[i] = player_deck[index];
        player_deck[index] = temp;
      }
    }
    return player_deck;
  }
}
