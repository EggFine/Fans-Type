package com.eggfine.fanstype.keyboard

/** Which candidates the digits of a connected keyboard choose, and which one is marked for Space. All are positions in the whole list. */
class CandidateCursor {
    /** The one for the digit 1. */
    var first = 0
        private set
    var marked = 0
        private set

    /** Whether the user has gone on from the first ones, also when they have come back. */
    var hasTurned = false
        private set

    /** Where the digits began before, as not every time there is room for the same number of candidates. */
    private val before = ArrayList<Int>()

    fun reset() {
        first = 0
        marked = 0
        hasTurned = false
        before.clear()
    }

    /**
     * @param count how many candidates there are
     * @param shown how many of them there is room for, beginning with the [first]
     */
    fun turn(isForward: Boolean, count: Int, shown: Int) {
        if (isForward) {
            if (first + shown >= count) return
            before += first
            first += shown
            hasTurned = true
        } else {
            first = if (before.isEmpty()) return else before.removeAt(before.lastIndex)
        }
        marked = first
    }

    fun move(steps: Int, count: Int, shown: Int) {
        val next = marked + steps
        if (next !in 0 until count) return
        if (next >= first + shown) turn(isForward = true, count, shown) else if (next < first) turn(isForward = false, count, shown)
        marked = next
    }
}
