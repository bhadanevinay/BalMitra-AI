package `in`.balmitra.ai.data

import android.app.Activity
import android.content.Context
import androidx.credentials.CredentialManager
import androidx.credentials.GetCredentialRequest
import androidx.credentials.exceptions.GetCredentialCancellationException
import androidx.credentials.exceptions.GetCredentialException
import androidx.credentials.exceptions.NoCredentialException
import com.google.android.libraries.identity.googleid.GetGoogleIdOption
import com.google.android.libraries.identity.googleid.GetSignInWithGoogleOption
import com.google.android.libraries.identity.googleid.GoogleIdTokenCredential
import com.google.firebase.FirebaseApp
import com.google.firebase.FirebaseOptions
import com.google.firebase.auth.FirebaseAuth
import com.google.firebase.auth.GoogleAuthProvider
import com.google.gson.Gson
import com.google.gson.JsonObject
import `in`.balmitra.ai.BuildConfig
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.suspendCancellableCoroutine
import kotlinx.coroutines.tasks.await
import kotlinx.coroutines.withContext
import okhttp3.*
import okhttp3.MediaType.Companion.toMediaType
import okhttp3.RequestBody.Companion.toRequestBody
import java.io.IOException
import java.security.MessageDigest
import java.security.SecureRandom
import java.util.concurrent.TimeUnit

fun isAllowedBackendUrl(url: String): Boolean {
    if (url.startsWith("https://")) return true
    if (!BuildConfig.DEBUG) return false
    return url.startsWith("http://10.0.2.2:") ||
        url.startsWith("http://127.0.0.1:") ||
        url.startsWith("http://localhost:") ||
        url == "http://10.0.2.2" ||
        url == "http://127.0.0.1" ||
        url == "http://localhost"
}

class ParentAuth(context: Context) {
    val configured = listOf(
        BuildConfig.FIREBASE_PROJECT_ID,
        BuildConfig.FIREBASE_APP_ID,
        BuildConfig.FIREBASE_API_KEY,
        BuildConfig.GOOGLE_WEB_CLIENT_ID,
        BuildConfig.BACKEND_URL,
    ).all { it.isNotBlank() } && isAllowedBackendUrl(BuildConfig.BACKEND_URL)

    private val auth: FirebaseAuth? by lazy {
        if (!configured) {
            null
        } else {
            val app = FirebaseApp.getApps(context).firstOrNull() ?: FirebaseApp.initializeApp(
                context,
                FirebaseOptions.Builder()
                    .setProjectId(BuildConfig.FIREBASE_PROJECT_ID)
                    .setApplicationId(BuildConfig.FIREBASE_APP_ID)
                    .setApiKey(BuildConfig.FIREBASE_API_KEY)
                    .build(),
            )
            FirebaseAuth.getInstance(app)
        }
    }

    val isSignedIn: Boolean get() = auth?.currentUser != null
    val currentEmail: String? get() = auth?.currentUser?.email

    suspend fun signIn(activity: Activity) {
        if (!configured) throw LocalFailure("auth_missing")
        val nonce = ByteArray(32).also { SecureRandom().nextBytes(it) }.joinToString("") { "%02x".format(it) }
        val hashed = MessageDigest.getInstance("SHA-256").digest(nonce.toByteArray()).joinToString("") { "%02x".format(it) }
        val manager = CredentialManager.create(activity)
        val option = GetGoogleIdOption.Builder()
            .setFilterByAuthorizedAccounts(false)
            .setServerClientId(BuildConfig.GOOGLE_WEB_CLIENT_ID)
            .setAutoSelectEnabled(false)
            .setNonce(hashed)
            .build()
        val response = try {
            manager.getCredential(activity, GetCredentialRequest.Builder().addCredentialOption(option).build())
        } catch (e: GetCredentialCancellationException) {
            throw LocalFailure("auth_cancelled")
        } catch (_: NoCredentialException) {
            val explicit = GetSignInWithGoogleOption.Builder(BuildConfig.GOOGLE_WEB_CLIENT_ID).setNonce(hashed).build()
            try {
                manager.getCredential(activity, GetCredentialRequest.Builder().addCredentialOption(explicit).build())
            } catch (_: GetCredentialCancellationException) {
                throw LocalFailure("auth_cancelled")
            }
        } catch (e: GetCredentialException) {
            val explicit = GetSignInWithGoogleOption.Builder(BuildConfig.GOOGLE_WEB_CLIENT_ID).setNonce(hashed).build()
            try {
                manager.getCredential(activity, GetCredentialRequest.Builder().addCredentialOption(explicit).build())
            } catch (_: GetCredentialCancellationException) {
                throw LocalFailure("auth_cancelled")
            } catch (_: Exception) {
                throw e
            }
        }
        val google = GoogleIdTokenCredential.createFrom(response.credential.data)
        val credential = GoogleAuthProvider.getCredential(google.idToken, null)
        val user = auth!!.currentUser
        if (user == null) {
            auth!!.signInWithCredential(credential).await()
        } else {
            user.reauthenticate(credential).await()
        }
    }

