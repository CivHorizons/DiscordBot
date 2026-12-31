package net.civhorizons.discord.member

import io.mockk.every
import io.mockk.mockk
import io.mockk.verify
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
import net.dv8tion.jda.api.requests.restaction.AuditableRestAction
import org.junit.jupiter.api.Test
import java.sql.SQLException
import java.util.UUID
import java.util.function.Consumer
import kotlin.test.assertEquals

class MemberRolesTest {

    private val linkedRole = mockk<Role>(relaxed = true) { every { name } returns "linked" }
    private val gameBanned = mockk<Role>(relaxed = true) { every { name } returns "game banned" }
    private val discordBanned = mockk<Role>(relaxed = true) { every { name } returns "banned" }

    /**
     * What was sent to Discord, such as "1 +linked".
     */
    private val changes = mutableListOf<String>()

    private val guild = usableGuild(GUILD)
    private val jda = mockk<JDA> { every { getGuildById(GUILD) } returns guild }
    private val accounts = mockk<AccountRepository> {
        every { isLinked(any()) } returns null
        every { findLinked() } returns emptyMap()
    }
    private val bans = mockk<BanRepository> {
        every { findBans(any()) } returns emptyList()
        every { findAllBans() } returns emptyMap()
    }
    private val notice = mockk<BanNotice>(relaxed = true)
    private val memberRoles =
        MemberRoles(GUILD, RoleConfig(LINKED, GAME_BANNED, DISCORD_BANNED), accounts, bans, notice)

    private fun member(id: Long, vararg has: Role, inGuild: Guild = guild) = mockk<Member>(relaxed = true) {
        every { idLong } returns id
        every { guild } returns inGuild
        every { roles } returns has.toList()
    }

    /**
     * A server where the bot can give the roles.
     */
    private fun usableGuild(id: Long) = mockk<Guild>(relaxed = true) {
        every { idLong } returns id
        every { getRoleById(LINKED) } returns linkedRole
        every { getRoleById(GAME_BANNED) } returns gameBanned
        every { getRoleById(DISCORD_BANNED) } returns discordBanned
        every { selfMember.hasPermission(Permission.MANAGE_ROLES) } returns true
        every { selfMember.canInteract(any<Role>()) } returns true
        every { addRoleToMember(any(), any()) } answers { action("+", firstArg<Member>(), secondArg()) }
        every { removeRoleFromMember(any(), any()) } answers { action("-", firstArg<Member>(), secondArg()) }
    }

    /**
     * Changes only reach Discord once they are queued.
     */
    private fun action(sign: String, member: Member, role: Role) = mockk<AuditableRestAction<Void>> {
        every { queue(any(), any()) } answers {
            changes += "${member.idLong} $sign${role.name}"
            firstArg<Consumer<Void?>>().accept(null)
        }
    }

    private fun ban(game: Boolean = false, discord: Boolean = false) =
        Ban(UUID.randomUUID(), game, discord, null, "Spamming", null, isTold = false)

    private fun record(id: Long, linked: Boolean?, vararg given: Ban) {
        every { accounts.isLinked(id) } returns linked
        every { bans.findBans(id) } returns given.toList()
    }

    private fun assertChanges(vararg expected: String) {
        assertEquals(expected.toList().sorted(), changes.sorted())
        changes.clear()
    }

    @Test
    fun `everyone who is linked gets the role, and only those no longer linked lose it`() {
        every { guild.members } returns listOf(
            member(1), member(2, linkedRole), member(3, linkedRole), member(4, linkedRole), member(5),
        )
        every { accounts.findLinked() } returns mapOf(1L to true, 2L to true, 3L to false, 99L to true)

        memberRoles.updateAll(jda)
        assertChanges("1 +linked", "3 -linked")
    }

    @Test
    fun `every type of ban has its own role`() {
        every { guild.members } returns listOf(
            member(1, linkedRole), member(2, linkedRole), member(3, linkedRole), member(4, linkedRole),
        )
        every { accounts.findLinked() } returns (1L..4L).associateWith { true }
        every { bans.findAllBans() } returns mapOf(
            1L to listOf(ban(game = true)),
            2L to listOf(ban(discord = true)),
            3L to listOf(ban(game = true, discord = true)),
            4L to listOf(ban(game = true), ban(discord = true)),
        )

        memberRoles.updateAll(jda)
        assertChanges(
            "1 +game banned",
            "2 -linked", "2 +banned",
            "3 -linked", "3 +game banned", "3 +banned",
            "4 -linked", "4 +game banned", "4 +banned",
        )
    }

