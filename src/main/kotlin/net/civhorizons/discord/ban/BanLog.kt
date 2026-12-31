package net.civhorizons.discord.ban

import net.civhorizons.discord.ban.data.BanLogRepository
import net.civhorizons.discord.ban.model.LoggedBan
import net.dv8tion.jda.api.JDA
import net.dv8tion.jda.api.entities.Guild
import net.dv8tion.jda.api.entities.channel.middleman.GuildMessageChannel
import net.dv8tion.jda.api.exceptions.ErrorResponseException
import net.dv8tion.jda.api.requests.ErrorResponse
import net.dv8tion.jda.api.utils.MarkdownSanitizer
import net.dv8tion.jda.api.utils.TimeFormat
import org.slf4j.LoggerFactory
import java.time.Duration

/**
 * The public ban log: a channel in our Discord server with a message for each ban, which is edited if the ban is
 * lifted.
 */
class BanLog(private val guildId: Long, private val channelId: Long, private val repository: BanLogRepository) {

    @Volatile
    private var isStopping = false

    /**
     * Have a running [update] end after the message it's at.
     */
    fun stop() {
        isStopping = true
    }

    /**
     * Bring the channel up to date with the bans on record. Run it regularly. Failures are only logged, as the next run
     * tries again.
     *
     * Waits for Discord, so don't call it from JDA's own threads.
     */
    @Suppress("TooGenericExceptionCaught")
    fun update(jda: JDA) {
        try {
            // The server isn't there while it's unavailable
            val channel = jda.getGuildById(guildId)?.let(::findChannel) ?: return
            repository.findOutdated().forEach { if (!isStopping) update(channel, it) }
        } catch (e: Exception) {
            LOGGER.error("Couldn't update the ban log", e)
        }
    }

    private fun update(channel: GuildMessageChannel, ban: LoggedBan) {
        try {
            if (ban.messageId == null) post(channel, ban) else edit(channel, ban, ban.messageId)
        } catch (e: ErrorResponseException) {
            // Discord may refuse this one for its text, which mustn't hold up the others
            LOGGER.error("Discord refused the message about ban {}", ban.id, e)
        }
    }

    /**
     * The log's channel, or null if the bot can't write in it.
     */
    private fun findChannel(guild: Guild): GuildMessageChannel? {
        val channel = guild.getChannelById(GuildMessageChannel::class.java, channelId)
        val problem = when {
            channel == null -> "There is no such channel in ${guild.name}"
            !channel.canTalk() -> "The bot needs the View Channel and Send Messages permissions there"
            else -> return channel
        }
        LOGGER.error("Can't write the ban log in the channel {}: {}", channelId, problem)
        return null
    }

    @Suppress("TooGenericExceptionCaught")
    private fun post(channel: GuildMessageChannel, ban: LoggedBan) {
        val message = channel.sendMessage(text(ban)).setAllowedMentions(emptyList()).complete()
        try {
            repository.saveEntry(ban, message.idLong)
        } catch (e: Exception) {
            // Or every run would post it again
            message.delete().queue()
            throw e
        }
        LOGGER.info("Added ban {} to the ban log", ban.id)
    }

    private fun edit(channel: GuildMessageChannel, ban: LoggedBan, messageId: Long) {
        try {
            channel.editMessageById(messageId, text(ban)).setAllowedMentions(emptyList()).complete()
            LOGGER.info("Updated ban {} in the ban log", ban.id)
        } catch (e: ErrorResponseException) {
            if (e.errorResponse != ErrorResponse.UNKNOWN_MESSAGE) throw e
            LOGGER.warn("Ban {} was lifted, but its message in the ban log was deleted", ban.id)
        }
        repository.saveEntry(ban, messageId)
    }

    companion object {
        private val LOGGER = LoggerFactory.getLogger(BanLog::class.java)

        private const val HOURS_IN_DAY = 24L
        private const val MINUTES_IN_HOUR = 60.0

        fun text(ban: LoggedBan): String {
            val player = ban.player?.let { "**${MarkdownSanitizer.escape(it)}**" } ?: "Unknown player (${ban.playerId})"
            val scope = listOfNotNull("the game".takeIf { ban.coversGame }, "Discord".takeIf { ban.coversDiscord })
            val length = ban.expiresAt?.let { "for ${length(Duration.between(ban.createdAt, it))}" } ?: "permanently"
            val end = when {
                ban.lift != null -> "Ended early: ${TimeFormat.DATE_TIME_SHORT.atInstant(ban.lift.at)}" +
                    ban.lift.reason?.let { ", ${staffText(it)}" }.orEmpty()
                ban.expiresAt != null -> "Ends: ${TimeFormat.DATE_TIME_SHORT.atInstant(ban.expiresAt)}"
                else -> null
            }
            return listOfNotNull(
                "$player was banned from ${scope.joinToString(" and ")} $length",
                "Offense: ${ban.offense?.let(MarkdownSanitizer::escape) ?: "Breaking the rules"}",
                end,
            ).joinToString("\n")
        }

        private fun length(duration: Duration): String {
            val hours = Math.round(duration.toMinutes() / MINUTES_IN_HOUR).coerceAtLeast(1)
            return if (hours % HOURS_IN_DAY == 0L) count(hours / HOURS_IN_DAY, "day") else count(hours, "hour")
        }

        private fun count(count: Long, unit: String) = if (count == 1L) "1 $unit" else "$count ${unit}s"
    }
}
