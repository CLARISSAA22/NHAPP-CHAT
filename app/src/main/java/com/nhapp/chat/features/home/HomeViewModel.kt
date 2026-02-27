package com.nhapp.chat.features.home

import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import com.nhapp.chat.data.model.Chat
import com.nhapp.chat.data.model.User
import com.nhapp.chat.data.repository.ChatRepository
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.launch

sealed class HomeState {
    object Loading : HomeState()
    data class Success(val chats: List<Chat>, val users: List<User> = emptyList()) : HomeState()
    data class Error(val message: String) : HomeState()
}

class HomeViewModel : ViewModel() {
    private val repository = ChatRepository()

    private val _uiState = MutableStateFlow<HomeState>(HomeState.Loading)
    val uiState: StateFlow<HomeState> = _uiState.asStateFlow()

    init {
        loadData()
    }

    private fun loadData() {
        viewModelScope.launch {
            _uiState.value = HomeState.Loading
            try {
                // Fetch chats the user belongs to
                val chats = repository.getChats()
                val users = repository.getAllUsers()
                
                _uiState.value = HomeState.Success(chats = chats, users = users)
            } catch (e: Exception) {
                e.printStackTrace()
                _uiState.value = HomeState.Error(e.localizedMessage ?: "Unknown Error")
            }
        }
    }

    fun startChat(otherUserId: String, onChatCreated: (String) -> Unit) {
        viewModelScope.launch {
            val chatId = repository.getOrCreateChat(otherUserId)
            if (chatId != null) {
                onChatCreated(chatId)
            } else {
                _uiState.value = HomeState.Error("Could not start chat")
            }
        }
    }
}
