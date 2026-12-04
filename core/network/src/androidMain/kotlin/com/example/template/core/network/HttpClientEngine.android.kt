package com.example.template.core.network

import io.ktor.client.HttpClient
import io.ktor.client.HttpClientConfig
import io.ktor.client.engine.okhttp.OkHttp

actual fun httpClientEngine(block: HttpClientConfig<*>.() -> Unit): HttpClient = HttpClient(OkHttp, block)
