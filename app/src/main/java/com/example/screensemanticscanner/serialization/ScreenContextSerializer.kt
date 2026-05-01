package com.example.screensemanticscanner.serialization

import com.example.screensemanticscanner.model.CleanScreenContext
import kotlinx.serialization.ExperimentalSerializationApi
import kotlinx.serialization.encodeToString
import kotlinx.serialization.json.Json

class ScreenContextSerializer {
    @OptIn(ExperimentalSerializationApi::class)
    private val json = Json {
        prettyPrint = true
        explicitNulls = true
        encodeDefaults = true
    }

    fun toJson(context: CleanScreenContext): String = json.encodeToString(context)
}
