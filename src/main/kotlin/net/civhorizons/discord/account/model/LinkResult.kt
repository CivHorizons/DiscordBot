package net.civhorizons.discord.account.model

import java.util.UUID

/**
 * A player in the game.
 *
 * @param username their name when last seen, if known
 */
data class Player(val id: UUID, val username: String?)

/**
 * What came of entering a link code.
 */
sealed interface LinkResult {
    data class Linked(val player: Player) : LinkResult

    /**
     * The code doesn't exist, has expired or was already used.
     */
    data object WrongCode : LinkResult

    /**
     * The Discord account already belongs to [player].
     */
    data class AlreadyLinked(val player: Player) : LinkResult

    /**
     * The player already has another Discord account.
     */
    data class PlayerTaken(val player: Player) : LinkResult

    data object TooManyTries : LinkResult
}
