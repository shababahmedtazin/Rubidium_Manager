package com.shabab.rubidium.data.real.apps

/**
 * W7.4 — sequential system-uninstall queue (one system dialog at a time).
 *
 * The ViewModel drives it: peek() gives the next package for the system
 * dialog; markDone() advances on RESULT_OK. On RESULT_CANCELED the queue
 * keeps its remaining packages (including the cancelled one at the head)
 * so the user can choose to continue from exactly where it stopped.
 *
 * Pure: unit-tested in UninstallQueueTest.
 */
class UninstallQueue(targets: List<String>) {

    private val remaining = ArrayDeque(targets.distinct())
    private val completed = mutableListOf<String>()

    /** Total number of packages the queue started with. */
    val total: Int = remaining.size

    val doneCount: Int get() = completed.size
    val remainingCount: Int get() = remaining.size
    val isEmpty: Boolean get() = remaining.isEmpty()

    fun peek(): String? = remaining.firstOrNull()

    fun markDone(packageName: String) {
        if (remaining.remove(packageName)) completed.add(packageName)
    }

    fun remainingPackages(): List<String> = remaining.toList()
}