    suspend fun idToken(forceRefresh: Boolean = false): String =
        auth?.currentUser?.getIdToken(forceRefresh)?.await()?.token ?: throw LocalFailure("auth_missing")

    fun logout() {
        auth?.signOut()
    }
}

class BackendClient(private val auth: ParentAuth) {
    private val gson = Gson()
    private val client = OkHttpClient.Builder()
        .connectTimeout(20, TimeUnit.SECONDS)
        .readTimeout(95, TimeUnit.SECONDS)
        .callTimeout(110, TimeUnit.SECONDS)
        .retryOnConnectionFailure(false)
        .build()

    suspend fun get(path: String): String = request(path, "GET")

    suspend fun postJson(path: String, payload: Any, idempotency: String? = null): String {
        val body = gson.toJson(payload).toRequestBody("application/json; charset=utf-8".toMediaType())
        return request(path, "POST", body, idempotency)
    }

    suspend fun patchJson(path: String, payload: Any): String {
        val body = gson.toJson(payload).toRequestBody("application/json; charset=utf-8".toMediaType())
        return request(path, "PATCH", body)
    }

    suspend fun delete(path: String): String = request(path, "DELETE")

    suspend fun postImage(
        path: String,
        profileId: String,
        action: String,
        text: String,
        jpegBytes: ByteArray,
        idempotency: String,
    ): String {
        val body = MultipartBody.Builder()
            .setType(MultipartBody.FORM)
            .addFormDataPart("profileId", profileId)
            .addFormDataPart("action", action)
            .apply { if (text.isNotBlank()) addFormDataPart("text", text) }
            .addFormDataPart("image", "lesson.jpg", jpegBytes.toRequestBody("image/jpeg".toMediaType()))
            .build()
        return request(path, "POST", body, idempotency)
    }

    suspend fun request(path: String, method: String = "GET", body: RequestBody? = null, idempotency: String? = null): String {
        require(isAllowedBackendUrl(BuildConfig.BACKEND_URL)) { "Invalid BACKEND_URL" }
        var token = auth.idToken(false)
        val first = execute(path, method, body, idempotency, token)
        if (first.first == 401) {
            token = auth.idToken(true)
            val retry = execute(path, method, body, idempotency, token)
            return unwrap(retry.first, retry.second)
        }
        return unwrap(first.first, first.second)
    }

    private suspend fun execute(
        path: String,
        method: String,
        body: RequestBody?,
        idempotency: String?,
        token: String,
    ): Pair<Int, String> = withContext(Dispatchers.IO) {
        val url = BuildConfig.BACKEND_URL.trimEnd('/') + "/v1/" + path.trimStart('/')
        val builder = Request.Builder()
            .url(url)
            .header("Authorization", "Bearer $token")
            .method(method, body)
        idempotency?.let { builder.header("Idempotency-Key", it) }
        val call = client.newCall(builder.build())
        suspendCancellableCoroutine { continuation ->
            continuation.invokeOnCancellation { call.cancel() }
            call.enqueue(object : Callback {
                override fun onFailure(call: Call, e: IOException) {
                    if (continuation.isActive) {
                        continuation.resumeWith(Result.failure(LocalFailure("server_unreachable")))
                    }
                }

                override fun onResponse(call: Call, response: Response) {
                    response.use { res ->
                        if (continuation.isActive) {
                            continuation.resumeWith(Result.success(res.code to res.body?.string().orEmpty()))
                        }
                    }
                }
            })
        }
    }

    private fun unwrap(status: Int, body: String): String {
        if (status in 200..299) return body
        val code = runCatching {
            gson.fromJson(body, JsonObject::class.java)
                ?.getAsJsonObject("error")
                ?.get("code")
                ?.asString
        }.getOrNull()
        throw LocalFailure(mapBackendCode(status, code))
    }

    private fun mapBackendCode(status: Int, code: String?): String = when (code) {
        "daily_limit", "demo_capacity" -> "quota_reached"
        "cooldown", "generation_in_progress" -> "cooldown"
        "profile_limit" -> "profile_limit"
        "lesson_not_found", "lesson_expired", "profile_not_found" -> "lesson_expired"
        "invalid_topic", "untrusted_instructions", "personal_information" -> "invalid_topic"
        "multiple_topics" -> "multiple_topics"
        "needs_clearer_image", "invalid_image", "image_too_large", "invalid_image_upload" -> "needs_clearer_image"
        "trusted_adult_support" -> "trusted_adult_support"
        "unsupported_topic" -> "unsupported_topic"
        "provider_rate_limited" -> "provider_rate_limited"
        "provider_unavailable", "invalid_provider_output", "provider_ineligible" -> "provider_unavailable"
        "invalid_token", "authentication_required", "account_disabled", "access_revoked" -> "auth_missing"
        else -> if (status == 401) "auth_missing" else "error_generic"
    }
}
