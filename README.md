# Baithak 2.1 — Owner-approved private access

## What changed
- The cloud server refuses a legacy client or an unapproved phone before creating/joining any room. The 9-character room invite is not sufficient on its own.
- Each Android installation generates a cryptographically random 256-bit device credential. The credential stays in the Android app's private storage except when it authenticates to its chosen HTTPS/WSS server. The server stores only its SHA-256 fingerprint, registered display name, approval status, and registration time. A reinstallation or a new phone needs a fresh approval.
- The mobile-friendly admin panel at https://YOUR-RENDER-SERVICE/admin requires a long owner-only admin key. Approve, reject, block, remove, and reapprove devices, with pending/approved/restricted lists. Removing or blocking closes an active match for that identity. Removing lets that phone apply again (pending, not approved); blocking prevents it from applying again until admin reapproves it.
- Game state and live chat/voice relay remain in server RAM for the match only. No permanent chat or voice records on the server. Android keeps recent room chat locally (up to 200 messages, visible for 48 hours; purged on next app use/read/add); voice is not recorded. Offline gameplay stays available. No public matchmaking or unapproved cloud rooms.
- The admin panel and game endpoint use the same service. Only HTTPS/WSS should be used on the public internet. Java backend locally tested. Free hosting can sleep/restart, and matches do not resume after a restart.

## Durable cloud approval store (Supabase)
A free Render web service has an ephemeral disk, so approval records use a dedicated database. Create a **new dedicated Supabase Free project** (https://supabase.com/dashboard). Free projects may pause after about a week without enough activity; reopen/resume as needed. Do not upgrade to a paid plan without deciding separately.
1. From the project SQL Editor run the included setup.sql exactly once. It is idempotent. It creates only one approval-state row, enables RLS, denies anon/authenticated roles, and authorizes the game server role. The row is an encoded snapshot (not encryption).
2. In Supabase Project Settings / API Keys, get the Project URL and server-only **secret key** (sb_secret_...). Legacy service_role JWT also supported. Do not share either admin key or database secret in chat, source code, Android files or screenshots. A key grants broad database privileges, so use a dedicated project.
3. In Render's baithak-server service Environment, set:
   - BAITHAK_ADMIN_KEY: generate a long random secret (32+ chars); copy it somewhere private because this is the owner's admin login.
   - BAITHAK_DB_URL: the Supabase Project URL (https://YOUR-PROJECT.supabase.co; no /rest/v1 path).
   - BAITHAK_DB_KEY: the server-only Supabase secret key.
   - PORT is supplied by Render; default 10000.
4. Update the existing GitHub repository with the extracted private server package's Dockerfile and src folder. Include the new Java files and replace the old files. Keep setup.sql as a script only; never commit credentials. Repository can be public or private. For a private repository grant Render access only to that repo.
5. Deploy the existing free Render Web Service, select Docker, root directory empty, health check /healthz. The backend fails closed if the durable database or admin secret is missing. Deploy one instance. No local approval fallback is used on Render. When deployment is live, test the health path and open https://YOUR-RENDER-SERVICE/admin in your mobile browser. Sign in using the admin key you generated, not the database key.
6. Once a 2.1 Android APK is built, enter wss://YOUR-RENDER-SERVICE/ws in Online > Register / check approval. Enter the display name and submit the request. Compare the displayed shortened player ID with the admin panel, then approve. The user checks status again and can create/join a private room.
7. Use the APK with matching 2.1 protocol; V2.0 is intentionally denied. Android build remains pending in this workspace due missing SDK; optional GitHub Actions workflow is included in the Android source ZIP.

## Standalone development testing
For local tests set BAITHAK_ADMIN_KEY with a random 32+ character secret and BAITHAK_APPROVAL_FILE to a writable permanent path, then run java -jar Baithak_Private_Server.jar --web. Local HTTP admin is only suitable for localhost. Public access needs a trusted TLS-terminating proxy. The Android client deliberately accepts only wss:// URLs for private cloud play. For a proper public server supply the cloud database variables. 
Database storage failure denies access until state can be reloaded. Keep one instance, otherwise snapshots can overwrite each other. Back up approval data securely; live chat/voice is not saved in it.
Supabase SQL and real cloud deployment require verification after account setup; do not assume the external database is live from local tests.
