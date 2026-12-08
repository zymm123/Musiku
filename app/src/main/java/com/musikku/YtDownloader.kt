package com.musikku

import okhttp3.OkHttpClient
import okhttp3.Request
import okhttp3.RequestBody
import org.schabi.newpipe.extractor.downloader.Downloader
import org.schabi.newpipe.extractor.downloader.Request as NpRequest
import org.schabi.newpipe.extractor.downloader.Response

class YtDownloader : Downloader() {
    private val client = OkHttpClient()

    override fun execute(request: NpRequest): Response {
        val body = request.dataToSend()?.let { RequestBody.create(null, it) }
        val builder = Request.Builder()
            .url(request.url())
            .method(request.httpMethod(), body)
            .header(
                "User-Agent",
                "Mozilla/5.0 (Windows NT 10.0; Win64; x64; rv:128.0) Gecko/20100101 Firefox/128.0"
            )
        request.headers().forEach { (k, v) ->
            builder.removeHeader(k)
            v.forEach { builder.addHeader(k, it) }
        }
        client.newCall(builder.build()).execute().use { r ->
            return Response(
                r.code,
                r.message,
                r.headers.toMultimap(),
                r.body?.string(),
                r.request.url.toString()
            )
        }
    }
}
