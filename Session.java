import java.io.IOException;
import java.net.Socket;
import java.time.Instant;
import java.util.Arrays;
import java.util.List;
import java.util.Random;

class Session {
  private int sessionId; // cookie
  private String sessionName;
  private long sessionExpirationTime; // session live-time of 10 minutes of inactivity
  private Boolean sessionExpirationWarning; // TODO two step session closing to warn the user and then close resources
  private Socket webSocket;
  volatile WebSocket wsInterface = null;
  final Object lock = new Object(); // protects the connection and writing to socket
  private final Object gameLock = new Object(); // protects bankroll, round, inRound

  private final int INITIAL_BANKROLL = 100;
  private final int MAX_BANKROLL = Integer.MAX_VALUE;
  private DeckManager deckManager;
  private int playerBankroll = INITIAL_BANKROLL;
  private int stableBankroll = INITIAL_BANKROLL; // bankroll sent for leaderboard, change only at the end of round
  private boolean inRound = false;
  private volatile boolean gameOver = false;
  Round round;

  public Session(int sessionId, int index) {
    this.sessionId = sessionId;
    sessionExpirationWarning = false;
    sessionExpirationTime = Instant.now().getEpochSecond() + SessionHandler.sessionLifeTime;
    sessionName = "player " + index;
    wsInterface = null;

    deckManager = new DeckManager(createDeck());
  }

  public String getSessionName() {
    return sessionName;
  }

  public void updateSessionExpiration() {
    sessionExpirationTime = Instant.now().getEpochSecond() + SessionHandler.sessionLifeTime;
    sessionExpirationWarning = false;
  }

  public void updateSessionName(String name) {
    this.sessionName = name;
  }

  public void updateWebSocket(Socket socket) {
    WebSocket ws = new WebSocket(socket);
    Socket oldSocket;
    synchronized (lock) {
      oldSocket = webSocket;
      webSocket = socket;
      wsInterface = ws;
    }
    closeQuietly(oldSocket); // close old socket
    new Thread(() -> game(socket, ws)).start();
  }

  private void closeQuietly(Socket socket) {
    if (socket == null)
      return;
    try {
      socket.close();
    } catch (IOException e) {
      System.err.println("Erro closing socket " + e.getMessage());
    }
  }

  public void close() {
    closeQuietly(webSocket);
  }

  private void game(Socket socket, WebSocket ws) {

    gameLoop: while (!gameOver) {
      String request;
      try {
        request = ws.receive();
      } catch (IOException e) {
        System.err.println("Error reading from websocket");
        break;
      }

      updateSessionExpiration(); // update expiration when activity
      StringBuilder response = new StringBuilder();

      synchronized (gameLock) { // one command at a time, 2 game thread could be running at the same time before the condition below breaks the oldest one, that could alter the game state !
        // if ws doesn't correspond anymore, the player has closed the game tab and potentially opened a new one so a new game thread is currently handling the session
        if (ws != wsInterface || gameOver)
          break;

        int bet;
        request = request.replaceAll("[\\r\\n]", "");
        String[] words = request.split(" ");

        switch (words[0]) {
          case "STATUS":
            SessionHandler.broadcastSessions(sessionId, sessionName, stableBankroll); // update leaderboard
            if (!inRound)
              response.append("NO ACTIVE ROUND\r\n\r\n");
            else {
              addHandResponse(round, response);
            }
            break;

          case "BET":
            if (words.length != 2 || !words[1].matches("[1-9][0-9]*"))
              response.append("INVALID BET\r\n\r\n");

            else {
              try {
                bet = Integer.parseInt(words[1]);
              } catch (NumberFormatException e) {
                response.append("INVALID BET\r\n\r\n");
                continue gameLoop;
              }

              if (bet > playerBankroll)
                response.append("INSUFFICIENT FUNDS\r\n\r\n");
              else if (inRound)
                response.append("ROUND IN PROGRESS\r\n\r\n");
              else {
                playerBankroll -= bet;
                round = new Round(deckManager, bet);
                inRound = true;
                handleRoundOutcome(round, round.start(), response);
              }
            }
            break;

          case "HIT":
            if (!inRound)
              response.append("NO ACTIVE ROUND\r\n\r\n");
            else
              handleRoundOutcome(round, round.hit(), response);

            break;

          case "STAND":
            if (!inRound)
              response.append("NO ACTIVE ROUND\r\n\r\n");
            else
              handleRoundOutcome(round, round.stand(), response);

            break;

          // case "BANK":
          // addBankResponse(response);
          // break;

          case "QUIT":
            gameOver = true;
            break;

          default:
            response.append("WRONG\r\n\r\n");
            break;
        }

        addBankResponse(response); // CHECK always add the bankroll ?

      }

      synchronized (lock) { // one writer at a time
        if (ws != wsInterface) break; // same comment as game loop
        try {
          System.out.println(response.toString());
          ws.send(response.toString());
        } catch (IOException e) {
          System.err.println("Erro sending response to client");
        }
      }
    }

    if (ws == wsInterface) {// only if still the same, wsInterface may have been replaced by a new connection
      wsInterface = null;
    }

    if (gameOver) // only remove session if game over, the game loop can be break if a new connection launched a new thread loop
      SessionHandler.removeSession(sessionId, this);
  }

