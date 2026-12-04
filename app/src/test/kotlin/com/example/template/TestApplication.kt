package com.example.template

import android.app.Application

/**
 * The Application of the JVM tests: a plain one. `MainApplication` would start the real graph — a Keystore
 * the JVM does not have, a bundled SQLite driver whose native library it cannot load — before a test
 * can swap anything.
 */
class TestApplication : Application()
