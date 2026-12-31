package net.civhorizons.discord.ban.data

import net.civhorizons.discord.ban.model.Ban
import java.sql.ResultSet
import java.sql.Types
import java.util.UUID
import javax.sql.DataSource

/**
 * The bans given in the game, by the Discord accounts of the players they're for, and which of those were told.
 */
class BanRepository(private val dataSource: DataSource) {

    /**
     * The bans [discordId] is under now, the longest first.
     */
    fun findBans(discordId: Long): List<Ban> = find(discordId)[discordId].orEmpty()

    /**
     * Every Discord account that is under a ban now, with its bans, the longest first.
     */
    fun findAllBans(): Map<Long, List<Ban>> = find(null)

    /**
     * Record that [discordId] is being told about [ban].
     *
     * @return false if that was already recorded
     */
    fun addNotice(ban: UUID, discordId: Long): Boolean =
        update("INSERT INTO ban_notice (ban_id, discord_id) VALUES (?, ?) ON CONFLICT DO NOTHING", ban, discordId)

    /**
     * Forget that [discordId] was told about [ban], as the message couldn't be sent.
     */
    fun removeNotice(ban: UUID, discordId: Long) {
        update("DELETE FROM ban_notice WHERE ban_id = ? AND discord_id = ?", ban, discordId)
    }

    private fun update(sql: String, ban: UUID, discordId: Long): Boolean = dataSource.connection.use { connection ->
        connection.prepareStatement(sql).use {
            it.setObject(1, ban)
            it.setLong(2, discordId)
            it.executeUpdate() > 0
        }
    }

    // Links that were removed count too, so nobody gets out of a ban by losing theirs
    private fun find(discordId: Long?): Map<Long, List<Ban>> = dataSource.connection.use { connection ->
        connection.prepareStatement(
            """
            SELECT DISTINCT linked_account.discord_id, player_ban.id, scope <> 'DISCORD' AS covers_game,
                   scope <> 'GAME' AS covers_discord, coalesce(offense.name, player_ban.offense) AS offense, reason,
                   expires_at, sent_at IS NOT NULL AS is_told
            FROM linked_account JOIN public.player_ban ON player_ban.player_id = linked_account.player_id
            LEFT JOIN public.offense ON offense.id = player_ban.offense
            LEFT JOIN ban_notice ON ban_id = player_ban.id AND ban_notice.discord_id = linked_account.discord_id
            WHERE lifted_at IS NULL AND (expires_at IS NULL OR expires_at > now())
              AND linked_account.discord_id = coalesce(?, linked_account.discord_id)
            ORDER BY expires_at DESC NULLS FIRST
            """.trimIndent(),
        ).use { statement ->
            statement.setObject(1, discordId, Types.BIGINT)
            statement.executeQuery().use { rows ->
                val bans = mutableMapOf<Long, MutableList<Ban>>()
                while (rows.next()) bans.getOrPut(rows.getLong("discord_id")) { mutableListOf() } += rows.ban()
                bans
            }
        }
    }

    private fun ResultSet.ban() = Ban(
        id = getObject("id", UUID::class.java),
        coversGame = getBoolean("covers_game"),
        coversDiscord = getBoolean("covers_discord"),
        offense = getString("offense"),
        reason = getString("reason"),
        expiresAt = getTimestamp("expires_at")?.toInstant(),
        isTold = getBoolean("is_told"),
    )
}
