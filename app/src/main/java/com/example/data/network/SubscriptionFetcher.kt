package com.example.data.network

import com.example.data.model.SubscriptionUserInfo
import com.example.data.parser.ConfigParser
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import okhttp3.OkHttpClient
import okhttp3.Request
import java.io.IOException
import java.net.SocketTimeoutException
import java.net.UnknownHostException
import java.util.concurrent.TimeUnit

data class FetchResult(
    val body: String,
    val userInfo: SubscriptionUserInfo?
)

class SubscriptionFetcher(
    private val client: OkHttpClient = defaultClient()
) {
    suspend fun fetch(url: String): Result<FetchResult> = withContext(Dispatchers.IO) {
        val normalized = url.trim()
        if (!normalized.startsWith("https://", ignoreCase = true) &&
            !normalized.startsWith("http://", ignoreCase = true)
        ) {
            return@withContext Result.failure(IllegalArgumentException("آدرس باید با https:// یا http:// شروع شود"))
        }

        val request = Request.Builder()
            .url(normalized)
            .header("User-Agent", "ConfigYab/1.0 (v2rayNG compatible)")
            .header("Accept", "text/plain, */*")
            .get()
            .build()

        try {
            client.newCall(request).execute().use { response ->
                if (!response.isSuccessful) {
                    val message = when (response.code) {
                        404 -> "آدرس یافت نشد (404)"
                        403 -> "دسترسی مسدود است (403)"
                        429 -> "درخواست زیاد، کمی صبر کنید (429)"
                        in 500..599 -> "خطای سرور (${response.code})"
                        else -> "خطای HTTP ${response.code}"
                    }
                    return@withContext Result.failure(IOException(message))
                }

                val responseBody = response.body
                    ?: return@withContext Result.failure(IOException("پاسخ سرور خالی بود"))

                // Read up to 4 MB safely to prevent memory pressure on giant dumps
                val maxBytes = 4L * 1024L * 1024L
                val source = responseBody.source()
                source.request(maxBytes)
                val buffer = source.buffer
                val bytesToRead = minOf(buffer.size, maxBytes)
                val bodyString = buffer.snapshot(bytesToRead.toInt()).utf8()

                val userInfo = ConfigParser.parseUserInfoHeader(
                    response.header("Subscription-Userinfo")
                        ?: response.header("subscription-userinfo")
                )

                Result.success(FetchResult(body = bodyString, userInfo = userInfo))
            }
        } catch (_: UnknownHostException) {
            Result.failure(IOException("خطای DNS یا عدم اتصال به اینترنت"))
        } catch (_: SocketTimeoutException) {
            Result.failure(IOException("زمان اتصال به سرور به پایان رسید"))
        } catch (e: IOException) {
            Result.failure(IOException("خطای شبکه: ${e.localizedMessage ?: "نامشخص"}"))
        } catch (e: IllegalArgumentException) {
            Result.failure(IllegalArgumentException("فرمت آدرس نامعتبر است"))
        }
    }

    companion object {
        fun defaultClient(): OkHttpClient = OkHttpClient.Builder()
            .connectTimeout(15, TimeUnit.SECONDS)
            .readTimeout(20, TimeUnit.SECONDS)
            .writeTimeout(15, TimeUnit.SECONDS)
            .followRedirects(true)
            .followSslRedirects(true)
            .build()
    }
}
