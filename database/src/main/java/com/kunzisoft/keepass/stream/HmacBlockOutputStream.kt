/*
 * Copyright 2019 Jeremy Jamet / Kunzisoft.
 *
 * This file is part of KeePassDX.
 *
 *  KeePassDX is free software: you can redistribute it and/or modify
 *  it under the terms of the GNU General Public License as published by
 *  the Free Software Foundation, either version 3 of the License, or
 *  (at your option) any later version.
 *
 *  KeePassDX is distributed in the hope that it will be useful,
 *  but WITHOUT ANY WARRANTY; without even the implied warranty of
 *  MERCHANTABILITY or FITNESS FOR A PARTICULAR PURPOSE.  See the
 *  GNU General Public License for more details.
 *
 *  You should have received a copy of the GNU General Public License
 *  along with KeePassDX.  If not, see <http://www.gnu.org/licenses/>.
 *
 */
package com.kunzisoft.keepass.stream

import com.kunzisoft.encrypt.HashManager
import com.kunzisoft.keepass.utils.uIntTo4Bytes
import com.kunzisoft.keepass.utils.uLongTo8Bytes
import java.io.IOException
import java.io.OutputStream
import javax.crypto.Mac

/**
 * KDBX4 HMAC block stream.
 *
 * The incoming data is already encrypted by an outer cipher stream. This stream only
 * splits the ciphertext into blocks, authenticates each block and writes:
 *
 * [32-byte HMAC][4-byte ciphertext size][ciphertext]
 *
 * A final zero-length block terminates the stream. This matches KeePass/KeePassXC,
 * where the cipher stream is continuous across all blocks.
 */
class HmacBlockOutputStream(
    private val baseStream: OutputStream,
    private val key: ByteArray,
    private val blockSize: Int = DEFAULT_BLOCK_SIZE
) : OutputStream() {

    private val buffer = ByteArray(blockSize)
    private var bufferPos = 0
    private var blockIndex: ULong = 0u

    init {
        require(blockSize > 0) { "Block size must be positive" }
    }

    @Throws(IOException::class)
    override fun close() {
        if (bufferPos > 0) {
            writeSafeBlock()
        }
        // Always write the zero-length terminator block.
        writeSafeBlock()

        baseStream.flush()
        baseStream.close()
    }

    @Throws(IOException::class)
    override fun flush() {
        baseStream.flush()
    }

    @Throws(IOException::class)
    override fun write(outBuffer: ByteArray) {
        write(outBuffer, 0, outBuffer.size)
    }

    @Throws(IOException::class)
    override fun write(outBuffer: ByteArray, offset: Int, count: Int) {
        var currentOffset = offset
        var counter = count
        while (counter > 0) {
            if (bufferPos == buffer.size) {
                writeSafeBlock()
            }

            val copy = (buffer.size - bufferPos).coerceAtMost(counter)
            System.arraycopy(outBuffer, currentOffset, buffer, bufferPos, copy)
            currentOffset += copy
            bufferPos += copy

            counter -= copy
        }
    }

    @Throws(IOException::class)
    override fun write(oneByte: Int) {
        val single = byteArrayOf(oneByte.toByte())
        write(single, 0, 1)
    }

    @Throws(IOException::class)
    private fun writeSafeBlock() {
        val bufBlockIndex = uLongTo8Bytes(blockIndex)
        val blockSizeBuf = uIntTo4Bytes(bufferPos.toUInt())

        val blockKey = HashManager.sha512(bufBlockIndex, key)
        val hmac: Mac = HashManager.getHmacSha256(blockKey)
        hmac.update(bufBlockIndex)
        hmac.update(blockSizeBuf)

        if (bufferPos > 0) {
            hmac.update(buffer, 0, bufferPos)
        }

        val blockHmac: ByteArray = hmac.doFinal()
        baseStream.write(blockHmac)
        baseStream.write(blockSizeBuf)

        if (bufferPos > 0) {
            baseStream.write(buffer, 0, bufferPos)
        }

        blockIndex++
        bufferPos = 0
    }

    companion object {
        const val DEFAULT_BLOCK_SIZE: Int = 1024 * 1024
    }
}
