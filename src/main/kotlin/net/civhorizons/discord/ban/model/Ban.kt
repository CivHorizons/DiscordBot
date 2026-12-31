package net.civhorizons.discord.ban.model

import java.time.Instant
import java.util.UUID

/**
 * A ban a Discord account's player is under now.
 *
 * @param offense the standard offense it's for, as shown to players, or null if it isn't for one
 * @param reason why, as told to the player
 * @param expiresAt when the ban ends by itself, or null if it never does
 * @param isTold whether the Discord account was sent a message about it
 */
data class Ban(
    val id: UUID,
    val coversGame: Boolean,
    val coversDiscord: Boolean,
    val offense: String?,
    val reason: String,
    val expiresAt: Instant?,
    val isTold: Boolean,
)
