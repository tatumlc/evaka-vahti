// Copyright (c) 2026 Tatu Satoniitty. SPDX-License-Identifier: MIT
package fi.evakavahti

internal fun releaseNotes(markdown: String): List<Pair<String,String>> =
    markdown.replace("\r\n", "\n").split("\n## ").drop(1).map { section ->
        val heading = section.substringBefore('\n').trim()
        val bullets = section.lineSequence().drop(1).filter { it.startsWith("- ") }
            .joinToString("\n") { "• " + it.removePrefix("- ") }
        heading to bullets
    }
