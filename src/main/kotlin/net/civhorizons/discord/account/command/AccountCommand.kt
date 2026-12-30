package net.civhorizons.discord.account.command

import net.civhorizons.discord.account.AccountService
import net.civhorizons.discord.command.SlashCommand
import net.dv8tion.jda.api.events.interaction.command.SlashCommandInteractionEvent
import net.dv8tion.jda.api.interactions.commands.build.Commands
import net.dv8tion.jda.api.interactions.commands.build.SlashCommandData

/**
 * `/account` shows which player the Discord account is linked to.
 */
class AccountCommand(private val service: AccountService) : SlashCommand {

    override val data: SlashCommandData = Commands.slash("account", "See which Hytale account yours is linked to")

    override fun run(event: SlashCommandInteractionEvent): String =
        AccountText.linked(service.getPlayer(event.user.idLong))
}
