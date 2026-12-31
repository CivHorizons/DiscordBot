package net.civhorizons.discord.ban

import net.civhorizons.discord.ban.data.BanRepository
import net.civhorizons.discord.ban.model.Ban
import net.civhorizons.discord.database.TestDatabase
import net.civhorizons.discord.database.TestDatabase.run
import org.junit.jupiter.api.BeforeEach
import org.junit.jupiter.api.Tag
import org.junit.jupiter.api.Test
import org.junit.jupiter.api.assertThrows
import java.sql.SQLException
import java.util.UUID
import kotlin.test.assertEquals
import kotlin.test.assertFalse
import kotlin.test.assertNotNull
import kotlin.test.assertTrue

@Tag("integration")
class BanRepositoryTest {

    private val repository = BanRepository(TestDatabase.dataSource)
    private val lagi = UUID.randomUUID()
    private val rath = UUID.randomUUID()

    @BeforeEach
    fun setUp() = TestDatabase.reset()

    private fun link(discordId: Long, player: UUID, unlinked: Boolean = false) {
        val unlinkedAt = if (unlinked) "now()" else "NULL"
        TestDatabase.dataSource.connection.use {
            it.run(
                "INSERT INTO linked_account (code_id, discord_id, player_id, unlinked_at) " +
                    "VALUES (gen_random_uuid(), $discordId, '$player', $unlinkedAt)",
            )
        }
    }

    private fun ban(
        player: UUID,
        scope: String,
        reason: String,
        offense: String? = null,
        expires: String? = null,
        lifted: Boolean = false,
    ) = TestDatabase.asGame(
        """
        INSERT INTO player_ban (player_id, scope, reason, offense, expires_at, lifted_at) VALUES (
            '$player', '$scope', '$reason', ${offense?.let { "'$it'" }}, now() + ${expires?.let { "interval '$it'" }},
            ${if (lifted) "now()" else null}
        )
        """,
    )

    private fun reasons(discordId: Long) = repository.findBans(discordId).map { it.reason }

    @Test
    fun `finds what a ban covers and the name of its offense`() {
        link(DISCORD, lagi)
        TestDatabase.asGame("INSERT INTO offense VALUES ('HateSpeech', 'Hate speech')")
        ban(lagi, "GAME_AND_DISCORD", "Slurs", offense = "HateSpeech")

        val ban = repository.findBans(DISCORD).single()
        assertEquals(
            Ban(ban.id, coversGame = true, coversDiscord = true, "Hate speech", "Slurs", null, isTold = false),
            ban,
        )
        assertEquals(mapOf(DISCORD to listOf(ban)), repository.findAllBans())
    }

    @Test
    fun `tells bans from the game and from Discord apart`() {
        link(DISCORD, lagi)
        link(OTHER_DISCORD, rath)
        ban(lagi, "GAME", "Cheating")
        ban(rath, "DISCORD", "Spamming", offense = "Unnamed")

        val game = repository.findBans(DISCORD).single()
        assertEquals(true to false, game.coversGame to game.coversDiscord)
        val discord = repository.findBans(OTHER_DISCORD).single()
        assertEquals(false to true, discord.coversGame to discord.coversDiscord)
        assertEquals("Unnamed", discord.offense)
    }

    @Test
    fun `only finds bans that still run, the longest first`() {
        link(DISCORD, lagi)
        ban(lagi, "DISCORD", "Expired", expires = "-1 second")
        ban(lagi, "DISCORD", "Lifted", lifted = true)
        assertEquals(emptyMap(), repository.findAllBans())

        ban(lagi, "DISCORD", "A day", expires = "1 day")
        ban(lagi, "DISCORD", "Forever")
        ban(lagi, "DISCORD", "A week", expires = "7 days")
        assertEquals(listOf("Forever", "A week", "A day"), reasons(DISCORD))
        assertNotNull(repository.findBans(DISCORD).last().expiresAt)
    }

    @Test
    fun `a ban follows every account the player ever linked, and nobody else's`() {
        link(DISCORD, lagi, unlinked = true)
        // Linked to the same player twice, which must not count the ban twice
        link(DISCORD, lagi, unlinked = true)
        link(OTHER_DISCORD, lagi)
        link(3, rath)
        ban(lagi, "DISCORD", "Spamming")

        assertEquals(setOf(DISCORD, OTHER_DISCORD), repository.findAllBans().keys)
        assertEquals(listOf("Spamming"), reasons(DISCORD))
        assertEquals(emptyList(), reasons(3))
    }

    @Test
    fun `each account is told about each ban once, unless that failed`() {
        link(DISCORD, lagi, unlinked = true)
        link(OTHER_DISCORD, lagi)
        ban(lagi, "DISCORD", "Spamming")
        val ban = repository.findBans(DISCORD).single()

        assertTrue(repository.addNotice(ban.id, DISCORD))
        assertFalse(repository.addNotice(ban.id, DISCORD))
        assertEquals(listOf(ban.copy(isTold = true)), repository.findBans(DISCORD))
        assertEquals(listOf(ban), repository.findBans(OTHER_DISCORD))

        // A longer ban in its place is another one to tell them about
        ban(lagi, "DISCORD", "Spamming again")
        assertEquals(setOf(true, false), repository.findBans(DISCORD).map { it.isTold }.toSet())

        repository.removeNotice(ban.id, DISCORD)
        assertTrue(repository.findBans(DISCORD).none { it.isTold })
    }

    @Test
    fun `the bot can't read staff's notes or who gave a ban`() {
        TestDatabase.dataSource.connection.use {
            assertThrows<SQLException> { it.run("SELECT notes FROM public.player_ban") }
            assertThrows<SQLException> { it.run("SELECT issued_by FROM public.player_ban") }
        }
    }

    private companion object {
        const val DISCORD = 123456789012345678
        const val OTHER_DISCORD = 876543210987654321
    }
}
