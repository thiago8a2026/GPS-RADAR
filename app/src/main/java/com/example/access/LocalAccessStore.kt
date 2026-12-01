package com.example.access

import android.content.Context
import android.content.SharedPreferences
import com.example.service.OfflineSpoofStateStore
import org.json.JSONArray
import org.json.JSONObject

enum class AccessRole {
    ADMIN,
    CLIENT
}

data class SavedActivation(
    val accessCode: String,
    val displayIdentifier: String,
    val role: AccessRole,
    val status: SubscriptionAccessStatus,
    val expiresAt: String? = null,
    val activatedAtMs: Long = System.currentTimeMillis()
)

data class IssuedAccessEntry(
    val id: String,
    val label: String,
    val accessCode: String,
    val status: SubscriptionAccessStatus,
    val expiresAt: String?,
    val notes: String = ""
) {
    fun toUserAccessRecord(): UserAccessRecord {
        return UserAccessRecord(
            email = label,
            accessCode = accessCode,
            rawStatus = status,
            expiresAt = expiresAt,
            notes = notes
        )
    }
}

interface AccessPersistence {
    fun loadSavedActivation(): SavedActivation?
    fun saveActivation(activation: SavedActivation)
    fun clearActivation()

    fun loadIssuedEntries(): List<IssuedAccessEntry>
    fun upsertIssuedEntry(entry: IssuedAccessEntry)
    fun deleteIssuedEntry(idOrLabel: String)
}

/**
 * Persistencia local en SharedPreferences para recordar la activación validada del dispositivo
 * y el registro local de códigos generados desde el Panel Administrador.
 */
class SharedPreferencesAccessStore(context: Context) : AccessPersistence {

    private val appContext: Context = context.applicationContext ?: context
    private val prefs: SharedPreferences = appContext
        .getSharedPreferences(PREFS_NAME, Context.MODE_PRIVATE)

    override fun loadSavedActivation(): SavedActivation? {
        return runCatching {
            val raw = prefs.getString(KEY_SAVED_ACTIVATION, null)?.trim().orEmpty()
            if (raw.isEmpty()) return null
            val json = JSONObject(raw)
            val code = json.optString("accessCode", "").trim()
            val identifier = json.optString("displayIdentifier", "").trim()
            val roleName = json.optString("role", AccessRole.CLIENT.name)
            val statusStr = json.optString("status", SubscriptionAccessStatus.PENDIENTE.firestoreValue)
            val expiresAt = json.optString("expiresAt", "").trim().takeIf { it.isNotEmpty() }
            val activatedAt = json.optLong("activatedAtMs", System.currentTimeMillis())

            if (code.isEmpty() && identifier.isEmpty()) return null
            SavedActivation(
                accessCode = code,
                displayIdentifier = identifier.ifEmpty { code },
                role = runCatching { AccessRole.valueOf(roleName) }.getOrDefault(AccessRole.CLIENT),
                status = SubscriptionAccessStatus.fromString(statusStr),
                expiresAt = expiresAt,
                activatedAtMs = activatedAt
            )
        }.getOrNull()
    }

    override fun saveActivation(activation: SavedActivation) {
        runCatching {
            val json = JSONObject().apply {
                put("accessCode", activation.accessCode)
                put("displayIdentifier", activation.displayIdentifier)
                put("role", activation.role.name)
                put("status", activation.status.firestoreValue)
                put("expiresAt", activation.expiresAt ?: "")
                put("activatedAtMs", activation.activatedAtMs)
            }
            prefs.edit().putString(KEY_SAVED_ACTIVATION, json.toString()).apply()
            OfflineSpoofStateStore.setActivated(
                context = appContext,
                activated = activation.status == SubscriptionAccessStatus.ACTIVO
            )
        }
    }

    override fun clearActivation() {
        runCatching {
            prefs.edit().remove(KEY_SAVED_ACTIVATION).apply()
            OfflineSpoofStateStore.setActivated(appContext, false)
        }
    }

    override fun loadIssuedEntries(): List<IssuedAccessEntry> {
        return runCatching {
            val raw = prefs.getString(KEY_ISSUED_CODES, null)?.trim().orEmpty()
            if (raw.isEmpty()) return emptyList()
            val array = JSONArray(raw)
            buildList {
                for (i in 0 until array.length()) {
                    val obj = array.optJSONObject(i) ?: continue
                    val id = obj.optString("id", "").trim()
                    val label = obj.optString("label", "").trim()
                    val code = obj.optString("accessCode", "").trim()
                    if (id.isEmpty() && label.isEmpty()) continue
                    add(
                        IssuedAccessEntry(
                            id = id.ifEmpty { label },
                            label = label.ifEmpty { id },
                            accessCode = code,
                            status = SubscriptionAccessStatus.fromString(obj.optString("status")),
                            expiresAt = obj.optString("expiresAt", "").trim().takeIf { it.isNotEmpty() },
                            notes = obj.optString("notes", "").trim()
                        )
                    )
                }
            }
        }.getOrDefault(emptyList())
    }

    override fun upsertIssuedEntry(entry: IssuedAccessEntry) {
        val current = loadIssuedEntries().toMutableList()
        val existingIdx = current.indexOfFirst {
            it.id.equals(entry.id, ignoreCase = true) ||
                it.label.equals(entry.label, ignoreCase = true) ||
                (entry.accessCode.isNotBlank() && it.accessCode.equals(entry.accessCode, ignoreCase = true))
        }
        if (existingIdx >= 0) {
            current[existingIdx] = entry
        } else {
            current.add(0, entry)
        }
        persistIssuedEntries(current)
    }

    override fun deleteIssuedEntry(idOrLabel: String) {
        val target = idOrLabel.trim()
        val updated = loadIssuedEntries().filterNot {
            it.id.equals(target, ignoreCase = true) ||
                it.label.equals(target, ignoreCase = true) ||
                it.accessCode.equals(target, ignoreCase = true)
        }
        persistIssuedEntries(updated)
    }

    private fun persistIssuedEntries(entries: List<IssuedAccessEntry>) {
        runCatching {
            val array = JSONArray()
            entries.forEach { entry ->
                array.put(
                    JSONObject().apply {
                        put("id", entry.id)
                        put("label", entry.label)
                        put("accessCode", entry.accessCode)
                        put("status", entry.status.firestoreValue)
                        put("expiresAt", entry.expiresAt ?: "")
                        put("notes", entry.notes)
                    }
                )
            }
            prefs.edit().putString(KEY_ISSUED_CODES, array.toString()).apply()
        }
    }

    private companion object {
        const val PREFS_NAME = "gps_anthi_access_prefs"
        const val KEY_SAVED_ACTIVATION = "saved_activation_json"
        const val KEY_ISSUED_CODES = "issued_access_codes_json"
    }
}
