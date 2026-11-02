package com.lcplayer.windows.model

/**
 * Status de ativação do dispositivo no sistema LC Admin.
 */
enum class ActivationStatus(
    val title: String,
    val description: String
) {
    WAITING_ACTIVATION(
        title = "Aguardando ativação",
        description = "Cadastre este dispositivo no LC Admin para continuar."
    ),
    ACTIVE(
        title = "Dispositivo ativado",
        description = "Dispositivo ativado com sucesso no LC Admin."
    ),
    BLOCKED(
        title = "Dispositivo bloqueado",
        description = "Dispositivo bloqueado pelo administrador."
    ),
    EXPIRED(
        title = "Acesso vencido",
        description = "Período de acesso expirado. Renove sua assinatura."
    ),
    CONNECTION_ERROR(
        title = "Erro de conexão",
        description = "Não foi possível conectar ao servidor LC Admin."
    );

    companion object {
        fun fromStorage(value: String?): ActivationStatus {
            return entries.firstOrNull { it.name.equals(value, ignoreCase = true) }
                ?: WAITING_ACTIVATION
        }
    }
}
