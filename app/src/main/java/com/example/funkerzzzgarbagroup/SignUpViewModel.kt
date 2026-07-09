package com.example.funkerzzzgarbagroup

import android.util.Log
import androidx.lifecycle.ViewModel
import androidx.lifecycle.ViewModelProvider
import androidx.lifecycle.viewModelScope
import com.example.funkerzzzgarbagroup.data.repository.AppRepository
import kotlinx.coroutines.channels.Channel
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.receiveAsFlow
import kotlinx.coroutines.launch

sealed interface SignUpUiState {
    object Idle : SignUpUiState
    object Loading : SignUpUiState
    object Success : SignUpUiState
    data class Error(val message: String) : SignUpUiState
}

sealed interface SignUpEvent {
    data class ShowSuccessToastAndNavigate(val message: String) : SignUpEvent
    data class ShowErrorToast(val message: String) : SignUpEvent
}

class SignUpViewModel(private val repository: AppRepository) : ViewModel() {

    private val _uiState = MutableStateFlow<SignUpUiState>(SignUpUiState.Idle)
    val uiState = _uiState.asStateFlow()

    private val _events = Channel<SignUpEvent>(Channel.BUFFERED)
    val events = _events.receiveAsFlow()

    fun signUp(emailVal: String, passwordVal: String, fullName: String, mobileNumber: String) {
        viewModelScope.launch {
            if (!repository.isNetworkAvailable()) {
                _uiState.value = SignUpUiState.Error("No internet connection")
                _events.send(SignUpEvent.ShowErrorToast("No internet connection. Please check your connection and try again."))
                return@launch
            }

            _uiState.value = SignUpUiState.Loading
            repository.signUp(emailVal, passwordVal, fullName, mobileNumber)
                .onSuccess {
                    _uiState.value = SignUpUiState.Success
                    _events.send(SignUpEvent.ShowSuccessToastAndNavigate(
                        "Account created successfully! You can now log in."
                    ))
                }
                .onFailure { error ->
                    Log.e("SIGNUP_DEBUG", "=== SIGN UP FAILED ===")
                    Log.e("SIGNUP_DEBUG", "Exception type : ${error::class.qualifiedName}")
                    Log.e("SIGNUP_DEBUG", "Message        : ${error.message}")
                    Log.e("SIGNUP_DEBUG", "Localized msg  : ${error.localizedMessage}")
                    Log.e("SIGNUP_DEBUG", "Cause          : ${error.cause}")
                    Log.e("SIGNUP_DEBUG", "Full stacktrace:", error)
                    val msg = if (error is java.net.UnknownHostException || 
                                 error is java.net.ConnectException || 
                                 error is java.net.SocketTimeoutException ||
                                 error.message?.contains("Unable to resolve host", ignoreCase = true) == true) {
                        "No internet connection. Please check your network connection and try again."
                    } else {
                        error.localizedMessage ?: error.message ?: "Unknown registration error"
                    }
                    _uiState.value = SignUpUiState.Error(msg)
                    _events.send(SignUpEvent.ShowErrorToast("Registration Failed: $msg"))
                }
        }
    }
}

class SignUpViewModelFactory(private val repository: AppRepository) : ViewModelProvider.Factory {
    override fun <T : ViewModel> create(modelClass: Class<T>): T {
        if (modelClass.isAssignableFrom(SignUpViewModel::class.java)) {
            @Suppress("UNCHECKED_CAST")
            return SignUpViewModel(repository) as T
        }
        throw IllegalArgumentException("Unknown ViewModel class")
    }
}
