const socket = new WebSocket("ws://localhost:8017/ws")

socket.onopen = () => {
  console.log("Websocket connection established")
  sendMessage("STATUS")
}

socket.onclose = () => {
  console.log("WebSocket connection closed")
}

socket.onmessage = (response) => {
  console.log(response.data)
}

function sendMessage(message) {
  console.log("Message sending " + message )
  if (socket.readyState == WebSocket.OPEN) {
    socket.send(message + "\r\n\r\n")
  } else {
    alert("WebSocket is not connected")
  }
}

document.getElementById("BETButton").addEventListener("click", () => {sendMessage("BET " + slider.value);});
document.getElementById("HITButton").addEventListener("click", () => {sendMessage("HIT");});
document.getElementById("STANDButton").addEventListener("click", () => {sendMessage("STAND");});


const slider = document.getElementById('bet-range');
const output = document.getElementById('bet-value');

slider.addEventListener('input', function() {
  output.textContent = slider.value;
})
