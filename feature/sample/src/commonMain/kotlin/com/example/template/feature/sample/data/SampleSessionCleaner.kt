package com.example.template.feature.sample.data

import com.example.template.core.session.SessionCleaner
import com.example.template.feature.sample.data.local.SampleItemDao

/** The cached list belongs to the user who signed out. */
internal class SampleSessionCleaner(private val dao: SampleItemDao) : SessionCleaner {
    override suspend fun clean() {
        dao.deleteAll()
    }
}
