package io.github.el_ermitanho.codelock.app.ui.home

import android.Manifest
import android.content.Context
import android.content.pm.PackageManager
import android.net.Uri
import android.os.Build
import android.os.PowerManager
import android.provider.Settings
import androidx.core.app.NotificationManagerCompat
import androidx.core.content.ContextCompat
import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import io.github.el_ermitanho.codelock.app.buey.BueyStatus
import io.github.el_ermitanho.codelock.app.buey.BueySync
import io.github.el_ermitanho.codelock.app.data.CodeLockSettings
import io.github.el_ermitanho.codelock.app.data.QuestionImporter
import io.github.el_ermitanho.codelock.app.data.QuestionRepository
import io.github.el_ermitanho.codelock.app.data.SettingsRepository
import io.github.el_ermitanho.codelock.app.domain.BueyConnection
import io.github.el_ermitanho.codelock.app.domain.BueyLink
import io.github.el_ermitanho.codelock.app.domain.Book
import io.github.el_ermitanho.codelock.app.domain.BookChapter
import io.github.el_ermitanho.codelock.app.domain.ImportLimitException
import io.github.el_ermitanho.codelock.app.domain.ImportLimits
import io.github.el_ermitanho.codelock.app.domain.Level
import io.github.el_ermitanho.codelock.app.domain.Library
import io.github.el_ermitanho.codelock.app.unlock.UnlockService
import dagger.hilt.android.lifecycle.HiltViewModel
import dagger.hilt.android.qualifiers.ApplicationContext
import javax.inject.Inject
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.flow.stateIn
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext

data class PermissionsState(
    /** "Mostrar sobre otras apps": necesario para abrir la pregunta al desbloquear. */
    val overlay: Boolean = false,
    val notifications: Boolean = true,
    /** Sin restricciones de batería: evita que el sistema cierre CodeLock. */
    val batteryUnrestricted: Boolean = false,
)

data class HomeUiState(
    val settings: CodeLockSettings = CodeLockSettings(),
    val permissions: PermissionsState = PermissionsState(),
    val library: Library = Library(),
    val answered: Int = 0,
    val correct: Int = 0,
    val message: String? = null,
) {
    val accuracy: Int get() = if (answered == 0) 0 else correct * 100 / answered
    val activeQuestions: Int get() = library.activeQuestions
}

@HiltViewModel
class HomeViewModel @Inject constructor(
    @ApplicationContext private val context: Context,
    private val settings: SettingsRepository,
    private val repository: QuestionRepository,
    private val importer: QuestionImporter,
    private val buey: BueySync,
) : ViewModel() {

    val bueyStatus: StateFlow<BueyStatus> = buey.status

    /** Enlace de El Buey que espera confirmación. */
    private val _offered = MutableStateFlow<BueyConnection?>(null)
    val offered: StateFlow<BueyConnection?> = _offered.asStateFlow()

    fun offerBuey(address: String?, key: String?) {
        _offered.value = BueyLink.parse(address, key)
    }

    fun answerOffer(yes: Boolean) {
        val c = _offered.value ?: return
        _offered.value = null
        if (yes) buey.connect(c)
    }

    fun syncBuey() = buey.syncSoon(0)

    fun disconnectBuey() = buey.disconnect()

    private val permissions = MutableStateFlow(readPermissions())
    private val message = MutableStateFlow<String?>(null)

    val state: StateFlow<HomeUiState> = combine(
        settings.state,
        permissions,
        repository.observeLibrary(),
        repository.observeStats(),
        message,
    ) { s, p, library, stats, msg ->
        HomeUiState(s, p, library, stats.answered, stats.correct, msg)
    }.stateIn(viewModelScope, SharingStarted.WhileSubscribed(5_000), HomeUiState(settings = settings.state.value))

    init {
        // Si estaba activo (por ejemplo, el sistema cerró el servicio), se vuelve a encender.
        if (settings.state.value.enabled) UnlockService.start(context)
    }

    fun refreshPermissions() {
        permissions.value = readPermissions()
    }

    fun setEnabled(enabled: Boolean) {
        settings.setEnabled(enabled)
        if (enabled) UnlockService.start(context) else UnlockService.stop(context)
    }

    fun setInterval(minutes: Int) = settings.setMinInterval(minutes)

    fun setTopicEnabled(id: Long, enabled: Boolean) {
        viewModelScope.launch { repository.setTopicEnabled(id, enabled) }
    }

    fun setBookEnabled(book: Book, enabled: Boolean) {
        viewModelScope.launch { repository.setBookEnabled(book, enabled) }
    }

    fun setLevelEnabled(level: Level, enabled: Boolean) {
        viewModelScope.launch { repository.setLevelEnabled(level, enabled) }
    }

    fun setChapterEnabled(level: Level, chapter: BookChapter, enabled: Boolean) {
        viewModelScope.launch { repository.setChapterEnabled(level.id, chapter.source, enabled) }
    }

    fun importFrom(uri: Uri) {
        viewModelScope.launch {
            // Lectura con tope de 2 MB, fuera del hilo principal; si se pasa, no se importa nada.
            // Resultado: el texto leído, o el motivo para no importar (un solo lugar asigna el mensaje).
            val (leido, motivo) = withContext(Dispatchers.IO) {
                try {
                    val texto = context.contentResolver.openInputStream(uri)?.use { ImportLimits.readLimited(it) }
                    if (texto == null) null to "No se pudo leer el archivo." else texto to null
                } catch (e: ImportLimitException) {
                    null to (e.message ?: "El archivo es demasiado grande.")
                } catch (e: Exception) {
                    null to "No se pudo leer el archivo."
                }
            }
            if (leido == null) {
                message.value = motivo
                return@launch
            }
            // importJson ya analiza el JSON en Dispatchers.Default.
            val result = importer.importJson(leido)
            message.value = buildString {
                append(result.summary)
                result.errors.take(3).forEach { append("\n• ").append(it) }
            }
        }
    }

    fun dismissMessage() {
        message.value = null
    }

    private fun readPermissions(): PermissionsState {
        val notifications = if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU) {
            ContextCompat.checkSelfPermission(context, Manifest.permission.POST_NOTIFICATIONS) ==
                PackageManager.PERMISSION_GRANTED
        } else {
            NotificationManagerCompat.from(context).areNotificationsEnabled()
        }
        val power = context.getSystemService(PowerManager::class.java)
        return PermissionsState(
            overlay = Settings.canDrawOverlays(context),
            notifications = notifications,
            batteryUnrestricted = power?.isIgnoringBatteryOptimizations(context.packageName) == true,
        )
    }
}
