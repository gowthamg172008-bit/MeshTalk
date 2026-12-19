package com.meshtalk.viewmodel

import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import com.meshtalk.communication.CommunicationRepository
import com.meshtalk.communication.TransportEvent
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.launch

data class HomeState(
    val localAddresses: List<String> = emptyList(),
    val isHosting: Boolean = false,
    val targetAddress: String = "",
    val error: String? = null
)

class HomeViewModel(private val communication: CommunicationRepository) : ViewModel() {
    private val _state = MutableStateFlow(HomeState())
    val state = _state.asStateFlow()
    val connection = communication.connection

    init {
        viewModelScope.launch {
            communication.localAddresses.collect { addresses ->
                _state.value = _state.value.copy(localAddresses = addresses)
            }
        }
        viewModelScope.launch {
            communication.isHosting.collect { hosting ->
                _state.value = _state.value.copy(isHosting = hosting)
            }
        }
        viewModelScope.launch {
            communication.events.collect { event ->
                if (event is TransportEvent.Failure) {
                    _state.value = _state.value.copy(error = event.message)
                }
            }
        }
        communication.refreshLocalAddresses()
        communication.startListening()
    }

    fun refreshAddresses() {
        _state.value = _state.value.copy(error = null)
        communication.refreshLocalAddresses()
        communication.startListening()
    }

    fun updateTargetAddress(value: String) {
        _state.value = _state.value.copy(targetAddress = value, error = null)
    }

    fun connect() {
        val address = _state.value.targetAddress.trim()
        if (address.isEmpty()) {
            _state.value = _state.value.copy(error = "Enter the hotspot phone's IP address.")
            return
        }
        viewModelScope.launch {
            _state.value = _state.value.copy(error = null)
            try {
                communication.connect(address)
            } catch (error: Exception) {
                _state.value = _state.value.copy(
                    error = error.message ?: "Could not connect. Check the hotspot and IP address."
                )
            }
        }
    }

    fun dismissError() {
        _state.value = _state.value.copy(error = null)
    }
}
