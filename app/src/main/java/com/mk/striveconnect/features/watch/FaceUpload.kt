package com.mk.striveconnect.features.watch

import com.mk.striveconnect.features.sync.MoyoungFrames
import java.nio.ByteBuffer

/**
 * EXPERIMENTAL custom watch-face upload for MoYoung-V2 watches.
 * Sequence copied from the open-source DaFup tool (GPL-3.0, github.com/VicGuy/DaFup, "alpha stage"):
 *   1. FEE2  <- FE EA 20 09 74 <size, 4 bytes big-endian>      (start transfer)
 *   2. FEE6  <- file bytes in chunks, short pause between chunks (data)
 *   3. FEE2  <- FE EA 20 09 74 00 00 00 00                      (finish)
 *   4. FEE2  <- FE EA 20 0A B4 11 30 04 00 00                   (copied verbatim from DaFup, meaning undocumented)
 *   5. FEE2  <- FE EA 20 06 19 06                               (select face slot 6 = custom slot in DaFup)
 * No checksum is documented. The file must be a MoYoung-V2 face made for THIS watch's screen size; the app cannot check that.
 */
object FaceUpload {
    const val CMD_TRANSFER = 0x74
    const val CMD_APPLY = 0xB4
    const val SLOT = 6
    const val MIN_SIZE = 1024
    const val MAX_SIZE = 3_000_000
    const val MIN_BATTERY = 40

    fun start(size: Int): ByteArray = MoyoungFrames.frame(CMD_TRANSFER, ByteBuffer.allocate(4).putInt(size).array())
    fun finish(): ByteArray = MoyoungFrames.frame(CMD_TRANSFER, ByteArray(4))
    val APPLY: ByteArray = MoyoungFrames.frame(CMD_APPLY, byteArrayOf(0x11, 0x30, 0x04, 0x00, 0x00))

    /** Frames that only the guarded upload routine may send. */
    fun isUploadFrame(f: ByteArray): Boolean {
        if (f.contentEquals(APPLY) || f.contentEquals(finish())) return true
        return f.size == 9 && f[0] == 0xFE.toByte() && f[1] == 0xEA.toByte() && f[2].toInt() == 0x20 &&
            f[3].toInt() == 9 && (f[4].toInt() and 0xFF) == CMD_TRANSFER
    }
}
