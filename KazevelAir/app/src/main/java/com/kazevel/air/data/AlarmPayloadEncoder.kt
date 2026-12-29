package com.gresoft.remote.data

/**
 * Codificador de las tramas BLE advertising usadas por Car-Alarm (com.zdun.appcontrol).
 * Replica exactamente BLEUtil.getRfPayload() del APK original:
 * - Dirección de comando:  c0 c1 c2 c3 c4  (payload = [5 bytes auth][cmd])
 * - Dirección de reset:    c3 c2 c0 c4 c1  (payload = [5 bytes auth][0x00])
 */
object AlarmPayloadEncoder {
    val COMMAND_ADDRESS = intArrayOf(0xc0, 0xc1, 0xc2, 0xc3, 0xc4)
    val RESET_ADDRESS = intArrayOf(0xc3, 0xc2, 0xc0, 0xc4, 0xc1)

    fun encode(authCodeHex: String, command: Int, address: IntArray = COMMAND_ADDRESS): ByteArray {
        require(authCodeHex.matches(Regex("[0-9a-fA-F]{10}"))) { "Código hexadecimal inválido" }
        require(command in 0..255) { "Comando fuera de rango (0..255)" }
        require(address.size == 5) { "La dirección debe tener 5 bytes" }

        val payload = IntArray(6) { i ->
            if (i == 5) command else authCodeHex.substring(i * 2, i * 2 + 2).toInt(16)
        }
        val bytes = IntArray(16)
        bytes[0] = 0x71
        bytes[1] = 0x0f
        bytes[2] = 0x55
        for (i in address.indices) bytes[3 + i] = address[4 - i]
        for (i in payload.indices) bytes[8 + i] = payload[i]
        for (i in 0 until 8) bytes[i] = reverseBits(bytes[i], 8)

        var crc = 0xffff
        fun crcByte(value: Int) {
            crc = crc xor (value shl 8)
            repeat(8) {
                crc = ((crc shl 1) xor if ((crc and 0x8000) != 0) 0x1021 else 0) and 0xffff
            }
        }
        for (i in address.indices.reversed()) crcByte(address[i])
        for (value in payload) crcByte(reverseBits(value, 8))
        val finalCrc = 0xffff xor reverseBits(crc, 16)
        bytes[14] = finalCrc and 255
        bytes[15] = finalCrc ushr 8

        whiten(bytes, 3, 13, 63)
        val outer = IntArray(31)
        bytes.copyInto(outer, destinationOffset = 15)
        whiten(outer, 0, outer.size, 37)
        outer.copyInto(bytes, startIndex = 15)
        return ByteArray(16) { bytes[it].toByte() }
    }

    /** Trama de liberación/reset que BleHelper.stopSend() envía por 300 ms al soltar un botón. */
    fun encodeReset(authCodeHex: String): ByteArray = encode(authCodeHex, 0x00, RESET_ADDRESS)

    private fun reverseBits(value: Int, count: Int): Int {
        var result = 0
        for (i in 0 until count) result = result or (((value ushr i) and 1) shl (count - 1 - i))
        return result
    }

    private fun whiten(bytes: IntArray, offset: Int, length: Int, seed: Int) {
        val reg = IntArray(7)
        reg[0] = 1
        for (i in 1..6) reg[i] = (seed ushr (6 - i)) and 1
        for (i in offset until offset + length) {
            var value = 0
            for (bit in 0..7) {
                val feedback = reg[3] xor reg[6]
                val output = reg[6]
                reg[3] = reg[2]
                reg[2] = reg[1]
                reg[1] = reg[0]
                reg[0] = reg[6]
                reg[6] = reg[5]
                reg[5] = reg[4]
                reg[4] = feedback
                value = value or ((((bytes[i] ushr bit) and 1) xor output) shl bit)
            }
            bytes[i] = value
        }
    }
}
