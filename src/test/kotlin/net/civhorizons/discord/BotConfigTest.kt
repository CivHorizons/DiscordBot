package net.civhorizons.discord

import org.junit.jupiter.api.Test
import org.junit.jupiter.api.assertThrows
import kotlin.test.assertEquals

class BotConfigTest {

    private val env = mapOf(
        "DISCORD_TOKEN" to "token",
        "DISCORD_GUILD_ID" to "123456789012345678",
        "DISCORD_AUTH_ROLE_ID" to "987654321098765432",
        "DISCORD_GAME_BANNED_ROLE_ID" to "987654321098765433",
        "DISCORD_BANNED_ROLE_ID" to "987654321098765434",
        "DISCORD_BAN_LOG_CHANNEL_ID" to "123456789012345679",
        "DB_URL" to "jdbc:postgresql://localhost:5432/horizons",
        "DB_USER" to "discord_bot",
        "DB_PASSWORD" to "password",
    )

    @Test
    fun `reads every setting`() {
        val config = BotConfig.fromEnvironment(env)

        assertEquals("token", config.token)
        assertEquals(123456789012345678, config.guildId)
        assertEquals(987654321098765432, config.roles.linked)
        assertEquals(987654321098765433, config.roles.gameBanned)
        assertEquals(987654321098765434, config.roles.discordBanned)
        assertEquals(123456789012345679, config.banLogChannelId)
        assertEquals("jdbc:postgresql://localhost:5432/horizons", config.database.url)
        assertEquals("discord_bot", config.database.user)
        assertEquals("password", config.database.password)
    }

    @Test
    fun `names the setting that is missing or blank`() {
        for (name in env.keys) {
            for (broken in listOf(env - name, env + (name to " "))) {
                val error = assertThrows<IllegalArgumentException> { BotConfig.fromEnvironment(broken) }
                assertEquals("$name is not set", error.message)
            }
        }
    }

    @Test
    fun `refuses an id that isn't a number`() {
        for (name in env.keys.filter { it.endsWith("_ID") }) {
            assertThrows<IllegalArgumentException> { BotConfig.fromEnvironment(env + (name to "Horizons")) }
        }
    }

    @Test
    fun `refuses one role for two purposes`() {
        val linked = env.getValue("DISCORD_AUTH_ROLE_ID")
        assertThrows<IllegalArgumentException> {
            BotConfig.fromEnvironment(env + ("DISCORD_BANNED_ROLE_ID" to linked))
        }
    }
}
