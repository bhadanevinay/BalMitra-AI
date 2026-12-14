package `in`.balmitra.ai

import android.app.Application
import androidx.lifecycle.AndroidViewModel
import androidx.lifecycle.viewModelScope
import `in`.balmitra.ai.core.LearningPolicy
import `in`.balmitra.ai.data.*
import kotlinx.coroutines.Job
import kotlinx.coroutines.flow.*
import kotlinx.coroutines.launch

data class AppState(
    val ready: Boolean = false,
    val signedIn: Boolean = false,
    val userEmail: String? = null,
    val language: String = "en",
    val tutorial: Boolean = false,
    val selectedId: String = "",
    val profiles: List<ProfileEntity> = emptyList(),
    val lessons: List<LessonEntity> = emptyList(),
    val busy: Boolean = false,
    val stage: String = "validating",
    val error: String? = null,
    val remaining: Int = 5,
    val resetsAt: Long = 0L,
    val now: Long = System.currentTimeMillis(),
    val clockValid: Boolean = true,
) {
    val profile get() = profiles.firstOrNull { it.id == selectedId } ?: profiles.firstOrNull()
    val myLessons
        get() = if (clockValid) {
            val refNow = maxOf(now, System.currentTimeMillis())
            lessons.filter { it.profileId == profile?.id && LearningPolicy.valid(it.createdAt, it.expiresAt, refNow) }
        } else {
            emptyList()
        }
}

class AppViewModel(application: Application) : AndroidViewModel(application) {
    private val app = application as BalMitraApp
    val repo = app.repository
    val auth = app.parentAuth
    private val mutable = MutableStateFlow(AppState())
    val state = mutable.asStateFlow()
    private var generation: Job? = null

    init {
        viewModelScope.launch {
            combine(repo.preferences.data, repo.dao.profiles(), repo.dao.lessons()) { prefs, profiles, lessons ->
                Triple(prefs, profiles, lessons)
            }.collect { (prefs, profiles, lessons) ->
                fun s(k: String, f: String = "") = prefs[androidx.datastore.preferences.core.stringPreferencesKey(k)] ?: f
                mutable.update {
                    it.copy(
                        ready = true,
                        signedIn = auth.isSignedIn,
                        userEmail = auth.currentEmail,
                        profiles = profiles,
                        lessons = lessons,
                        language = s("language", "en"),
                        tutorial = s("tutorial") == "true",
                        selectedId = s("selected"),
                    )
                }
            }
        }
        refresh()
    }

    fun clearError() {
        mutable.update { it.copy(error = null) }
    }

    fun error(key: String) {
        mutable.update { it.copy(error = key) }
    }

    fun refresh() {
        viewModelScope.launch {
            try {
                val now = repo.safeNow()
                repo.cleanup()
                if (auth.isSignedIn) {
                    runCatching {
                        val profiles = repo.syncProfiles()
                        val selected = state.value.selectedId.takeIf { id -> profiles.any { it.id == id } } ?: profiles.firstOrNull()?.id.orEmpty()
                        if (selected.isNotBlank()) {
                            repo.setPref("selected", selected)
                            repo.syncLessons(selected)
                            val (rem, resets) = repo.fetchUsage(selected)
                            mutable.update { it.copy(remaining = rem, resetsAt = resets) }
                        }
                    }
                }
                val id = state.value.profile?.id
                mutable.update {
                    it.copy(
                        now = now,
                        clockValid = true,
                        signedIn = auth.isSignedIn,
                        userEmail = auth.currentEmail,
                        remaining = if (id != null && !auth.isSignedIn) repo.remaining(id) else it.remaining,
                    )
                }
            } catch (_: LocalFailure) {
                mutable.update { it.copy(clockValid = false, error = "offline_clock") }
            }
        }
    }

    fun onSignedIn(onRoute: (String) -> Unit) {
        viewModelScope.launch {
            mutable.update { it.copy(busy = true, stage = "validating", error = null) }
            try {
                val profiles = repo.syncProfiles()
                val selected = profiles.firstOrNull()?.id.orEmpty()
                if (selected.isNotBlank()) {
                    repo.setPref("selected", selected)
                    repo.syncLessons(selected)
                    val (rem, resets) = repo.fetchUsage(selected)
                    mutable.update { it.copy(remaining = rem, resetsAt = resets) }
                }
                mutable.update {
                    it.copy(
                        busy = false,
                        signedIn = auth.isSignedIn,
                        userEmail = auth.currentEmail,
                    )
                }
                val target = when {
                    profiles.isEmpty() -> "setup"
                    !state.value.tutorial -> "tutorial"
                    else -> "home"
                }
                onRoute(target)
            } catch (e: Exception) {
                mutable.update {
                    it.copy(
                        busy = false,
                        signedIn = auth.isSignedIn,
                        userEmail = auth.currentEmail,
                        error = (e as? LocalFailure)?.key ?: "server_unreachable",
                    )
                }
            }
        }
    }

    fun language(value: String) {
        viewModelScope.launch { repo.setPref("language", value) }
    }

    fun finishTutorial() {
        viewModelScope.launch { repo.setPref("tutorial", "true") }
    }

    fun addProfile(nickname: String, standard: Int, language: String, avatar: String, onDone: () -> Unit) {
        viewModelScope.launch {
            mutable.update { it.copy(busy = true, stage = "saving", error = null) }
            try {
                val p = repo.createProfileRemote(nickname, standard, language, avatar)
                repo.setPref("selected", p.id)
                runCatching {
                    repo.syncLessons(p.id)
                    val (rem, resets) = repo.fetchUsage(p.id)
                    mutable.update { it.copy(remaining = rem, resetsAt = resets) }
                }
                mutable.update { it.copy(busy = false) }
                onDone()
            } catch (e: Exception) {
                mutable.update { it.copy(busy = false, error = (e as? LocalFailure)?.key ?: "error_generic") }
            }
        }
    }

