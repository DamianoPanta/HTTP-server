const socket = new WebSocket("ws://localhost:8017/ws")

socket.onopen = () => {
  console.log("Websocket connection established")
  sendMessage("STATUS")
}

socket.onclose = () => {
  console.log("WebSocket connection closed")
}

let messageQueue = Promise.resolve(); // process one message at a time

socket.onmessage = (event) => {
  messageQueue = messageQueue
    .then(() => handleMessage(event))
    .catch((err) => console.error("Error processing message:", err));
};

function sleep(ms) {
  return new Promise((resolve) => setTimeout(resolve, ms));
}

let inRound = false
let gameOver = false
async function handleMessage(response) {
  response = response.data
  const cleanResponse = response.split(/\r?\n|\r/).filter(Boolean)

  if (cleanResponse[0] === "EXPIRATION") {
    console.log("expiration")
    document.getElementById("expiration").textContent = "Session will expire in less than one minute, please press a button to keep your session awake"
  }
  if (cleanResponse[0] === "NO ACTIVE ROUND") inRound = false

  const firstWord = cleanResponse[0].split(' ', 2)[0]
  if (firstWord === "LEADERBOARD") {
    const matches = cleanResponse[0].match(/(?<=\[)(.*?)(?=\])/)[0]
      .split(", ")
      .map(s => s.trim());

    let players = []
    for (const item of matches) {
      player = item.split('=')[0]
      score = Number(item.split('=')[1])
      players.push({ name: player, score: score })
    }

    players.sort((a, b) => b.score - a.score)
    console.log(players)
    const tbody = document.querySelector("table tbody");
    tbody.innerHTML = '';
    for (const p of players) {
      const row = document.createElement("tr");
      row.innerHTML = `<td>${p.name}</td><td>${p.score}</td>`;
      tbody.appendChild(row);
    }
  }

  for (const line of cleanResponse) {
    const words = line.split(' ').filter(Boolean)
    console.log(words)
    switch (words[0]) {
      case "BANKROLL":
        bankroll = Number(words[1])
        document.getElementById("bankroll-amount").innerHTML = bankroll
        slider.setAttribute("max", bankroll)
        output.textContent = slider.value;
        break;


      case "PLAYER":
        createCardGrid("player-cards", words.slice(1, -1))
        console.log(words[-1])
        document.getElementById("player-score").innerHTML = Number(words.at(-1))
        inRound = true
        break;


      case "DEALER":
        if (line.includes("??")) {
          createCardGrid("dealer-cards", words.slice(1));   // no dealer total
          document.getElementById("dealer-score").innerHTML = "??"
        } else {
          createCardGrid("dealer-cards", words.slice(1, -1)); // with dealer total
          document.getElementById("dealer-score").innerHTML = Number(words.at(-1))
        }
        inRound = true
        break;

      case "BLACKJACK":
        document.getElementById("game-message").textContent = "BLACKJACK !"

        await sleep(5000);

        document.getElementById("player-cards").innerHTML = "";
        document.getElementById("dealer-cards").innerHTML = "";
        inRound = false
        break;

      case "WIN":
        document.getElementById("game-message").textContent = "YOU WIN!";

        await sleep(5000);

        document.getElementById("player-cards").innerHTML = "";
        document.getElementById("dealer-cards").innerHTML = "";
        inRound = false
        break;

      case "LOSE":
        document.getElementById("game-message").textContent = "YOU LOSE!";

        await sleep(5000);

        document.getElementById("player-cards").innerHTML = "";
        document.getElementById("dealer-cards").innerHTML = "";
        inRound = false
        break;

      case "PUSH":
        document.getElementById("game-message").textContent = "IT'S A TIE!";

        await sleep(5000);

        document.getElementById("player-cards").innerHTML = "";
        document.getElementById("dealer-cards").innerHTML = "";
        inRound = false
        break;

      case "GAME": // for "GAME OVER", follow a WIN, LOSE, PUSH, BLACKJACK so game already clean up
        gameOver = true;
    }
  }

  if (gameOver) {
    document.getElementById("player-score").innerHTML = "";
    document.getElementById("dealer-score").innerHTML = "";
    document.getElementById("game-message").textContent = "GAME OVER"
  } else if (!inRound) {
    document.getElementById("player-score").innerHTML = "";
    document.getElementById("dealer-score").innerHTML = "";
    document.getElementById("game-message").textContent = "Place a bet to start the round !"
  }
  else document.getElementById("game-message").textContent = ""
}

function createCardGrid(containerId, cardUrls) {
  const container = document.getElementById(containerId);

  // Clear existing content
  container.innerHTML = '';

  cardUrls.forEach(url => {
    if (url === "??") url = "Back";
    const card = document.createElement('img');
    card.src = "/cards/" + url + ".png";
    card.loading = 'lazy' // performance optimization
    container.appendChild(card);
  })
}

function sendMessage(message) {
  console.log("Message sending " + message)
  if (socket.readyState == WebSocket.OPEN) {
    socket.send(message + "\r\n\r\n")
  } else {
    alert("WebSocket is not connected, reload the page to start a new game")
  }
}

document.getElementById("BETButton").addEventListener("click", () => { sendMessage("BET " + slider.value); document.getElementById("expiration").innerHTML = '' });
document.getElementById("HITButton").addEventListener("click", () => { sendMessage("HIT"); document.getElementById("expiration").innerHTML = '' });
document.getElementById("STANDButton").addEventListener("click", () => { sendMessage("STAND"); document.getElementById("expiration").innerHTML = '' });


const slider = document.getElementById('bet-range');
const output = document.getElementById('bet-value');

output.textContent = slider.value;
slider.addEventListener('input', function() {
  output.textContent = slider.value;
})
