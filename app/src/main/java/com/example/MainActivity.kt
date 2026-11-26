package com.example

import android.os.Bundle
import androidx.activity.ComponentActivity
import androidx.activity.compose.setContent
import androidx.activity.enableEdgeToEdge
import androidx.activity.viewModels
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.safeDrawing
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.Scaffold
import androidx.compose.runtime.getValue
import androidx.compose.runtime.remember
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.example.data.local.AppSettingsManager
import com.example.ui.activation.ActivationScreen
import com.example.ui.activation.ActivationViewModel
import com.example.ui.activation.AppScreenSection
import com.example.ui.categories.CategoriesScreen
import com.example.ui.lists.DeviceListsScreen
import com.example.ui.player.LivePlayerScreen
import com.example.ui.theme.LcPlayerTheme

class MainActivity : ComponentActivity() {

    private val activationViewModel: ActivationViewModel by viewModels()

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)

        // Aplica o Locale preferido salvo pelo usuário
        val savedLang = AppSettingsManager.getLanguage(this)
        AppSettingsManager.applyLanguage(this, savedLang)

        enableEdgeToEdge()
        setContent {
            LcPlayerTheme {
                val uiState by activationViewModel.uiState.collectAsStateWithLifecycle()

                Scaffold(
                    modifier = Modifier.fillMaxSize(),
                    contentWindowInsets = WindowInsets.safeDrawing
                ) { innerPadding ->
                    if (uiState.isResolvingStartupRoute) {
                        if (com.example.ui.activation.isTvDevice(this@MainActivity)) {
                            Box(
                                modifier = Modifier
                                    .fillMaxSize()
                                    .background(Color(0xFF050810)),
                                contentAlignment = Alignment.Center
                            ) {
                                CircularProgressIndicator(
                                    color = Color(0xFF0084FF)
                                )
                            }
                        } else {
                            com.example.ui.components.MobileStartupLoading()
                        }
                    } else {
                        when (uiState.currentSection) {
                            AppScreenSection.ACTIVATION -> {
                                ActivationScreen(
                                    viewModel = activationViewModel,
                                    modifier = Modifier.padding(innerPadding)
                                )
                            }
                            AppScreenSection.MY_LISTS -> {
                                DeviceListsScreen(
                                    viewModel = activationViewModel,
                                    modifier = Modifier.padding(innerPadding)
                                )
                            }
                            AppScreenSection.CONTENT_CATEGORIES -> {
                                CategoriesScreen(
                                    viewModel = activationViewModel,
                                    modifier = Modifier.padding(innerPadding)
                                )
                            }
                            AppScreenSection.LIVE_PLAYER -> {
                                val playerState = uiState.livePlayerState
                                if (playerState != null) {
                                    val rawLiveChannels = uiState.contentCategoriesState?.liveStreamsState?.channels ?: emptyList()
                                    val liveChannels = remember(rawLiveChannels, uiState.lastCheckedTimestamp) {
                                        rawLiveChannels.filter { !activationViewModel.isChannelProtected(it) }
                                    }
                                    LivePlayerScreen(
                                        playerState = playerState,
                                        categoryChannels = liveChannels,
                                        onBackClick = { activationViewModel.closeLivePlayer() },
                                        onPreviousChannel = { activationViewModel.playPreviousChannel() },
                                        onNextChannel = { activationViewModel.playNextChannel() },
                                        onSelectChannel = { channel -> activationViewModel.playLiveChannel(channel) },
                                        onSaveProgress = { pos, dur, completed ->
                                            activationViewModel.savePlayerEpisodeProgress(pos, dur, completed)
                                        },
                                        onEpisodeEnded = {
                                            activationViewModel.playNextSeriesEpisodeAutomatically()
                                        },
                                        onPlayerStateChange = { isPlaying, isBuffering, error ->
                                            activationViewModel.updatePlayerState(isPlaying, isBuffering, error)
                                        },
                                        onRetryFallbackFormat = { fallbackExtension ->
                                            activationViewModel.retryPlaybackWithAlternativeFormat(fallbackExtension)
                                        }
                                    )
                                } else {
                                    activationViewModel.closeLivePlayer()
                                }
                            }
                        }
                    }
                }
            }
        }
    }
}