  private void handleRoundOutcome(Round round, RoundOutcome outcome, StringBuilder response) {
    addHandResponse(round, response);
    if (outcome != null) {
      long updated = (long) playerBankroll + outcome.settle(round.getBet());
      inRound = false;

      if (updated >= MAX_BANKROLL) { // player max the game

        playerBankroll = MAX_BANKROLL;
        gameOver = true;
        addRoundstatusResponse(round, outcome, 0, response);
        addGameoverResponse(response);
      } else {
        int gain = (int) updated - playerBankroll;
        playerBankroll = (int) updated;
        if (deckManager.getDeckIndex() < 3 || playerBankroll <= 0) {
          gameOver = true;
          addRoundstatusResponse(round, outcome, gain, response);
          addGameoverResponse(response);
        } else
          addRoundstatusResponse(round, outcome, gain, response);
      }
      stableBankroll = playerBankroll;
      SessionHandler.broadcastSessions(sessionId, sessionName, stableBankroll); // update leaderboard
    }
  }

  void addBankResponse(StringBuilder response) {
    response.append("BANKROLL " + playerBankroll + "\r\n");
  }

  void addHandResponse(Round round, StringBuilder response) {
    List<String> playerCard = round.getPlayerCard();
    List<String> dealerCard = round.getDealerCard();
    int playerTotal = round.getPlayerTotal();
    int dealerTotal = round.getDealerTotal();

    response.append("PLAYER " + String.join(" ", playerCard) + " " + playerTotal + "\r\n");
    if (!round.getDealerCardVisible()) {
      String temp = dealerCard.get(1);
      dealerCard.set(1, "??");
      response.append("DEALER " + String.join(" ", dealerCard) + "\r\n");
      dealerCard.set(1, temp);
    } else
      response.append("DEALER " + String.join(" ", dealerCard) + " " + dealerTotal + "\r\n");
  }

  void addRoundstatusResponse(Round round, RoundOutcome outcome, int gain, StringBuilder response) {
    int bet = round.getBet();
    switch (outcome) {
      case BLACKJACK:
        response.append("BLACKJACK " + (gain - bet) + "\r\n");
        break;
      case WIN:
        response.append("WIN " + (gain - bet) + "\r\n");
        break;
      case LOSE:
        response.append("LOSE " + bet + "\r\n");
        break;
      case PUSH:
        response.append("PUSH 0\r\n");
        break;
    }
  }

  void addGameoverResponse(StringBuilder response) {
    response.append("GAME OVER\r\n");
    addBankResponse(response);
  }

  /**
   * Compare current time with expiration time of session
   * 
   * @return True if session is expired, False if session still valid or in
   *         warning (less than 1 minute)
   */
  public Boolean isExpired() {
    System.out.println("Session " + sessionName + " expires " + sessionExpirationTime);
    long now = Instant.now().getEpochSecond();
    if (sessionExpirationTime < now)
      return true;
    else if (sessionExpirationTime < now + 60) { // 1 minutes from session expiration
      if (sessionExpirationWarning == false) {
        sessionExpirationTime = now + 60; // align to be consistent
        synchronized (lock) {
          if (wsInterface != null) {
            try {
              wsInterface.send("EXPIRATION\r\n\r\n");
            } catch (IOException e) {
              System.err.println("Erro sending message with wsInterface " + e.getMessage());
            }
          }
        }
      }
      sessionExpirationWarning = true;
    }
    return false;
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
