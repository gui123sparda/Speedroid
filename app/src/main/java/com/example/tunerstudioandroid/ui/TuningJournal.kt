package com.example.tunerstudioandroid.ui

/** Local edit history for ECU-backed tuning values. ECU dirty pages remain authoritative. */
class TuningJournal(
    initialDirtyPages: Set<Int>,
    private val maxBatches: Int = 50,
    private val clock: () -> Long = System::currentTimeMillis
) {
    data class Location(
        val table: String? = null,
        val zBins: String? = null,
        val row: Int? = null,
        val column: Int? = null,
        val description: String? = null
    )

    data class ChangeDraft(
        val pageIndex: Int,
        val constant: String,
        val index: Int,
        val oldValue: Double,
        val newValue: Double,
        val path: String,
        val location: Location? = null
    )

    data class Change(
        val id: Long,
        val batchId: Long,
        val pageIndex: Int,
        val constant: String,
        val index: Int,
        val oldValue: Double,
        val newValue: Double,
        val path: String,
        val location: Location?,
        val timestamp: Long
    ) {
        internal val targetKey get() = "$pageIndex:$constant:$index"
    }

    class Batch internal constructor(
        val id: Long,
        val label: String,
        internal val mutableChanges: MutableList<Change>,
        val timestamp: Long
    ) {
        val changes: List<Change> get() = mutableChanges.toList()
    }

    private val undoStack = ArrayDeque<Batch>()
    private val redoStack = ArrayDeque<Batch>()
    private var nextId = 1L
    private var protectedDirtyPages = initialDirtyPages.toSet()
    private val retainedDirtyPages = mutableSetOf<Int>()

    val previousSessionDirtyPages: Set<Int>
        get() = protectedDirtyPages

    @Synchronized
    fun protectPages(pages: Set<Int>) {
        retainedDirtyPages += pages
    }

    @Synchronized
    fun mustRemainDirty(pageIndex: Int): Boolean =
        pageIndex in protectedDirtyPages || pageIndex in retainedDirtyPages

    @Synchronized
    fun record(label: String, drafts: List<ChangeDraft>): Batch? {
        val effective = drafts.filter { it.pageIndex >= 0 && it.oldValue != it.newValue }
        if (effective.isEmpty()) return null

        val batchId = nextId++
        val timestamp = clock()
        val changes = effective.map { draft ->
            Change(
                id = nextId++, batchId = batchId, pageIndex = draft.pageIndex,
                constant = draft.constant, index = draft.index,
                oldValue = draft.oldValue, newValue = draft.newValue,
                path = draft.path, location = draft.location, timestamp = clock()
            )
        }.toMutableList()
        val batch = Batch(batchId, label, changes, timestamp)
        undoStack.addLast(batch)
        while (undoStack.size > maxBatches) undoStack.removeFirst()
        redoStack.clear()
        return batch
    }

    @Synchronized
    fun entries(): List<Change> = undoStack.flatMap { it.mutableChanges }.sortedBy { it.timestamp }

    @Synchronized
    fun countByPage(): Map<Int, Int> = entries().groupingBy { it.pageIndex }.eachCount()

    @Synchronized
    fun hasCurrentSessionChanges(pageIndex: Int): Boolean =
        undoStack.any { batch -> batch.mutableChanges.any { it.pageIndex == pageIndex } }

    @Synchronized
    fun canRevert(id: Long): Boolean {
        val change = entries().firstOrNull { it.id == id } ?: return false
        return entries().lastOrNull { it.targetKey == change.targetKey }?.id == id
    }

    @Synchronized
    fun undo(apply: (Change, Double) -> Unit): Set<Int> {
        val batch = undoStack.removeLastOrNull() ?: return emptySet()
        batch.mutableChanges.asReversed().forEach { apply(it, it.oldValue) }
        redoStack.addLast(batch)
        return batch.mutableChanges.mapTo(mutableSetOf()) { it.pageIndex }
    }

    @Synchronized
    fun redo(apply: (Change, Double) -> Unit): Set<Int> {
        val batch = redoStack.removeLastOrNull() ?: return emptySet()
        batch.mutableChanges.forEach { apply(it, it.newValue) }
        undoStack.addLast(batch)
        return batch.mutableChanges.mapTo(mutableSetOf()) { it.pageIndex }
    }

    /** Revert an entry only when it is the latest operation for that parameter. */
    @Synchronized
    fun revert(id: Long, apply: (Change, Double) -> Unit): Int? {
        val batch = undoStack.lastOrNull { candidate -> candidate.mutableChanges.any { it.id == id } } ?: return null
        val change = batch.mutableChanges.firstOrNull { it.id == id } ?: return null
        val latestForTarget = entries().lastOrNull { it.targetKey == change.targetKey }
        if (latestForTarget?.id != id) return null

        apply(change, change.oldValue)
        batch.mutableChanges.remove(change)
        if (batch.mutableChanges.isEmpty()) undoStack.remove(batch)
        redoStack.clear()
        return change.pageIndex
    }

    @Synchronized
    fun revertAll(apply: (Change, Double) -> Unit): Set<Int> {
        val pages = mutableSetOf<Int>()
        undoStack.toList().asReversed().forEach { batch ->
            batch.mutableChanges.asReversed().forEach { change ->
                apply(change, change.oldValue)
                pages += change.pageIndex
            }
        }
        undoStack.clear()
        redoStack.clear()
        return pages
    }

    @Synchronized
    fun clearAndProtect(pages: Set<Int> = emptySet()) {
        undoStack.clear()
        redoStack.clear()
        protectedDirtyPages = pages.toSet()
        retainedDirtyPages.clear()
    }

    @Synchronized
    fun discardPages(pages: Set<Int>) {
        undoStack.forEach { batch -> batch.mutableChanges.removeAll { it.pageIndex in pages } }
        undoStack.removeAll { it.mutableChanges.isEmpty() }
        redoStack.forEach { batch -> batch.mutableChanges.removeAll { it.pageIndex in pages } }
        redoStack.removeAll { it.mutableChanges.isEmpty() }
    }
}
