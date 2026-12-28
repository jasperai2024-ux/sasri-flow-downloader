package com.sasri.downloader.engine

import android.webkit.CookieManager
import okhttp3.Cookie
import okhttp3.CookieJar
import okhttp3.HttpUrl
import java.util.concurrent.ConcurrentHashMap

/**
 * Lets a download use the sign-in of the browser tab it came from.
 * Cookies are looked up per request, so a redirect to another site only ever gets that site's own cookies,
 * and nothing from the sign-in is written into the downloads list.
 */
object WebSession {
    const val NORMAL = "web"
    private val privateTabs = ConcurrentHashMap<String, CookieManager>()

    fun open(key: String, cookies: CookieManager) { privateTabs[key] = cookies }
    fun close(key: String) { privateTabs.remove(key) }

    private fun manager(key: String): CookieManager? = if (key == NORMAL) CookieManager.getInstance() else privateTabs[key]

    class Jar(private val key: String) : CookieJar {
        override fun loadForRequest(url: HttpUrl): List<Cookie> {
            val raw = runCatching { manager(key)?.getCookie(url.toString()) }.getOrNull() ?: return emptyList()
            return raw.split(';').mapNotNull { Cookie.parse(url, it.trim()) }
        }

        override fun saveFromResponse(url: HttpUrl, cookies: List<Cookie>) {
            val m = manager(key) ?: return
            runCatching { cookies.forEach { m.setCookie(url.toString(), it.toString()) } }
        }
    }
}
