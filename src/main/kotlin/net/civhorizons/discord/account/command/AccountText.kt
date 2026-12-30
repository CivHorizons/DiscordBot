package net.civhorizons.discord.account.command

import net.civhorizons.discord.account.AccountService
import net.civhorizons.discord.account.model.LinkResult
import net.civhorizons.discord.account.model.Player
import net.dv8tion.jda.api.utils.MarkdownSanitizer

/**
 * What the account commands reply.
 */
object AccountText {

    fun linked(player: Player?): String = when (player) {
        null -> "Your Discord account isn't linked. To link it, use `/link` in game to get a code."
        else -> "Your Discord account is linked to ${name(player)}."
    }

    fun link(result: LinkResult): String = when (result) {
        is LinkResult.Linked -> "Your Discord account is now linked to ${name(result.player)}."
        LinkResult.WrongCode ->
            "That code is wrong, has expired or was already used. Use `/link` in game to get a new one."
        is LinkResult.AlreadyLinked ->
            "Your Discord account is already linked to ${name(result.player)}. Ask staff if that's wrong."
        is LinkResult.PlayerTaken ->
            "Another Discord account is already linked to ${name(result.player)}. " +
                "Ask staff if you can't use that account any more."
        LinkResult.TooManyTries ->
            "You've entered too many wrong codes. Try again in ${AccountService.TRIES_PERIOD.inWholeMinutes} minutes."
    }

    private fun name(player: Player): String =
        player.username?.let { "**${MarkdownSanitizer.escape(it)}**" } ?: "your Hytale account"
}
