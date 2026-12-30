package net.civhorizons.discord.account

import io.mockk.every
import io.mockk.mockk
import io.mockk.verify
import net.civhorizons.discord.account.data.AccountRepository
import net.dv8tion.jda.api.JDA
import net.dv8tion.jda.api.Permission
import net.dv8tion.jda.api.entities.Guild
import net.dv8tion.jda.api.entities.Member
import net.dv8tion.jda.api.entities.Role
import net.dv8tion.jda.api.requests.restaction.AuditableRestAction
import org.junit.jupiter.api.Test
import java.sql.SQLException

class AuthRoleTest {

    private val role = mockk<Role>(relaxed = true)
    private val giving = mockk<AuditableRestAction<Void>>(relaxed = true)
    private val taking = mockk<AuditableRestAction<Void>>(relaxed = true)
    private val guild = usableGuild(GUILD)
    private val jda = mockk<JDA> { every { getGuildById(GUILD) } returns guild }
    private val repository = mockk<AccountRepository>()
    private val authRole = AuthRole(GUILD, ROLE, repository)

    private fun member(id: Long, hasRole: Boolean, inGuild: Guild = guild) = mockk<Member>(relaxed = true) {
        every { idLong } returns id
        every { guild } returns inGuild
        every { roles } returns if (hasRole) listOf(role) else emptyList()
    }

    /**
     * A server where the bot can give the role.
     */
    private fun usableGuild(id: Long) = mockk<Guild>(relaxed = true) {
        every { idLong } returns id
        every { getRoleById(ROLE) } returns role
        every { selfMember.hasPermission(Permission.MANAGE_ROLES) } returns true
        every { selfMember.canInteract(role) } returns true
        every { addRoleToMember(any(), role) } returns giving
        every { removeRoleFromMember(any(), role) } returns taking
    }

    private fun verifyGiven(member: Member, times: Int) =
        verify(exactly = times) { guild.addRoleToMember(member, role) }

    private fun verifyTaken(member: Member, times: Int) =
        verify(exactly = times) { guild.removeRoleFromMember(member, role) }

    /**
     * Changes only reach Discord once they are queued.
     */
    private fun verifySent(given: Int, taken: Int) {
        verify(exactly = given) { giving.queue(any(), any()) }
        verify(exactly = taken) { taking.queue(any(), any()) }
    }

    @Test
    fun `everyone who is linked gets the role, and only those no longer linked lose it`() {
        val linked = member(1, hasRole = false)
        val hasIt = member(2, hasRole = true)
        val removed = member(3, hasRole = true)
        val byHand = member(4, hasRole = true)
        val never = member(5, hasRole = false)
        every { guild.members } returns listOf(linked, hasIt, removed, byHand, never)
        every { repository.findLinked() } returns mapOf(1L to true, 2L to true, 3L to false, 99L to true)

        authRole.updateAll(jda)

        verifyGiven(linked, 1)
        verifyTaken(removed, 1)
        verifySent(given = 1, taken = 1)
        for (member in listOf(hasIt, removed, byHand, never)) verifyGiven(member, 0)
        for (member in listOf(linked, hasIt, byHand, never)) verifyTaken(member, 0)
    }

    @Test
    fun `one member is updated by their own link`() {
        val linked = member(1, hasRole = false)
        val removed = member(2, hasRole = true)
        every { repository.isLinked(1) } returns true
        every { repository.isLinked(2) } returns false

        authRole.update(linked)
        authRole.update(removed)

        verifyGiven(linked, 1)
        verifyTaken(removed, 1)
        verifySent(given = 1, taken = 1)
    }

    @Test
    fun `members of another server are left alone`() {
        every { repository.isLinked(1) } returns true
        authRole.update(member(1, hasRole = false, inGuild = usableGuild(GUILD + 1)))

        verifySent(given = 0, taken = 0)
    }

    @Test
    fun `nothing is thrown if the database is down`() {
        every { guild.members } returns listOf(member(1, hasRole = false))
        every { repository.isLinked(1) } throws SQLException("down")
        every { repository.findLinked() } throws SQLException("down")

        authRole.update(member(1, hasRole = false))
        authRole.updateAll(jda)
        verifySent(given = 0, taken = 0)
    }

    @Test
    fun `nothing is changed while the bot can't give the role`() {
        val member = member(1, hasRole = false)
        every { guild.members } returns listOf(member)
        every { repository.isLinked(1) } returns true
        every { repository.findLinked() } returns mapOf(1L to true)
        fun tryBoth() {
            authRole.update(member)
            authRole.updateAll(jda)
        }

        every { guild.selfMember.hasPermission(Permission.MANAGE_ROLES) } returns false
        tryBoth()
        every { guild.selfMember.hasPermission(Permission.MANAGE_ROLES) } returns true
        every { guild.selfMember.canInteract(role) } returns false
        tryBoth()
        every { guild.selfMember.canInteract(role) } returns true
        every { role.isManaged } returns true
        tryBoth()
        every { role.isManaged } returns false
        every { role.isPublicRole } returns true
        tryBoth()
        every { role.isPublicRole } returns false
        every { guild.getRoleById(ROLE) } returns null
        tryBoth()
        verifySent(given = 0, taken = 0)

        every { guild.getRoleById(ROLE) } returns role
        tryBoth()
        verifySent(given = 2, taken = 0)
    }

    private companion object {
        const val GUILD = 10L
        const val ROLE = 20L
    }
}
