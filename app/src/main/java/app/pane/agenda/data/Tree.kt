package app.pane.agenda.data

import java.time.LocalDate

/**
 * All tasks and epics, as a tree: who's whose parent, how far along each branch is, and how its
 * budget adds up. Built from one read of the table; cheap enough to rebuild after every change.
 */
class Tree(val all: List<Task>, val expenses: List<Expense> = emptyList()) {
    val byId: Map<Long, Task> = all.associateBy { it.id }
    private val kids: Map<Long?, List<Task>> = all.groupBy { it.parentId }

    /** Direct children, in the order they were made. */
    fun children(id: Long): List<Task> = kids[id].orEmpty().sortedBy { it.createdAt }

    fun hasChildren(id: Long) = !kids[id].isNullOrEmpty()

    /** Every task below [id], depth first. */
    fun descendants(id: Long): List<Task> = children(id).flatMap { listOf(it) + descendants(it.id) }

    /** Ancestors from the top (the epic, if any) down to the parent of [t]. */
    fun ancestors(t: Task): List<Task> {
        val out = ArrayList<Task>()
        var p = t.parentId?.let { byId[it] }
        val seen = HashSet<Long>()
        while (p != null && seen.add(p.id)) {
            out.add(0, p)
            p = p.parentId?.let { byId[it] }
        }
        return out
    }

    fun epicOf(t: Task): Task? = if (t.isEpic) t else ancestors(t).firstOrNull { it.isEpic }

    /** "Wedding › Food", for showing a subtask out of its tree. Empty for a top-level task. */
    fun pathLabel(t: Task): String = ancestors(t).joinToString(" › ") { it.title }

    /** A short tag for where [t] lives: "Wedding · Venue" (first and nearest), or "" at the top. */
    fun pathTag(t: Task): String {
        val a = ancestors(t)
        return when (a.size) {
            0 -> ""
            1 -> a[0].title
            else -> a.first().title + " · " + a.last().title
        }
    }

    /** The colour of the epic or section [t] sits in, or null. */
    fun colorOf(t: Task): Int? = (epicOf(t) ?: ancestors(t).firstOrNull { it.isSection } ?: t.takeIf { it.isEpic || it.isSection })
        ?.let { Palette.of(it) }

    /** Done and total among everything below [id]. */
    fun progress(id: Long): Pair<Int, Int> {
        // Sections are groups, not to-dos: they don't count.
        val d = descendants(id).filter { !it.isSection }
        return d.count { it.done } to d.size
    }

    /** Tasks below [id] that are overdue. */
    fun slipping(id: Long, today: LocalDate = LocalDate.now()): List<Task> = descendants(id).filter { it.isOverdue(today = today) }

    /** Open tasks below [id] due from today to the end of the week. */
    fun dueThisWeek(id: Long, today: LocalDate = LocalDate.now()): List<Task> {
        val end = today.plusDays((7 - today.dayOfWeek.value % 7).toLong().coerceAtLeast(0))
        return descendants(id).filter { t -> !t.done && t.dueDate?.let { !it.isBefore(today) && !it.isAfter(end) } == true }
    }

    // ---- Budget ----

    /** Whether [t] tracks budget: its own choice, else its parent's, else off. */
    fun budgetOn(t: Task): Boolean {
        t.budgetOn?.let { return it }
        return t.parentId?.let { byId[it] }?.let { budgetOn(it) } ?: false
    }

    /** Where the budget setting comes from, when inherited: "Wedding". */
    fun budgetSource(t: Task): Task? {
        if (t.budgetOn != null) return null
        var p = t.parentId?.let { byId[it] }
        while (p != null) {
            if (p.budgetOn != null) return p
            p = p.parentId?.let { byId[it] }
        }
        return null
    }

    data class Money(
        val planned: Long,
        val spent: Long,
        /** Planned was typed in, rather than added up from subtasks. */
        val plannedByHand: Boolean,
        /** What the budgeted subtasks plan between them. */
        val childrenPlanned: Long,
    ) {
        val over: Boolean get() = planned > 0 && spent > planned
        val unallocated: Long get() = if (plannedByHand) planned - childrenPlanned else 0
    }

