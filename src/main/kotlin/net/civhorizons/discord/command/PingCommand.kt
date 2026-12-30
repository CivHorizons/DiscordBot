package net.civhorizons.discord.command

import net.dv8tion.jda.api.events.interaction.command.SlashCommandInteractionEvent
import net.dv8tion.jda.api.interactions.commands.build.Commands
import net.dv8tion.jda.api.interactions.commands.build.SlashCommandData

/**
 * Shows that the bot is running.
 */
class PingCommand : SlashCommand {

    override val data: SlashCommandData = Commands.slash("ping", "Check that the bot is running")

    override fun run(event: SlashCommandInteractionEvent) {
        event.reply("Pong!").setEphemeral(true).queue()
    }
}
