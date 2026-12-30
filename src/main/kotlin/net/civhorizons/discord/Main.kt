package net.civhorizons.discord

import net.civhorizons.discord.account.AccountService
import net.civhorizons.discord.account.AuthRole
import net.civhorizons.discord.account.command.AccountCommand
import net.civhorizons.discord.account.command.LinkCommand
import net.civhorizons.discord.account.data.AccountRepository
import net.civhorizons.discord.command.CommandListener
import net.civhorizons.discord.command.PingCommand
import net.civhorizons.discord.database.Postgres
import net.dv8tion.jda.api.JDA
import net.dv8tion.jda.api.JDABuilder
import net.dv8tion.jda.api.requests.GatewayIntent
import net.dv8tion.jda.api.utils.ChunkingFilter
import net.dv8tion.jda.api.utils.MemberCachePolicy
import org.slf4j.LoggerFactory
import java.time.Duration
import java.util.concurrent.ExecutorService
import java.util.concurrent.Executors
import java.util.concurrent.TimeUnit
import java.util.concurrent.atomic.AtomicBoolean
import kotlin.system.exitProcess

private val LOGGER = LoggerFactory.getLogger("DiscordBot")

// How often the auth role is checked for every member
private const val AUTH_ROLE_MINUTES = 5L

private const val COMMANDS_TIMEOUT_SECONDS = 5L
private val REPLIES_TIMEOUT = Duration.ofSeconds(2)

/**
 * Runs the bot until it is stopped. Exits with an error if it can't start, or can't stay connected to Discord.
 */
@Suppress("TooGenericExceptionCaught")
fun main() {
    try {
        start(BotConfig.fromEnvironment())
    } catch (e: Exception) {
        LOGGER.error("The bot stopped", e)
        exitProcess(1)
    }
}

private fun start(config: BotConfig) {
    val pool = Postgres.createPool(config.database)
    Postgres.migrate(pool)

    val accountRepository = AccountRepository(pool)
    val accounts = AccountService(accountRepository)
    val authRole = AuthRole(config.guildId, config.authRoleId, accountRepository)
    val commands = listOf(PingCommand(), LinkCommand(accounts, authRole), AccountCommand(accounts))

    // Commands may wait on the database, which would hold up JDA's own thread
    val commandThreads = Executors.newVirtualThreadPerTaskExecutor()

    // The auth role needs to know every member of our server, and when one joins
    val jda = JDABuilder.createLight(config.token, GatewayIntent.GUILD_MEMBERS)
        .setMemberCachePolicy(MemberCachePolicy.ALL)
        .setChunkingFilter(ChunkingFilter.include(config.guildId))
        .setEventPool(commandThreads, true)
        .addEventListeners(CommandListener(config.guildId, commands), authRole)
        // JDA's own hook would cut off running commands. The one below lets them finish
        .setEnableShutdownHook(false)
        .build()

    val timer = Executors.newSingleThreadScheduledExecutor()
    timer.scheduleWithFixedDelay(
        { authRole.updateAll(jda) }, AUTH_ROLE_MINUTES, AUTH_ROLE_MINUTES, TimeUnit.MINUTES,
    )

    val stopping = AtomicBoolean()
    Runtime.getRuntime().addShutdownHook(Thread {
        stopping.set(true)
        timer.shutdownNow()
        stop(jda, commandThreads)
        pool.close()
    })

    // JDA reconnects by itself, and only stops when it can't, such as when the token is reset
    jda.awaitShutdown()
    check(stopping.get()) { "Discord closed the connection for good" }
}

/**
 * Let running commands finish and send their replies, but not for long: Docker kills the bot after 10 seconds.
 */
private fun stop(jda: JDA, commandThreads: ExecutorService) {
    commandThreads.shutdown()
    if (!commandThreads.awaitTermination(COMMANDS_TIMEOUT_SECONDS, TimeUnit.SECONDS)) {
        LOGGER.warn("Stopped before every command finished")
    }
    jda.shutdown()
    if (!jda.awaitShutdown(REPLIES_TIMEOUT)) jda.shutdownNow()
}
