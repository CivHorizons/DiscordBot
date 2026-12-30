package net.civhorizons.discord

/**
 * The bot's settings, read from environment variables.
 *
 * @param guildId the Discord server the bot's commands are registered in
 */
class BotConfig(
    val token: String,
    val guildId: Long,
    val database: DatabaseConfig,
) {
    companion object {
        const val ENV_TOKEN = "DISCORD_TOKEN"
        const val ENV_GUILD_ID = "DISCORD_GUILD_ID"

        /**
         * @throws IllegalArgumentException if a setting is missing or can't be used
         */
        fun fromEnvironment(env: Map<String, String> = System.getenv()): BotConfig = BotConfig(
            token = env.required(ENV_TOKEN),
            guildId = requireNotNull(env.required(ENV_GUILD_ID).toLongOrNull()) {
                "$ENV_GUILD_ID must be the id of a Discord server"
            },
            database = DatabaseConfig.fromEnvironment(env),
        )
    }
}

/**
 * How to log in to the Postgres database shared with Horizons.
 */
class DatabaseConfig(val url: String, val user: String, val password: String) {
    companion object {
        const val ENV_URL = "DB_URL"
        const val ENV_USER = "DB_USER"
        const val ENV_PASSWORD = "DB_PASSWORD"

        fun fromEnvironment(env: Map<String, String>): DatabaseConfig = DatabaseConfig(
            url = env.required(ENV_URL),
            user = env.required(ENV_USER),
            password = env.required(ENV_PASSWORD),
        )
    }
}

private fun Map<String, String>.required(name: String): String =
    requireNotNull(this[name]?.trim()?.ifEmpty { null }) { "$name is not set" }
