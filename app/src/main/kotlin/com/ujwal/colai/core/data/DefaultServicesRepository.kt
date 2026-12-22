package com.ujwal.colai.core.data

import android.content.Context
import android.util.Log
import com.ujwal.colai.core.database.AppDatabase
import com.ujwal.colai.core.database.ServiceDao
import com.ujwal.colai.core.database.SessionDao
import com.ujwal.colai.core.model.AIService
import com.ujwal.colai.core.model.Session
import com.ujwal.colai.core.security.EncryptedStorage
import java.util.UUID

/**
 * Repository responsible for initial database seeding of the 8 canonical AI services:
 * - ChatGPT
 * - Claude
 * - DeepSeek
 * - Grok
 * - Gemini
 * - Perplexity
 * - Meta AI
 * - Lumo
 *
 * Automatically provisions an isolated default session for each service on clean installation.
 */
class DefaultServicesRepository(
    private val serviceDao: ServiceDao,
    private val sessionDao: SessionDao,
    private val encryptedStorage: EncryptedStorage? = null
) {

    constructor(
        database: AppDatabase,
        encryptedStorage: EncryptedStorage? = null
    ) : this(
        serviceDao = database.serviceDao(),
        sessionDao = database.sessionDao(),
        encryptedStorage = encryptedStorage
    )

    companion object {
        private const val TAG = "DefaultServicesRepo"

        const val ID_CHATGPT = "chatgpt"
        const val ID_CLAUDE = "claude"
        const val ID_DEEPSEEK = "deepseek"
        const val ID_GROK = "grok"
        const val ID_GEMINI = "gemini"
        const val ID_PERPLEXITY = "perplexity"
        const val ID_META = "meta"
        const val ID_LUMO = "lumo"

        fun getDefaultIconResource(serviceId: String): Int? {
            return when (serviceId.lowercase()) {
                ID_CHATGPT -> com.ujwal.colai.R.drawable.ic_service_chatgpt
                ID_CLAUDE -> com.ujwal.colai.R.drawable.ic_service_claude
                ID_DEEPSEEK -> com.ujwal.colai.R.drawable.ic_service_deepseek
                ID_GROK -> com.ujwal.colai.R.drawable.ic_service_grok
                ID_GEMINI -> com.ujwal.colai.R.drawable.ic_service_gemini
                ID_PERPLEXITY -> com.ujwal.colai.R.drawable.ic_service_perplexity
                ID_META -> com.ujwal.colai.R.drawable.ic_service_meta
                ID_LUMO -> com.ujwal.colai.R.drawable.ic_service_lumo
                else -> null
            }
        }

        fun getDefaultIconUrl(serviceId: String): String? {
            return when (serviceId.lowercase()) {
                ID_CHATGPT -> "https://chatgpt.com/favicon.ico"
                ID_CLAUDE -> "https://claude.ai/favicon.ico"
                ID_DEEPSEEK -> "https://www.deepseek.com/favicon.ico"
                ID_GROK -> "https://grok.com/favicon.ico"
                ID_GEMINI -> "https://www.gstatic.com/lamda/images/favicon_v1_150160d13f3925574452.png"
                ID_PERPLEXITY -> "https://www.perplexity.ai/favicon.ico"
                ID_META -> "https://www.meta.ai/favicon.ico"
                ID_LUMO -> "https://lumo.proton.me/favicon.ico"
                else -> null
            }
        }

        /**
         * Returns the canonical static list of default AI services.
         */
        fun getDefaultServices(): List<AIService> {
            val now = System.currentTimeMillis()
            return listOf(
                AIService(
                    id = ID_CHATGPT,
                    name = "ChatGPT",
                    url = "https://chatgpt.com",
                    faviconUrl = "https://chatgpt.com/favicon.ico",
                    iconPath = null,
                    sortOrder = 0,
                    createdAt = now
                ),
                AIService(
                    id = ID_CLAUDE,
                    name = "Claude",
                    url = "https://claude.ai",
                    faviconUrl = "https://claude.ai/favicon.ico",
                    iconPath = null,
                    sortOrder = 1,
                    createdAt = now
                ),
                AIService(
                    id = ID_GEMINI,
                    name = "Gemini",
                    url = "https://gemini.google.com",
                    faviconUrl = "https://www.gstatic.com/lamda/images/favicon_v1_150160d13f3925574452.png",
                    iconPath = null,
                    sortOrder = 2,
                    createdAt = now
                ),
                AIService(
                    id = ID_GROK,
                    name = "Grok",
                    url = "https://grok.com",
                    faviconUrl = "https://grok.com/favicon.ico",
                    iconPath = null,
                    sortOrder = 3,
                    createdAt = now
                ),
                AIService(
                    id = ID_DEEPSEEK,
                    name = "DeepSeek",
                    url = "https://chat.deepseek.com",
                    faviconUrl = "https://www.deepseek.com/favicon.ico",
                    iconPath = null,
                    sortOrder = 4,
                    createdAt = now
                ),
                AIService(
                    id = ID_PERPLEXITY,
                    name = "Perplexity",
                    url = "https://www.perplexity.ai",
                    faviconUrl = "https://www.perplexity.ai/favicon.ico",
                    iconPath = null,
                    sortOrder = 5,
                    createdAt = now
                ),
                AIService(
                    id = ID_META,
                    name = "Meta AI",
                    url = "https://www.meta.ai/",
                    faviconUrl = "https://www.meta.ai/favicon.ico",
                    iconPath = null,
                    sortOrder = 6,
                    createdAt = now
                ),
                AIService(
                    id = ID_LUMO,
                    name = "Lumo",
                    url = "https://lumo.proton.me/guest",
                    faviconUrl = "https://lumo.proton.me/favicon.ico",
                    iconPath = null,
                    sortOrder = 7,
                    createdAt = now
                )
            )
        }

        fun create(context: Context): DefaultServicesRepository {
            val database = AppDatabase.getDatabase(context)
            val storage = EncryptedStorage.getInstance(context)
            return DefaultServicesRepository(database, storage)
        }
    }

    /**
     * Seeds default AI services and their initial default container sessions
     * if the database is currently empty.
     *
     * @return Number of services seeded (0 if already populated).
     */
    suspend fun seedIfEmpty(): Int {
        val existingServices = serviceDao.getAllServicesList()
        val existingById = existingServices.associateBy { it.id }

        // One-time homepage swap for existing installs where DeepSeek (2) still precedes Gemini (4)
        val existingDeepSeek = existingById[ID_DEEPSEEK]
        val existingGemini = existingById[ID_GEMINI]
        if (existingDeepSeek != null && existingGemini != null &&
            existingDeepSeek.sortOrder == 2 && existingGemini.sortOrder == 4
        ) {
            serviceDao.insertServices(
                listOf(
                    existingGemini.copy(sortOrder = 2),
                    existingDeepSeek.copy(sortOrder = 4)
                )
            )
        }

        val existingIds = existingById.keys
        val missingServices = getDefaultServices().filter { it.id !in existingIds }
        if (missingServices.isEmpty()) {
            Log.d(TAG, "All canonical default services already present (${existingIds.size} total), skipping seed.")
            return 0
        }

        val isFreshInstall = existingIds.isEmpty()
        Log.i(TAG, "Seeding ${missingServices.size} canonical AI services with initial container sessions...")

        val servicesToInsert = mutableListOf<AIService>()
        val sessionsToInsert = mutableListOf<Session>()

        for (service in missingServices) {
            val defaultSessionId = UUID.randomUUID().toString()
            val initialSession = Session(
                id = defaultSessionId,
                serviceId = service.id,
                accountName = "Personal",
                isDefault = true,
                lastAccessed = System.currentTimeMillis()
            )
            sessionsToInsert.add(initialSession)
            servicesToInsert.add(service.copy(widgetSessionId = null))
        }

        // Insert services first, then sessions (foreign key constraint)
        serviceDao.insertServices(servicesToInsert)
        sessionDao.insertSessions(sessionsToInsert)

        // Set default active service and widget target in preferences on fresh install
        if (isFreshInstall) {
            encryptedStorage?.let { storage ->
                if (storage.getActiveServiceId() == null) {
                    storage.setActiveServiceId(ID_CHATGPT)
                    val chatgptSession = sessionsToInsert.find { it.serviceId == ID_CHATGPT }
                    storage.setActiveSessionId(chatgptSession?.id)
                    storage.setWidgetTarget(EncryptedStorage.TARGET_HOMEPAGE, null)
                }
            }
        }

        Log.i(TAG, "Database successfully seeded with ${servicesToInsert.size} services and ${sessionsToInsert.size} isolated sessions.")
        return servicesToInsert.size
    }
}
