package dev.eggmasonvalue.applibrary

import android.app.Application
import android.content.Context
import dev.eggmasonvalue.applibrary.apps.AppInspector
import dev.eggmasonvalue.applibrary.library.LibraryStore
import dev.eggmasonvalue.applibrary.library.OntologyStore
import dev.eggmasonvalue.applibrary.library.Refiner
import dev.eggmasonvalue.applibrary.library.SortTraceStore
import dev.eggmasonvalue.applibrary.library.Sorter
import dev.eggmasonvalue.applibrary.settings.SettingsStore
import dev.eggmasonvalue.applibrary.widget.Widgets
import kotlinx.coroutines.MainScope
import kotlinx.coroutines.launch

/** Process-wide state: the persisted library and the model runs that change it. */
class AppLibrary : Application() {
    val store by lazy { LibraryStore(this) }
    val settingsStore by lazy { SettingsStore(this) }
    val ontologyStore by lazy { OntologyStore(this) }
    val traceStore by lazy { SortTraceStore(this) }
    val inspector by lazy { AppInspector(this) }
    val sorter by lazy { Sorter(this, store, settingsStore, ontologyStore, traceStore, inspector) }
    val refiner by lazy { Refiner(this, store, settingsStore, ontologyStore, inspector) }

    override fun onCreate() {
        super.onCreate()
        var previous = store.state.value
        MainScope().launch {
            store.state.collect { library ->
                if (library !== previous) Widgets.onLibraryChanged(this@AppLibrary, previous, library)
                previous = library
            }
        }
    }
}

val Context.appLibrary: AppLibrary get() = applicationContext as AppLibrary
