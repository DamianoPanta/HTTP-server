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

- [x] HTTP GET method
  - [x] request play.html
  - [x] redirection from `/` to `/play.html`
  - [x] card assets
  - [x] request the establishment of websocket connection at `/ws`

- [x] HTTP POST request
  - [x] update username then redirection

# Websocket
Exchange the player's actions and the server's responses
See Websocket.java

- [x] New command compare to project 1, STATUS
- [x] Blackjack game

# Browser
Acts as the client
- [x] Websocket connection

Web page needs to contain
- [x] game logo as base64
- [x] Message the user if JavaScript is disabled in its browser.
- [x] form text field to update the player name
- [x] form to place a bet (sends BET request when submitted)
- [x] hit button
- [x] stand button
- [x] display player and dealer hands, their totals and the player bankroll


# Server
- [x] Setup a time out to avoid a zombie client that keeps resources.
- [x] Use of a thread pool
- [x] Handle all the status code in the statement
- [x] Always check the validity of the client's request
- [ ] Check concurrency, race conditions, data races



# Testing/Remark
## Cookies
Tested by printing the cookie received and send on the server side and checking if the browser cookie corresponds or is updated

## ThreadPool
Tested with a sleep in the worker thread of 30 seconds and a maxThread of 3
```java
try {
  Thread.sleep(30000);
} catch (InterruptedException e) {
  System.err.println("Interrupted while sleeping");
}
```
The first time, it did not work. I forgot to specify `Connection: close` in the headers of the HTTP response so when I tried to refresh the page to launch a new worker, the browser used the socket of the previous page which was in the sleep so nothing happened.
To diagnose this, I tried with curl
```curl
curl http://localhost:8017/play.html
```
and it works as expected so I knew the problem was with the browser.

## POST request
For the GET request I implemented the parsing of the headers with a BufferedReader
but when I implemented the POST request, I tried to read into a buffer a specific amount of bytes (determined by Content-Length).
BufferedReader works directly in characters and the integer that `BufferedReader.read()` is the number of characters read.
The first problem is that BufferedReader works by reading from the socket but in a huge buffer. This causes my payload to be also
read by the buffer even if I don't want to. After that, when I tried to read, the InputStream was empty.
The second problem is special characters. There is no problem with a html forms since it uses enctype (application/x-www-form-urlencoded) so any characters is on one byte.
But if we want our server to be robust to potential extensions, we need to handle the reading at a byte level and not at characters level
because it will break in case of POST request sent by javascript with special characters.

### XSS
Our session name update method can be subject to XSS attacks (Cross-site scripting). Indeed if we include the session name in plain text in the html page, an attacker could simply put <script></script> in the forms input to execute any code he wants. This is dangerous if we want to display a leaderboard which display all the usernames.
The attacker would be able to execute code on other clients !

## HTTP request parsing
Tried to make the most general http parser in HttpHandler and let the Worker class check if it is what the game expects

# IA usage
Claude Sonnet 5.5 suggests me the use of BufferedInputStream and ByteArrayOutputStream instead of a BufferedReader for the nextRequest method in HttpHanlder
to resolve my problem with POST requests. The implementation was made by myself.
Generative AI was used to check how to implements the session name update because I was not sure about my understanding of the statement.
It gives me the hint of a placeholder but the rest was made by myself. I was already aware of XSS attacks but I asked all the characters I needed to escape for the `escapeHTML` function.
Generative IA was used for regex expressions to extract the informations we wanted to display on the web page.
At the end, I was not satisfied with my HTTP parsing and how Worker use it, the structure was not clean so I refactor it with the help of Claude Sonnet 5.5, some snippets of code are copied (sendError function, readLine function, and the idea of the requestResult enum to be precise).
Use of Google Translate (with Gemini) to write the report.
