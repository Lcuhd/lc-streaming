package com.lcplayer.windows.model

/**
 * Status individual de cada lista atribuída ao dispositivo.
 */
enum class ListStatus(val label: String) {
    ACTIVE("Ativa"),
    BLOCKED("Bloqueada"),
    EXPIRED("Vencida"),
    UNKNOWN("Desconhecido");

    companion object {
        fun fromString(value: String?): ListStatus {
            return when (value?.lowercase()?.trim()) {
                "active", "ativo", "ativa" -> ACTIVE
                "blocked", "bloqueado", "bloqueada" -> BLOCKED
                "expired", "vencido", "vencida" -> EXPIRED
                else -> UNKNOWN
            }
        }
    }
}
