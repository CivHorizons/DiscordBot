package net.civhorizons.discord.database

import net.civhorizons.discord.database.TestDatabase.run
import org.junit.jupiter.api.Tag
import org.junit.jupiter.api.Test
import org.junit.jupiter.api.assertThrows
import java.sql.SQLException
import kotlin.test.assertEquals
import kotlin.test.assertTrue

@Tag("integration")
class PostgresTest {

    @Test
    fun `the bot's tables are in its own schema, also after a restart`() {
        Postgres.migrate(TestDatabase.dataSource)

        TestDatabase.dataSource.connection.use { connection ->
            connection.createStatement().use { statement ->
                statement.executeQuery("SELECT schemaname FROM pg_tables WHERE tablename = 'linked_account'").use {
                    assertTrue(it.next())
                    assertEquals("discord", it.getString(1))
                }
            }
        }
    }

    @Test
    fun `the bot can't change the game's data`() {
        TestDatabase.dataSource.connection.use {
            val error = assertThrows<SQLException> { it.run("DELETE FROM public.player") }
            assertTrue("permission denied" in error.message.orEmpty())
        }
    }
}
