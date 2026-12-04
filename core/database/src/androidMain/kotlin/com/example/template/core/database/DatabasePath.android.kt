package com.example.template.core.database

import android.content.Context

/** The absolute path of [fileName] in the app's own database directory. */
fun databaseFilePath(context: Context, fileName: String = APP_DATABASE_FILE_NAME): String =
    context.getDatabasePath(fileName).absolutePath
