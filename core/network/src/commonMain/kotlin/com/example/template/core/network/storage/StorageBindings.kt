package com.example.template.core.network.storage

import io.github.jamal_wia.kmptoolkit.storage.StorageConfig
import org.koin.core.qualifier.Qualifier
import org.koin.core.qualifier.named

/**
 * The one [StorageConfig] every key-value store of the app opens — plain and secure. kmptoolkit-storage
 * derives each platform identifier from this name (the SharedPreferences file, the `NSUserDefaults`
 * suite, the Keychain service, the Keystore alias) and suffixes plain and secure stores differently.
 * Changing it abandons whatever the previous name stored.
 */
val AppStorageConfig: StorageConfig = StorageConfig(name = "app")

/** Koin qualifier of the store that holds secrets (the auth session). Unqualified = the plain store. */
val SecureStorageQualifier: Qualifier = named("secureKeyValueStorage")
// feature:device-headers:begin

/** Entry name of the `X-Device-Id` value in the plain store (kmptoolkit-storage's `DeviceIdProvider`). */
const val DEVICE_ID_KEY: String = "device.id"
// feature:device-headers:end
