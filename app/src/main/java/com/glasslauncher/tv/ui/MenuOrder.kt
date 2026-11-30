package com.glasslauncher.tv.ui

/**
 * The side menu's rows in an order of the person's own (hold OK on a row, ▲ ▼ move it, OK puts it down). The main
 * list keeps its order in `menuOrder` (the same list as Settings → *Menu order*); each page in `menuRowOrder`, by the
 * rows' names.
 */
internal object MenuOrder {
    /** The saved order of [page] (names), or empty. */
    fun of(lines: List<String>, page: String): List<String> =
        lines.firstOrNull { it.substringBefore('\t') == page }?.substringAfter('\t', "")?.split('|')?.filter { it.isNotEmpty() }.orEmpty()

    /** [lines] with [page]'s order replaced by [names]. */
    fun with(lines: List<String>, page: String, names: List<String>): List<String> =
        lines.filter { it.substringBefore('\t') != page } + (page + "\t" + names.joinToString("|") { it.replace("|", " ").replace("\t", " ") })

    /**
     * [rows] in the [saved] order. A row the saved order doesn't name (one that shows only in some modes, or is new)
     * goes right after the row that comes before it in the page's own order, so it never jumps to an end.
     */
    fun <T> apply(rows: List<T>, saved: List<String>, name: (T) -> String): List<T> {
        if (saved.isEmpty() || rows.size < 2) return rows
        val rank = saved.withIndex().associate { it.value to it.index }
        val known = rows.filter { name(it) in rank }.sortedBy { rank.getValue(name(it)) }.toMutableList()
        // The ones it doesn't name, each after its neighbour above in the page's own order.
        rows.forEachIndexed { i, r ->
            if (name(r) in rank) return@forEachIndexed
            val before = rows.subList(0, i).lastOrNull()
            val at = if (before == null) 0 else known.indexOf(before) + 1
            known.add(at.coerceIn(0, known.size), r)
        }
        return known
    }

    /** [names] with the one at [from] moved by [by] (-1 up, +1 down); the same list when it can't move. */
    fun moved(names: List<String>, from: Int, by: Int): List<String> {
        val to = from + by
        if (from !in names.indices || to !in names.indices) return names
        return names.toMutableList().apply { add(to, removeAt(from)) }
    }

    /**
     * The whole `menuOrder` after the rows on screen ([shown], in their new order) were moved: the keys not shown
     * (switched off in *Menu items*) keep their places, the shown ones take the places the shown ones had.
     */
    fun mainOrder(full: List<String>, shown: List<String>): List<String> {
        val set = shown.toSet()
        val it = shown.iterator()
        return full.map { k -> if (k in set && it.hasNext()) it.next() else k }
    }
}
