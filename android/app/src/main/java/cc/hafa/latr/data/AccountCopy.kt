package cc.hafa.latr.data

import cc.hafa.latr.util.SnoozeStatsSnapshot

/** What "Keep todos on this device" keeps of account [uid], read before the account is deleted. */
data class AccountCopy(
    /** the account */
    val uid: String,
    /** its live todos */
    val todos: List<Todo>,
    /** its learned snooze counts */
    val counts: SnoozeStatsSnapshot,
)

/**
 * The copy to keep of account [uid], from [stored] (all its todos as read now, deleted ones too) and
 * [counts]. A delete whose reply was lost may have emptied the account already, so what [earlier],
 * the last failed try's copy of the same account, holds and the account no longer does is kept.
 */
fun accountCopy(earlier: AccountCopy?, uid: String, stored: List<Todo>, counts: SnoozeStatsSnapshot): AccountCopy {
    val before = earlier?.takeIf { it.uid == uid }
    val storedIds = stored.map { it.id }.toSet()
    val gone = before?.todos.orEmpty().filter { it.id !in storedIds }
    val countsGone = counts.sets.isEmpty() && counts.tod.isEmpty()
    return AccountCopy(
        uid = uid,
        todos = stored.filter { !it.deleted } + gone,
        counts = if (before != null && countsGone) before.counts else counts,
    )
}
