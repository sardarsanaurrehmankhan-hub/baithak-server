FROM eclipse-temurin:21-jdk AS build
WORKDIR /build
COPY src/ src/
RUN mkdir out && javac --release 8 -d out src/Game.java src/ChessGame.java src/LudoGame.java src/JackarooGame.java src/WsTransport.java src/OnlineWire.java src/OnlineEngine.java src/OnlineRoomServer.java src/OnlineSession.java src/VoiceLink.java src/SocialSession.java src/ApprovalStore.java src/ApprovalHttp.java src/PlayerIdentity.java src/AccountVerifier.java src/SupabaseVerifier.java src/ProfileHttp.java src/CardMatch.java src/ArenaGame.java src/BotPlayer.java && javac --release 8 -cp out -d /tmp/profile-tests src/ProfileHttpTest.java src/CardMatchTest.java src/MultiplayerTest.java src/BotTest.java src/JackarooRulesTest.java && java -Djava.awt.headless=true -cp /tmp/profile-tests:out pk.baithak.ProfileHttpTest && java -cp /tmp/profile-tests:out pk.baithak.CardMatchTest && java -cp /tmp/profile-tests:out pk.baithak.MultiplayerTest && java -cp /tmp/profile-tests:out pk.baithak.BotTest && java -cp /tmp/profile-tests:out pk.baithak.JackarooRulesTest && jar --create --file server.jar --main-class pk.baithak.OnlineRoomServer -C out .

FROM eclipse-temurin:21-jre
WORKDIR /app
COPY --from=build /build/server.jar /app/server.jar
RUN groupadd --system baithak && useradd --system --gid baithak --no-create-home baithak
USER baithak
ENV PORT=10000
EXPOSE 10000
ENTRYPOINT ["java","-Xms16m","-Xmx160m","-Xss256k","-jar","/app/server.jar","--web"]

