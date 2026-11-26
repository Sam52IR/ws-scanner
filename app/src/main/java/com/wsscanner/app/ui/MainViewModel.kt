package com.wsscanner.app.ui

import android.graphics.Bitmap
import android.graphics.BitmapFactory
import android.util.Base64
import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import com.wsscanner.app.model.CaptchaChallenge
import com.wsscanner.app.model.ProbeResult
import com.wsscanner.app.model.ProtocolType
import com.wsscanner.app.model.ServerNode
import com.wsscanner.app.network.WindscribeApi
import com.wsscanner.app.scanner.ProtocolScanner
import kotlinx.coroutines.Job
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch

data class MainUiState(
    val username: String = "",
    val password: String = "",
    val twoFaCode: String = "",
    val captchaChallenge: CaptchaChallenge? = null,
    val captchaBgBitmap: Bitmap? = null,
    val captchaSliderBitmap: Bitmap? = null,
    val captchaSliderX: Float = 0f,
    val isLoggedIn: Boolean = false,
    val isPremium: Boolean = false,
    val isLoading: Boolean = false,
    val statusMessage: String = "وارد اکانت وینداسکرایب شوید یا مستقیم سرورها را تست کنید.",
    val servers: List<ServerNode> = emptyList(),
    val selectedProtocols: Set<ProtocolType> = setOf(
        ProtocolType.STEALTH,
        ProtocolType.WSTUNNEL,
        ProtocolType.OPENVPN_TCP,
        ProtocolType.IKEV2
    ),
    val searchQuery: String = "",
    val isScanning: Boolean = false,
    val completedProbes: Int = 0,
    val totalProbes: Int = 0,
    val workingResults: List<ProbeResult> = emptyList()
)

class MainViewModel : ViewModel() {
    private val _uiState = MutableStateFlow(MainUiState())
    val uiState: StateFlow<MainUiState> = _uiState.asStateFlow()

    private var scanJob: Job? = null

    fun onUsernameChange(v: String) = _uiState.update { it.copy(username = v) }
    fun onPasswordChange(v: String) = _uiState.update { it.copy(password = v) }
    fun onTwoFaChange(v: String) = _uiState.update { it.copy(twoFaCode = v) }
    fun onCaptchaSliderChange(x: Float) = _uiState.update { it.copy(captchaSliderX = x) }
    fun onSearchQueryChange(q: String) = _uiState.update { it.copy(searchQuery = q) }

    fun resetToLogin() {
        scanJob?.cancel()
        _uiState.update {
            it.copy(
                servers = emptyList(),
                workingResults = emptyList(),
                isScanning = false,
                completedProbes = 0,
                totalProbes = 0,
                captchaChallenge = null,
                captchaBgBitmap = null,
                captchaSliderBitmap = null,
                statusMessage = "وارد اکانت وینداسکرایب شوید یا مستقیم سرورها را تست کنید."
            )
        }
    }

    fun toggleProtocol(protocol: ProtocolType) {
        _uiState.update { state ->
            val next = state.selectedProtocols.toMutableSet()
            if (protocol in next && next.size > 1) next.remove(protocol) else next.add(protocol)
            state.copy(selectedProtocols = next)
        }
    }

    private fun decodeBitmap(b64: String?): Bitmap? {
        if (b64.isNullOrBlank()) return null
        return runCatching {
            val bytes = Base64.decode(b64, Base64.DEFAULT)
            BitmapFactory.decodeByteArray(bytes, 0, bytes.size)
        }.getOrNull()
    }

    fun startLoginFlow() {
        val state = _uiState.value
        if (state.username.isBlank() || state.password.isBlank()) {
            _uiState.update { it.copy(statusMessage = "نام کاربری و رمز عبور را وارد کنید.") }
            return
        }
        viewModelScope.launch {
            _uiState.update { it.copy(isLoading = true, statusMessage = "در حال دریافت توکن ورود و بررسی کپچا...") }
            val tokenRes = WindscribeApi.requestLoginToken(state.username)
            tokenRes.onFailure { err ->
                _uiState.update {
                    it.copy(
                        isLoading = false,
                        statusMessage = "خطا در ارتباط با API وینداسکرایب: ${err.message}"
                    )
                }
            }.onSuccess { challenge ->
                if (!challenge.backgroundBase64.isNullOrBlank()) {
                    _uiState.update {
                        it.copy(
                            isLoading = false,
                            captchaChallenge = challenge,
                            captchaBgBitmap = decodeBitmap(challenge.backgroundBase64),
                            captchaSliderBitmap = decodeBitmap(challenge.sliderBase64),
                            captchaSliderX = 0f,
                            statusMessage = "قطعه پازل را با اسلایدر از چپ به راست روی جای خالی بگذارید."
                        )
                    }
                } else {
                    completeLogin(challenge, captchaSolution = null)
                }
            }
        }
    }

