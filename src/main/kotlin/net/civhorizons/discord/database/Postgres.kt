package net.civhorizons.discord.database

import com.zaxxer.hikari.HikariConfig
import com.zaxxer.hikari.HikariDataSource
import net.civhorizons.discord.DatabaseConfig
import org.flywaydb.core.Flyway
import javax.sql.DataSource

/**
 * Connecting to Postgres and migrating the bot's schema.
 */
object Postgres {

    /**
     * The bot's own schema. Horizons owns every other one, so never write to those.
     */
    const val SCHEMA = "discord"

    private const val POOL_SIZE = 2

    /**
     * Tables without a schema are looked up in [SCHEMA], so name the game's in full, such as `public.player`.
     */
    fun createPool(config: DatabaseConfig): HikariDataSource = HikariDataSource(
        HikariConfig().apply {
            poolName = "DiscordBot"
            jdbcUrl = config.url
            username = config.user
            password = config.password
            schema = SCHEMA
            maximumPoolSize = POOL_SIZE
            // Throw from the constructor if the first connection fails
            initializationFailTimeout = 1
        },
    )

    fun migrate(dataSource: DataSource) {
        Flyway.configure()
            .dataSource(dataSource)
            .schemas(SCHEMA)
            .locations("classpath:db/migration")
            .load()
            .migrate()
    }
}
