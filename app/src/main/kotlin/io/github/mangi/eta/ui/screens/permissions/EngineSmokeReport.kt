package io.github.mangi.eta.ui.screens.permissions

/** Status of a completed or interrupted six-stage A1 run, based only on its stage markers. */
internal object EngineSmokeReport {
    enum class State { NotRun, Started, Passed, Failed }
    private val stages = listOf("01-install", "02-display", "03-launch", "04-input", "05-handoff", "06-recents")

    fun parse(report: String): List<State>? {
        val states = MutableList(stages.size) { State.NotRun }
        var current = -1
        for (line in report.lineSequence()) {
            val words = line.trim().split(' ', limit = 4)
            when {
                words.size == 2 && words[0] == "STEP" -> {
                    val next = stages.indexOf(words[1])
                    if (next < 0) continue
                    if (next == 0) {
                        states.fill(State.NotRun)
                        current = -1
                    }
                    if (next != current + 1) return null
                    // The runner advances only after the previous assertions or an explicit failure record.
                    if (current >= 0 && states[current] == State.Started) states[current] = State.Passed
                    states[next] = State.Started
                    current = next
                }
                current >= 0 -> {
                    val stage = stages[current]
                    if (line == "PASS all six stages" && current == stages.lastIndex && states[current] == State.Started) {
                        states[current] = State.Passed
                    } else if (line.startsWith("FAIL $stage:") || line.startsWith("STEP FAIL $stage ")) {
                        states[current] = State.Failed
                    } else if (line.startsWith("PASS $stage:") && states[current] == State.Started) {
                        states[current] = State.Passed
                    }
                }
            }
        }
        return states.takeIf { current >= 0 }
    }
}
