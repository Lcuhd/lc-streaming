package com.example.ui.settings

import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.layout.*
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.example.ui.components.tvFocusable
import com.example.ui.theme.AppCorners
import com.example.ui.theme.TvCardBackground
import com.example.ui.theme.TvSecondaryBlue

@Composable
internal fun TvParentalPinInput(
    value: String,
    onValueChange: (String) -> Unit
) {
    val rows = listOf(
        listOf("1", "2", "3"),
        listOf("4", "5", "6"),
        listOf("7", "8", "9"),
        listOf("Limpar", "0", "Apagar")
    )

    Column(
        modifier = Modifier.fillMaxWidth(),
        verticalArrangement = Arrangement.spacedBy(6.dp)
    ) {
        Box(
            modifier = Modifier
                .fillMaxWidth()
                .height(40.dp)
                .clip(AppCorners.md)
                .background(TvCardBackground)
                .border(1.dp, TvSecondaryBlue, AppCorners.md),
            contentAlignment = Alignment.Center
        ) {
            Text(
                text = (0 until 4).joinToString("   ") {
                    if (it < value.length) "●" else "○"
                },
                color = Color.White,
                fontSize = 20.sp
            )
        }

        rows.forEach { keys ->
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.spacedBy(6.dp)
            ) {
                keys.forEach { key ->
                    Box(
                        modifier = Modifier
                            .weight(1f)
                            .height(36.dp)
                            .clip(AppCorners.md)
                            .background(TvCardBackground)
                            .tvFocusable(
                                shape = AppCorners.md,
                                focusBorderColor = TvSecondaryBlue,
                                focusedScale = 1.05f,
                                onClick = {
                                    when (key) {
                                        "Limpar" -> onValueChange("")
                                        "Apagar" -> onValueChange(value.dropLast(1))
                                        else -> {
                                            if (value.length < 4) {
                                                onValueChange(value + key)
                                            }
                                        }
                                    }
                                }
                            ),
                        contentAlignment = Alignment.Center
                    ) {
                        Text(
                            text = key,
                            color = Color.White,
                            fontSize = if (key.length == 1) 18.sp else 12.sp,
                            fontWeight = FontWeight.Bold
                        )
                    }
                }
            }
        }
    }
}