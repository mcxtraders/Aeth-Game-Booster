package com.aeth.gamebooster.core.persistence

sealed class SnapshotPersistenceException(
    message: String,
    cause: Throwable? = null,
) : Exception(message, cause) {
    class CorruptedStorage(cause: Throwable) :
        SnapshotPersistenceException("Persisted snapshot storage is corrupted.", cause)

    class IoFailure(cause: java.io.IOException) :
        SnapshotPersistenceException("Snapshot persistence I/O failed.", cause)

    class UnsupportedSchema(cause: Throwable) :
        SnapshotPersistenceException("Snapshot schema version is not supported.", cause)

    class InvalidData(cause: Throwable) :
        SnapshotPersistenceException("Persisted snapshot data is invalid.", cause)

    data object ActiveSnapshotExists :
        SnapshotPersistenceException("A different dirty snapshot is already active.")

    data object StaleSessionOrGeneration :
        SnapshotPersistenceException("Snapshot mutation rejected for stale session or generation.")

    data object IncompleteRestore :
        SnapshotPersistenceException("Snapshot cannot be completed while entries remain unresolved.")
}
