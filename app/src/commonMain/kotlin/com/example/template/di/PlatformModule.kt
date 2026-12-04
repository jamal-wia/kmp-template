package com.example.template.di

import org.koin.core.module.Module

/**
 * The platform half of the graph: stores, connectivity, the database, the outbox wake, system bars,
 * and the analytics / crash implementations.
 */
expect val platformModule: Module
