package com.meshtalk.viewmodel

import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import com.meshtalk.communication.ConnectedPeer
import com.meshtalk.communication.CommunicationRepository
import com.meshtalk.communication.TransportEvent
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.launch

data class HomeState(
    val isHosting: Boolean = false,
    val groupKeyword: String? = null,
    val hostKeyword: String = "",
    val joinKeyword: String = "",
    val participants: List<ConnectedPeer> = emptyList(),
    val isSearching: Boolean = false,
    val error: String? = null
)

class HomeViewModel(private val communication: CommunicationRepository) : ViewModel() {
    private val _state = MutableStateFlow(HomeState())
    val state = _state.asStateFlow()
    val connection = communication.connection
    val participants = communication.participants

    init {
        viewModelScope.launch {
            communication.isHosting.collect { hosting ->
                _state.value = _state.value.copy(isHosting = hosting)
            }
        }
        viewModelScope.launch {
            communication.groupKeyword.collect { keyword ->
                _state.value = _state.value.copy(groupKeyword = keyword)
            }
        }
        viewModelScope.launch {
            communication.participants.collect { peers ->
                _state.value = _state.value.copy(participants = peers)
            }
        }
        viewModelScope.launch {
            communication.events.collect { event ->
                if (event is TransportEvent.Failure) {
                    _state.value = _state.value.copy(error = event.message)
                }
            }
        }
        communication.startListening()
    }

    fun updateHostKeyword(value: String) {
        _state.value = _state.value.copy(hostKeyword = value, error = null)
    }

    fun updateJoinKeyword(value: String) {
        _state.value = _state.value.copy(joinKeyword = value, error = null)
    }

    fun createGroup() {
        val keyword = _state.value.hostKeyword
        viewModelScope.launch {
            _state.value = _state.value.copy(error = null)
            try {
                communication.createGroup(keyword)
            } catch (error: Exception) {
                _state.value = _state.value.copy(
                    error = error.message ?: "Could not create the group."
                )
            }
        }
    }

    fun joinGroup() {
        val keyword = _state.value.joinKeyword
        viewModelScope.launch {
            _state.value = _state.value.copy(error = null, isSearching = true)
            try {
                communication.joinGroup(keyword)
            } catch (error: Exception) {
                _state.value = _state.value.copy(
                    error = error.message ?: "Could not find a group with that keyword."
                )
            } finally {
                _state.value = _state.value.copy(isSearching = false)
            }
        }
    }

    fun dismissError() {
        _state.value = _state.value.copy(error = null)
    }
}
