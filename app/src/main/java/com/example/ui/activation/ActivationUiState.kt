package com.example.ui.activation

import com.example.domain.model.ActivationStatus
import com.example.domain.model.ConnectionTestDialogState
import com.example.domain.model.DeviceListModel
import com.example.domain.model.ListContentCategoriesState
import com.example.domain.model.LivePlayerState
import com.example.domain.model.XtreamAuthResult
import com.example.domain.model.ShortEpgState

/**
 * Item de apresentação para o carrossel "Continuar assistindo" da Home.
 */
data class HomeContinueItem(
    val progressKey: String,
    val contentType: String,
    val contentId: String,
    val title: String,
    val imageUrl: String?,
    val episodeId: String,
    val seriesId: String,
    val seasonNum: Int?,
    val episodeNum: Int?,
    val positionMs: Long,
    val durationMs: Long,
    val progressFraction: Float
)

/**
 * Item de apresentação para o carrossel "Recentes" da Home.
 */
data class HomeRecentItem(
    val contentType: String,
    val contentId: String,
    val title: String,
    val imageUrl: String?,
    val recentTimestamp: Long,
    val categoryId: String
)

enum class AppScreenSection {
    ACTIVATION,
    MY_LISTS,
    CONTENT_CATEGORIES,
    LIVE_PLAYER
}

enum class ParentalProtectionsLoadState {
    NOT_LOADED,
    LOADING,
    LOADED,
    ERROR
}

data class ActivationUiState(
    val deviceId: String = "--:--:--:--:--:--",
    val key: String = "------",
    val status: ActivationStatus = ActivationStatus.WAITING_ACTIVATION,
    val isChecking: Boolean = false,
    val lastCheckedTimestamp: Long? = null,
    val toastFeedback: String? = null,
    val lastFeedbackMessage: String? = null,
    val showSystemInfoModal: Boolean = false,
    val isResolvingStartupRoute: Boolean = true,
    val parentalProtectionsLoadState: ParentalProtectionsLoadState = ParentalProtectionsLoadState.NOT_LOADED,

    // Seção atual da aplicação (Identificação, Minhas Listas, Categorias ou Player de TV)
    val currentSection: AppScreenSection = AppScreenSection.ACTIVATION,

    // Coleção de listas do dispositivo
    val lists: List<DeviceListModel> = emptyList(),
    val isLoadingLists: Boolean = false,
    val listsFeedbackMessage: String? = null,
    val selectedListId: String? = null,
    val isAutoSelectedList: Boolean = false,

    // Controle de exclusão de lista com confirmação obrigatória
    val listPendingDeletion: DeviceListModel? = null,
    val deletingListId: String? = null,

    // Teste de conexão Xtream da lista
    val testingConnectionListId: String? = null,
    val connectionTestDialogState: ConnectionTestDialogState? = null,
    val connectionTestResults: Map<String, XtreamAuthResult> = emptyMap(),

    // Estado das categorias da lista atualmente selecionada
    val contentCategoriesState: ListContentCategoriesState? = null,

    // Estado do player de reprodução de canal ao vivo
    val livePlayerState: LivePlayerState? = null,

    // Mapeamento de EPG curto por stream_id dos canais
    val channelEpgStates: Map<String, ShortEpgState> = emptyMap(),

    // Estado do carrossel "Continuar assistindo" (Home)
    val homeContinueItems: List<HomeContinueItem> = emptyList(),
    val isLoadingHomeContinue: Boolean = false,

    // Estado do carrossel "Recentes" (Home)
    val homeRecentItems: List<HomeRecentItem> = emptyList(),
    val isLoadingHomeRecent: Boolean = false
)
