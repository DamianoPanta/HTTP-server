import java.io.IOException;
import java.net.Socket;
import java.time.Instant;
import java.util.Arrays;
import java.util.Random;

class Session {
  private int sessionId; // cookie
  private String name;
  private DeckManager deckManager;
  private int bankroll;
  private Round currentRound;
  private long sessionExpirationTime; // session live-time of 10 minutes of inactivity
  private Boolean sessionExpirationWarning; // TODO two step session closing to warn the user and then close resources
  private Socket webSocket;
  private WebSocket wsInterface;

  public Session(int sessionId) {
    this.sessionId = sessionId;
    this.deckManager = new DeckManager(createDeck());
    this.bankroll = 100;
    this.sessionExpirationWarning = false;
    this.sessionExpirationTime = Instant.now().getEpochSecond() + SessionHandler.sessionLifeTime;
    this.name = null;
    this.wsInterface = null;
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
    this.webSocket = socket;
    this.wsInterface = new WebSocket(socket);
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
