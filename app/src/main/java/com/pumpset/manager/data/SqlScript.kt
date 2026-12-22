package com.pumpset.manager.data

/** Splits a .sql resource into statements: "--" comment lines are dropped, statements end with ";". */
object SqlScript {
    fun split(script: String): List<String> =
        script.lineSequence()
            .filterNot { it.trim().startsWith("--") }
            .joinToString("\n")
            .split(';')
            .map { it.trim() }
            .filter { it.isNotEmpty() }
}
