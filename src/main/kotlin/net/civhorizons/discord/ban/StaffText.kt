package net.civhorizons.discord.ban

import net.dv8tion.jda.api.utils.MarkdownSanitizer

// Discord refuses messages over 2000 characters, and escaping can double the length
private const val MAX_LENGTH = 800

/**
 * [text] that staff wrote, to show in a message as it was written. Cut short if the message couldn't hold it.
 */
internal fun staffText(text: String): String =
    MarkdownSanitizer.escape(if (text.length <= MAX_LENGTH) text else text.take(MAX_LENGTH) + "\u2026")
