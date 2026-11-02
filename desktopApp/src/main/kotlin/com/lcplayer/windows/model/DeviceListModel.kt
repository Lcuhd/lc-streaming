package com.lcplayer.windows.model

import java.text.SimpleDateFormat
import java.util.Calendar
import java.util.Date
import java.util.Locale

/**
 * Modelo de lista vinculada ao dispositivo no LC Admin.
 *
 * NOTA DE SEGURANÇA:
 * dns, username e password são mantidos exclusivamente em memória e NUNCA
 * são expostos em mensagens de log ou no toString() padrão do modelo.
 */
data class DeviceListModel(
    val id: String,
    val title: String,
    val sourceName: String,
    val dns: String = "",
    val username: String = "",
    val password: String = "",
    val status: ListStatus = ListStatus.ACTIVE,
    val rawStatus: String = "active",
    val expiresAt: String? = null,
    val formattedExpiration: String = formatExpiresAt(expiresAt),
    val displayOrder: Int = 0
) {
    override fun toString(): String {
        return "DeviceListModel(id='$id', title='$title', sourceName='$sourceName', status=$status, rawStatus='$rawStatus', expiresAt=$expiresAt, formattedExpiration='$formattedExpiration', displayOrder=$displayOrder, dns='***', username='***', password='***')"
    }
}

/**
 * Formata a data de validade da ativação no LC Player respeitando as regras de exibição:
 * 1. Data nula, vazia ou em branco -> "Ilimitado"
 * 2. Data no futuro a 10 anos ou mais em relação à data atual -> "Ilimitado"
 * 3. Data no futuro a menos de 10 anos -> data real formatada em "dd/MM/yyyy"
 * 4. Data vencida no passado -> data real formatada em "dd/MM/yyyy"
 */
fun formatAppExpiration(rawDate: String?): String {
    if (rawDate.isNullOrBlank()) return "Ilimitado"

    return try {
        val datePart = if (rawDate.contains("T")) {
            rawDate.substringBefore("T")
        } else {
            rawDate.take(10)
        }

        val parser = SimpleDateFormat("yyyy-MM-dd", Locale.US)
        val parsedDate: Date = parser.parse(datePart) ?: return "Ilimitado"

        val tenYearsFromNow = Calendar.getInstance().apply {
            add(Calendar.YEAR, 10)
        }.time

        if (!parsedDate.before(tenYearsFromNow)) {
            "Ilimitado"
        } else {
            val formatter = SimpleDateFormat("dd/MM/yyyy", Locale.getDefault())
            formatter.format(parsedDate)
        }
    } catch (_: Exception) {
        "Ilimitado"
    }
}

/**
 * Alias de compatibilidade para formatação de data de validade.
 */
fun formatExpiresAt(rawDate: String?): String = formatAppExpiration(rawDate)
