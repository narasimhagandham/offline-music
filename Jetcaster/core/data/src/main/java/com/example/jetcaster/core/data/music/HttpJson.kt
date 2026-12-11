/*
 * Copyright 2024 The Android Open Source Project
 *
 * Licensed under the Apache License, Version 2.0 (the "License");
 * you may not use this file except in compliance with the License.
 * You may obtain a copy of the License at
 *
 *     https://www.apache.org/licenses/LICENSE-2.0
 *
 * Unless required by applicable law or agreed to in writing, software
 * distributed under the License is distributed on an "AS IS" BASIS,
 * WITHOUT WARRANTIES OR CONDITIONS OF ANY KIND, either express or implied.
 * See the License for the specific language governing permissions and
 * limitations under the License.
 */

package com.example.jetcaster.core.data.music

import com.example.jetcaster.core.data.network.await
import java.io.IOException
import okhttp3.HttpUrl.Companion.toHttpUrl
import okhttp3.OkHttpClient
import okhttp3.Request
import org.json.JSONObject

internal suspend fun OkHttpClient.getJson(baseUrl: String, params: Map<String, String>): JSONObject {
    val url = baseUrl.toHttpUrl().newBuilder().apply {
        params.forEach { (k, v) -> addQueryParameter(k, v) }
    }.build()
    newCall(Request.Builder().url(url).build()).await().use { response ->
        if (!response.isSuccessful) throw IOException("HTTP ${response.code} for ${url.host}")
        return JSONObject(response.body.string())
    }
}
