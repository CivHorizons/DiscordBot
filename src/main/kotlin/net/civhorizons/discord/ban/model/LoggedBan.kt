package net.civhorizons.discord.ban.model

import java.time.Instant
import java.util.UUID

/**
 * A ban as the public ban log shows it. The reason the player was told and who gave the ban are left out on purpose.
 *
 * @param player the player's name, or null if unknown
 * @param offense the standard offense it's for, as shown to players, or null if it isn't for one
 * @param expiresAt when the ban ends by itself, or null if it never does
 * @param lift how staff ended the ban, or null if they haven't
 * @param messageId the message about it in the log, or null if there is none yet
 */
data class LoggedBan(
    val id: UUID,
    val playerId: UUID,
    val player: String?,
    val coversGame: Boolean,
    val coversDiscord: Boolean,
    val offense: String?,
    val createdAt: Instant,
    val expiresAt: Instant?,
    val lift: Lift?,
    val messageId: Long?,
) {
    /**
     * The early end of a ban, also when a harsher one took its place.
     */
    data class Lift(val at: Instant, val reason: String?)
}
