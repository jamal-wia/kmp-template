package com.example.template.core.database

import platform.Foundation.NSDocumentDirectory
import platform.Foundation.NSSearchPathForDirectoriesInDomains
import platform.Foundation.NSUserDomainMask

/** The absolute path of [fileName] in the app's Documents directory. */
fun databaseFilePath(fileName: String = APP_DATABASE_FILE_NAME): String {
    val documents: String = requireNotNull(
        NSSearchPathForDirectoriesInDomains(NSDocumentDirectory, NSUserDomainMask, expandTilde = true)
            .firstOrNull() as? String,
    ) { "No Documents directory" }
    return "$documents/$fileName"
}