    fun selectProfile(id: String) {
        viewModelScope.launch {
            repo.setPref("selected", id)
            refresh()
        }
    }

    fun updateProfile(nickname: String, standard: Int, language: String, avatar: String, onDone: () -> Unit) {
        val current = state.value.profile ?: return
        viewModelScope.launch {
            mutable.update { it.copy(busy = true, stage = "saving", error = null) }
            try {
                repo.updateProfileRemote(current.id, nickname, standard, language, avatar)
                mutable.update { it.copy(busy = false) }
                onDone()
            } catch (e: Exception) {
                mutable.update { it.copy(busy = false, error = (e as? LocalFailure)?.key ?: "error_generic") }
            }
        }
    }

    fun generate(text: String, type: String = "text", action: String = "explain", onDone: (String) -> Unit) {
        if (state.value.busy) return
        val id = state.value.profile?.id ?: return
        mutable.update { it.copy(busy = true, error = null) }
        generation = viewModelScope.launch {
            try {
                val l = repo.generateRemote(id, text, type, action) { s -> mutable.update { it.copy(stage = s) } }
                mutable.update {
                    it.copy(
                        busy = false,
                        now = maxOf(System.currentTimeMillis(), l.createdAt),
                        lessons = (listOf(l) + it.lessons).distinctBy { existing -> existing.id },
                    )
                }
                refreshUsageOnly(id)
                onDone(l.id)
            } catch (e: kotlinx.coroutines.CancellationException) {
                mutable.update { it.copy(busy = false) }
                throw e
            } catch (e: Exception) {
                mutable.update { it.copy(busy = false, error = (e as? LocalFailure)?.key ?: "error_generic") }
            }
        }
    }

    private fun refreshUsageOnly(profileId: String) {
        viewModelScope.launch {
            runCatching {
                val (rem, resets) = repo.fetchUsage(profileId)
                mutable.update { it.copy(remaining = rem, resetsAt = resets) }
            }
        }
    }

    fun generateImage(jpegBytes: ByteArray, action: String = "explain", onDone: (String) -> Unit) {
        if (state.value.busy) return
        val id = state.value.profile?.id ?: return
        mutable.update { it.copy(busy = true, error = null) }
        generation = viewModelScope.launch {
            try {
                val l = repo.generateRemote(id, "", "image", action, jpegBytes) { s -> mutable.update { it.copy(stage = s) } }
                mutable.update { it.copy(busy = false) }
                refresh()
                onDone(l.id)
            } catch (e: kotlinx.coroutines.CancellationException) {
                mutable.update { it.copy(busy = false) }
                throw e
            } catch (e: Exception) {
                mutable.update { it.copy(busy = false, error = (e as? LocalFailure)?.key ?: "error_generic") }
            }
        }
    }

    fun requestNarration(lessonId: String, onResult: (String?) -> Unit) {
        val profileId = state.value.profile?.id ?: return onResult(null)
        viewModelScope.launch {
            try {
                val res = repo.requestNarrationRemote(profileId, lessonId)
                onResult(if (res.source == "remote" && !res.url.isNullOrBlank()) res.url else null)
            } catch (_: Exception) {
                onResult(null)
            }
        }
    }

    fun cancel() {
        generation?.cancel()
        mutable.update { it.copy(busy = false) }
    }

    fun deleteLesson(id: String) {
        val profileId = state.value.profile?.id ?: return
        viewModelScope.launch {
            try {
                repo.deleteLessonRemote(profileId, id)
                refresh()
            } catch (e: Exception) {
                error((e as? LocalFailure)?.key ?: "error_generic")
            }
        }
    }

    fun score(id: String, answers: Map<String, String>, done: (Int) -> Unit) {
        val profileId = state.value.profile?.id ?: return
        viewModelScope.launch {
            try {
                done(repo.scoreRemote(profileId, id, answers))
            } catch (e: Exception) {
                error((e as? LocalFailure)?.key ?: "error_generic")
            }
        }
    }

    fun deleteProfile(done: () -> Unit) {
        val current = state.value.profile ?: return
        viewModelScope.launch {
            mutable.update { it.copy(busy = true, stage = "saving", error = null) }
            try {
                repo.deleteProfileRemote(current.id)
                val profiles = repo.dao.profilesOnce()
                val selected = profiles.firstOrNull()?.id.orEmpty()
                repo.setPref("selected", selected)
                mutable.update { it.copy(busy = false, profiles = profiles, selectedId = selected) }
                done()
                refresh()
            } catch (e: Exception) {
                mutable.update { it.copy(busy = false, error = (e as? LocalFailure)?.key ?: "error_generic") }
            }
        }
    }

    fun signOut(done: () -> Unit) {
        viewModelScope.launch {
            auth.logout()
            repo.clearAll(false)
            mutable.update { it.copy(signedIn = false, userEmail = null, profiles = emptyList(), lessons = emptyList(), selectedId = "") }
            done()
        }
    }

    fun deleteAccount(done: () -> Unit) {
        viewModelScope.launch {
            mutable.update { it.copy(busy = true, stage = "saving", error = null) }
            try {
                repo.deleteAccountRemote()
                auth.logout()
                mutable.update { it.copy(busy = false, signedIn = false, userEmail = null, profiles = emptyList(), lessons = emptyList(), selectedId = "") }
                done()
            } catch (e: Exception) {
                mutable.update { it.copy(busy = false, error = (e as? LocalFailure)?.key ?: "error_generic") }
            }
        }
    }
}
