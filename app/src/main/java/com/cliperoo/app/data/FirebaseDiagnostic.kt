package com.cliperoo.app.data

import com.google.firebase.auth.FirebaseAuthException
import com.google.firebase.firestore.FirebaseFirestoreException

/** Use controlled explanations. SDK exception text can include account details and document paths. */
internal fun firebaseDiagnostic(error: Throwable): String? {
    val causes = generateSequence(error) { it.cause?.takeUnless { cause -> cause === it } }.take(8).toList()
    val auth = causes.filterIsInstance<FirebaseAuthException>().firstOrNull()
    if (auth != null) return "${auth.errorCode} · " + when (auth.errorCode) {
        "ERROR_OPERATION_NOT_ALLOWED" -> "The project has not enabled this authentication provider."
        "ERROR_EMAIL_ALREADY_IN_USE", "ERROR_CREDENTIAL_ALREADY_IN_USE" -> "These credentials already belong to an account."
        "ERROR_INVALID_CREDENTIAL", "ERROR_WRONG_PASSWORD", "ERROR_USER_NOT_FOUND" -> "Check the account and credentials."
        "ERROR_WEAK_PASSWORD" -> "Choose a stronger password."
        else -> "Firebase rejected the authentication operation."
    }
    val firestore = causes.filterIsInstance<FirebaseFirestoreException>().firstOrNull()
    if (firestore != null) return "${firestore.code} · " + when (firestore.code) {
        FirebaseFirestoreException.Code.PERMISSION_DENIED -> "Rules rejected this identity, schema, or state transition."
        FirebaseFirestoreException.Code.UNAUTHENTICATED -> "Sign in before trying again."
        FirebaseFirestoreException.Code.UNAVAILABLE -> "Firestore is unreachable."
        FirebaseFirestoreException.Code.FAILED_PRECONDITION -> "Check project indexes and required document state."
        FirebaseFirestoreException.Code.INVALID_ARGUMENT -> "A field failed Firestore validation."
        FirebaseFirestoreException.Code.ABORTED -> "A conflicting transaction was aborted."
        else -> "Firestore could not complete the request."
    }
    return when (error) {
        is SocialException.NotAuthenticated, is SocialException.NetworkUnavailable,
        is SocialException.IdentityMismatch, is SocialException.InvalidProfile -> error.message
        else -> null
    }
}
