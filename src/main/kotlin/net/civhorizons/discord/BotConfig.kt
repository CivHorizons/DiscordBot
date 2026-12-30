package net.civhorizons.discord

/**
 * The bot's settings, read from environment variables.
 *
 * @param guildId the Discord server the bot's commands are registered in
 * @param authRoleId the role linked players have there
 */
class BotConfig(
    val token: String,
    val guildId: Long,
    val authRoleId: Long,
    val database: DatabaseConfig,
) {
    companion object {
        const val ENV_TOKEN = "DISCORD_TOKEN"
        const val ENV_GUILD_ID = "DISCORD_GUILD_ID"
        const val ENV_AUTH_ROLE_ID = "DISCORD_AUTH_ROLE_ID"

        /**
         * @throws IllegalArgumentException if a setting is missing or can't be used
         */
        fun fromEnvironment(env: Map<String, String> = System.getenv()): BotConfig = BotConfig(
            token = env.required(ENV_TOKEN),
            guildId = env.requiredId(ENV_GUILD_ID),
            authRoleId = env.requiredId(ENV_AUTH_ROLE_ID),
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

private fun Map<String, String>.requiredId(name: String): Long =
    requireNotNull(required(name).toLongOrNull()) { "$name must be an id from Discord, which is a number" }
