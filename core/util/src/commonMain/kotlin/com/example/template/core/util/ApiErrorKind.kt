package com.example.template.core.util

/**
 * What a failed call means to the user, independent of how it failed on the wire. The design system
 * maps each kind to a localized message (`ApiErrorKind.toUiText()`); a screen that needs a
 * code-specific message reads `ApiResult.Failure.error` first and falls back to this.
 */
enum class ApiErrorKind {
    /** No answer at all: offline, timeout, refused connection. Retrying may help. */
    NO_CONNECTION,

    /** A 2xx this client cannot read — a contract drift. Retrying will not help; an update might. */
    MALFORMED_RESPONSE,

    /** 401 — the session is gone. */
    UNAUTHORIZED,

    /** 403. */
    FORBIDDEN,

    /** 404. */
    NOT_FOUND,

    /** Any other 4xx: the request itself was refused. */
    CLIENT,

    /** 5xx: the server failed. */
    SERVER,
}
