package ru.bgo.decktracker.data

import java.nio.ByteBuffer
import java.nio.ByteOrder
import java.util.Base64
import java.util.zip.CRC32

// BHD1 | герой | ID_HIGH | число карт | (карта | ID_HIGH | копии)* | CRC32
object DeckCode {
    private const val ID_HIGH = 0x08005000

    /** Принимает код или весь текст экспорта из игры. Возвращает героя и карты, null при ошибке. */
    fun decode(raw: String): Pair<String, Map<String, Int>>? = runCatching {
        val code = Regex("QkhE[A-Za-z0-9+/]+={0,2}").find(raw)!!.value
        val bytes = Base64.getDecoder().decode(code)
        val buffer = ByteBuffer.wrap(bytes).order(ByteOrder.LITTLE_ENDIAN)
        val crc = CRC32().apply { update(bytes, 0, bytes.size - 4) }
        require(buffer.getInt(bytes.size - 4) == crc.value.toInt())
        buffer.position(4)
        fun read(): Pair<String, Int> {
            val id = "%08X".format(buffer.getInt())
            require(buffer.getInt() == ID_HIGH)
            return id to (buffer.get().toInt() and 0xFF)
        }
        val (hero, size) = read()
        hero to List(size) { read() }.toMap()
    }.getOrNull()

    fun encode(heroId: String, cards: Map<String, Int>): String {
        val buffer = ByteBuffer.allocate(13 + cards.size * 9 + 4).order(ByteOrder.LITTLE_ENDIAN)
        fun put(id: String, number: Int) {
            buffer.putInt(id.toLong(16).toInt()).putInt(ID_HIGH).put(number.toByte())
        }
        buffer.put("BHD1".toByteArray(Charsets.US_ASCII))
        put(heroId, cards.size)
        cards.toSortedMap().forEach { (id, count) -> put(id, count) }
        val crc = CRC32().apply { update(buffer.array(), 0, buffer.position()) }
        buffer.putInt(crc.value.toInt())
        return Base64.getEncoder().encodeToString(buffer.array())
    }
}
