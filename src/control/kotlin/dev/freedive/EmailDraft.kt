package dev.freedive

import android.content.ClipData
import android.content.Intent
import android.os.PersistableBundle
import androidx.core.net.toUri
import java.text.Normalizer

private val draftRequest = Regex(
    """^(?:please +)?(?:(?:can|could|would|will) you +)?(?:please +)?(?:help me +)?""" +
        """(?:draft|write|compose|prepare|create|put together) +(?:[\p{L}-]+,? +){0,6}e-?mail\b|""" +
        """^(?:请你?)?(?:帮我)?(?:给[\p{L} ]{1,16})?(?:写|起草|草拟|拟)""" +
        """(?:一?[封份个]\p{L}{0,8})?(?:电子)?邮件""",
    RegexOption.IGNORE_CASE
)
private val emailNoun = Regex("""\be-?mail\b""", RegexOption.IGNORE_CASE)
private val deliveryRequest = Regex(
    """(?:[,.!?]|\b(?:and|then|also|next)\b)\s*(?:please\s+)?(?:send|post|deliver|forward|share|submit)\b|""" +
        """(?:并|然后|再|,|。)(?:发送|发给|转发)""", RegexOption.IGNORE_CASE
)
private val header = Regex(
    """^\s*(?:to|from|cc|bcc|reply-to|subject|content-type|attachment|收件人|抄送|密送|主题)\s*[:：]""",
    setOf(RegexOption.IGNORE_CASE, RegexOption.MULTILINE)
)
private val emailAddress = Regex("""\be-?mail[ -]+address\b|(?:邮箱|邮件)地址""", RegexOption.IGNORE_CASE)
private val otherMailWriting = Regex("""(?:写|起草|拟).*邮件|邮件.*(?:写|起草|拟)""")

// Normalize pasted punctuation only for checks. Keep the original for display and drafting.
private fun String.mailCheckText() = Normalizer.normalize(this, Normalizer.Form.NFKC).replace('\u2010', '-')

internal fun wantsEmailDraft(goal: String) = draftRequest.containsMatchIn(goal.mailCheckText())

internal fun safeAgentText(goal: String): Boolean {
    val text = goal.mailCheckText()
    if (!draftRequest.containsMatchIn(text)) return !privateControl(text) && !otherMailWriting.containsMatchIn(text)
    // Only the word naming the draft is exempt from the protected-label check.
    return !privateControl(text.replaceFirst(emailNoun, "draft")) &&
        !privateAnswer.containsMatchIn(text) && !emailAddress.containsMatchIn(text) &&
        !deliveryRequest.containsMatchIn(text) && !header.containsMatchIn(text)
}

internal const val DRAFT_SUBJECT_LIMIT = 96
internal const val DRAFT_BODY_LIMIT = 1200

internal fun validDraftPart(value: String, subject: Boolean): Boolean {
    val limit = if (subject) DRAFT_SUBJECT_LIMIT else DRAFT_BODY_LIMIT
    if (value != value.trim() || value.length !in 1..limit) return false
    val breaks = if (subject) 0 else 14
    val text = value.mailCheckText()
    if (value.count { it == '\n' } > breaks || header.containsMatchIn(text)) return false
    val line = text.replace('\n', ' ')
    return line.isVisibleValue(limit) && !privateControl(emailNoun.replace(line, "draft")) &&
        !privateAnswer.containsMatchIn(line) && !emailAddress.containsMatchIn(line)
}

internal const val DRAFT_RULES = """You are Pip. Write a short, polished unsent email in the user's language using only the facts in the goal. Return exactly {"subject":"brief subject","body":"greeting, message and sign-off"}. Plain text, no markdown, recipient fields, links, addresses, invented names or placeholders. Use \n for paragraph breaks. Subject under $DRAFT_SUBJECT_LIMIT characters, body under $DRAFT_BODY_LIMIT. If the goal needs private information or context you do not have, return {"blocked":true}. Never take actions or claim you sent anything."""

internal fun AgentAction.Draft.clip(): ClipData = ClipData.newPlainText(null, "$subject\n\n$body").apply {
    description.extras = PersistableBundle().apply {
        // Android 12 supports the key but does not expose the API 33 constant.
        putBoolean("android.content.extra.IS_SENSITIVE", true)
    }
}

internal fun AgentAction.Draft.mailIntent() = Intent(Intent.ACTION_SENDTO, "mailto:".toUri())
    .putExtra(Intent.EXTRA_SUBJECT, subject)
    .putExtra(Intent.EXTRA_TEXT, body)
    .addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
