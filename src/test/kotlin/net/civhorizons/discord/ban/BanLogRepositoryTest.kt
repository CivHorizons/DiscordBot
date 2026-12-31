package net.civhorizons.discord.ban

import net.civhorizons.discord.ban.data.BanLogRepository
import net.civhorizons.discord.ban.model.LoggedBan
import net.civhorizons.discord.database.TestDatabase
import org.junit.jupiter.api.BeforeEach
import org.junit.jupiter.api.Tag
import org.junit.jupiter.api.Test
import java.time.Duration
import java.util.UUID
import kotlin.test.assertEquals
import kotlin.test.assertNotNull
import kotlin.test.assertNull

@Tag("integration")
class BanLogRepositoryTest {

    private val repository = BanLogRepository(TestDatabase.dataSource)
    private val lagi = UUID.randomUUID()

    @BeforeEach
    fun setUp() = TestDatabase.reset()

    private fun ban(
        scope: String = "GAME",
        username: String? = "Lagiacrus",
        offense: String? = null,
        created: String = "0 seconds",
        expires: String? = null,
    ): UUID {
        val id = UUID.randomUUID()
        TestDatabase.asGame(
            """
            INSERT INTO player_ban (id, player_id, username, scope, offense, reason, created_at, expires_at) VALUES (
                '$id', '$lagi', ${sql(username)}, '$scope', ${sql(offense)}, 'Secret', now() + interval '$created',
                now() + ${expires?.let { "interval '$it'" }}
            )
            """,
        )
        return id
    }

    private fun lift(ban: UUID, reason: String?) =
        TestDatabase.asGame("UPDATE player_ban SET lifted_at = now(), lift_reason = ${sql(reason)} WHERE id = '$ban'")

    private fun sql(text: String?) = text?.let { "'$it'" }

    @Test
    fun `finds what the log shows about a ban`() {
        TestDatabase.asGame("INSERT INTO offense VALUES ('HateSpeech', 'Hate speech')")
        val id = ban("GAME_AND_DISCORD", offense = "HateSpeech", expires = "7 days")

        val ban = repository.findOutdated().single()
        val expected = LoggedBan(
            id, lagi, "Lagiacrus", coversGame = true, coversDiscord = true, "Hate speech", ban.createdAt,
            ban.createdAt + Duration.ofDays(7), lift = null, messageId = null,
        )
        assertEquals(expected, ban)
    }

    @Test
    fun `a ban without a name has the one the player was last seen with`() {
        ban(username = null)
        assertNull(repository.findOutdated().single().player)
        TestDatabase.asGame("INSERT INTO player VALUES ('$lagi', 'Lagi')")
        assertEquals("Lagi", repository.findOutdated().single().player)
    }

    @Test
    fun `bans from before the log started stay out, even once they are lifted`() {
        val old = ban(created = "-1 day")
        assertEquals(emptyList(), repository.findOutdated())
        lift(old, null)
        assertEquals(emptyList(), repository.findOutdated())
    }

    @Test
    fun `bans that already ended are still found, oldest first`() {
        val second = ban(created = "2 seconds", expires = "3 seconds")
        val first = ban(created = "1 second")
        lift(first, "Mistake")
        assertEquals(listOf(first, second), repository.findOutdated().map { it.id })
    }

    @Test
    fun `a ban is found until its message shows it as it is`() {
        val id = ban()
        repository.saveEntry(repository.findOutdated().single(), MESSAGE)
        assertEquals(emptyList(), repository.findOutdated())

        lift(id, "Mistake")
        val lifted = repository.findOutdated().single()
        assertEquals(MESSAGE, lifted.messageId)
        assertEquals("Mistake", assertNotNull(lifted.lift).reason)

        repository.saveEntry(lifted, MESSAGE)
        assertEquals(emptyList(), repository.findOutdated())
    }

    private companion object {
        const val MESSAGE = 123456789012345678
    }
}
