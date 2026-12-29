package cc.hafa.latr.util

/**
 * Whether the change from [oldText], with [selectionStart] to [selectionEnd] selected, to [newText]
 * is an Enter that arrived as text: a lone line break, typed or over the selection. A pasted lone
 * line break looks the same and counts as one.
 */
fun isEnterAsText(oldText: String, selectionStart: Int, selectionEnd: Int, newText: String): Boolean {
    val before = oldText.substring(0, minOf(selectionStart, selectionEnd))
    val after = oldText.substring(maxOf(selectionStart, selectionEnd))
    val replacedSelection = newText.length >= before.length + after.length &&
        newText.startsWith(before) && newText.endsWith(after)
    return if (replacedSelection) {
        newText.substring(before.length, newText.length - after.length) == "\n"
    } else {
        // A keyboard can correct the word before the caret in the same edit as its Enter.
        changedPart(oldText, newText).endsWith('\n')
    }
}

/** What [newText] has between the start and the end it shares with [oldText]. */
private fun changedPart(oldText: String, newText: String): String {
    val start = oldText.commonPrefixWith(newText).length
    return newText.substring(start).removeSuffix(oldText.substring(start).commonSuffixWith(newText.substring(start)))
}
