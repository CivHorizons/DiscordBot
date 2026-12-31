package net.civhorizons.discord.database

import com.zaxxer.hikari.HikariDataSource
import net.civhorizons.discord.DatabaseConfig
import org.testcontainers.postgresql.PostgreSQLContainer
import java.sql.Connection

/**
 * One throwaway Postgres for the whole test run, with the game's tables the bot reads. Needs Docker.
 */
object TestDatabase {
    private val container: PostgreSQLContainer by lazy {
        PostgreSQLContainer("postgres:17").also { container ->
            container.start()
            container.createConnection("").use {
                it.run(GAME_TABLES)
                it.run("CREATE ROLE discord_bot LOGIN PASSWORD 'password'")
                it.run("CREATE SCHEMA discord AUTHORIZATION discord_bot")
                it.run("GRANT SELECT ON player, discord_link_code, offense TO discord_bot")
                it.run(
                    "GRANT SELECT (id, player_id, username, scope, offense, reason, created_at, expires_at, " +
                        "lifted_at, lift_reason) ON player_ban TO discord_bot",
                )
            }
        }
    }

    /**
     * Logged in like the bot in production, which owns its own schema and can only read the game's data.
     */
    val dataSource: HikariDataSource by lazy {
        Postgres.createPool(DatabaseConfig(container.jdbcUrl, "discord_bot", "password")).also(Postgres::migrate)
    }

    /**
     * Change the game's data, as only the game can.
     */
    fun asGame(sql: String) = container.createConnection("").use { it.run(sql) }

    /**
     * Empty every table, for a fresh start in each test.
     */
    fun reset() {
        dataSource.connection.use { it.run("TRUNCATE linked_account, ban_notice, ban_log_entry") }
        asGame("TRUNCATE player, discord_link_code, offense, player_ban")
    }

    fun Connection.run(sql: String) {
        createStatement().use { it.execute(sql) }
    }

    // From Horizons' migrations, without most of the columns the bot doesn't read
    private const val GAME_TABLES = """
        CREATE TABLE player (id uuid PRIMARY KEY, username text);
        CREATE TABLE discord_link_code (
            id         uuid PRIMARY KEY,
            player_id  uuid        NOT NULL UNIQUE,
            code       text        NOT NULL UNIQUE,
            expires_at timestamptz NOT NULL
        );
        CREATE TABLE offense (id text PRIMARY KEY, name text NOT NULL);
        CREATE TABLE player_ban (
            id          uuid PRIMARY KEY DEFAULT gen_random_uuid(),
            player_id   uuid        NOT NULL,
            username    text,
            scope       text        NOT NULL CHECK (scope IN ('GAME', 'DISCORD', 'GAME_AND_DISCORD')),
            offense     text,
            reason      text        NOT NULL,
            notes       text,
            issued_by   uuid,
            created_at  timestamptz NOT NULL DEFAULT now(),
            expires_at  timestamptz,
            lifted_at   timestamptz,
            lift_reason text
        );
    """
}
