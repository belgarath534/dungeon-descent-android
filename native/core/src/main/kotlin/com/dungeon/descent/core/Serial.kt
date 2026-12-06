package com.dungeon.descent.core

import kotlinx.serialization.KSerializer
import kotlinx.serialization.builtins.ListSerializer
import kotlinx.serialization.builtins.serializer
import kotlinx.serialization.descriptors.SerialDescriptor
import kotlinx.serialization.encoding.Decoder
import kotlinx.serialization.encoding.Encoder
import kotlinx.serialization.json.Json
import kotlinx.serialization.json.JsonDecoder
import kotlinx.serialization.json.JsonElement
import kotlinx.serialization.json.JsonEncoder

/** Saves use the iPhone's JSON shapes, so a save can move between them. */
val GameJson = Json {
    ignoreUnknownKeys = true
    isLenient = true
    explicitNulls = false
    encodeDefaults = true
    coerceInputValues = true
    allowSpecialFloatingPointValues = true
}

/** Swift writes ClosedRange<Int> as [lower, upper]. */
object IntRangeSerializer : KSerializer<IntRange> {
    private val list = ListSerializer(Int.serializer())
    override val descriptor: SerialDescriptor = SerialDescriptor("IntRange", list.descriptor)
    override fun serialize(encoder: Encoder, value: IntRange) = list.serialize(encoder, listOf(value.first, value.last))
    override fun deserialize(decoder: Decoder): IntRange {
        val l = list.deserialize(decoder)
        val lo = l.firstOrNull() ?: 0
        return lo..maxOf(lo, l.lastOrNull() ?: lo)
    }
}

/** Items keep unknown web fields, so they go through Item.toJson / fromJson. */
object ItemSerializer : KSerializer<Item> {
    override val descriptor: SerialDescriptor = SerialDescriptor("Item", JsonElement.serializer().descriptor)
    override fun serialize(encoder: Encoder, value: Item) = (encoder as JsonEncoder).encodeJsonElement(value.toJson())
    override fun deserialize(decoder: Decoder): Item = Item.fromJson((decoder as JsonDecoder).decodeJsonElement())
}
