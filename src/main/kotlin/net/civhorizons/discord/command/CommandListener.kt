package net.civhorizons.discord.command

import net.dv8tion.jda.api.entities.Guild
import net.dv8tion.jda.api.events.guild.GuildAvailableEvent
import net.dv8tion.jda.api.events.guild.GuildJoinEvent
import net.dv8tion.jda.api.events.guild.GuildReadyEvent
import net.dv8tion.jda.api.events.interaction.command.SlashCommandInteractionEvent
import net.dv8tion.jda.api.events.session.ReadyEvent
import net.dv8tion.jda.api.hooks.ListenerAdapter
import org.slf4j.LoggerFactory

/**
 * Registers [commands] in our Discord server, and runs them when they're used.
 */
class CommandListener(private val guildId: Long, private val commands: List<SlashCommand>) : ListenerAdapter() {

    private val byName = commands.associateBy { it.data.name }

    init {
        require(byName.size == commands.size) { "Two commands have the same name" }
    }

    override fun onReady(event: ReadyEvent) {
        when {
            event.jda.getGuildById(guildId) != null -> Unit
            event.jda.isUnavailable(guildId) -> LOGGER.warn("The Discord server {} is unavailable for now", guildId)
            else -> LOGGER.error("The bot isn't in the Discord server {}. Invite it", guildId)
        }
    }

    override fun onGuildReady(event: GuildReadyEvent) = register(event.guild)

    override fun onGuildAvailable(event: GuildAvailableEvent) = register(event.guild)

    override fun onGuildJoin(event: GuildJoinEvent) = register(event.guild)

    private fun register(guild: Guild) {
        if (guild.idLong != guildId) return
        // Replaces every command registered before, so removed ones disappear
        guild.updateCommands().addCommands(commands.map { it.data }).queue(
            { LOGGER.info("Registered {} commands in {}", it.size, guild.name) },
            { LOGGER.error("Couldn't register commands in {}", guild.name, it) },
        )
    }

    @Suppress("TooGenericExceptionCaught")
    override fun onSlashCommandInteraction(event: SlashCommandInteractionEvent) {
        val command = byName[event.name] ?: return
        try {
            command.run(event)
        } catch (e: Exception) {
            LOGGER.error("/{} failed", event.name, e)
            replyFailed(event)
        }
    }

    private fun replyFailed(event: SlashCommandInteractionEvent) {
        if (event.isAcknowledged) {
            event.hook.sendMessage(FAILED).setEphemeral(true).queue()
        } else {
            event.reply(FAILED).setEphemeral(true).queue()
        }
    }

    companion object {
        private val LOGGER = LoggerFactory.getLogger(CommandListener::class.java)

        private const val FAILED = "Something went wrong. Please try again later."
    }
}
