package `in`.balmitra.ai

import android.app.Application
import android.content.Context
import androidx.work.*
import `in`.balmitra.ai.data.BackendClient
import `in`.balmitra.ai.data.ParentAuth
import `in`.balmitra.ai.data.Repository
import java.util.concurrent.TimeUnit

class BalMitraApp : Application() {
    val parentAuth by lazy { ParentAuth(this) }
    val backendClient by lazy { BackendClient(parentAuth) }
    val repository by lazy { Repository(this, backendClient) }

    override fun onCreate() {
        super.onCreate()
        WorkManager.getInstance(this).enqueueUniquePeriodicWork(
            "local-expiry",
            ExistingPeriodicWorkPolicy.KEEP,
            PeriodicWorkRequestBuilder<ExpiryWorker>(24, TimeUnit.HOURS).build(),
        )
    }
}

class ExpiryWorker(context: Context, params: WorkerParameters) : CoroutineWorker(context, params) {
    override suspend fun doWork(): Result = try {
        (applicationContext as BalMitraApp).repository.cleanup()
        Result.success()
    } catch (_: Exception) {
        Result.retry()
    }
}
