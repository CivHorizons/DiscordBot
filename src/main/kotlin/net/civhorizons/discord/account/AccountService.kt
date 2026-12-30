package net.civhorizons.discord.account

import net.civhorizons.discord.account.data.AccountRepository
import net.civhorizons.discord.account.model.LinkResult
import net.civhorizons.discord.account.model.Player
import kotlin.time.Duration.Companion.minutes

/**
 * Links Discord accounts to players in the game.
 */
class AccountService(
    private val repository: AccountRepository,
    private val limiter: TryLimiter = TryLimiter(TRIES, TRIES_PERIOD),
) {

    /**
     * The player [discordId] is linked to, if any.
     */
    fun getPlayer(discordId: Long): Player? = repository.findPlayer(discordId)

    /**
     * Link [discordId] to the player who was given [code] in game, however they typed it. Only wrong codes count
     * towards the limit.
     */
    fun link(discordId: Long, code: String): LinkResult {
        if (!limiter.tryOnce(discordId)) return LinkResult.TooManyTries
        // Counted beforehand, so that many tries at once can't get past the limit
        var wrong = false
        try {
            return repository.link(discordId, code.filter(Char::isLetterOrDigit).uppercase())
                .also { wrong = it == LinkResult.WrongCode }
        } finally {
            if (!wrong) limiter.giveBack(discordId)
        }
    }

    companion object {
        const val TRIES = 5
        val TRIES_PERIOD = 10.minutes
    }
}
