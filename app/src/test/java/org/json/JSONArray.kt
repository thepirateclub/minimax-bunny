package org.json

class JSONArray internal constructor(private val values: MutableList<Any?>) {
    constructor() : this(mutableListOf())

    fun length(): Int = values.size

    fun optJSONObject(index: Int): JSONObject? = values.getOrNull(index) as? JSONObject

    internal fun values(): List<Any?> = values

    override fun toString(): String = JsonCodec.encode(this)
}
