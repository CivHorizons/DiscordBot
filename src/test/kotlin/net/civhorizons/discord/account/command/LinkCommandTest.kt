package net.civhorizons.discord.account.command

import io.mockk.every
import io.mockk.mockk
import io.mockk.verify
import net.civhorizons.discord.account.AccountService
import net.civhorizons.discord.account.model.LinkResult
import net.civhorizons.discord.account.model.Player
import net.civhorizons.discord.member.MemberRoles
import net.dv8tion.jda.api.entities.Member
import net.dv8tion.jda.api.events.interaction.command.SlashCommandInteractionEvent
import org.junit.jupiter.api.Test
import java.util.UUID
import kotlin.test.assertEquals

class LinkCommandTest {

    private val member = mockk<Member>()
    private val event = mockk<SlashCommandInteractionEvent> {
        every { user.idLong } returns 1
        every { member } returns this@LinkCommandTest.member
        every { getOption("code")?.asString } returns "K7M4XP"
    }
    private val service = mockk<AccountService>()
    private val memberRoles = mockk<MemberRoles>(relaxed = true)

    private fun run(result: LinkResult) {
        every { service.link(1, "K7M4XP") } returns result
        assertEquals(AccountText.link(result), LinkCommand(service, memberRoles).run(event))
    }

    @Test
    fun `a player who links gets their roles`() {
        run(LinkResult.Linked(Player(UUID.randomUUID(), "Lagi")))
        verify(exactly = 1) { memberRoles.update(member) }
    }

    @Test
    fun `a wrong code gives no roles`() {
        run(LinkResult.WrongCode)
        verify(exactly = 0) { memberRoles.update(any()) }
    }
}
