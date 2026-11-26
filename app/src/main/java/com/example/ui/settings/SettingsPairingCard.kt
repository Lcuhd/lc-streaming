package com.example.ui.settings

import androidx.compose.foundation.layout.*
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.QrCode
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.unit.dp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.example.R
import com.example.ui.activation.ActivationViewModel
import com.example.ui.activation.PairingQrPanel
import com.example.ui.theme.TvSurface
import com.example.ui.theme.TvSecondaryBlue

@Composable
internal fun SettingsPairingCard(
    viewModel: ActivationViewModel
) {
    var showPairing by remember { mutableStateOf(false) }

    OutlinedButton(
        onClick = { showPairing = true },
        modifier = Modifier.fillMaxWidth()
    ) {
        Icon(
            imageVector = Icons.Default.QrCode,
            contentDescription = null,
            tint = TvSecondaryBlue
        )

        Spacer(modifier = Modifier.width(10.dp))

        Text(
            text = stringResource(R.string.settings_qr_pairing),
            color = Color.White
        )
    }

    if (showPairing) {
        val pairingState by viewModel.pairingState
            .collectAsStateWithLifecycle()

        DisposableEffect(viewModel) {
            onDispose {
                viewModel.stopPairingSession()
            }
        }

        LaunchedEffect(viewModel) {
            viewModel.requestSettingsPairingQrCode()
        }

        AlertDialog(
            onDismissRequest = { showPairing = false },
            containerColor = TvSurface,
            title = {
                Text(
                    text = stringResource(R.string.settings_qr_pairing),
                    color = Color.White
                )
            },
            text = {
                Column(
                    modifier = Modifier
                        .fillMaxWidth()
                        .verticalScroll(rememberScrollState())
                ) {
                    PairingQrPanel(
                        state = pairingState,
                        onGenerate = viewModel::requestSettingsPairingQrCode
                    )
                }
            },
            confirmButton = {
                TextButton(
                    onClick = { showPairing = false }
                ) {
                    Text(
                        text = stringResource(R.string.btn_close),
                        color = TvSecondaryBlue
                    )
                }
            }
        )
    }
}