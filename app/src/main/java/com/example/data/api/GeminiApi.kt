package com.example.data.api

import com.squareup.moshi.Moshi
import com.squareup.moshi.kotlin.reflect.KotlinJsonAdapterFactory
import okhttp3.OkHttpClient
import okhttp3.logging.HttpLoggingInterceptor
import retrofit2.Retrofit
import retrofit2.converter.moshi.MoshiConverterFactory
import retrofit2.http.Body
import retrofit2.http.POST
import retrofit2.http.Query
import java.util.concurrent.TimeUnit
import com.example.BuildConfig

// Schema-aligned requests for Gemini API
data class GeminiRequest(
    val contents: List<Content>,
    val generationConfig: GenerationConfig?,
    val systemInstruction: Content? = null
)

data class Content(
    val parts: List<Part>
)

data class Part(
    val text: String
)

data class GenerationConfig(
    val responseMimeType: String,
    val responseSchema: ResponseSchema?,
    val temperature: Float = 0.2f
)

data class ResponseSchema(
    val type: String,
    val items: SchemaItem?,
    val properties: Map<String, PropertySchema>? = null,
    val required: List<String>? = null
)

data class SchemaItem(
    val type: String,
    val properties: Map<String, PropertySchema>,
    val required: List<String>
)

data class PropertySchema(
    val type: String,
    val description: String? = null
)

// Response parsing objects
data class GeminiResponse(
    val candidates: List<Candidate>?
)

data class Candidate(
    val content: ContentResponse?
)

data class ContentResponse(
    val parts: List<PartResponse>?
)

data class PartResponse(
    val text: String?
)

// Gemini API interface
interface GeminiService {
    @POST("v1beta/models/gemini-3.5-flash:generateContent")
    suspend fun generateContent(
        @Query("key") apiKey: String,
        @Body request: GeminiRequest
    ): GeminiResponse
}

object GeminiClient {
    private val moshi = Moshi.Builder()
        .addLast(KotlinJsonAdapterFactory())
        .build()

    private val okHttpClient = OkHttpClient.Builder()
        .connectTimeout(60, TimeUnit.SECONDS)
        .readTimeout(60, TimeUnit.SECONDS)
        .writeTimeout(60, TimeUnit.SECONDS)
        .addInterceptor(HttpLoggingInterceptor().apply {
            level = HttpLoggingInterceptor.Level.BODY
        })
        .build()

    val service: GeminiService by lazy {
        Retrofit.Builder()
            .baseUrl("https://generativelanguage.googleapis.com/")
            .client(okHttpClient)
            .addConverterFactory(MoshiConverterFactory.create(moshi))
            .build()
            .create(GeminiService::class.java)
    }

    // Constructs the mandatory structured JSON schema required by Gemini
    fun getEnrichmentSchema(): ResponseSchema {
        val properties = mapOf(
            "hanzi" to PropertySchema("STRING", "The Chinese character or word to enrich"),
            "hsk_level" to PropertySchema("INTEGER", "The official HSK level (1-9) for this character/word."),
            "radical_breakdown" to PropertySchema("STRING", "e.g., 女 (Woman) + 子 (Child)"),
            "mnemonic_hint" to PropertySchema("STRING", "A clever logical memory hint."),
            "example_sentence" to PropertySchema("STRING", "Strictly follow STPVO syntax (Subject-Time-Place-Verb-Object)."),
            "example_pinyin" to PropertySchema("STRING", "Pinyin of the example sentence"),
            "example_translation" to PropertySchema("STRING", "English translation of the example sentence")
        )
        val required = listOf("hanzi", "hsk_level", "radical_breakdown", "mnemonic_hint", "example_sentence", "example_pinyin", "example_translation")

        return ResponseSchema(
            type = "ARRAY",
            items = SchemaItem(
                type = "OBJECT",
                properties = properties,
                required = required
            )
        )
    }
}
