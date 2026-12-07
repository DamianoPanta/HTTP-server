const socket = new WebSocket("ws://localhost:8017/ws")

socket.onopen = () => {
  console.log("Websocket connection established")
  sendMessage("BANK")
  sendMessage("STATUS")
}

socket.onclose = () => {
  console.log("WebSocket connection closed")
}

socket.onmessage = (response) => {
  response = response.data
  const cleanResponse = response.split(/\r?\n|\r/).filter(Boolean)

  if (cleanResponse === "NO ACTIVE ROUND") inRound = false    // TODO display messages on web page

  for (const line of cleanResponse) {
    const words = line.split(' ').filter(Boolean)
    console.log(words)
    switch (words[0]) {
      case "BANKROLL":
        bankroll = Number(words[1])
        document.getElementById("bankroll-amount").innerHTML = bankroll
        slider.setAttribute("max", bankroll)
        break;

      case "PLAYER":
        createCardGrid("player-cards", words.slice(1, -1))
        break;
    }
  }
}

function createCardGrid(containerId, cardUrls) {
  const container = document.getElementById(containerId);

  // Clear existing content
  container.innerHTML = '';

  cardUrls.forEach(url => {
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
    alert("WebSocket is not connected")
  }
}

document.getElementById("BETButton").addEventListener("click", () => { sendMessage("BET " + slider.value); });
document.getElementById("HITButton").addEventListener("click", () => { sendMessage("HIT"); });
document.getElementById("STANDButton").addEventListener("click", () => { sendMessage("STAND"); });


const slider = document.getElementById('bet-range');
const output = document.getElementById('bet-value');

slider.addEventListener('input', function() {
  output.textContent = slider.value;
})
