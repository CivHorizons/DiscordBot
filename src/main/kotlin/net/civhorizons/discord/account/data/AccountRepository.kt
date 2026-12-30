package net.civhorizons.discord.account.data

import net.civhorizons.discord.account.model.LinkResult
import net.civhorizons.discord.account.model.Player
import java.sql.Connection
import java.sql.PreparedStatement
import java.sql.ResultSet
import java.util.UUID
import javax.sql.DataSource

/**
 * Discord accounts and the players they belong to.
 */
class AccountRepository(private val dataSource: DataSource) {

    fun findPlayer(discordId: Long): Player? = dataSource.connection.use { it.findPlayer(discordId) }

    /**
     * Whether [discordId] is linked to a player now, or null if it never was.
     */
    fun isLinked(discordId: Long): Boolean? = dataSource.connection.use { connection ->
        connection.first(
            "SELECT unlinked_at IS NULL AS linked FROM linked_account WHERE discord_id = ? ORDER BY linked DESC",
            discordId,
        ) { it.getBoolean("linked") }
    }

    /**
     * Every Discord account that was ever linked, and whether it is now.
     */
    fun findLinked(): Map<Long, Boolean> = dataSource.connection.use { connection ->
        connection.prepareStatement(
            "SELECT discord_id, bool_or(unlinked_at IS NULL) AS linked FROM linked_account GROUP BY discord_id",
        ).use { statement ->
            statement.executeQuery().use { rows ->
                buildMap { while (rows.next()) put(rows.getLong("discord_id"), rows.getBoolean("linked")) }
            }
        }
    }

    /**
     * Link the player [code] was given to. Only a code that ends up linking an account is used up.
     */
    fun link(discordId: Long, code: String): LinkResult = dataSource.connection.use { connection ->
        connection.findPlayer(discordId)?.let { return LinkResult.AlreadyLinked(it) }
        val (codeId, player) = connection.findCode(code) ?: return LinkResult.WrongCode

        // Inserts nothing if the code was used before, or either account has a link. Waits for anyone linking right now
        val linked = connection.update(
            "INSERT INTO linked_account (code_id, discord_id, player_id) VALUES (?, ?, ?) ON CONFLICT DO NOTHING",
            codeId, discordId, player.id,
        )
        if (linked == 1) return LinkResult.Linked(player)

        // It may have been this Discord account, sending the command twice
        connection.findPlayer(discordId)?.let { return LinkResult.AlreadyLinked(it) }
        if (connection.isUsed(codeId)) LinkResult.WrongCode else LinkResult.PlayerTaken(player)
    }

    private fun Connection.findPlayer(discordId: Long): Player? = first(
        """
        SELECT player_id, username FROM linked_account LEFT JOIN public.player ON player.id = player_id
        WHERE discord_id = ? AND unlinked_at IS NULL
        """.trimIndent(),
        discordId,
    ) { it.player() }

    /**
     * The id of [code] and the player it was given to, unless it has expired.
     */
    private fun Connection.findCode(code: String): Pair<UUID, Player>? = first(
        """
        SELECT discord_link_code.id, player_id, username
        FROM public.discord_link_code LEFT JOIN public.player ON player.id = player_id
        WHERE code = ? AND expires_at > now()
        """.trimIndent(),
        code,
    ) { it.getObject("id", UUID::class.java) to it.player() }

    private fun Connection.isUsed(codeId: UUID): Boolean =
        first("SELECT FROM linked_account WHERE code_id = ?", codeId) { true } ?: false

    private fun ResultSet.player() = Player(getObject("player_id", UUID::class.java), getString("username"))

    private fun Connection.update(sql: String, vararg values: Any): Int = prepareStatement(sql).use {
        it.bind(values)
        it.executeUpdate()
    }

    private fun <T : Any> Connection.first(sql: String, vararg values: Any, read: (ResultSet) -> T): T? =
        prepareStatement(sql).use { statement ->
            statement.bind(values)
            statement.executeQuery().use { rows -> if (rows.next()) read(rows) else null }
        }

    private fun PreparedStatement.bind(values: Array<out Any>) =
        values.forEachIndexed { index, value -> setObject(index + 1, value) }
}
