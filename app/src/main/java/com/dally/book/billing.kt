package com.dally.book

import android.content.Context

class BillingManager(private val ctx: Context) {
    // Заглушка: реальный Google Billing подключим на P4
    fun buy(context: Context, productId: String) {
        android.util.Log.d("Billing", "Buy: $productId (заглушка)")
    }

    fun restore() {
        android.util.Log.d("Billing", "Restore (заглушка)")
    }

    fun debugUnlockAll() {
        android.util.Log.d("Billing", "Debug unlock (заглушка)")
    }
}