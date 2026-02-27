package com.nhapp.chat.data.repository

import com.nhapp.chat.ChatApp.Companion.supabase
import com.nhapp.chat.data.model.Chat
import com.nhapp.chat.data.model.Message
import com.nhapp.chat.data.model.User
import io.github.jan.supabase.gotrue.auth
import io.github.jan.supabase.postgrest.from
import io.github.jan.supabase.postgrest.query.Columns
import io.github.jan.supabase.realtime.PostgresAction
import io.github.jan.supabase.realtime.channel
import io.github.jan.supabase.realtime.postgresChangeFlow
import io.github.jan.supabase.realtime.decodeRecord
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.map

class ChatRepository {

    suspend fun getCurrentUserId(): String? {
        return supabase.auth.currentUserOrNull()?.id
    }

    suspend fun getAllUsers(): List<User> {
        val currentUserId = getCurrentUserId() ?: return emptyList()
        return supabase.from("users")
            .select()
            .decodeList<User>()
            .filter { it.id != currentUserId }
    }

    // A simple approach for this MVP: Fetch chats where current user is a participant.
    // For a real app, you'd join with the users table to get the other participant's details.
    suspend fun getChats(): List<Chat> {
        val currentUserId = getCurrentUserId() ?: return emptyList()
        
        // Find chat IDs the user is part of
        val participantRows = supabase.from("chat_members")
            .select(columns = Columns.Companion.raw("chat_id")) {
                filter {
                    eq("user_id", currentUserId)
                }
            }.decodeList<ParticipantRow>()
            
        if (participantRows.isEmpty()) return emptyList()

        val chatIds = participantRows.map { it.chat_id }
        
        // Fetch those chats
        return supabase.from("chats")
            .select {
                filter {
                    isIn("id", chatIds)
                }
            }.decodeList<Chat>()
    }

    suspend fun getOrCreateChat(otherUserId: String): String? {
        val currentUserId = getCurrentUserId() ?: return null
        
        // Very basic implementation: just create a new chat for now if not found
        // In a complete app, you'd check if a chat already exists between these two users
        
        // Create chat
        val chat = supabase.from("chats")
            .insert(emptyMap<String, String>()) { select() }
            .decodeSingle<Chat>()
            
        // Add participants
        supabase.from("chat_members").insert(
            listOf(
                mapOf("chat_id" to chat.id, "user_id" to currentUserId),
                mapOf("chat_id" to chat.id, "user_id" to otherUserId)
            )
        )
        
        return chat.id
    }

    suspend fun getMessages(chatId: String): List<Message> {
        return supabase.from("messages")
            .select {
                filter {
                    eq("chat_id", chatId)
                }
                order("created_at", io.github.jan.supabase.postgrest.query.Order.ASCENDING)
            }.decodeList<Message>()
    }

    suspend fun sendMessage(chatId: String, content: String) {
        val currentUserId = getCurrentUserId() ?: return
        supabase.from("messages").insert(
            mapOf(
                "chat_id" to chatId,
                "sender_id" to currentUserId,
                "content" to content
            )
        )
    }
    
    // Listen for new messages in a specific chat
    suspend fun listenForMessages(chatId: String): Flow<Message> {
        val channel = supabase.channel("messages_channel_$chatId")
        val flow = channel.postgresChangeFlow<PostgresAction.Insert>(schema = "public") {
            table = "messages"
            filter = "chat_id=eq.$chatId"
        }
        channel.subscribe()
        
        return flow.map { action ->
            action.decodeRecord<Message>()
        }
    }
    
    @kotlinx.serialization.Serializable
    private data class ParticipantRow(val chat_id: String)
}
