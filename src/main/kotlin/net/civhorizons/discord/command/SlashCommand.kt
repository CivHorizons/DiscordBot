package net.civhorizons.discord.command

import net.dv8tion.jda.api.events.interaction.command.SlashCommandInteractionEvent
import net.dv8tion.jda.api.interactions.commands.build.SlashCommandData

/**
 * A command players use in Discord.
 */
interface SlashCommand {

    /**
     * Its name, description and options, as Discord shows them.
     */
    val data: SlashCommandData

    /**
     * Run the command, which may take a while.
     *
     * @return the reply, which only the player sees
     */
    fun run(event: SlashCommandInteractionEvent): String
}
