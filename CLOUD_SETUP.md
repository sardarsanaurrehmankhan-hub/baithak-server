# Baithak 2.0 — Cloud room server
The Android project's existing private rooms, synchronized turn rules, chat, and PCM voice relay now support WebSocket transport. The original plain TCP protocol remains available for LAN-only play.

## Render (free trial/personal project)
1. Create or connect a Render account and a private Git repository containing this server folder. A Render Web Service needs a connected repository or published container image; do not commit credentials.
2. Create a Web Service using Docker, free compute plan, Dockerfile at the repository root. Set the health check path to /healthz. A render.yaml blueprint is included. Keep one instance; rooms live in one process. Do not opt into paid services.
3. Wait for deployment success, then open the assigned https://<your-host>/healthz. It returns a JSON status only; it does not reveal live rooms or player information.
4. Enter the assigned wss://<your-host>/ws address in Baithak 2.0 under Online > Create room on a server. Share the same endpoint and nine-character room code with the other players. Render terminates TLS with a trusted certificate; the client verifies the hostname and platform certificate chain. No Tailscale or public IP on the phones is needed.
5. A sleeping free instance may take about a minute to wake; if it fails to connect, retry after it becomes healthy. Free instances can restart, have usage limits, and lose in-memory rooms. A live match must remain on one instance.

## Standalone operation
Java 21 is recommended; the included server JAR can run with Java 8+.
- java -jar Baithak_Cloud_Server.jar --web starts on the PORT environment variable or 10000.
- Test privately at http://127.0.0.1:10000/healthz and ws://127.0.0.1:10000/ws.
- For internet access, use a trusted TLS-terminating reverse proxy. Do not expose plain WS/TCP publicly. For legacy LAN-only mode, use java -jar Baithak_Cloud_Server.jar 38571.

## Build the Android APK
Open Baithak 2.0 source in Android Studio (JDK 17, Android SDK 35, Gradle/AGP per project); Build APK(s). The Android package remains pk.baithak.online. The original game's signing key was unavailable, so a new Android debug/release APK won't update prior releases with another signer. Android SDK/compiler is absent in the current workspace; no installable APK has been produced here.

## Security and limitations
Room codes are randomly generated, server validates legal turn and actions, and it limits connections/message lengths/rates. A private room code acts as an invite, not an authenticated account; do not post codes publicly. Chat is in memory, live audio is not recorded. No persistent profiles, reconnect, or anti-cheat beyond rule validation. For Jackaroo, clients share the shuffle seed; trust your friends, since a modified client could inspect hidden cards. WebSocket connections do not resume an interrupted match. Free cloud service can sleep or restart; duration/availability is not guaranteed.

An optional manual GitHub Actions workflow (.github/workflows/android-debug.yml) can compile a debug APK in a GitHub repository using its hosted runner, subject to GitHub's available quotas. It has not been run here; the output must be obtained after a successful workflow. Do not distribute a debug build as a final release.
