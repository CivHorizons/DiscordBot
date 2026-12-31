package net.civhorizons.discord.ban.data

import net.civhorizons.discord.ban.model.LoggedBan
import java.sql.ResultSet
import java.util.UUID
import javax.sql.DataSource

/**
 * The bans given in the game since the public ban log started, and the messages about them.
 */
class BanLogRepository(private val dataSource: DataSource) {

    /**
     * The bans that have no message yet, or whose message doesn't say they were lifted, oldest first.
     */
    fun findOutdated(): List<LoggedBan> = dataSource.connection.use { connection ->
        connection.prepareStatement(
            """
            SELECT player_ban.id, player_ban.player_id, coalesce(player_ban.username, player.username) AS username,
                   scope <> 'DISCORD' AS covers_game, scope <> 'GAME' AS covers_discord,
                   coalesce(offense.name, player_ban.offense) AS offense, player_ban.created_at, expires_at, lifted_at,
                   lift_reason, message_id
            FROM public.player_ban JOIN ban_log ON player_ban.created_at >= started_at
            LEFT JOIN public.player ON player.id = player_ban.player_id
            LEFT JOIN public.offense ON offense.id = player_ban.offense
            LEFT JOIN ban_log_entry ON ban_id = player_ban.id
            WHERE message_id IS NULL OR (lifted_at IS NOT NULL AND NOT shows_lift)
            ORDER BY player_ban.created_at, player_ban.id
            """.trimIndent(),
        ).use { statement ->
            statement.executeQuery().use { rows -> buildList { while (rows.next()) add(rows.ban()) } }
        }
    }

    /**
     * Record that [messageId] is the message about [ban], and shows it as it is there.
     */
    fun saveEntry(ban: LoggedBan, messageId: Long) {
        dataSource.connection.use { connection ->
            connection.prepareStatement(
                """
                INSERT INTO ban_log_entry (ban_id, message_id, shows_lift) VALUES (?, ?, ?)
                ON CONFLICT (ban_id) DO UPDATE SET message_id = excluded.message_id, shows_lift = excluded.shows_lift
                """.trimIndent(),
            ).use {
                val values = listOf(ban.id, messageId, ban.lift != null)
                values.forEachIndexed { index, value -> it.setObject(index + 1, value) }
                it.executeUpdate()
            }
        }
    }

    private fun ResultSet.ban() = LoggedBan(
        id = getObject("id", UUID::class.java),
        playerId = getObject("player_id", UUID::class.java),
        player = getString("username"),
        coversGame = getBoolean("covers_game"),
        coversDiscord = getBoolean("covers_discord"),
        offense = getString("offense"),
        createdAt = getTimestamp("created_at").toInstant(),
        expiresAt = getTimestamp("expires_at")?.toInstant(),
        lift = getTimestamp("lifted_at")?.let { LoggedBan.Lift(it.toInstant(), getString("lift_reason")) },
        messageId = getLong("message_id").takeUnless { wasNull() },
    )
}
