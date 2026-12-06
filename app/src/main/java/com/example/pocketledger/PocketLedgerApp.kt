package com.example.pocketledger

import android.app.Application
import com.example.pocketledger.data.local.AppDatabase
import com.example.pocketledger.data.pro.ProEntitlementManager
import com.example.pocketledger.data.repository.LedgerRepository

class PocketLedgerApp : Application() {
    val database: AppDatabase by lazy { AppDatabase.getInstance(this) }
    val repository: LedgerRepository by lazy { LedgerRepository(database) }
    val proEntitlementManager: ProEntitlementManager by lazy { ProEntitlementManager(this) }
}
