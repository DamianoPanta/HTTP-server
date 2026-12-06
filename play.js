const socket = new WebSocket("ws://localhost:8017/ws")

socket.onopen = () => {
  console.log("Websocket connection established")
}

socket.onclose = () => {
  console.log("WebSocket connection closed")
}
