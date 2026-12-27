package cz.kuclab.hertzchat.ui.file

import android.content.Context
import androidx.lifecycle.SavedStateHandle
import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import cz.kuclab.hertzchat.R
import cz.kuclab.hertzchat.data.db.MessageDao
import cz.kuclab.hertzchat.data.db.MessageEntity
import cz.kuclab.hertzchat.media.MediaStorage
import dagger.hilt.android.lifecycle.HiltViewModel
import dagger.hilt.android.qualifiers.ApplicationContext
import java.io.File
import javax.inject.Inject
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.flow.MutableSharedFlow
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.SharedFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.launch

@HiltViewModel
class FileViewerViewModel @Inject constructor(
    savedStateHandle: SavedStateHandle,
    private val messageDao: MessageDao,
    private val mediaStorage: MediaStorage,
    @ApplicationContext private val context: Context,
) : ViewModel() {

    private val messageId: String = checkNotNull(savedStateHandle["messageId"])

    private val _message = MutableStateFlow<MessageEntity?>(null)
    val message: StateFlow<MessageEntity?> = _message

    private val _notice = MutableSharedFlow<String>(extraBufferCapacity = 1)
    val notice: SharedFlow<String> = _notice

    init {
        // The chat already has this row. Showing it immediately skips the spinner
        // that used to cover the database round trip and the existence probe.
        FileViewerLaunch.take(messageId)?.let { _message.value = it }
        viewModelScope.launch(Dispatchers.IO) {
            messageDao.find(messageId)?.let { _message.value = it }
        }
    }

    fun download() {
        val message = _message.value ?: return
        viewModelScope.launch(Dispatchers.IO) {
            val path = message.mediaPath
            val file = path?.let { File(it) }
            if (file == null || !file.exists()) {
                _notice.emit(context.getString(R.string.file_not_available))
                return@launch
            }
            mediaStorage.saveToPublic(file, message.mediaMimeType, message.mediaFileName ?: file.name)
                .onSuccess { location -> _notice.emit(context.getString(R.string.file_saved_to, location)) }
                .onFailure { _notice.emit(context.getString(R.string.file_save_failed)) }
        }
    }
}
