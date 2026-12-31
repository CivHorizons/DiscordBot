# Horizons Discord bot

Connects our Discord server to [Horizons](https://github.com/CivHorizons/Horizons), the mod our game server runs.

## Getting started

You need Java 25+, Docker, and a Discord server to test in.

1. Create an application at <https://discord.com/developers/applications>, and invite its bot to your server with the
   `bot` and `applications.commands` scopes and the Manage Roles permission. Turn on the Server Members intent on the
   application's Bot page, or the bot can't log in.
2. Create three roles in your server, below the bot's own role: one for linked players, one for players banned from the
   game and one for players banned from Discord. See [Bans](#bans) for how to set up the last one.
3. Create a channel for the public ban log. See [Ban log](#ban-log) for its permissions.
4. Run `docker compose up -d` in Horizons to start the development database.
5. Copy `.env.example` to `.env` and fill in the bot's token and the ids of your server, the roles and the channel.
6. Start the bot:

```bash
set -a && . ./.env && set +a && ./gradlew run
```

Use `/ping` in your server to check that it works.

Run `./gradlew test` for the unit tests, and `./gradlew integrationTest` for the ones that use a database. Those start
their own throwaway Postgres with Testcontainers, so Docker must be running. `./gradlew check` runs both, and detekt.

## Bans

Every minute, the bot reads the bans given in the game and updates the roles of the players they're for. There is a role
for each type of ban, and a player banned from both the game and Discord has both.

- **Banned from the game:** only shows that they are. They keep the linked players' role.
- **Banned from Discord:** has to hide everything but the appeals channel. Deny it View Channel in every other category
  and channel. The bot takes the linked players' role while the ban lasts, but any other role that allows View Channel
  in a channel still shows it, as Discord puts that above the denial. The bot also sends the player a direct message
  with the reason and how to appeal, once for each ban.

A ban follows every Discord account the player ever linked, but only the one linked now is sent the message. Players who
never linked one are left alone until they do. For everyone else the bans on record decide, so the bot takes back a
banned role given by hand.

### Ban log

The bot posts every ban in a public channel, also ones that only cover the game, and edits the message if the ban is
lifted or replaced by a harsher one. It shows the player's name, the offense, the length, what the ban covers and why it
was lifted. The reason the player was told, staff's notes and who gave the ban are never shown.

Allow the bot View Channel and Send Messages in the channel, and deny everyone else Send Messages. Bans given before the
bot first ran with a ban log are left out. A message that staff delete isn't posted again. If you switch to another
channel, the messages in the old one are no longer updated.

## Releasing

GitHub Actions publishes the bot as a Docker image, `ghcr.io/civhorizons/discord-bot`, under the `botVersion` in
`gradle.properties`:

- Every push to `develop` publishes the snapshot, such as `0.1.0-SNAPSHOT`, over the one before it.
- Pushing a tag such as `v0.1.0` publishes the release `0.1.0`.

## Database

The bot shares a Postgres database with Horizons. It keeps its own data in the `discord` schema, and its migrations are in
`src/main/resources/db/migration`. It only reads the game's tables, which belong to Horizons:
`player`, `discord_link_code`, `player_ban` and `offense`.

In production its login owns the `discord` schema and can't write to anything else. The development login can, so be
careful there.
