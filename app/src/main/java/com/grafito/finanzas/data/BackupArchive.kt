package com.grafito.finanzas.data

import java.io.*
import java.util.zip.GZIPInputStream
import java.util.zip.GZIPOutputStream

/** Payload inside the authenticated envelope. Never inflate unauthenticated input. */
internal object BackupArchive {
    private const val VERSION = 2
    private const val MAX_METADATA = 16 * 1024 * 1024
    private const val MAX_ROWS = 100_000
    private const val BLOCK = 500

    private class LimitedBuffer : ByteArrayOutputStream() {
        override fun write(b: ByteArray, off: Int, len: Int) {
            require(len <= BackupCipher.MAX_PAYLOAD - count) { "La copia comprimida supera 32 MiB." }
            super.write(b, off, len)
        }

        override fun write(b: Int) {
            require(count < BackupCipher.MAX_PAYLOAD)
            super.write(b)
        }

        fun clear() = buf.fill(0)
    }

    fun pack(snapshot: BackupSnapshot): ByteArray {
        snapshot.validate()
        val buffer = LimitedBuffer()
        try {
            DataOutputStream(BufferedOutputStream(GZIPOutputStream(buffer, 32768))).use { out ->
                out.writeInt(VERSION)
                val metadata = snapshot.copy(transactions = emptyList()).encode()
                try {
                    require(metadata.size <= MAX_METADATA)
                    out.writeInt(metadata.size)
                    out.write(metadata)
                } finally { metadata.fill(0) }
                out.writeInt(snapshot.transactions.size)
                snapshot.transactions.asSequence().chunked(BLOCK).forEach { rows ->
                    rows.forEach { entry ->
                        out.writeLong(entry.id)
                        out.writeUTF(entry.type)
                        out.writeLong(entry.amountCents)
                        out.writeLong(entry.accountId)
                        out.writeLong(entry.toAccountId ?: 0)
                        out.writeLong(entry.categoryId ?: 0)
                        out.writeUTF(entry.note)
                        out.writeLong(entry.occurredAt)
                        out.writeUTF(entry.receiptFingerprint.orEmpty())
                        out.writeUTF(entry.bcpOperationFingerprint.orEmpty())
                        out.writeUTF(entry.recipientKey.orEmpty())
                    }
                }
            }
            return buffer.toByteArray()
        } finally { buffer.clear() }
    }

    fun unpack(payload: ByteArray): BackupSnapshot {
        require(payload.size in 1..BackupCipher.MAX_PAYLOAD)
        if (payload.first() != 0x1f.toByte()) return BackupSnapshot.decode(payload)
        return DataInputStream(BufferedInputStream(GZIPInputStream(payload.inputStream(), 32768))).use { input ->
            require(input.readInt() == VERSION)
            val length = input.readInt()
            require(length in 1..MAX_METADATA)
            val bytes = ByteArray(length)
            val metadata = try {
                input.readFully(bytes)
                BackupSnapshot.decode(bytes)
            } finally { bytes.fill(0) }
            require(metadata.transactions.isEmpty())
            val count = input.readInt()
            require(count in 0..MAX_ROWS)
            val rows = ArrayList<TransactionEntity>(count)
            repeat(count) {
                rows.add(TransactionEntity(
                    input.readLong(), input.text(8), input.readLong(), input.readLong(),
                    input.readLong().takeUnless { it == 0L }, input.readLong().takeUnless { it == 0L },
                    input.text(160), input.readLong(), input.text(64).ifEmpty { null },
                    input.text(64).ifEmpty { null }, input.text(64).ifEmpty { null }
                ))
            }
            require(input.read() == -1)
            metadata.copy(transactions = rows).also { it.validate() }
        }
    }

    // Check the modified UTF-8 byte count before allocating a string.
    private fun DataInputStream.text(max: Int): String {
        mark(2)
        require(readUnsignedShort() <= max * 3)
        reset()
        return readUTF().also { require(it.length <= max) }
    }
}
