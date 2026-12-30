# Horizons Discord bot

Connects our Discord server to [Horizons](https://github.com/CivHorizons/Horizons), the mod our game server runs.

## Getting started

You need Java 25+, Docker, and a Discord server to test in.

1. Create an application at <https://discord.com/developers/applications>, and invite its bot to your server with the
   `bot` and `applications.commands` scopes. It needs no permissions or privileged intents.
2. Run `docker compose up -d` in Horizons to start the development database.
3. Copy `.env.example` to `.env` and fill in the bot's token and the id of your server.
4. Start the bot:

```bash
set -a && . ./.env && set +a && ./gradlew run
```

Use `/ping` in your server to check that it works.

Run `./gradlew test` for the unit tests, and `./gradlew integrationTest` for the ones that use a database. Those start
their own throwaway Postgres with Testcontainers, so Docker must be running. `./gradlew check` runs both, and detekt.

## Database

The bot shares a Postgres database with Horizons. It keeps its own data in the `discord` schema, and its migrations are in
`src/main/resources/db/migration`. It only reads the game's tables, which belong to Horizons:
`player` and `discord_link_code`.

In production its login owns the `discord` schema and can't write to anything else. The development login can, so be
careful there.
