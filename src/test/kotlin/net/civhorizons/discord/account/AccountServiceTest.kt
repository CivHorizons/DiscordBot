package net.civhorizons.discord.account

import net.civhorizons.discord.account.data.AccountRepository
import net.civhorizons.discord.account.model.LinkResult
import net.civhorizons.discord.account.model.Player
import net.civhorizons.discord.database.TestDatabase
import net.civhorizons.discord.database.TestDatabase.run
import org.junit.jupiter.api.BeforeEach
import org.junit.jupiter.api.Tag
import org.junit.jupiter.api.Test
import java.util.UUID
import java.util.concurrent.Callable
import java.util.concurrent.Executors
import kotlin.test.assertEquals
import kotlin.test.assertIs
import kotlin.test.assertNull
import kotlin.time.Duration.Companion.minutes

@Tag("integration")
class AccountServiceTest {

    private val service = AccountService(AccountRepository(TestDatabase.dataSource), TryLimiter(100, 10.minutes))
    private val lagi = Player(UUID.randomUUID(), "Lagi")
    private val rath = Player(UUID.randomUUID(), "Rath")

    @BeforeEach
    fun setUp() {
        TestDatabase.reset()
        for (player in listOf(lagi, rath)) {
            TestDatabase.asGame("INSERT INTO player VALUES ('${player.id}', '${player.username}')")
        }
    }

    /**
     * Give [player] a code in place of their last one, as the game does.
     */
    private fun give(player: Player, code: String, expires: String = "10 minutes") = TestDatabase.asGame(
        """
        DELETE FROM discord_link_code WHERE player_id = '${player.id}';
        INSERT INTO discord_link_code
        VALUES ('${UUID.randomUUID()}', '${player.id}', '$code', now() + interval '$expires')
        """,
    )

    /**
     * Remove a link, as staff do by hand.
     */
    private fun removeLink(discordId: Long) = TestDatabase.dataSource.connection.use {
        it.run("UPDATE linked_account SET unlinked_at = now() WHERE discord_id = $discordId")
    }

    @Test
    fun `a code links the player it was given to, however it's typed`() {
        give(lagi, "K7M4XP")
        give(rath, "AAAAAA")

        assertNull(service.getPlayer(DISCORD))
        assertEquals(LinkResult.Linked(lagi), service.link(DISCORD, " k7m-4xp "))
        assertEquals(lagi, service.getPlayer(DISCORD))
        assertNull(service.getPlayer(OTHER_DISCORD))
    }

    @Test
    fun `a player whose name isn't known can link`() {
        val unknown = Player(UUID.randomUUID(), null)
        give(unknown, "K7M4XP")

        assertEquals(LinkResult.Linked(unknown), service.link(DISCORD, "K7M4XP"))
        assertEquals(unknown, service.getPlayer(DISCORD))
    }

    @Test
    fun `a wrong or expired code doesn't link`() {
        give(lagi, "K7M4XP", expires = "-1 second")

        assertEquals(LinkResult.WrongCode, service.link(DISCORD, "K7M4XP"))
        assertEquals(LinkResult.WrongCode, service.link(DISCORD, "AAAAAA"))
        assertEquals(LinkResult.WrongCode, service.link(DISCORD, ""))
        assertNull(service.getPlayer(DISCORD))
    }

    @Test
    fun `a code can't be used again, even once its link is removed`() {
        give(lagi, "K7M4XP")
        service.link(DISCORD, "K7M4XP")
        assertEquals(LinkResult.WrongCode, service.link(OTHER_DISCORD, "K7M4XP"))

        removeLink(DISCORD)
        assertNull(service.getPlayer(DISCORD))
        assertEquals(LinkResult.WrongCode, service.link(DISCORD, "K7M4XP"))

        give(lagi, "BBBBBB")
        assertEquals(LinkResult.Linked(lagi), service.link(OTHER_DISCORD, "BBBBBB"))
    }

    @Test
    fun `a linked Discord account can't take another player, and doesn't use up the code`() {
        give(lagi, "K7M4XP")
        give(rath, "AAAAAA")
        service.link(DISCORD, "K7M4XP")

        assertEquals(LinkResult.AlreadyLinked(lagi), service.link(DISCORD, "AAAAAA"))
        assertEquals(LinkResult.Linked(rath), service.link(OTHER_DISCORD, "AAAAAA"))
    }

    @Test
    fun `a linked player can't take another Discord account, and doesn't use up the code`() {
        give(lagi, "K7M4XP")
        service.link(DISCORD, "K7M4XP")
        give(lagi, "BBBBBB")

        assertEquals(LinkResult.PlayerTaken(lagi), service.link(OTHER_DISCORD, "BBBBBB"))
        removeLink(DISCORD)
        assertEquals(LinkResult.Linked(lagi), service.link(OTHER_DISCORD, "BBBBBB"))
    }

