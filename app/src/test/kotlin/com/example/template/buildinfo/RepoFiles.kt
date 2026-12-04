package com.example.template.buildinfo

import java.io.File

/** The repository root: the closest folder above the working directory that has `settings.gradle.kts`. */
internal fun repoRoot(): File {
    var dir: File = File("").absoluteFile
    while (!File(dir, "settings.gradle.kts").exists()) {
        dir = dir.parentFile ?: error("no settings.gradle.kts above ${File("").absolutePath}")
    }
    return dir
}

internal fun readRepoFile(path: String): String = File(repoRoot(), path).readText()
