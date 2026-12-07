const socket = new WebSocket("ws://localhost:8017/ws")

socket.onopen = () => {
  console.log("Websocket connection established")
  if (socket.readyState == WebSocket.OPEN) {
    socket.send("Hello from browser !!")
  }
}

socket.onclose = () => {
  console.log("WebSocket connection closed")
}

const slider = document.getElementById('bet-range');
const output = document.getElementById('bet-value');

slider.addEventListener('input', function() {
    output.textContent = slider.value; 
})