    @Test
    fun `one code entered by many accounts at once links only one`() {
        give(lagi, "K7M4XP")

        val results = atOnce(*Array(20) { id -> { service.link(id.toLong(), "K7M4XP") } })
        assertEquals(1, results.count { it is LinkResult.Linked })
        assertEquals(19, results.count { it == LinkResult.WrongCode })
    }

    @Test
    fun `removed links stay on record`() {
        give(lagi, "K7M4XP")
        service.link(DISCORD, "K7M4XP")
        removeLink(DISCORD)
        give(lagi, "BBBBBB")
        service.link(OTHER_DISCORD, "BBBBBB")

        val links = buildMap {
            TestDatabase.dataSource.connection.use { connection ->
                connection.prepareStatement(
                    "SELECT discord_id, unlinked_at FROM linked_account WHERE player_id = ?",
                ).use { statement ->
                    statement.setObject(1, lagi.id)
                    val rows = statement.executeQuery()
                    while (rows.next()) put(rows.getLong("discord_id"), rows.getTimestamp("unlinked_at") != null)
                }
            }
        }
        assertEquals(mapOf(DISCORD to true, OTHER_DISCORD to false), links)
    }

    @Test
    fun `accounts are known to be linked, no longer linked or never linked`() {
        val repository = AccountRepository(TestDatabase.dataSource)
        give(lagi, "K7M4XP")
        service.link(DISCORD, "K7M4XP")
        removeLink(DISCORD)
        give(rath, "AAAAAA")
        service.link(OTHER_DISCORD, "AAAAAA")

        assertEquals(mapOf(DISCORD to false, OTHER_DISCORD to true), repository.findLinked())
        assertEquals(false, repository.isLinked(DISCORD))
        assertEquals(true, repository.isLinked(OTHER_DISCORD))
        assertNull(repository.isLinked(1))

        // Linked again, with the removed link still on record
        give(lagi, "BBBBBB")
        service.link(DISCORD, "BBBBBB")
        assertEquals(true, repository.isLinked(DISCORD))
        assertEquals(mapOf(DISCORD to true, OTHER_DISCORD to true), repository.findLinked())
    }

    @Test
    fun `out of tries, even the right code doesn't link`() {
        val limited = AccountService(AccountRepository(TestDatabase.dataSource), TryLimiter(1, 10.minutes))
        give(lagi, "K7M4XP")

        assertEquals(LinkResult.WrongCode, limited.link(DISCORD, "AAAAAA"))
        assertEquals(LinkResult.TooManyTries, limited.link(DISCORD, "K7M4XP"))
        assertEquals(LinkResult.Linked(lagi), limited.link(OTHER_DISCORD, "K7M4XP"))
    }

    @Test
    fun `only wrong codes count as tries, 5 of them`() {
        val real = AccountService(AccountRepository(TestDatabase.dataSource))
        give(lagi, "K7M4XP")
        assertEquals(LinkResult.Linked(lagi), real.link(DISCORD, "K7M4XP"))
        repeat(10) { assertEquals(LinkResult.AlreadyLinked(lagi), real.link(DISCORD, "K7M4XP")) }
        removeLink(DISCORD)

        repeat(5) { assertEquals(LinkResult.WrongCode, real.link(DISCORD, "AAAAAA")) }
        assertEquals(LinkResult.TooManyTries, real.link(DISCORD, "AAAAAA"))
    }

    @Test
    fun `one account entering two codes at once links only one, and keeps the other usable`() {
        repeat(ROUNDS) {
            TestDatabase.reset()
            give(lagi, "K7M4XP")
            give(rath, "AAAAAA")

            val results = atOnce({ service.link(DISCORD, "K7M4XP") }, { service.link(DISCORD, "AAAAAA") })
            val linked = results.filterIsInstance<LinkResult.Linked>().single().player.id
            assertEquals(linked, results.filterIsInstance<LinkResult.AlreadyLinked>().single().player.id)
            val unused = if (linked == lagi.id) "AAAAAA" else "K7M4XP"
            assertIs<LinkResult.Linked>(service.link(OTHER_DISCORD, unused))
        }
    }

    @Test
    fun `the same code sent twice at once never says it was wrong`() {
        repeat(ROUNDS) {
            TestDatabase.reset()
            give(lagi, "K7M4XP")

            val results = atOnce({ service.link(DISCORD, "K7M4XP") }, { service.link(DISCORD, "K7M4XP") })
            assertEquals(1, results.count { it is LinkResult.Linked })
            assertEquals(1, results.count { it is LinkResult.AlreadyLinked })
        }
    }

    private fun atOnce(vararg tasks: () -> LinkResult): List<LinkResult> =
        Executors.newVirtualThreadPerTaskExecutor().use { threads ->
            threads.invokeAll(tasks.map { Callable(it) }).map { it.get() }
        }

    private companion object {
        const val ROUNDS = 20

        const val DISCORD = 123456789012345678
        const val OTHER_DISCORD = 876543210987654321
    }
}
