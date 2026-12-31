package net.civhorizons.discord

import net.civhorizons.discord.account.AccountService
import net.civhorizons.discord.account.command.AccountCommand
import net.civhorizons.discord.account.command.LinkCommand
import net.civhorizons.discord.account.data.AccountRepository
import net.civhorizons.discord.ban.BanLog
import net.civhorizons.discord.ban.data.BanLogRepository
import net.civhorizons.discord.ban.data.BanRepository
import net.civhorizons.discord.command.CommandListener
import net.civhorizons.discord.command.PingCommand
import net.civhorizons.discord.database.Postgres
import net.civhorizons.discord.member.MemberRoles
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

// How often the bans on record are checked, and so how long one can take to reach Discord
private const val BANS_MINUTES = 1L

private const val COMMANDS_TIMEOUT_SECONDS = 5L
private const val TIMER_TIMEOUT_SECONDS = 1L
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
    val memberRoles = MemberRoles(config.guildId, config.roles, accountRepository, BanRepository(pool))
    val banLog = BanLog(config.guildId, config.banLogChannelId, BanLogRepository(pool))
    val commands = listOf(PingCommand(), LinkCommand(accounts, memberRoles), AccountCommand(accounts))

    // Commands may wait on the database, which would hold up JDA's own thread
    val commandThreads = Executors.newVirtualThreadPerTaskExecutor()

    // The roles need to know every member of our server, and when one joins
    val jda = JDABuilder.createLight(config.token, GatewayIntent.GUILD_MEMBERS)
        .setMemberCachePolicy(MemberCachePolicy.ALL)
        .setChunkingFilter(ChunkingFilter.include(config.guildId))
        .setEventPool(commandThreads, true)
        .addEventListeners(CommandListener(config.guildId, commands), memberRoles)
        // JDA's own hook would cut off running commands. The one below lets them finish
        .setEnableShutdownHook(false)
        .build()

    val timer = Executors.newSingleThreadScheduledExecutor()
    timer.scheduleWithFixedDelay({
        memberRoles.updateAll(jda)
        banLog.update(jda)
    }, BANS_MINUTES, BANS_MINUTES, TimeUnit.MINUTES)

    val stopping = AtomicBoolean()
    Runtime.getRuntime().addShutdownHook(Thread {
        stopping.set(true)
        banLog.stop()
        stop(jda, commandThreads, timer)
        pool.close()
    })

    // JDA reconnects by itself, and only stops when it can't, such as when the token is reset
    jda.awaitShutdown()
    check(stopping.get()) { "Discord closed the connection for good" }
}

/**
 * Let running commands finish and send their replies, but not for long: Docker kills the bot after 10 seconds. The
 * [timer]'s work may finish too, as a message in the ban log that isn't recorded would be posted again.
 */
private fun stop(jda: JDA, commandThreads: ExecutorService, timer: ExecutorService) {
    timer.shutdown()
    commandThreads.shutdown()
    if (!commandThreads.awaitTermination(COMMANDS_TIMEOUT_SECONDS, TimeUnit.SECONDS)) {
        LOGGER.warn("Stopped before every command finished")
    }
    jda.shutdown()
    if (!jda.awaitShutdown(REPLIES_TIMEOUT)) jda.shutdownNow()
    // Its last message may only just have been sent
    if (!timer.awaitTermination(TIMER_TIMEOUT_SECONDS, TimeUnit.SECONDS)) {
        LOGGER.warn("Stopped before the bans were up to date")
    }
}
