package com.cliperoo.app.wellbeing

import android.content.Context
import com.cliperoo.app.BuildConfig
import com.cliperoo.app.data.FirebaseClientProvider

private const val DEVICE_ACCOUNT = "device"
private const val SIGNED_OUT = "signed-out"

internal fun wellbeingAccount(context: Context): String {
    if (BuildConfig.SOCIAL_MODE != "LIVE") return DEVICE_ACCOUNT
    val auth = FirebaseClientProvider.clients(context)?.auth ?: return DEVICE_ACCOUNT
    return auth.currentUser?.uid?.let { "account-$it" } ?: SIGNED_OUT
}

/** Bind the legacy device-wide data once. Subsequent identities get an independent store. */
@Synchronized
internal fun wellbeingPrefs(context: Context, name: String, account: String = wellbeingAccount(context)):
    android.content.SharedPreferences {
    val index = context.getSharedPreferences("cliperoo_wellbeing_identity", Context.MODE_PRIVATE)
    val owner = index.getString("legacy-owner", null) ?: index.getString("cliperoo_wellbeing_v1", null)
        ?: index.getString("clipper_responses", null) ?: account.takeUnless { it == SIGNED_OUT }
    val durableOwner = if (owner != null && !index.contains("legacy-owner")) {
        owner.takeIf { index.edit().putString("legacy-owner", it).commit() }
    } else owner
    val suffix = if (durableOwner == account) "" else "_$account"
    return context.getSharedPreferences(name + suffix, Context.MODE_PRIVATE)
}
