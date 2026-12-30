package net.civhorizons.discord.database

import net.civhorizons.discord.DatabaseConfig
import org.junit.jupiter.api.Tag
import org.junit.jupiter.api.Test
import org.junit.jupiter.api.assertThrows
import org.testcontainers.postgresql.PostgreSQLContainer
import java.sql.Connection
import java.sql.SQLException
import kotlin.test.assertEquals
import kotlin.test.assertTrue

/**
 * Uses a login like the one in production, which owns the bot's schema and can only read the game's data.
 */
@Tag("integration")
class PostgresTest {

    @Test
    fun `the bot migrates its own schema and only reads the game's`() {
        PostgreSQLContainer("postgres:17").use { container ->
            container.start()
            container.createConnection("").use {
                it.run("CREATE TABLE player (id int)")
                it.run("INSERT INTO player VALUES (1)")
                it.run("CREATE ROLE discord_bot LOGIN PASSWORD 'password'")
                it.run("CREATE SCHEMA discord AUTHORIZATION discord_bot")
                it.run("GRANT SELECT ON player TO discord_bot")
            }

            Postgres.createPool(DatabaseConfig(container.jdbcUrl, "discord_bot", "password")).use { pool ->
                Postgres.migrate(pool)
                // Again, as on every later start
                Postgres.migrate(pool)

                pool.connection.use {
                    it.run("CREATE TABLE example (id int)")
                    assertEquals("discord", it.text("SELECT schemaname FROM pg_tables WHERE tablename = 'example'"))
                    assertEquals("1", it.text("SELECT id FROM public.player"))
                    val error = assertThrows<SQLException> { it.run("DELETE FROM public.player") }
                    assertTrue("permission denied" in error.message.orEmpty())
                }
            }
        }
    }

    private fun Connection.run(sql: String) {
        createStatement().use { it.execute(sql) }
    }

    private fun Connection.text(sql: String): String = createStatement().use { statement ->
        statement.executeQuery(sql).use { rows ->
            rows.next()
            rows.getString(1)
        }
    }
}
