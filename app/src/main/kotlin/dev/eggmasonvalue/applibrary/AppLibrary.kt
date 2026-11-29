package dev.eggmasonvalue.applibrary

import android.app.Application
import android.content.Context
import dev.eggmasonvalue.applibrary.library.LibraryStore
import dev.eggmasonvalue.applibrary.library.Sorter
import dev.eggmasonvalue.applibrary.widget.Widgets
import kotlinx.coroutines.MainScope
import kotlinx.coroutines.launch

/** Process-wide state: the persisted library and the model runs that change it. */
class AppLibrary : Application() {
    val store by lazy { LibraryStore(this) }
    val sorter by lazy { Sorter(this, store) }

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
