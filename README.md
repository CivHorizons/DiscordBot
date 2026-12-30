# Horizons Discord bot

Connects our Discord server to [Horizons](https://github.com/CivHorizons/Horizons), the mod our game server runs.

## Getting started

You need Java 25+, Docker, and a Discord server to test in.

1. Create an application at <https://discord.com/developers/applications>, and invite its bot to your server with the
   `bot` and `applications.commands` scopes and the Manage Roles permission. Turn on the Server Members intent on the
   application's Bot page, or the bot can't log in.
2. Create a role for linked players in your server, below the bot's own role.
3. Run `docker compose up -d` in Horizons to start the development database.
4. Copy `.env.example` to `.env` and fill in the bot's token and the ids of your server and the role.
5. Start the bot:

```bash
set -a && . ./.env && set +a && ./gradlew run
```

Use `/ping` in your server to check that it works.

Run `./gradlew test` for the unit tests, and `./gradlew integrationTest` for the ones that use a database. Those start
their own throwaway Postgres with Testcontainers, so Docker must be running. `./gradlew check` runs both, and detekt.

## Releasing

GitHub Actions publishes the bot as a Docker image, `ghcr.io/civhorizons/discord-bot`, under the `botVersion` in
`gradle.properties`:

- Every push to `develop` publishes the snapshot, such as `0.1.0-SNAPSHOT`, over the one before it.
- Pushing a tag such as `v0.1.0` publishes the release `0.1.0`.

## Database

The bot shares a Postgres database with Horizons. It keeps its own data in the `discord` schema, and its migrations are in
`src/main/resources/db/migration`. It only reads the game's tables, which belong to Horizons:
`player` and `discord_link_code`.

In production its login owns the `discord` schema and can't write to anything else. The development login can, so be
careful there.
