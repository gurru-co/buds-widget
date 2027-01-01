package com.budswidget

import java.util.UUID

/**
 * Protocolo RFCOMM propio de Samsung para los Galaxy Buds3 Pro.
 * Basado en el trabajo de ingeniería inversa de Galaxy Buds Client (GPL-3.0).
 *
 * Paquete: SOM(FD) | tamaño (2 bytes, little endian, 10 bits) | id | payload | CRC16 (2 bytes, little endian) | EOM(DD)
 * El tamaño cuenta id + payload + CRC. El CRC es CRC16-CCITT (XMODEM) sobre id + payload.
 */
object Protocol {
    val SPP_UUID: UUID = UUID.fromString("2e73a4ad-332d-41fc-90e2-16bef06523f2")

    const val SOM = 0xFD
    const val EOM = 0xDD

    const val ID_STATUS = 96
    const val ID_EXT_STATUS = 97
    const val ID_NC_UPDATE = 119
    const val ID_NC = 120
    const val ID_MANAGER_INFO = 136
    const val ID_ACK = 66

    const val MODE_OFF = 0
    const val MODE_ANC = 1
    const val MODE_AMBIENT = 2
    const val MODE_ADAPTIVE = 3

    fun crc16(data: ByteArray): Int {
        var crc = 0
        for (b in data) {
            crc = crc xor ((b.toInt() and 0xFF) shl 8)
            for (i in 0 until 8) {
                crc = if ((crc and 0x8000) != 0) (crc shl 1) xor 0x1021 else crc shl 1
                crc = crc and 0xFFFF
            }
        }
        return crc
    }

    fun encode(id: Int, payload: ByteArray): ByteArray {
        val size = 1 + payload.size + 2
        val body = ByteArray(1 + payload.size)
        body[0] = id.toByte()
        System.arraycopy(payload, 0, body, 1, payload.size)
        val crc = crc16(body)

        val out = ByteArray(1 + 2 + body.size + 2 + 1)
        var i = 0
        out[i++] = SOM.toByte()
        out[i++] = (size and 0xFF).toByte()
        out[i++] = ((size shr 8) and 0x03).toByte()
        System.arraycopy(body, 0, out, i, body.size)
        i += body.size
        out[i++] = (crc and 0xFF).toByte()
        out[i++] = ((crc shr 8) and 0xFF).toByte()
        out[i] = EOM.toByte()
        return out
    }

    class Msg(val id: Int, val payload: ByteArray)

    /** Reensambla paquetes a partir del flujo de bytes del socket. */
    class Parser {
        private var buf = ByteArray(0)

        fun feed(data: ByteArray, len: Int): List<Msg> {
            buf = buf + data.copyOf(len)
            val out = ArrayList<Msg>()
            while (true) {
                var start = -1
                for (i in buf.indices) {
                    if ((buf[i].toInt() and 0xFF) == SOM) {
                        start = i
                        break
                    }
                }
                if (start < 0) {
                    buf = ByteArray(0)
                    break
                }
                if (start > 0) buf = buf.copyOfRange(start, buf.size)
                if (buf.size < 4) break

                val size = (buf[1].toInt() and 0xFF) or ((buf[2].toInt() and 0x03) shl 8)
                if (size < 3) {
                    buf = buf.copyOfRange(1, buf.size)
                    continue
                }
                val total = 1 + 2 + size + 1
                if (buf.size < total) break

                if ((buf[total - 1].toInt() and 0xFF) != EOM) {
                    buf = buf.copyOfRange(1, buf.size)
                    continue
                }
                val body = buf.copyOfRange(3, 3 + size - 2)
                val crcRx = (buf[3 + size - 2].toInt() and 0xFF) or
                    ((buf[3 + size - 1].toInt() and 0xFF) shl 8)
                if (crc16(body) != crcRx) {
                    buf = buf.copyOfRange(1, buf.size)
                    continue
                }
                out.add(Msg(body[0].toInt() and 0xFF, body.copyOfRange(1, body.size)))
                buf = buf.copyOfRange(total, buf.size)
            }
            return out
        }
    }
}
