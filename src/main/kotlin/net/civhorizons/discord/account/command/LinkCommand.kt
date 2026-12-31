package net.civhorizons.discord.account.command

import net.civhorizons.discord.account.AccountService
import net.civhorizons.discord.account.model.LinkResult
import net.civhorizons.discord.command.SlashCommand
import net.civhorizons.discord.member.MemberRoles
import net.dv8tion.jda.api.events.interaction.command.SlashCommandInteractionEvent
import net.dv8tion.jda.api.interactions.commands.OptionType
import net.dv8tion.jda.api.interactions.commands.build.Commands
import net.dv8tion.jda.api.interactions.commands.build.OptionData
import net.dv8tion.jda.api.interactions.commands.build.SlashCommandData

/**
 * `/link <code>` links the Discord account to the player the code was given to in game.
 */
class LinkCommand(private val service: AccountService, private val memberRoles: MemberRoles) : SlashCommand {

    override val data: SlashCommandData = Commands.slash("link", "Link your Hytale account")
        .addOptions(
            OptionData(OptionType.STRING, CODE, "The code /link gave you in game", true).setMaxLength(MAX_LENGTH),
        )

    override fun run(event: SlashCommandInteractionEvent): String {
        val code = checkNotNull(event.getOption(CODE)).asString
        val result = service.link(event.user.idLong, code)
        if (result is LinkResult.Linked) event.member?.let(memberRoles::update)
        return AccountText.link(result)
    }

    private companion object {
        const val CODE = "code"

        // Longer than any code, for spaces typed around or inside it
        const val MAX_LENGTH = 20
    }
}