    fun submitCaptchaAndLogin() {
        val challenge = _uiState.value.captchaChallenge ?: return
        val bgWidth = _uiState.value.captchaBgBitmap?.width ?: 300
        val sliderWidth = _uiState.value.captchaSliderBitmap?.width ?: 60
        val usableWidth = (bgWidth - sliderWidth).coerceAtLeast(1)
        val solutionPx = (_uiState.value.captchaSliderX * usableWidth).toInt()
        viewModelScope.launch {
            completeLogin(challenge, captchaSolution = solutionPx)
        }
    }

    private suspend fun completeLogin(challenge: CaptchaChallenge, captchaSolution: Int?) {
        val state = _uiState.value
        _uiState.update { it.copy(isLoading = true, statusMessage = "در حال ورود به حساب وینداسکرایب...") }
        val loginRes = WindscribeApi.login(
            username = state.username,
            password = state.password,
            secureToken = challenge.secureToken,
            captchaSolution = captchaSolution,
            topY = challenge.topY,
            twoFaCode = state.twoFaCode
        )
        loginRes.onFailure { err ->
            _uiState.update {
                it.copy(
                    isLoading = false,
                    statusMessage = "ورود ناموفق: ${err.message}"
                )
            }
        }.onSuccess { session ->
            _uiState.update {
                it.copy(
                    isLoggedIn = true,
                    isPremium = session.isPremium,
                    captchaChallenge = null,
                    statusMessage = "ورود موفق (${if (session.isPremium) "Pro" else "Free"})! در حال دریافت لیست سرورها..."
                )
            }
            loadServers(session.isPremium, session.locHash)
        }
    }

    fun quickLoadPublicServers(isPremium: Boolean) {
        viewModelScope.launch {
            _uiState.update {
                it.copy(
                    isLoading = true,
                    isPremium = isPremium,
                    statusMessage = "در حال دریافت لیست سرورهای ${if (isPremium) "Pro" else "رایگان"}..."
                )
            }
            loadServers(isPremium, locHash = null)
        }
    }

    private suspend fun loadServers(isPremium: Boolean, locHash: String?) {
        val res = WindscribeApi.fetchServerList(isPremium, locHash)
        res.onFailure { err ->
            _uiState.update {
                it.copy(
                    isLoading = false,
                    statusMessage = "خطا در دریافت سرورها: ${err.message}"
                )
            }
        }.onSuccess { list ->
            _uiState.update {
                it.copy(
                    isLoading = false,
                    isLoggedIn = true,
                    servers = list,
                    statusMessage = "${list.size} سرور آماده است. پروتکل‌ها را انتخاب کنید و اسکن را بزنید."
                )
            }
        }
    }

    fun startScan() {
        val state = _uiState.value
        if (state.servers.isEmpty() || state.isScanning) return
        scanJob?.cancel()
        scanJob = viewModelScope.launch {
            _uiState.update {
                it.copy(
                    isScanning = true,
                    completedProbes = 0,
                    totalProbes = 0,
                    workingResults = emptyList(),
                    statusMessage = "در حال تست سرورها و پروتکل‌ها روی اینترنت شما..."
                )
            }
            val all = ProtocolScanner.scanAll(
                nodes = state.servers,
                protocols = state.selectedProtocols,
                timeoutMs = 2500,
                concurrency = 24
            ) { done, total, latestOk ->
                _uiState.update { cur ->
                    val updatedList = if (latestOk != null) {
                        (cur.workingResults + latestOk).sortedBy { it.latencyMs }
                    } else {
                        cur.workingResults
                    }
                    cur.copy(
                        completedProbes = done,
                        totalProbes = total,
                        workingResults = updatedList
                    )
                }
            }
            val okCount = all.count { it.success }
            _uiState.update {
                it.copy(
                    isScanning = false,
                    statusMessage = "اسکن کامل شد: $okCount سرور سالم از ${all.size} تست پیدا شد."
                )
            }
        }
    }

    fun stopScan() {
        scanJob?.cancel()
        _uiState.update { it.copy(isScanning = false, statusMessage = "اسکن متوقف شد.") }
    }
}
