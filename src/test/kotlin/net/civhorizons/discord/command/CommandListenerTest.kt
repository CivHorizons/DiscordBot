package net.civhorizons.discord.command

import org.junit.jupiter.api.Test
import org.junit.jupiter.api.assertThrows

class CommandListenerTest {

    @Test
    fun `refuses two commands with the same name`() {
        assertThrows<IllegalArgumentException> { CommandListener(1, listOf(PingCommand(), PingCommand())) }
    }
}