    /**
     * Open tasks with no date anywhere in them: they can be done any day. Your own as top-level
     * trees; in an epic, the actual to-dos (no open subtasks), not the sections that hold them.
     * Important ones first, then your own before epic ones, then newest first.
     */
    fun someday(): List<Task> = all.filter { t ->
        !t.isEpic && !t.isSection && !t.done && !t.isExpect && t.dueDay == null && (
            if (groupOf(t) == null) t.parentId == null && descendants(t.id).none { !it.done && it.dueDay != null }
            else children(t.id).none { !it.done }
        )
    }.sortedWith(compareBy<Task>({ !it.important }, { epicOf(it) != null }, { -it.createdAt }))

    /** The epic or section [t] sits in (nearest), if any. */
    fun groupOf(t: Task): Task? = ancestors(t).lastOrNull { it.isEpic || it.isSection }

    /** Your own sections: groups of tasks outside any epic. */
    fun ownSections(): List<Task> = all.filter { it.isSection && it.parentId == null }.sortedBy { it.createdAt }

    /** An epic's sections, and its tasks that sit straight under it. */
    fun sectionsOf(epicId: Long): List<Task> = children(epicId).filter { it.isSection }
    fun looseTasksOf(epicId: Long): List<Task> = children(epicId).filter { !it.isSection }

    /** Expenses filed directly under [t] (for an epic: its unfiled ones). */
    fun expensesOf(t: Task): List<Expense> =
        if (t.isEpic) expenses.filter { it.epicId == t.id && (it.parentId == null || byId[it.parentId] == null) }
        else expenses.filter { it.parentId == t.id }

    /** Planned and spent for [t], adding up its budgeted subtasks and its expenses. */
    fun money(t: Task): Money {
        val own = expensesOf(t).sumOf { it.amount }
        val kids = children(t.id).filter { budgetOn(it) }
        if (kids.isEmpty()) return Money(t.planned ?: 0, (t.spent ?: 0) + own, t.planned != null, 0)
        val parts = kids.map { money(it) }
        val childPlanned = parts.sumOf { it.planned }
        val childSpent = parts.sumOf { it.spent } + (t.spent ?: 0) + own
        return Money(t.planned ?: childPlanned, childSpent, t.planned != null, childPlanned)
    }

    /** Every budgeted task under [id] with no budgeted subtasks of its own: the lines of the budget. */
    fun budgetLines(id: Long): List<Task> =
        descendants(id).filter { budgetOn(it) && children(it.id).none { c -> budgetOn(c) } }

    /** The day an epic task falls on, from its epic's date and its days before. */
    fun relativeDay(t: Task): LocalDate? {
        val rel = t.relDays ?: return null
        val epicDay = epicOf(t)?.dueDate ?: return null
        return epicDay.minusDays(rel.toLong())
    }
}

/** ₹1,50,000 in full. */
fun rupees(amount: Long): String {
    val neg = amount < 0
    val s = kotlin.math.abs(amount).toString()
    val out = if (s.length <= 3) s else {
        val last3 = s.takeLast(3)
        var rest = s.dropLast(3)
        val groups = ArrayList<String>()
        while (rest.length > 2) { groups.add(0, rest.takeLast(2)); rest = rest.dropLast(2) }
        if (rest.isNotEmpty()) groups.add(0, rest)
        groups.joinToString(",") + "," + last3
    }
    return (if (neg) "−₹" else "₹") + out
}

/** ₹1.5L, ₹2Cr, ₹45K, ₹980 for short labels. */
fun rupeesShort(amount: Long): String {
    val a = kotlin.math.abs(amount)
    val sign = if (amount < 0) "−" else ""
    fun trim(v: Double) = if (v >= 10 || v == Math.floor(v)) "%.0f".format(v) else "%.1f".format(v).removeSuffix(".0")
    return sign + when {
        a >= 1_00_00_000 -> "₹" + trim(a / 1_00_00_000.0) + "Cr"
        a >= 1_00_000 -> "₹" + trim(a / 1_00_000.0) + "L"
        a >= 1_000 -> "₹" + trim(a / 1_000.0) + "K"
        else -> "₹$a"
    }
}

/** "6 weeks before", "3 months before", "2 days before", "On the day". */
fun relLabel(days: Int): String = when {
    days <= 0 -> "On the day"
    days % 30 == 0 && days >= 60 -> "${days / 30} months before"
    days == 30 -> "1 month before"
    days % 7 == 0 -> if (days == 7) "1 week before" else "${days / 7} weeks before"
    days == 1 -> "1 day before"
    else -> "$days days before"
}