    @Test
    fun `one member is updated by their own link and bans`() {
        record(1, linked = true)
        record(2, linked = false, ban(discord = true))
        record(3, linked = true, ban(discord = true))

        memberRoles.update(member(1))
        assertChanges("1 +linked")
        memberRoles.update(member(2, linkedRole))
        assertChanges("2 -linked", "2 +banned")
        memberRoles.update(member(3))
        assertChanges("3 +banned")
    }

    @Test
    fun `once their bans are over, players get their roles back`() {
        record(1, linked = true)
        record(2, linked = true, ban(game = true))

        memberRoles.update(member(1, gameBanned, discordBanned))
        assertChanges("1 +linked", "1 -game banned", "1 -banned")
        memberRoles.update(member(2, gameBanned, discordBanned))
        assertChanges("2 +linked", "2 -banned")
    }

    @Test
    fun `members who were never linked keep the roles staff gave them`() {
        val byHand = member(1, linkedRole, gameBanned, discordBanned)
        every { guild.members } returns listOf(byHand)

        memberRoles.update(byHand)
        memberRoles.updateAll(jda)
        assertChanges()
    }

    @Test
    fun `players are told about their longest ban from Discord, also if they have its role`() {
        val longest = ban(discord = true)
        record(1, linked = true, ban(game = true), longest, ban(discord = true))

        val banned = member(1)
        memberRoles.update(banned)
        val already = member(1, gameBanned, discordBanned)
        memberRoles.update(already)

        verify(exactly = 1) { notice.send(banned, longest) }
        verify(exactly = 1) { notice.send(already, longest) }
        verify(exactly = 2) { notice.send(any(), any()) }
    }

    @Test
    fun `nobody is told about a ban from the game, or through an account that is no longer theirs`() {
        record(1, linked = true, ban(game = true))
        record(2, linked = false, ban(discord = true))
        memberRoles.update(member(1))
        memberRoles.update(member(2))

        verify(exactly = 0) { notice.send(any(), any()) }
    }

    @Test
    fun `members of another server are left alone`() {
        record(1, linked = true, ban(discord = true))
        memberRoles.update(member(1, inGuild = usableGuild(GUILD + 1)))
        assertChanges()
    }

    @Test
    fun `nothing is thrown or changed if the database is down`() {
        every { guild.members } returns listOf(member(1))
        record(1, linked = true)
        every { accounts.findLinked() } returns mapOf(1L to true)
        fun tryBoth() {
            memberRoles.update(member(1))
            memberRoles.updateAll(jda)
            assertChanges()
        }

        every { bans.findBans(1) } throws SQLException("down")
        every { bans.findAllBans() } throws SQLException("down")
        tryBoth()
        every { accounts.isLinked(1) } throws SQLException("down")
        every { accounts.findLinked() } throws SQLException("down")
        tryBoth()
    }

    @Test
    fun `a role the bot can't give doesn't hold up the others`() {
        record(1, linked = true, ban(discord = true))
        val member = member(1, linkedRole)

        every { guild.selfMember.canInteract(discordBanned) } returns false
        memberRoles.update(member)
        assertChanges("1 -linked")
        every { guild.selfMember.canInteract(discordBanned) } returns true
        every { discordBanned.isManaged } returns true
        memberRoles.update(member)
        assertChanges("1 -linked")
        every { discordBanned.isManaged } returns false
        every { discordBanned.isPublicRole } returns true
        memberRoles.update(member)
        assertChanges("1 -linked")
        every { guild.getRoleById(DISCORD_BANNED) } returns null
        memberRoles.update(member)
        assertChanges("1 -linked")
        every { guild.selfMember.hasPermission(Permission.MANAGE_ROLES) } returns false
        memberRoles.update(member)
        assertChanges()
    }

    private companion object {
        const val GUILD = 10L
        const val LINKED = 20L
        const val GAME_BANNED = 21L
        const val DISCORD_BANNED = 22L
    }
}
