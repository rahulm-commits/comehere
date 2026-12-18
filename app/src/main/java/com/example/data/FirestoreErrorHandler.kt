package com.example.data

import android.util.Log
import com.google.firebase.auth.FirebaseAuth
import org.json.JSONArray
import org.json.JSONObject

enum class OperationType(val value: String) {
    CREATE("create"),
    UPDATE("update"),
    DELETE("delete"),
    LIST("list"),
    GET("get"),
    WRITE("write")
}

object FirestoreErrorHandler {
    private const val TAG = "FirestoreError"

    fun handleFirestoreError(
        error: Throwable,
        operationType: OperationType,
        path: String?,
        auth: FirebaseAuth = FirebaseAuth.getInstance()
    ): Nothing {
        val currentUser = auth.currentUser
        val providerArray = JSONArray()
        currentUser?.providerData?.forEach { info ->
            val obj = JSONObject()
            obj.put("providerId", info.providerId)
            obj.put("displayName", info.displayName ?: "")
            obj.put("email", info.email ?: "")
            obj.put("photoUrl", info.photoUrl?.toString() ?: "")
            providerArray.put(obj)
        }

        val authInfo = JSONObject().apply {
            put("userId", currentUser?.uid ?: JSONObject.NULL)
            put("email", currentUser?.email ?: JSONObject.NULL)
            put("emailVerified", currentUser?.isEmailVerified ?: JSONObject.NULL)
            put("isAnonymous", currentUser?.isAnonymous ?: JSONObject.NULL)
            put("tenantId", currentUser?.tenantId ?: JSONObject.NULL)
            put("providerInfo", providerArray)
        }

        val errInfo = JSONObject().apply {
            put("error", error.message ?: error.toString())
            put("authInfo", authInfo)
            put("operationType", operationType.value)
            put("path", path ?: JSONObject.NULL)
        }

        val jsonStr = errInfo.toString()
        Log.e(TAG, jsonStr)
        throw IllegalStateException("Firestore Error: $jsonStr", error)
    }
}
