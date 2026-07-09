package com.example.funkerzzzgarbagroup.data.entity

import kotlinx.serialization.KSerializer
import kotlinx.serialization.descriptors.PrimitiveKind
import kotlinx.serialization.descriptors.PrimitiveSerialDescriptor
import kotlinx.serialization.descriptors.SerialDescriptor
import kotlinx.serialization.encoding.Decoder
import kotlinx.serialization.encoding.Encoder
import kotlinx.serialization.json.JsonDecoder
import kotlinx.serialization.json.JsonPrimitive
import kotlinx.serialization.json.longOrNull
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale
import java.util.TimeZone

object TimestampSerializer : KSerializer<Long> {
    private val isoFormat: SimpleDateFormat
        get() = SimpleDateFormat("yyyy-MM-dd'T'HH:mm:ss.SSSXXX", Locale.US).apply {
            timeZone = TimeZone.getTimeZone("UTC")
        }

    override val descriptor: SerialDescriptor = PrimitiveSerialDescriptor("TimestampSerializer", PrimitiveKind.STRING)

    override fun serialize(encoder: Encoder, value: Long) {
        val formatted = isoFormat.format(Date(value))
        encoder.encodeString(formatted)
    }

    override fun deserialize(decoder: Decoder): Long {
        val jsonDecoder = decoder as? JsonDecoder
        if (jsonDecoder != null) {
            val element = jsonDecoder.decodeJsonElement()
            if (element is JsonPrimitive) {
                if (element.isString) {
                    return parseIsoString(element.content)
                } else {
                    return element.longOrNull ?: System.currentTimeMillis()
                }
            }
        }
        val str = decoder.decodeString()
        return parseIsoString(str)
    }

    private fun parseIsoString(str: String): Long {
        return try {
            isoFormat.parse(str)?.time ?: System.currentTimeMillis()
        } catch (e: Exception) {
            try {
                // Fallback for formats without fractional seconds
                SimpleDateFormat("yyyy-MM-dd'T'HH:mm:ss", Locale.US).apply {
                    timeZone = TimeZone.getTimeZone("UTC")
                }.parse(str)?.time ?: System.currentTimeMillis()
            } catch (e2: Exception) {
                // Fallback if string contains a plain timestamp number
                str.toLongOrNull() ?: System.currentTimeMillis()
            }
        }
    }
}
