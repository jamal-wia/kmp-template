package com.example.template.core.util

/**
 * Exempts a class or function from detekt. Wired into `ignoreAnnotated` of every rule `detekt.yml`
 * configures — detekt honours `ignoreAnnotated` per rule only, so a rule that is not listed there
 * still reports. Use it for a reviewed exception, never to silence a finding nobody looked at.
 */
@Retention(AnnotationRetention.SOURCE)
@Target(AnnotationTarget.CLASS, AnnotationTarget.FUNCTION, AnnotationTarget.PROPERTY, AnnotationTarget.FILE)
annotation class NoDetekt
