package eu.llembas.android.ui

/**
 * A list with its next [page] put after it, no row twice. A list that is read a page at a time
 * asks for the next one whenever its end comes into view, and the end can come into view again
 * while that page is still on its way (the list was read again meanwhile, a row was added at its
 * head): the same page then arrives twice. The rows are keyed by [id], and a key drawn twice
 * ends the app -- so a row [held] already, or named twice by the page itself, is not added.
 */
fun <T> appended(held: List<T>, page: List<T>, id: (T) -> String): List<T> {
    val have = held.mapTo(HashSet()) { id(it) }
    return held + page.filter { have.add(id(it)) }
}
