package com.example.sheets

import android.content.Context
import android.content.Intent
import android.content.IntentSender
import android.util.Log
import com.google.android.gms.auth.api.identity.AuthorizationRequest
import com.google.android.gms.auth.api.identity.Identity
import com.google.android.gms.common.api.Scope
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.tasks.await

sealed interface SheetsAuthOutcome {
    data class Authorized(val accessToken: String) : SheetsAuthOutcome
    data class NeedsConsent(val intentSender: IntentSender) : SheetsAuthOutcome
    data class Failed(val message: String) : SheetsAuthOutcome
}

object GoogleSheetsAuthManager {
    private const val TAG = "SheetsAuth"
    const val SHEETS_SCOPE = "https://www.googleapis.com/auth/spreadsheets"

    /**
     * Requests an OAuth 2.0 access token for Google Sheets via Google Play Services AuthorizationClient.
     * Access tokens are held only in memory by callers and are never written to disk or logs.
     */
    suspend fun requestSheetsAccess(context: Context): SheetsAuthOutcome {
        return try {
            val request = AuthorizationRequest.builder()
                .setRequestedScopes(listOf(Scope(SHEETS_SCOPE)))
                .build()
            val result = Identity.getAuthorizationClient(context)
                .authorize(request)
                .await()

            when {
                result.hasResolution() -> {
                    val sender = result.pendingIntent?.intentSender
                    if (sender != null) {
                        SheetsAuthOutcome.NeedsConsent(sender)
                    } else {
                        SheetsAuthOutcome.Failed("Dialog izin Google Sheets tidak tersedia.")
                    }
                }

                !result.accessToken.isNullOrBlank() -> {
                    SheetsAuthOutcome.Authorized(result.accessToken!!)
                }

                else -> {
                    SheetsAuthOutcome.Failed("Token akses Google Sheets tidak diterima.")
                }
            }
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            Log.w(TAG, "Sheets authorization error: ${e.message}")
            SheetsAuthOutcome.Failed(
                e.localizedMessage ?: "Gagal meminta izin akses Google Sheets."
            )
        }
    }

    fun extractTokenFromConsentResult(context: Context, data: Intent?): SheetsAuthOutcome {
        if (data == null) {
            return SheetsAuthOutcome.Failed("Izin akses Google Sheets dibatalkan.")
        }
        return try {
            val authResult = Identity.getAuthorizationClient(context)
                .getAuthorizationResultFromIntent(data)
            val token = authResult.accessToken
            if (!token.isNullOrBlank()) {
                SheetsAuthOutcome.Authorized(token)
            } else {
                SheetsAuthOutcome.Failed("Akses Google Sheets belum disetujui.")
            }
        } catch (e: Exception) {
            Log.w(TAG, "Failed to read Sheets consent result: ${e.message}")
            SheetsAuthOutcome.Failed(
                e.localizedMessage ?: "Gagal memproses persetujuan Google Sheets."
            )
        }
    }
}
