# Launch
- [x] maxThreads argument
- [x] server listens on port 8017

# First client connection
- [x] create new session
- [x] create shuffled deck
- [x] set player bankroll to 100 chips

# HTTP
Use of chunked encoding for the web page transfer.
Use of base64 encoding for the image transfer.

TCP request independant, no keep-alive. Game state is kept on server side and authentification with cookies. Cookie livetime of 10 minutes.
Use only to get the websocket connection
should at least use the following return codes: 101, 200, 303, 400, 404,
405, 411, 501 and 505

- [ ] HTTP GET method
  - [x] request play.html
  - [x] redirection from `/` to `/play.html`
  - [ ] card assets
  - [ ] request the establishment of websocket connection at `/ws`

- [ ] HTTP POST request
  - [ ] update username then redirection

# Websocket
Exchange the player's actions and the server's responses
See Websocket.java

- [ ] New command compare to project 1, STATUS

# Browser
Acts as the client

Web page needs to contain
- [x] game logo as base64
- [ ] Message the user if JavaScript is disabled in its browser.
- [ ] form text field to update the player name
- [ ] form to place a bet (sends BET request when submitted)
- [ ] hit button
- [ ] stand button
- [ ] display player and dealer hands, their totals and the player bankroll


# Server
- [x] Setup a time out to avoid a zombie client that keeps resources.
- [x] Use of a thread pool
- [ ] Always check the validity of the client's request
- [ ] Check concurrency, race conditions, data races



# Testing
## Cookies
Tested by printing the cookie received and send on the server side and checking if the browser cookie corresponds or is updated

## ThreadPool
Tested with a sleep in the worker thread of 1 minutes and a maxThread of 3
