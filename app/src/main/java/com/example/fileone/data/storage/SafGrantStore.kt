package com.example.fileone.data.storage

import android.content.Context
import android.content.Intent
import android.net.Uri
import androidx.datastore.preferences.core.edit
import androidx.datastore.preferences.core.stringPreferencesKey
import androidx.datastore.preferences.preferencesDataStore
import dagger.hilt.android.qualifiers.ApplicationContext
import javax.inject.Inject
import javax.inject.Singleton
import kotlinx.coroutines.flow.first

private val Context.safGrantsDataStore by preferencesDataStore(name = "saf_grants")

/** 记录用户通过 SAF 授权的目录树，key 为目录绝对路径。 */
@Singleton
class SafGrantStore @Inject constructor(
    @ApplicationContext private val context: Context,
) {

    suspend fun save(path: String, treeUri: Uri) {
        runCatching {
            context.contentResolver.takePersistableUriPermission(
                treeUri,
                Intent.FLAG_GRANT_READ_URI_PERMISSION or Intent.FLAG_GRANT_WRITE_URI_PERMISSION,
            )
        }
        context.safGrantsDataStore.edit { prefs ->
            prefs[stringPreferencesKey(KEY_PREFIX + path)] = treeUri.toString()
        }
    }

    suspend fun uriFor(path: String): Uri? = all()[path]?.let(Uri::parse)

    suspend fun all(): Map<String, String> {
        val prefs = context.safGrantsDataStore.data.first()
        return prefs.asMap().entries.mapNotNull { (key, value) ->
            val raw = value as? String ?: return@mapNotNull null
            key.name.removePrefix(KEY_PREFIX) to raw
        }.toMap()
    }

    suspend fun revoke(path: String) {
        context.safGrantsDataStore.edit { it.remove(stringPreferencesKey(KEY_PREFIX + path)) }
    }

    private companion object {
        const val KEY_PREFIX = "tree:"
    }
}
