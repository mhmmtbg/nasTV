package com.mhmmtbg.nastv.net

import kotlinx.serialization.json.Json
import kotlinx.serialization.json.JsonArray
import kotlinx.serialization.json.JsonElement
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.JsonPrimitive
import kotlinx.serialization.json.booleanOrNull
import kotlinx.serialization.json.doubleOrNull
import kotlinx.serialization.json.intOrNull
import kotlinx.serialization.json.jsonObject

val LenientJson = Json {
    ignoreUnknownKeys = true
    isLenient = true
    encodeDefaults = true
}

fun parseObject(text: String): JsonObject = LenientJson.parseToJsonElement(text).jsonObject

private fun JsonObject.prim(k: String): JsonPrimitive? = this[k] as? JsonPrimitive

fun JsonObject.s(k: String): String? =
    prim(k)?.takeIf { it.isString }?.content?.takeIf { it.isNotBlank() }

fun JsonObject.i(k: String): Int? = prim(k)?.intOrNull
fun JsonObject.d(k: String): Double? = prim(k)?.doubleOrNull
fun JsonObject.b(k: String): Boolean? = prim(k)?.booleanOrNull
fun JsonObject.arr(k: String): JsonArray? = this[k] as? JsonArray
fun JsonObject.obj(k: String): JsonObject? = this[k] as? JsonObject
fun JsonArray.objects(): List<JsonObject> = mapNotNull { it as? JsonObject }
fun JsonElement?.asObj(): JsonObject? = this as? JsonObject
