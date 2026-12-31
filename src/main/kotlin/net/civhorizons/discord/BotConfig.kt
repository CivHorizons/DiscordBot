package net.civhorizons.discord

/**
 * The bot's settings, read from environment variables.
 *
 * @param guildId the Discord server the bot's commands are registered in
 * @param roles the roles it gives players there
 * @param banLogChannelId the channel there for the public ban log
 */
class BotConfig(
    val token: String,
    val guildId: Long,
    val roles: RoleConfig,
    val banLogChannelId: Long,
    val database: DatabaseConfig,
) {
    companion object {
        const val ENV_TOKEN = "DISCORD_TOKEN"
        const val ENV_GUILD_ID = "DISCORD_GUILD_ID"
        const val ENV_BAN_LOG_CHANNEL_ID = "DISCORD_BAN_LOG_CHANNEL_ID"

        /**
         * @throws IllegalArgumentException if a setting is missing or can't be used
         */
        fun fromEnvironment(env: Map<String, String> = System.getenv()): BotConfig = BotConfig(
            token = env.required(ENV_TOKEN),
            guildId = env.requiredId(ENV_GUILD_ID),
            roles = RoleConfig.fromEnvironment(env),
            banLogChannelId = env.requiredId(ENV_BAN_LOG_CHANNEL_ID),
            database = DatabaseConfig.fromEnvironment(env),
        )
    }
}

/**
 * The ids of the roles the bot gives players.
 *
 * @param linked for players who linked their account
 * @param gameBanned for players banned from the game
 * @param discordBanned for players banned from Discord
 */
class RoleConfig(val linked: Long, val gameBanned: Long, val discordBanned: Long) {
    init {
        require(setOf(linked, gameBanned, discordBanned).size == ROLES) { "Two of the roles have the same id" }
    }

    companion object {
        const val ENV_LINKED = "DISCORD_AUTH_ROLE_ID"
        const val ENV_GAME_BANNED = "DISCORD_GAME_BANNED_ROLE_ID"
        const val ENV_DISCORD_BANNED = "DISCORD_BANNED_ROLE_ID"

        private const val ROLES = 3

        fun fromEnvironment(env: Map<String, String>): RoleConfig = RoleConfig(
            linked = env.requiredId(ENV_LINKED),
            gameBanned = env.requiredId(ENV_GAME_BANNED),
            discordBanned = env.requiredId(ENV_DISCORD_BANNED),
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
