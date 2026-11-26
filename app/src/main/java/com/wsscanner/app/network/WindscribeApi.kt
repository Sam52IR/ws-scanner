package com.wsscanner.app.network

import com.wsscanner.app.model.CaptchaChallenge
import com.wsscanner.app.model.ServerNode
import com.wsscanner.app.model.SessionInfo
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import okhttp3.FormBody
import okhttp3.OkHttpClient
import okhttp3.Request
import org.json.JSONObject
import java.security.MessageDigest
import java.util.concurrent.TimeUnit
import kotlin.random.Random

object WindscribeApi {
    private const val CLIENT_AUTH_SECRET = "952b4412f002315aa50751032fcaab03"
    private const val API_BASE = "https://api.windscribe.com"
    private const val ASSETS_BASE = "https://assets.windscribe.com"

    private val client = OkHttpClient.Builder()
        .connectTimeout(15, TimeUnit.SECONDS)
        .readTimeout(20, TimeUnit.SECONDS)
        .build()

    private fun md5(input: String): String {
        val digest = MessageDigest.getInstance("MD5").digest(input.toByteArray(Charsets.UTF_8))
        return digest.joinToString("") { "%02x".format(it) }
    }

    private fun authQuery(): String {
        val ts = System.currentTimeMillis() / 1000L
        val hash = md5("$CLIENT_AUTH_SECRET$ts")
        return "platform=android&time=$ts&client_auth_hash=$hash"
    }

    suspend fun requestLoginToken(username: String): Result<CaptchaChallenge> = withContext(Dispatchers.IO) {
        runCatching {
            val form = FormBody.Builder()
                .add("username", username.trim())
                .build()
            val req = Request.Builder()
                .url("$API_BASE/AuthToken/login?${authQuery()}")
                .post(form)
                .header("Accept", "application/json")
                .build()

            client.newCall(req).execute().use { resp ->
                val body = resp.body?.string().orEmpty()
                val json = JSONObject(body)
                val data = json.optJSONObject("data")
                    ?: error(json.optString("errorMessage", "پاسخ نامعتبر از سرور وینداسکرایب"))
                val token = data.optString("token")
                if (token.isBlank()) error("توکن ورود دریافت نشد")
                val captcha = data.optJSONObject("captcha")
                CaptchaChallenge(
                    secureToken = token,
                    backgroundBase64 = captcha?.optString("background")?.takeIf { it.isNotBlank() },
                    sliderBase64 = captcha?.optString("slider")?.takeIf { it.isNotBlank() },
                    topY = captcha?.optInt("top", 40) ?: 40
                )
            }
        }
    }

    suspend fun login(
        username: String,
        password: String,
        secureToken: String,
        captchaSolution: Int?,
        topY: Int,
        twoFaCode: String
    ): Result<SessionInfo> = withContext(Dispatchers.IO) {
        runCatching {
            val formBuilder = FormBody.Builder()
                .add("username", username.trim())
                .add("password", password)
                .add("session_type_id", "3")
                .add("secure_token", secureToken)

            if (captchaSolution != null) {
                formBuilder.add("captcha_solution", captchaSolution.toString())
                val steps = 12
                val xs = (1..steps).map { i -> ((captchaSolution * i) / steps) }
                val ys = (1..steps).map { topY + Random.nextInt(-2, 3) }
                formBuilder.add("captcha_trail[x][]", xs.joinToString(","))
                formBuilder.add("captcha_trail[y][]", ys.joinToString(","))
            }

            if (twoFaCode.isNotBlank()) {
                formBuilder.add("2fa_code", twoFaCode.trim())
            }

            val req = Request.Builder()
                .url("$API_BASE/Session?${authQuery()}")
                .post(formBuilder.build())
                .header("Accept", "application/json")
                .build()

            client.newCall(req).execute().use { resp ->
                val body = resp.body?.string().orEmpty()
                val json = JSONObject(body)
                val data = json.optJSONObject("data")
                    ?: error(json.optString("errorMessage", "ورود ناموفق بود"))
                val sessionHash = data.optString("session_auth_hash")
                if (sessionHash.isBlank()) error(json.optString("errorMessage", "ورود ناموفق بود"))

                SessionInfo(
                    isPremium = data.optInt("is_premium", 0) == 1,
                    locHash = data.optString("loc_hash").ifBlank { (System.currentTimeMillis() / 1000L).toString() },
                    sessionAuthHash = sessionHash
                )
            }
        }
    }

    suspend fun fetchServerList(isPremium: Boolean, locHash: String? = null): Result<List<ServerNode>> =
        withContext(Dispatchers.IO) {
            runCatching {
                val tier = if (isPremium) 1 else 0
                val cacheKey = locHash?.takeIf { it.isNotBlank() }
                    ?: (System.currentTimeMillis() / 1000L).toString()
                val req = Request.Builder()
                    .url("$ASSETS_BASE/serverlist/mob-v2/$tier/$cacheKey")
                    .get()
                    .header("Accept", "application/json")
                    .build()

                client.newCall(req).execute().use { resp ->
                    if (!resp.isSuccessful) error("خطا در دریافت لیست سرورها: HTTP ${resp.code}")
                    val body = resp.body?.string().orEmpty()
                    val root = JSONObject(body)
                    val locations = root.optJSONArray("data") ?: error("ساختار لیست سرورها نامعتبر است")
                    val result = mutableListOf<ServerNode>()

                    for (i in 0 until locations.length()) {
                        val loc = locations.getJSONObject(i)
                        val country = loc.optString("name", "Unknown")
                        val cc = loc.optString("country_code", "??")
                        val locPro = loc.optInt("premium_only", 0) == 1
                        val groups = loc.optJSONArray("groups") ?: continue

                        for (g in 0 until groups.length()) {
                            val grp = groups.getJSONObject(g)
                            val city = grp.optString("city", "Unknown")
                            val nick = grp.optString("nick", "")
                            val grpPro = grp.optInt("pro", 0) == 1 || locPro
                            if (!isPremium && grpPro) continue

                            val nodes = grp.optJSONArray("nodes") ?: continue
                            if (nodes.length() == 0) continue
                            val first = nodes.getJSONObject(0)
                            result.add(
                                ServerNode(
                                    country = country,
                                    countryCode = cc,
                                    city = city,
                                    nick = nick,
                                    proOnly = grpPro,
                                    hostname = first.optString("hostname", ""),
                                    ip = first.optString("ip", ""),
                                    ip2 = first.optString("ip2", ""),
                                    ip3 = first.optString("ip3", "")
                                )
                            )
                        }
                    }
                    result
                }
            }
        }
}
