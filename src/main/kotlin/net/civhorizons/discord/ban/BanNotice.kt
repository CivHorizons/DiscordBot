package net.civhorizons.discord.ban

import net.civhorizons.discord.ban.data.BanRepository
import net.civhorizons.discord.ban.model.Ban
import net.dv8tion.jda.api.entities.Member
import net.dv8tion.jda.api.exceptions.ErrorHandler
import net.dv8tion.jda.api.requests.ErrorResponse
import net.dv8tion.jda.api.utils.TimeFormat
import org.slf4j.LoggerFactory

/**
 * The direct message a player gets about a ban from Discord: until when, why, and how to appeal.
 */
class BanNotice(private val bans: BanRepository) {

    /**
     * Send it to [member], unless they were already told about [ban]. If it fails, the next call tries again. It may
     * not arrive, as players can refuse direct messages.
     */
    fun send(member: Member, ban: Ban) {
        // Recorded first, so two at once don't both send it
        if (ban.isTold || !bans.addNotice(ban.id, member.idLong)) return
        member.user.openPrivateChannel().flatMap { it.sendMessage(text(ban)) }.queue(
            { LOGGER.info("Told {} about their ban", member.id) },
            ErrorHandler {
                LOGGER.error("Couldn't tell {} about their ban", member.id, it)
                bans.removeNotice(ban.id, member.idLong)
            }.handle(ErrorResponse.CANNOT_SEND_TO_USER) {
                LOGGER.info("Couldn't tell {} about their ban, as they don't accept messages", member.id)
            },
        )
    }

    companion object {
        private val LOGGER = LoggerFactory.getLogger(BanNotice::class.java)

        // The default of the game's own setting for its ban screen
        private const val APPEAL_URL = "https://civhorizons.net/appeal"

        fun text(ban: Ban): String {
            val length = ban.expiresAt?.let {
                "until ${TimeFormat.DATE_TIME_SHORT.atInstant(it)} (${TimeFormat.RELATIVE.atInstant(it)})"
            } ?: "permanently"
            return """
                |You are banned from the CivHorizons Discord $length. You can only see the appeals channel there.
                |${ban.offense?.let { "**${staffText(it)}**" } ?: "Reason"}: ${staffText(ban.reason)}
                |If you think this is wrong, appeal at $APPEAL_URL
            """.trimMargin()
        }
    }
}
