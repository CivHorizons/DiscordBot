FROM eclipse-temurin:25-jdk AS build
WORKDIR /build
# On their own, so a code change doesn't download Gradle again
COPY gradlew ./
COPY gradle/ gradle/
RUN ./gradlew --version
COPY . .
RUN ./gradlew installDist --no-daemon

FROM eclipse-temurin:25-jre
COPY --from=build /build/build/install/DiscordBot /opt/discord-bot
ENV JAVA_OPTS="-Xmx96m -XX:+UseSerialGC"
USER 1000:1000
ENTRYPOINT ["/opt/discord-bot/bin/DiscordBot"]
