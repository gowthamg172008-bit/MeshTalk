package com.meshtalk.viewmodel

import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import com.meshtalk.bluetooth.BluetoothRepository
import com.meshtalk.bluetooth.NearbyDevice
import com.meshtalk.bluetooth.TransportEvent
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.launch

data class HomeState(
    val connectionName: String? = null,
    val devices: List<NearbyDevice> = emptyList(),
    val bluetoothAvailable: Boolean = true,
    val bluetoothEnabled: Boolean = true,
    val error: String? = null
)

class HomeViewModel(private val bluetooth: BluetoothRepository) : ViewModel() {
    private val _state = MutableStateFlow(
        HomeState(
            bluetoothAvailable = bluetooth.hasBluetoothHardware(),
            bluetoothEnabled = bluetooth.isBluetoothEnabled()
        )
    )
    val state = _state.asStateFlow()
    val connection = bluetooth.connection

    init {
        bluetooth.startListening()
        viewModelScope.launch {
            bluetooth.nearbyDevices.collect { devices -> _state.value = _state.value.copy(devices = devices) }
        }
        viewModelScope.launch {
            bluetooth.connection.collect { connected ->
                _state.value = _state.value.copy(connectionName = connected?.deviceName)
            }
        }
        viewModelScope.launch {
            bluetooth.events.collect { event ->
                if (event is TransportEvent.Failure) _state.value = _state.value.copy(error = event.message)
            }
        }
    }

    fun discover() {
        bluetooth.startListening()
        _state.value = _state.value.copy(error = null, bluetoothEnabled = bluetooth.isBluetoothEnabled())
        bluetooth.startDiscovery()
    }

    fun refreshBluetoothEnabled(): Boolean {
        val enabled = bluetooth.isBluetoothEnabled()
        _state.value = _state.value.copy(bluetoothEnabled = enabled)
        return enabled
    }

    fun permissionDenied() {
        _state.value = _state.value.copy(error = "Bluetooth permission was denied. Allow it in Android Settings to discover devices.")
    }

    fun dismissError() {
        _state.value = _state.value.copy(error = null)
    }

    fun connect(device: NearbyDevice) {
        viewModelScope.launch {
            _state.value = _state.value.copy(error = null)
            try {
                bluetooth.connect(device.id)
            } catch (error: Exception) {
                _state.value = _state.value.copy(error = error.message ?: "Could not connect to device.")
            }
        }
    }
}
