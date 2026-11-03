package com.lcplayer.windows.model

/**
 * Modelo seguro de metadados de lista exposto para a camada de apresentação (UI/ViewModel).
 * Contém estritamente informações não sensíveis para exibição visual, omitindo DNS, username e password.
 */
data class DeviceListSummary(
    val id: String,
    val title: String,
    val sourceName: String,
    val status: ListStatus,
    val formattedExpiration: String,
    val displayOrder: Int
)

/**
 * Converte um modelo completo de lista (com credenciais) em um resumo de metadados seguro.
 */
fun DeviceListModel.toSummary(): DeviceListSummary {
    return DeviceListSummary(
        id = id,
        title = title,
        sourceName = sourceName,
        status = status,
        formattedExpiration = formattedExpiration,
        displayOrder = displayOrder
    )
}
