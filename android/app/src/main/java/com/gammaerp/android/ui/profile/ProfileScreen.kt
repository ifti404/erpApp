package com.gammaerp.android.ui.profile

import android.content.Context
import android.net.Uri
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.Image
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.Button
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.SnackbarHostState
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.produceState
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.ImageBitmap
import androidx.compose.ui.graphics.asImageBitmap
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import androidx.hilt.navigation.compose.hiltViewModel
import androidx.lifecycle.ViewModel
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.lifecycle.viewModelScope
import dagger.hilt.android.lifecycle.HiltViewModel
import dagger.hilt.android.qualifiers.ApplicationContext
import java.io.File
import javax.inject.Inject
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import com.gammaerp.android.data.ProfileInfo
import com.gammaerp.android.data.local.LocalStore
import com.gammaerp.android.domain.initials
import com.gammaerp.android.ui.components.ScreenScaffold
import com.gammaerp.android.ui.components.SectionCard

data class ProfileUiState(
    val info: ProfileInfo = ProfileInfo(),
    val shopName: String = "",
    val ownerName: String = "",
    val busy: Boolean = false,
    val notice: String? = null,
    val error: String? = null,
)

@HiltViewModel
class ProfileViewModel @Inject constructor(
    private val store: LocalStore,
    @ApplicationContext private val context: Context,
) : ViewModel() {

    private val _state = MutableStateFlow(ProfileUiState())
    val state: StateFlow<ProfileUiState> = _state.asStateFlow()

    init {
        load()
    }

    fun load() {
        viewModelScope.launch {
            val info = store.profileInfo() ?: return@launch
            _state.update {
                it.copy(info = info, shopName = info.shopName, ownerName = info.ownerName)
            }
        }
    }

    fun onShopName(value: String) = _state.update { it.copy(shopName = value) }

    fun onOwnerName(value: String) = _state.update { it.copy(ownerName = value) }

    /** Copies the chosen picture into the app's own storage so it survives the picker. */
    fun setPhoto(uri: Uri) {
        viewModelScope.launch {
            _state.update { it.copy(busy = true, error = null) }
            try {
                val target = File(context.filesDir, "profile-photo")
                withContext(Dispatchers.IO) {
                    context.contentResolver.openInputStream(uri)?.use { input ->
                        target.outputStream().use { output -> input.copyTo(output) }
                    } ?: throw IllegalStateException("Could not read that picture.")
                }
                store.updateProfile(_state.value.shopName, _state.value.ownerName, target.absolutePath)
                _state.update {
                    it.copy(
                        busy = false,
                        notice = "Profile photo updated",
                        info = it.info.copy(photoPath = target.absolutePath),
                    )
                }
            } catch (caught: Exception) {
                _state.update { it.copy(busy = false, error = caught.message ?: "Could not save the photo.") }
            }
        }
    }

    fun removePhoto() {
        viewModelScope.launch {
            runCatching { File(context.filesDir, "profile-photo").delete() }
            runCatching { store.updateProfile(_state.value.shopName, _state.value.ownerName, "") }
            _state.update { it.copy(info = it.info.copy(photoPath = ""), notice = "Photo removed") }
        }
    }

    fun save() {
        val current = _state.value
        if (current.shopName.isBlank()) {
            _state.update { it.copy(error = "Shop name is required.") }
            return
        }
        viewModelScope.launch {
            _state.update { it.copy(busy = true, error = null, notice = null) }
            try {
                store.updateProfile(current.shopName, current.ownerName, null)
                _state.update { it.copy(busy = false, notice = "Profile saved") }
            } catch (caught: Exception) {
                _state.update { it.copy(busy = false, error = caught.message ?: "Could not save the profile.") }
            }
        }
    }

    fun clearMessages() = _state.update { it.copy(notice = null, error = null) }
}

@Composable
fun ProfileScreen(
    onBack: () -> Unit,
    viewModel: ProfileViewModel = hiltViewModel(),
) {
    val state by viewModel.state.collectAsStateWithLifecycle()
    val snackbar = remember { SnackbarHostState() }
    val picker = rememberLauncherForActivityResult(ActivityResultContracts.GetContent()) { uri ->
        if (uri != null) viewModel.setPhoto(uri)
    }

    LaunchedEffect(state.notice, state.error) {
        val message = state.notice ?: state.error ?: return@LaunchedEffect
        snackbar.showSnackbar(message)
        viewModel.clearMessages()
    }

    ScreenScaffold(title = "Profile", onBack = onBack, snackbarHostState = snackbar) { padding ->
        Column(
            Modifier
                .fillMaxSize()
                .padding(padding)
                .verticalScroll(rememberScrollState())
                .padding(horizontal = 16.dp, vertical = 8.dp),
            verticalArrangement = Arrangement.spacedBy(12.dp),
            horizontalAlignment = Alignment.CenterHorizontally,
        ) {
            ProfileAvatar(
                path = state.info.photoPath,
                label = initials(state.ownerName.ifBlank { state.shopName }),
            )
            Text(
                state.shopName.ifBlank { "Your shop" },
                style = MaterialTheme.typography.titleMedium,
                textAlign = TextAlign.Center,
            )
            TextButton(onClick = { picker.launch("image/*") }, enabled = !state.busy) {
                Text(if (state.info.photoPath.isBlank()) "Choose photo" else "Change photo")
            }
            if (state.info.photoPath.isNotBlank()) {
                TextButton(onClick = viewModel::removePhoto, enabled = !state.busy) { Text("Remove photo") }
            }

            SectionCard(title = "Shop details") {
                OutlinedTextField(
                    value = state.shopName,
                    onValueChange = viewModel::onShopName,
                    label = { Text("Shop name") },
                    singleLine = true,
                    modifier = Modifier.fillMaxWidth(),
                )
                Spacer(Modifier.height(10.dp))
                OutlinedTextField(
                    value = state.ownerName,
                    onValueChange = viewModel::onOwnerName,
                    label = { Text("Your name") },
                    singleLine = true,
                    modifier = Modifier.fillMaxWidth(),
                )
                Spacer(Modifier.height(12.dp))
                Button(
                    onClick = viewModel::save,
                    enabled = !state.busy,
                    modifier = Modifier.fillMaxWidth(),
                ) { Text("Save profile") }
            }
        }
    }
}

@Composable
private fun ProfileAvatar(path: String, label: String) {
    val image by produceState<ImageBitmap?>(initialValue = null, path) {
        value = withContext(Dispatchers.IO) {
            runCatching {
                if (path.isBlank()) return@runCatching null
                android.graphics.BitmapFactory.decodeFile(path)?.asImageBitmap()
            }.getOrNull()
        }
    }
    Surface(
        shape = CircleShape,
        color = MaterialTheme.colorScheme.primaryContainer,
        modifier = Modifier.size(96.dp),
    ) {
        Box(contentAlignment = Alignment.Center, modifier = Modifier.fillMaxSize()) {
            val shown = image
            if (shown != null) {
                Image(bitmap = shown, contentDescription = "Profile photo", modifier = Modifier.fillMaxSize())
            } else {
                Text(
                    label.ifBlank { "?" },
                    style = MaterialTheme.typography.headlineSmall,
                    color = MaterialTheme.colorScheme.onPrimaryContainer,
                )
            }
        }
    }
}
