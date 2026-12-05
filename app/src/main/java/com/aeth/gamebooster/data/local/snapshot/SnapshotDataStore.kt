package com.aeth.gamebooster.data.local.snapshot

import androidx.datastore.core.DataStore
import androidx.datastore.core.DataStoreFactory
import com.aeth.gamebooster.data.local.snapshot.proto.SnapshotProtos.SnapshotProto
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Job
import kotlinx.coroutines.cancelAndJoin
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock
import kotlinx.coroutines.withContext
import kotlinx.coroutines.NonCancellable
import java.io.File
import java.util.concurrent.ConcurrentHashMap

/**
 * Owns one Proto DataStore instance for a normalized file path.
 *
 * The supplied scope is owned by this instance and is cancelled on close. A new instance for
 * the same path may only be created after close() has joined the old scope.
 */
class SnapshotDataStore private constructor(
    private val normalizedPath: String,
    private val scope: CoroutineScope,
    val data: DataStore<SnapshotProto>,
) {
    private var closed = false

    suspend fun close() = withContext(NonCancellable) {
        registryMutex.withLock {
            if (closed) return@withLock
            closed = true
            val job = scope.coroutineContext[Job]
            job?.cancelAndJoin()
            activePaths.remove(normalizedPath, this@SnapshotDataStore)
        }
    }

    companion object {
        private val registryMutex = Mutex()
        private val activePaths = ConcurrentHashMap<String, SnapshotDataStore>()

        suspend fun create(
            produceFile: () -> File,
            scope: CoroutineScope,
        ): SnapshotDataStore = registryMutex.withLock {
            val file = produceFile().canonicalFile
            val path = file.path
            val job = scope.coroutineContext[Job]
            check(job != null) {
                "SnapshotDataStore requires a CoroutineScope with a Job."
            }
            check(!activePaths.containsKey(path)) {
                "A SnapshotDataStore is already active for $path."
            }

            val store = DataStoreFactory.create(
                serializer = SnapshotSerializer,
                corruptionHandler = null,
                scope = scope,
                produceFile = { file },
            )
            SnapshotDataStore(path, scope, store).also { instance ->
                activePaths[path] = instance
                // Also release the guard when an owner cancels its scope without calling close().
                job.invokeOnCompletion { activePaths.remove(path, instance) }
            }
        }
    }
}
