package com.nexusstream.app.data

import okhttp3.HttpUrl
import okhttp3.Interceptor
import okhttp3.Response

/**
 * Keeps the Google session on Google's own sites. The app attaches the account's cookies to
 * requests itself, and OkHttp repeats such headers when it follows a redirect to another site, so
 * every hop is checked here right before it is sent: over HTTPS only, to YouTube or Google only,
 * and only to the site the request was made for.
 */
internal object SessionGuard : Interceptor {
    private val SITES = listOf("youtube.com", "youtube-nocookie.com", "google.com")
    private val SESSION_HEADERS = listOf("Cookie", "Authorization", "X-Goog-AuthUser")

    /** The Google site [host] belongs to ("m.youtube.com" is "youtube.com"), or null for any other host. */
    fun siteOf(host: String): String? = SITES.firstOrNull { host == it || host.endsWith(".$it") }

    /** Whether a request made for [original] may carry the session on its way to [target]. */
    fun mayCarrySession(target: HttpUrl, original: HttpUrl): Boolean {
        val site = siteOf(target.host) ?: return false
        return target.isHttps && site == siteOf(original.host)
    }

    override fun intercept(chain: Interceptor.Chain): Response {
        val request = chain.request()
        if (mayCarrySession(request.url, chain.call().request().url)) return chain.proceed(request)
        if (SESSION_HEADERS.none { request.header(it) != null }) return chain.proceed(request)
        val clean = request.newBuilder().apply { SESSION_HEADERS.forEach { removeHeader(it) } }.build()
        return chain.proceed(clean)
    }
}
