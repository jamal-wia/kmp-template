package com.example.template.core.testing

/**
 * The single source of `Modifier.testTag(...)` strings. Screens reach them from production code; UI
 * tests (Robolectric `src/test`) look elements up by the same constants.
 * Maestro flows find them as resource ids through [testTagsAsResourceId].
 *
 * One object per screen or component, `SCREAMING_SNAKE` constants valued `"<screen>_<element>"`. Never
 * reuse a value across screens: a test that recomposes several screens would find the wrong node.
 */
object TestTags {

    object Common {
        const val LOADING = "common_loading"
        const val ERROR_STATE = "common_error_state"
        const val RETRY_BUTTON = "common_retry_button"
        const val EMPTY_STATE = "common_empty_state"
        const val OFFLINE_BANNER = "common_offline_banner" // feature:offline-banner:line
        const val CONFIRM_DIALOG = "common_confirm_dialog" // feature:app-dialogs:line
        const val CONFIRM_DIALOG_CONFIRM = "common_confirm_dialog_confirm" // feature:app-dialogs:line
        const val CONFIRM_DIALOG_DISMISS = "common_confirm_dialog_dismiss" // feature:app-dialogs:line
        const val BACK_BUTTON = "common_back_button"
    }

    // feature:sample-feature:begin
    object SampleList {
        const val ROOT = "sample_list_root"
        const val LIST = "sample_list_list"
        const val SETTINGS_BUTTON = "sample_list_settings_button" // feature:settings-feature:line
        fun item(id: String): String = "sample_list_item_$id"
    }

    object SampleDetail {
        const val ROOT = "sample_detail_root"
        const val TITLE = "sample_detail_title"
        const val DESCRIPTION = "sample_detail_description"
    }
    // feature:sample-feature:end

    // feature:settings-feature:begin
    object Settings {
        const val ROOT = "settings_root"
        const val APP_VERSION = "settings_app_version"
        fun themeOption(key: String): String = "settings_theme_$key"
        fun languageOption(key: String): String = "settings_language_$key"
    }
    // feature:settings-feature:end

    // feature:dev-menu:begin
    object DevMenu {
        const val BADGE = "devmenu_badge"
        const val DIALOG = "devmenu_dialog"
        const val MOCK_SWITCH = "devmenu_mock_switch" // feature:mock-backend:line
        const val CUSTOM_URL_FIELD = "devmenu_custom_url_field"
        const val RESTART_BUTTON = "devmenu_restart_button"
        fun backendOption(name: String): String = "devmenu_backend_$name"
    }
    // feature:dev-menu:end
}
