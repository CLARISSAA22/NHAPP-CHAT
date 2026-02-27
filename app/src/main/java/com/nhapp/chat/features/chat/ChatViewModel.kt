package com.nhapp.chat.features.chat

import androidx.lifecycle.ViewModel
import androidx.lifecycle.ViewModelProvider
import androidx.lifecycle.viewModelScope
import com.nhapp.chat.data.model.Message
import com.nhapp.chat.data.repository.ChatRepository
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.catch
import kotlinx.coroutines.launch

sealed class ChatState {
    object Loading : ChatState()
    data class Success(val messages: List<Message>, val currentUserId: String?) : ChatState()
    data class Error(val message: String) : ChatState()
}

class ChatViewModel(private val chatId: String) : ViewModel() {
    private val repository = ChatRepository()

    private val _uiState = MutableStateFlow<ChatState>(ChatState.Loading)
    val uiState: StateFlow<ChatState> = _uiState.asStateFlow()

    private val messages = mutableListOf<Message>()

    init {
        loadMessages()
        listenForNewMessages()
    }

    private fun loadMessages() {
        viewModelScope.launch {
            _uiState.value = ChatState.Loading
            try {
                val currentUserId = repository.getCurrentUserId()
                val fetchedMessages = repository.getMessages(chatId)
                messages.clear()
                messages.addAll(fetchedMessages)
                _uiState.value = ChatState.Success(messages.toList(), currentUserId)
            } catch (e: Exception) {
                e.printStackTrace()
                _uiState.value = ChatState.Error(e.localizedMessage ?: "Unknown Error")
            }
        }
    }

    private fun listenForNewMessages() {
        viewModelScope.launch {
            try {
                val currentUserId = repository.getCurrentUserId()
                repository.listenForMessages(chatId)
                    .catch { e -> e.printStackTrace() }
                    .collect { newMessage ->
                        messages.add(newMessage)
                        val uniqueMessages = messages.distinctBy { it.id }.sortedBy { it.createdAt }
                        messages.clear()
                        messages.addAll(uniqueMessages)
                        _uiState.value = ChatState.Success(messages.toList(), currentUserId)
                    }
            } catch (e: Exception) {
                e.printStackTrace()
            }
        }
    }

    fun sendMessage(content: String) {
        if (content.isBlank()) return
        viewModelScope.launch {
            try {
                repository.sendMessage(chatId, content.trim())
            } catch (e: Exception) {
                e.printStackTrace()
                // In a real app we might show a snackbar or retry logic
            }
        }
    }
}

class ChatViewModelFactory(private val chatId: String) : ViewModelProvider.Factory {
    override fun <T : ViewModel> create(modelClass: Class<T>): T {
        if (modelClass.isAssignableFrom(ChatViewModel::class.java)) {
            @Suppress("UNCHECKED_CAST")
            return ChatViewModel(chatId) as T
        }
        throw IllegalArgumentException("Unknown ViewModel class")
    }
}
