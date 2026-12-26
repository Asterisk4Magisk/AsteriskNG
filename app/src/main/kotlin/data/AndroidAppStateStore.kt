// Copyright 2026, AsteriskNG contributors
// SPDX-License-Identifier: GPL-3.0

package data

import android.content.Context
import androidx.room.Room
import androidx.room.RoomDatabase
import features.resources.runtime.synchronizeResourceAssets
import app.AppState
import app.withCompatibleProxyAppListMode
import features.logs.AndroidAppLogger
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.async
import kotlinx.coroutines.flow.MutableSharedFlow
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.runBlocking
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock
import java.util.concurrent.atomic.AtomicBoolean
import java.util.concurrent.atomic.AtomicLong

class AndroidAppStateStore private constructor(
    context: Context,
) {
    private val appContext = context.applicationContext
    private val dao by lazy { buildDatabase().appStateDao() }
    private val settingsPreferences = AppSettingsPreferences(appContext)
    private val scope = CoroutineScope(SupervisorJob() + Dispatchers.IO)
    private val updateLock = Any()
    private val saveMutex = Mutex()
    private val saveRevision = AtomicLong(0)
    private val hasPersistedState = AtomicBoolean(false)
    internal val loadFailed: Boolean
    internal val saveFailures = MutableSharedFlow<Unit>(extraBufferCapacity = 1)
    private val mutableState: MutableStateFlow<AppState>
    private val persistenceTracker: AppStatePersistenceTracker

    init {
        val loadedState = runCatching { loadInitialState() }.onFailure {
            AndroidAppLogger.error(LogTag, "Failed to read app state; writes blocked", it)
        }.getOrNull()
        loadFailed = loadedState == null
        mutableState = MutableStateFlow(loadedState?.state ?: AppState())
        persistenceTracker = AppStatePersistenceTracker(mutableState.value)
        if (loadedState != null) {
            hasPersistedState.set(loadedState.loadedFromDatabase)
            update { appContext.synchronizeResourceAssets(it) }
        }
    }

    val state: StateFlow<AppState> = mutableState.asStateFlow()

    fun update(transform: (AppState) -> AppState) {
        if (loadFailed) return
        val pendingSave = synchronized(updateLock) {
            val previousState = mutableState.value
            val nextState = transform(previousState).withCompatibleProxyAppListMode()
            if (nextState == previousState) {
                null
            } else {
                mutableState.value = nextState
                PendingStateSave(
                    nextState = nextState,
                    revision = saveRevision.incrementAndGet(),
                )
            }
        } ?: return

        persist(pendingSave.nextState, pendingSave.revision)
    }

    private fun loadInitialState(): LoadedAppState {
        return runBlocking(Dispatchers.IO) {
            val persistedState = dao.loadState()
            val settingsState = settingsPreferences.load()
            if (persistedState.hasRoomContent()) {
                LoadedAppState(
                    state = persistedState.toAppState(settingsState),
                    loadedFromDatabase = true,
                )
            } else {
                LoadedAppState(
                    state = settingsState,
                    loadedFromDatabase = false,
                )
            }
        }
    }

    private fun persist(nextState: AppState, revision: Long) = scope.async {
        saveMutex.withLock {
            if (revision != saveRevision.get()) {
                return@withLock
            }
            val plan = persistenceTracker.plan(
                nextState = nextState,
                hasPersistedRoomState = hasPersistedState.get(),
            )
            runCatching {
                settingsPreferences.save(plan.nextState)
                dao.saveState(
                    previousState = plan.previousState,
                    nextState = plan.nextState,
                    replaceAll = plan.replaceAll,
                )
                hasPersistedState.set(true)
                persistenceTracker.markPersisted(plan.nextState)
            }.onFailure { error ->
                AndroidAppLogger.error(LogTag, "Failed to persist app state", error)
                saveFailures.tryEmit(Unit)
                throw error
            }
        }
    }

    internal suspend fun awaitPersistence() {
        check(!loadFailed) { "Application state unavailable" }
        while (true) {
            val snapshot = synchronized(updateLock) {
                PendingStateSave(state.value, saveRevision.get())
            }
            persist(snapshot.nextState, snapshot.revision).await()
            if (snapshot.revision == saveRevision.get()) return
        }
    }

    private fun buildDatabase(): AsteriskAppDatabase {
        return Room.databaseBuilder(
            appContext,
            AsteriskAppDatabase::class.java,
            AsteriskDatabaseName,
        )
            // Keep committed state in the main DB file for file-based backup tools.
            .setJournalMode(RoomDatabase.JournalMode.TRUNCATE)
            .addMigrations(Migration1To2, Migration2To3, Migration3To4)
            .build()
    }

    companion object {
        private const val LogTag = "AndroidAppStateStore"

        @Volatile
        private var instance: AndroidAppStateStore? = null

        fun get(context: Context): AndroidAppStateStore {
            return instance ?: synchronized(this) {
                instance ?: AndroidAppStateStore(context).also { store ->
                    instance = store
                }
            }
        }
    }
}

private data class PendingStateSave(
    val nextState: AppState,
    val revision: Long,
)

private data class LoadedAppState(
    val state: AppState,
    val loadedFromDatabase: Boolean,
)
