package com.example.template.feature.sample.di

import com.example.template.core.network.mock.FeatureMockResponder // feature:mock-backend:line
import com.example.template.core.session.SessionCleaner
import com.example.template.feature.sample.data.SampleRepositoryImpl
import com.example.template.feature.sample.data.SampleSessionCleaner
import com.example.template.feature.sample.data.local.SampleItemDao
import com.example.template.feature.sample.data.outbox.SampleFavoriteHandler
import com.example.template.feature.sample.data.remote.SampleApi
import com.example.template.feature.sample.data.remote.SampleMockResponder
import com.example.template.feature.sample.domain.SampleRepository
import com.example.template.feature.sample.domain.usecase.ObserveSampleItemUseCase
import com.example.template.feature.sample.domain.usecase.ObserveSampleItemsUseCase
import com.example.template.feature.sample.domain.usecase.RefreshSampleItemsUseCase
import com.example.template.feature.sample.domain.usecase.ToggleFavoriteUseCase
import io.github.jamal_wia.kmptoolkit.uploader.Uploader
import io.github.jamal_wia.kmptoolkit.uploader.UploaderHandler
import io.github.jamal_wia.kmptoolkit.uploader.spi.TransactionRunner
import io.ktor.client.HttpClient
import org.koin.core.module.Module
import org.koin.dsl.bind
import org.koin.dsl.module

/**
 * The sample feature's bindings. `factory` everywhere: nothing here holds state of its own — the
 * database, the client and the outbox engine are the app's singletons. The DAO comes from the app's
 * database module.
 */
val sampleModule: Module = module {
    factory {
        val client: HttpClient = get()
        SampleApi(client = client)
    }
    factory {
        val api: SampleApi = get()
        SampleFavoriteHandler(api = api)
    } bind UploaderHandler::class
    factory {
        val api: SampleApi = get()
        val dao: SampleItemDao = get()
        val uploader: Uploader = get()
        val favoriteHandler: SampleFavoriteHandler = get()
        val transactionRunner: TransactionRunner = get()
        SampleRepositoryImpl(
            api = api,
            dao = dao,
            uploader = uploader,
            favoriteHandler = favoriteHandler,
            transactionRunner = transactionRunner,
        )
    } bind SampleRepository::class
    factory {
        val dao: SampleItemDao = get()
        SampleSessionCleaner(dao = dao)
    } bind SessionCleaner::class
    factory { SampleMockResponder() } bind FeatureMockResponder::class // feature:mock-backend:line

    factory {
        val repository: SampleRepository = get()
        ObserveSampleItemsUseCase(repository = repository)
    }
    factory {
        val repository: SampleRepository = get()
        ObserveSampleItemUseCase(repository = repository)
    }
    factory {
        val repository: SampleRepository = get()
        RefreshSampleItemsUseCase(repository = repository)
    }
    factory {
        val repository: SampleRepository = get()
        ToggleFavoriteUseCase(repository = repository)
    }
}
