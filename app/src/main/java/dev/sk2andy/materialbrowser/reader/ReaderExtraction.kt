package dev.sk2andy.materialbrowser.reader

import android.content.Context
import org.json.JSONArray
import org.json.JSONObject

object ReaderExtractionScript {
    fun javascript(context: Context): String {
        fun asset(name: String) = context.assets.open("candy_privacy/$name")
            .bufferedReader(Charsets.UTF_8).use { it.readText() }
        return buildString {
            appendLine("(() => {")
            appendLine("const module = { exports: {} }, exports = module.exports;")
            appendLine(asset("defuddle.js"))
            appendLine("const Defuddle = module.exports;")
            appendLine("return JSON.stringify(${asset("reader_extraction.js")});")
            appendLine("})()")
        }
    }
}

object ReaderExtractionParser {
    fun parse(webViewResult: String?): ReaderExtractionResult {
        val jsonText = decodeJavascriptString(webViewResult)
            ?: return ReaderExtractionResult.Failure(ReaderExtractionFailure.InvalidResponse)
        return parseJson(jsonText)
    }

    internal fun parseJson(jsonText: String?): ReaderExtractionResult {
        val boundedJson = jsonText
            ?.takeIf { value -> value.length <= MAX_JSON_CHARS }
            ?: return ReaderExtractionResult.Failure(ReaderExtractionFailure.InvalidResponse)
        return runCatching {
            val root = JSONObject(boundedJson)
            if (root.has("error")) {
                return@runCatching ReaderExtractionResult.Failure(
                    ReaderExtractionFailure.EmptyArticle,
                )
            }
            val rawBlocks = root.optJSONArray("blocks") ?: JSONArray()
            val blocks = buildList {
                for (index in 0 until minOf(rawBlocks.length(), ReaderExtractionContract.MAX_BLOCKS)) {
                    val block = rawBlocks.optJSONObject(index) ?: continue
                    val rawLinks = block.optJSONArray("links") ?: JSONArray()
                    val links = buildList {
                        for (linkIndex in 0 until minOf(rawLinks.length(), 40)) {
                            val link = rawLinks.optJSONObject(linkIndex) ?: continue
                            add(
                                ReaderExtractionLink(
                                    label = link.optionalString("label"),
                                    url = link.optionalString("url"),
                                ),
                            )
                        }
                    }
                    add(
                        ReaderExtractionBlock(
                            kind = block.optionalString("kind"),
                            text = block.optionalString("text"),
                            level = block.optInt("level", 0),
                            links = links,
                        ),
                    )
                }
            }
            ReaderExtractionContract.sanitize(
                ReaderExtractionPayload(
                    title = root.optionalString("title"),
                    sourceUrl = root.optionalString("sourceUrl"),
                    siteName = root.optionalString("siteName"),
                    blocks = blocks,
                ),
            )
        }.getOrElse {
            ReaderExtractionResult.Failure(ReaderExtractionFailure.InvalidResponse)
        }
    }

    private fun decodeJavascriptString(result: String?): String? {
        val value = result?.takeIf { it != "null" && it.length <= MAX_JSON_CHARS } ?: return null
        return runCatching { JSONArray("[$value]").getString(0) }.getOrNull()
    }

    private fun JSONObject.optionalString(key: String): String? =
        if (has(key) && !isNull(key)) optString(key) else null

    private const val MAX_JSON_CHARS = 2_000_000
}
