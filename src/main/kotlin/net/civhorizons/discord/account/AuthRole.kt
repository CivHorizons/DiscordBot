package net.civhorizons.discord.account

import net.civhorizons.discord.account.data.AccountRepository
import net.dv8tion.jda.api.JDA
import net.dv8tion.jda.api.Permission
import net.dv8tion.jda.api.entities.Guild
import net.dv8tion.jda.api.entities.Member
import net.dv8tion.jda.api.entities.Role
import net.dv8tion.jda.api.events.guild.GuildAvailableEvent
import net.dv8tion.jda.api.events.guild.GuildJoinEvent
import net.dv8tion.jda.api.events.guild.GuildReadyEvent
import net.dv8tion.jda.api.events.guild.member.GuildMemberJoinEvent
import net.dv8tion.jda.api.hooks.ListenerAdapter
import org.slf4j.LoggerFactory

/**
 * The role linked players have in our Discord server.
 *
 * Members who were never linked are left alone, so staff can give them the role by hand.
 */
class AuthRole(
    private val guildId: Long,
    private val roleId: Long,
    private val repository: AccountRepository,
) : ListenerAdapter() {

    override fun onGuildReady(event: GuildReadyEvent) = updateAll(event.jda)

    override fun onGuildAvailable(event: GuildAvailableEvent) = updateAll(event.jda)

    override fun onGuildJoin(event: GuildJoinEvent) = updateAll(event.jda)

    override fun onGuildMemberJoin(event: GuildMemberJoinEvent) = update(event.member)

    /**
     * Give [member] the role if they are linked, or take it if they no longer are. Failures are only logged, as
     * [updateAll] tries again.
     */
    fun update(member: Member) = attempt {
        if (member.guild.idLong != guildId) return@attempt
        val role = findRole(member.guild) ?: return@attempt
        change(member, role, repository.isLinked(member.idLong))
    }

    /**
     * [update] every member. Run it regularly, for links that staff removed and changes that failed before.
     */
    fun updateAll(jda: JDA) = attempt {
        // Not there while the server is unavailable. It's updated when it's back
        val guild = jda.getGuildById(guildId) ?: return@attempt
        val role = findRole(guild) ?: return@attempt
        val links = repository.findLinked()
        guild.members.forEach { change(it, role, links[it.idLong]) }
    }

    /**
     * @param linked whether [member] is linked, or null if they never were
     */
    private fun change(member: Member, role: Role, linked: Boolean?) {
        val hasRole = role in member.roles
        if (linked == null || linked == hasRole) return
        val guild = member.guild
        val action = if (linked) guild.addRoleToMember(member, role) else guild.removeRoleFromMember(member, role)
        val change = if (linked) "Gave" else "Took"
        action.queue(
            { LOGGER.info("{} the {} role: {}", change, role.name, member.id) },
            { LOGGER.error("Couldn't change the {} role of {}", role.name, member.id, it) },
        )
    }

    /**
     * The role, or null if the bot can't give it.
     */
    private fun findRole(guild: Guild): Role? {
        val role = guild.getRoleById(roleId)
        val self = guild.selfMember
        val problem = when {
            role == null -> "There is no role $roleId in ${guild.name}"
            role.isPublicRole || role.isManaged -> "Discord doesn't let anyone give ${role.name}"
            !self.hasPermission(Permission.MANAGE_ROLES) -> "The bot needs the Manage Roles permission"
            !self.canInteract(role) -> "The bot's own role has to be above ${role.name}"
            else -> return role
        }
        LOGGER.error("Can't give linked players their role: {}", problem)
        return null
    }

    @Suppress("TooGenericExceptionCaught")
    private fun attempt(block: () -> Unit) {
        try {
            block()
        } catch (e: Exception) {
            LOGGER.error("Couldn't update who has the linked players' role", e)
        }
    }

    private companion object {
        val LOGGER = LoggerFactory.getLogger(AuthRole::class.java)
    }
}
