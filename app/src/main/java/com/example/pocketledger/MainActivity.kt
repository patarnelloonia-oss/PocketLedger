package com.example.pocketledger

import android.os.Bundle
import androidx.activity.ComponentActivity
import androidx.activity.compose.setContent
import androidx.activity.enableEdgeToEdge
import androidx.lifecycle.viewmodel.compose.viewModel
import com.example.pocketledger.ui.PocketLedgerRoot
import com.example.pocketledger.ui.theme.PocketLedgerTheme
import com.example.pocketledger.ui.viewmodel.LedgerViewModel

class MainActivity : ComponentActivity() {
    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        enableEdgeToEdge()

        val app = application as PocketLedgerApp
        setContent {
            PocketLedgerTheme {
                val vm: LedgerViewModel = viewModel(
                    factory = LedgerViewModel.Factory(app.repository, app.proEntitlementManager)
                )
                PocketLedgerRoot(viewModel = vm)
            }
        }
    }
}
