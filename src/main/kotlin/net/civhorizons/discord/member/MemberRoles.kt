package net.civhorizons.discord.member

import net.civhorizons.discord.RoleConfig
import net.civhorizons.discord.account.data.AccountRepository
import net.civhorizons.discord.ban.BanNotice
import net.civhorizons.discord.ban.data.BanRepository
import net.civhorizons.discord.ban.model.Ban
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
 * The roles players have in our Discord server: one for being linked, and one for each type of ban.
 *
 * Players banned from Discord lose the linked players' role until the ban is over, as it would keep showing them
 * channels that the banned role hides.
 *
 * Members who were never linked are left alone, so staff can give them roles by hand. For everyone else, the bans on
 * record decide.
 */
class MemberRoles(
    private val guildId: Long,
    private val roleIds: RoleConfig,
    private val accounts: AccountRepository,
    private val bans: BanRepository,
    private val notice: BanNotice = BanNotice(bans),
) : ListenerAdapter() {

    /**
     * The roles in our server. Ones the bot can't give are null.
     */
    private class Roles(val linked: Role?, val gameBanned: Role?, val discordBanned: Role?)

    override fun onGuildReady(event: GuildReadyEvent) = updateAll(event.jda)

    override fun onGuildAvailable(event: GuildAvailableEvent) = updateAll(event.jda)

    override fun onGuildJoin(event: GuildJoinEvent) = updateAll(event.jda)

    override fun onGuildMemberJoin(event: GuildMemberJoinEvent) = update(event.member)

    /**
     * Give [member] the roles they should have, and take the others. Failures are only logged, as [updateAll] tries
     * again.
     */
    fun update(member: Member) = attempt {
        if (member.guild.idLong != guildId) return@attempt
        val linked = accounts.isLinked(member.idLong) ?: return@attempt
        change(member, findRoles(member.guild), linked, bans.findBans(member.idLong))
    }

    /**
     * [update] every member. Run it regularly, for bans that were given, lifted or ended, links that staff removed and
     * changes that failed before.
     */
    fun updateAll(jda: JDA) = attempt {
        // Not there while the server is unavailable. It's updated when it's back
        val guild = jda.getGuildById(guildId) ?: return@attempt
        val roles = findRoles(guild)
        val links = accounts.findLinked()
        val allBans = bans.findAllBans()
        guild.members.forEach { member ->
            links[member.idLong]?.let { change(member, roles, it, allBans[member.idLong].orEmpty()) }
        }
    }

    /**
     * @param linked whether [member] is linked now, rather than only before
     * @param bans the ones they are under, the longest first
     */
    private fun change(member: Member, roles: Roles, linked: Boolean, bans: List<Ban>) {
        val discordBan = bans.firstOrNull { it.coversDiscord }
        change(member, roles.linked, linked && discordBan == null)
        change(member, roles.gameBanned, bans.any { it.coversGame })
        change(member, roles.discordBanned, discordBan != null)
        // Not once the link is removed, as the account may no longer be the player's
        if (linked && discordBan != null) notice.send(member, discordBan)
    }

    private fun change(member: Member, role: Role?, shouldHave: Boolean) {
        if (role == null || shouldHave == role in member.roles) return
        val guild = member.guild
        val action = if (shouldHave) guild.addRoleToMember(member, role) else guild.removeRoleFromMember(member, role)
        val change = if (shouldHave) "Gave" else "Took"
        action.queue(
            { LOGGER.info("{} the {} role: {}", change, role.name, member.id) },
            { LOGGER.error("Couldn't change the {} role of {}", role.name, member.id, it) },
        )
    }

    private fun findRoles(guild: Guild) = Roles(
        linked = findRole(guild, roleIds.linked),
        gameBanned = findRole(guild, roleIds.gameBanned),
        discordBanned = findRole(guild, roleIds.discordBanned),
    )

    /**
     * The role, or null if the bot can't give it.
     */
    private fun findRole(guild: Guild, id: Long): Role? {
        val role = guild.getRoleById(id)
        val self = guild.selfMember
        val problem = when {
            role == null -> "There is no such role in ${guild.name}"
            role.isPublicRole || role.isManaged -> "Discord doesn't let anyone give ${role.name}"
            !self.hasPermission(Permission.MANAGE_ROLES) -> "The bot needs the Manage Roles permission"
            !self.canInteract(role) -> "The bot's own role has to be above ${role.name}"
            else -> return role
        }
        LOGGER.error("Can't give or take the role {}: {}", id, problem)
        return null
    }

    @Suppress("TooGenericExceptionCaught")
    private fun attempt(block: () -> Unit) {
        try {
            block()
        } catch (e: Exception) {
            LOGGER.error("Couldn't update the roles of members", e)
        }
    }

    private companion object {
        val LOGGER = LoggerFactory.getLogger(MemberRoles::class.java)
    }
}
