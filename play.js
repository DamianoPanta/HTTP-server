const socket = new WebSocket("ws://localhost:8017/ws")

socket.onopen = () => {
  console.log("Websocket connection established")
  sendMessage()
}

socket.onclose = () => {
  console.log("WebSocket connection closed")
}

socket.onmessage = (response) => {
  console.log(response.data)
}

function sendMessage() {
  console.log("Message sending")
  if (socket.readyState == WebSocket.OPEN) {
    socket.send("BET" + "\r\n\r\n")
  } else {
    alert("WebSocket is not connected")
  }
}

document.getElementById("betButton").addEventListener("click", sendMessage)


const slider = document.getElementById('bet-range');
const output = document.getElementById('bet-value');

slider.addEventListener('input', function() {
  output.textContent = slider.value;
})
