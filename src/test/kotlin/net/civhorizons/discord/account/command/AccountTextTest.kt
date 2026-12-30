package net.civhorizons.discord.account.command

import net.civhorizons.discord.account.model.LinkResult
import net.civhorizons.discord.account.model.Player
import org.junit.jupiter.api.Test
import java.util.UUID
import kotlin.test.assertContains
import kotlin.test.assertEquals

class AccountTextTest {

    @Test
    fun `a name is shown as it is, not as formatting`() {
        val result = LinkResult.Linked(Player(UUID.randomUUID(), "_Lagi_"))
        assertEquals("""Your Discord account is now linked to **\_Lagi\_**.""", AccountText.link(result))
    }

    @Test
    fun `each problem has its own reply`() {
        val player = Player(UUID.randomUUID(), "Lagi")
        assertContains(AccountText.link(LinkResult.WrongCode), "code is wrong")
        assertContains(AccountText.link(LinkResult.TooManyTries), "too many wrong codes")
        assertContains(AccountText.link(LinkResult.AlreadyLinked(player)), "Your Discord account is already linked")
        assertContains(AccountText.link(LinkResult.PlayerTaken(player)), "Another Discord account is already linked")
    }

    @Test
    fun `a player without a known name is still told they are linked`() {
        val result = LinkResult.Linked(Player(UUID.randomUUID(), null))
        assertEquals("Your Discord account is now linked to your Hytale account.", AccountText.link(result))
    }
}
