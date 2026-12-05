package com.aeth.gamebooster.data.local.snapshot

import androidx.datastore.core.CorruptionException
import androidx.datastore.core.Serializer
import com.aeth.gamebooster.data.local.snapshot.proto.SnapshotProtos.SnapshotProto
import com.google.protobuf.InvalidProtocolBufferException
import java.io.InputStream
import java.io.OutputStream

object SnapshotSerializer : Serializer<SnapshotProto> {
    override val defaultValue: SnapshotProto = SnapshotProto.getDefaultInstance()

    override suspend fun readFrom(input: InputStream): SnapshotProto =
        try {
            SnapshotProto.parseFrom(input)
        } catch (error: InvalidProtocolBufferException) {
            throw CorruptionException(
                "Cannot read SnapshotProto: corrupted binary stream.",
                error,
            )
        }

    override suspend fun writeTo(t: SnapshotProto, output: OutputStream) {
        t.writeTo(output)
    }
}
