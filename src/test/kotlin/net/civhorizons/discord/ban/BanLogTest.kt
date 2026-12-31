package net.civhorizons.discord.ban

import io.mockk.every
import io.mockk.mockk
import io.mockk.verify
import net.civhorizons.discord.ban.data.BanLogRepository
import net.civhorizons.discord.ban.model.LoggedBan
import net.dv8tion.jda.api.JDA
import net.dv8tion.jda.api.entities.Guild
import net.dv8tion.jda.api.entities.Message
import net.dv8tion.jda.api.entities.channel.middleman.GuildMessageChannel
import net.dv8tion.jda.api.exceptions.ErrorResponseException
import net.dv8tion.jda.api.requests.ErrorResponse
import net.dv8tion.jda.api.requests.restaction.MessageCreateAction
import net.dv8tion.jda.api.requests.restaction.MessageEditAction
import org.junit.jupiter.api.Test
import java.sql.SQLException
import java.time.Instant
import java.util.UUID
import kotlin.test.assertEquals
import kotlin.test.assertTrue

class BanLogTest {

    private val given = Instant.ofEpochSecond(1_800_000_000)
    private val ban = LoggedBan(
        id = UUID.randomUUID(),
        playerId = UUID.randomUUID(),
        player = "Lagiacrus",
        coversGame = true,
        coversDiscord = true,
        offense = "Hate speech",
        createdAt = given,
        expiresAt = null,
        lift = null,
        messageId = null,
    )
    private val lifted = ban.copy(lift = LoggedBan.Lift(given.plusSeconds(60), "Mistake"), messageId = MESSAGE)

    private val message = mockk<Message>(relaxed = true) { every { idLong } returns MESSAGE }
    private val sending = mockk<MessageCreateAction> {
        every { setAllowedMentions(emptyList()) } returns this
        every { complete() } returns message
    }
    private val editing = mockk<MessageEditAction> {
        every { setAllowedMentions(emptyList()) } returns this
        every { complete() } returns message
    }
    private val channel = mockk<GuildMessageChannel>(relaxed = true) {
        every { canTalk() } returns true
        every { sendMessage(any<CharSequence>()) } returns sending
        every { editMessageById(any<Long>(), any<CharSequence>()) } returns editing
    }
    private val guild = mockk<Guild>(relaxed = true)
    private val jda = mockk<JDA> { every { getGuildById(GUILD) } returns guild }
    private val repository = mockk<BanLogRepository>(relaxed = true)

    init {
        findChannel(channel)
    }

    private fun findChannel(found: GuildMessageChannel?) = every {
        hint(GuildMessageChannel::class)
        guild.getChannelById(GuildMessageChannel::class.java, CHANNEL)
    } returns found

    private fun update(vararg outdated: LoggedBan) {
        every { repository.findOutdated() } returns outdated.toList()
        BanLog(GUILD, CHANNEL, repository).update(jda)
    }

    private fun verifySent(times: Int) = verify(exactly = times) { channel.sendMessage(any<CharSequence>()) }

    private fun verifySaved(times: Int, ban: LoggedBan) =
        verify(exactly = times) { repository.saveEntry(ban, MESSAGE) }

    @Test
    fun `a new ban is posted, and a lifted one edited`() {
        update(ban)
        verify(exactly = 1) { channel.sendMessage(BanLog.text(ban)) }
        verifySaved(1, ban)

        update(lifted)
        verify(exactly = 1) { channel.editMessageById(MESSAGE, BanLog.text(lifted)) }
        verifySaved(1, lifted)
        verifySent(1)
    }

    @Test
    fun `a message that can't be recorded is taken back`() {
        every { repository.saveEntry(any(), any()) } throws SQLException("down")
        update(ban)
        verify(exactly = 1) { message.delete() }
    }

    @Test
    fun `a message that failed isn't recorded, so the next update tries again`() {
        every { sending.complete() } throws IllegalStateException("down")
        update(ban)
        every { editing.complete() } throws IllegalStateException("down")
        update(lifted)
        verify(exactly = 0) { repository.saveEntry(any(), any()) }
    }

    @Test
    fun `a ban that Discord refuses doesn't hold up the others`() {
        every { editing.complete() } throws mockk<ErrorResponseException>(relaxed = true) {
            every { errorResponse } returns ErrorResponse.MESSAGE_BLOCKED_BY_HARMFUL_LINK_FILTER
            // Or logging it never ends
            every { cause } returns null
        }
        update(lifted, ban)
        verifySaved(0, lifted)
        verifySaved(1, ban)
    }

    @Test
    fun `once stopped, only the message it's at is finished`() {
        val next = ban.copy(id = UUID.randomUUID())
        every { repository.findOutdated() } returns listOf(ban, next)
        val log = BanLog(GUILD, CHANNEL, repository)
        every { sending.complete() } answers {
            log.stop()
            message
        }
        log.update(jda)
        verifySaved(1, ban)
        verifySent(1)
    }

    @Test
    fun `a message that staff deleted is left at that`() {
        every { editing.complete() } throws mockk<ErrorResponseException>(relaxed = true) {
            every { errorResponse } returns ErrorResponse.UNKNOWN_MESSAGE
        }
        update(lifted)
        verifySaved(1, lifted)
        verifySent(0)
    }

    @Test
    fun `nothing is thrown or posted without a usable channel`() {
        every { channel.canTalk() } returns false
        update(ban)
        findChannel(null)
        update(ban)
        every { jda.getGuildById(GUILD) } returns null
        update(ban)
        verifySent(0)
    }

    @Test
    fun `says who was banned, from what and for what`() {
        assertEquals(
            "**Lagiacrus** was banned from the game and Discord permanently\nOffense: Hate speech",
            BanLog.text(ban),
        )
        val custom = ban.copy(player = null, coversDiscord = false, offense = null)
        assertEquals(
            "Unknown player (${ban.playerId}) was banned from the game permanently\nOffense: Breaking the rules",
            BanLog.text(custom),
        )
    }

    @Test
    fun `says for how long, and when it ends`() {
        fun lines(seconds: Long) = BanLog.text(ban.copy(expiresAt = given.plusSeconds(seconds))).lines()

        assertTrue(lines(7 * DAY).first().endsWith(" for 7 days"))
        assertEquals("Ends: <t:${given.epochSecond + 7 * DAY}:f>", lines(7 * DAY).last())
        assertTrue(lines(DAY).first().endsWith(" for 1 day"))
        assertTrue(lines(DAY + DAY / 2).first().endsWith(" for 36 hours"))
        assertTrue(lines(1).first().endsWith(" for 1 hour"))
    }

    @Test
    fun `a lifted ban says when and why instead of when it would end`() {
        val temporary = lifted.copy(expiresAt = given.plusSeconds(DAY))
        assertEquals("Ended early: <t:1800000060:f>, Mistake", BanLog.text(temporary).lines().last())
        val withoutReason = temporary.copy(lift = LoggedBan.Lift(given, null))
        assertEquals("Ended early: <t:1800000000:f>", BanLog.text(withoutReason).lines().last())
    }

    @Test
    fun `any text is shown as it was written, and fits in a message`() {
        assertTrue("""\*\*bold\*\*""" in BanLog.text(ban.copy(player = "**bold**")))
        val long = lifted.copy(lift = LoggedBan.Lift(given, "*a".repeat(5000)))
        assertTrue(BanLog.text(long).length <= Message.MAX_CONTENT_LENGTH)
    }

    private companion object {
        const val GUILD = 10L
        const val CHANNEL = 11L
        const val MESSAGE = 12L
        const val DAY = 86_400L
    }
}
