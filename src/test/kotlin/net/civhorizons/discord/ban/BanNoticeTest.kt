package net.civhorizons.discord.ban

import io.mockk.every
import io.mockk.mockk
import io.mockk.verify
import net.civhorizons.discord.ban.data.BanRepository
import net.civhorizons.discord.ban.model.Ban
import net.dv8tion.jda.api.entities.Member
import net.dv8tion.jda.api.entities.Message
import net.dv8tion.jda.api.entities.channel.concrete.PrivateChannel
import net.dv8tion.jda.api.exceptions.ErrorResponseException
import net.dv8tion.jda.api.requests.ErrorResponse
import net.dv8tion.jda.api.requests.restaction.CacheRestAction
import org.junit.jupiter.api.Test
import java.time.Instant
import java.util.UUID
import java.util.function.Consumer
import kotlin.test.assertEquals
import kotlin.test.assertTrue

class BanNoticeTest {

    private val ban = Ban(
        id = UUID.randomUUID(),
        coversGame = false,
        coversDiscord = true,
        offense = "Hate speech",
        reason = "Slurs in #general",
        expiresAt = null,
        isTold = false,
    )

    private val bans = mockk<BanRepository>(relaxed = true) { every { addNotice(any(), any()) } returns true }
    private val opening = mockk<CacheRestAction<PrivateChannel>>()
    private val member = mockk<Member>(relaxed = true) {
        every { idLong } returns 1
        every { user.openPrivateChannel() } returns opening
    }

    /**
     * Have Discord answer the next messages with [error], or accept them if null.
     */
    private fun answer(error: Throwable?) = every { opening.flatMap<Message>(any()) } returns mockk {
        every { queue(any(), any()) } answers {
            if (error == null) firstArg<Consumer<Message>>().accept(mockk()) else {
                secondArg<Consumer<Throwable>>().accept(error)
            }
        }
    }

    private fun verifySent(times: Int) = verify(exactly = times) { member.user.openPrivateChannel() }

    private fun verifyForgotten(times: Int) = verify(exactly = times) { bans.removeNotice(ban.id, 1) }

    @Test
    fun `each ban is only sent once`() {
        answer(null)
        BanNotice(bans).send(member, ban)
        verifySent(1)

        BanNotice(bans).send(member, ban.copy(isTold = true))
        // Told by another update that ran at the same time
        every { bans.addNotice(ban.id, 1) } returns false
        BanNotice(bans).send(member, ban)
        verifySent(1)
        verifyForgotten(0)
    }

    @Test
    fun `a message that failed is sent again later, but not to someone who refuses them`() {
        answer(mockk<ErrorResponseException>(relaxed = true) {
            every { errorResponse } returns ErrorResponse.CANNOT_SEND_TO_USER
        })
        BanNotice(bans).send(member, ban)
        verifyForgotten(0)

        answer(IllegalStateException("down"))
        BanNotice(bans).send(member, ban)
        verifyForgotten(1)
    }

    @Test
    fun `says for how long, why and where to appeal`() {
        assertEquals(
            """
            You are banned from the CivHorizons Discord permanently. You can only see the appeals channel there.
            **Hate speech**: Slurs in #general
            If you think this is wrong, appeal at https://civhorizons.net/appeal
            """.trimIndent(),
            BanNotice.text(ban),
        )
    }

    @Test
    fun `shows the end in the player's own time zone`() {
        val text = BanNotice.text(ban.copy(expiresAt = Instant.ofEpochSecond(1_800_000_000)))
        assertTrue("until <t:1800000000:f> (<t:1800000000:R>)." in text, text)
    }

    @Test
    fun `a ban without a standard offense only has a reason`() {
        assertTrue("\nReason: Slurs in #general\n" in BanNotice.text(ban.copy(offense = null)))
    }

    @Test
    fun `any reason is shown as it was written, and fits in a message`() {
        assertTrue("""\*\*bold\*\*""" in BanNotice.text(ban.copy(reason = "**bold**")))
        for (reason in listOf("*a".repeat(5000), "~~a".repeat(5000), "`".repeat(5000), "a".repeat(5000))) {
            assertTrue(BanNotice.text(ban.copy(reason = reason)).length <= Message.MAX_CONTENT_LENGTH)
        }
    }
}
