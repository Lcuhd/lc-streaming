package com.lcplayer.windows.model

/**
 * Representa as credenciais de identificação do dispositivo e preferências no LC Player Windows.
 *
 * @property deviceId Identificador único no formato visual AA:BB:CC:DD:EE:FF
 * @property key Chave numérica de 6 dígitos (ex: 728491)
 * @property status Status atual do dispositivo
 * @property createdAt Timestamp de geração/primeira inicialização
 * @property lastCheckedAt Timestamp da última verificação de status
 * @property primaryListId ID estável da lista principal preferida (sem armazenar credenciais Xtream)
 */
data class DeviceCredentials(
    val deviceId: String,
    val key: String,
    val status: ActivationStatus = ActivationStatus.WAITING_ACTIVATION,
    val createdAt: Long = System.currentTimeMillis(),
    val lastCheckedAt: Long? = null,
    val primaryListId: String? = null,
    val is24HourFormat: Boolean = true,
    val autoPlayNextEpisode: Boolean = true,
    val parentalPinHash: String? = null,
    val parentalPinSalt: String? = null,
    val parentalPinFailCount: Int = 0,
    val parentalPinLockedUntil: Long = 0L,
    val parentalControlEnabled: Boolean = false,
    val protectedContentKeys: List<String> = emptyList()
)
