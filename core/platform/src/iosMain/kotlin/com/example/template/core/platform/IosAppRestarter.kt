package com.example.template.core.platform

import platform.posix.exit

/**
 * iOS does not let an app relaunch itself: this ends the process, and the developer starts it again
 * from Xcode or the home screen. Used by the dev menu only — never in a release flow.
 */
class IosAppRestarter : AppRestarter {
    override fun restart() {
        exit(0)
    }
}
