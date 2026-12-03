package io.github.mangi.eta.data.repository

internal object TaskParameters {
    private val field = Regex("""\{\{([\p{L}\p{N}_][\p{L}\p{N}_ -]{0,39})}}""")

    fun names(instruction: String): List<String> =
        field.findAll(instruction).map { it.groupValues[1].trimEnd() }.distinct().toList()

    /** Null means that the form is incomplete or the expanded instruction exceeds the saved-task limit. */
    fun render(instruction: String, values: Map<String, String>): String? {
        val result = StringBuilder()
        var offset = 0
        for (match in field.findAll(instruction)) {
            val value = values[match.groupValues[1].trimEnd()]?.takeUnless(String::isBlank) ?: return null
            if (result.length + match.range.first - offset + value.length > CommonTaskRepository.MAX_INSTRUCTION_LENGTH) return null
            result.append(instruction, offset, match.range.first).append(value)
            offset = match.range.last + 1
        }
        if (result.length + instruction.length - offset > CommonTaskRepository.MAX_INSTRUCTION_LENGTH) return null
        return result.append(instruction, offset, instruction.length).toString()
    }
}
