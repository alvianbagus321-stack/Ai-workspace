package com.example.core.database

import android.content.Context
import androidx.room.Database
import androidx.room.Room
import androidx.room.RoomDatabase
import androidx.room.migration.Migration
import androidx.sqlite.db.SupportSQLiteDatabase

@Database(
    entities = [
        WorkspaceEntity::class,
        AgentRuntimeEntity::class,
        AuthProfileEntity::class,
        AgentTeamEntity::class,
        AgentEntity::class,
        TaskEntity::class,
        ChatSessionEntity::class,
        AgentMessageEntity::class,
        ApprovalRequestEntity::class,
        ExecutionEventEntity::class,
        ArtifactEntity::class,
        AgentSkillEntity::class,
        PromptInstructionEntity::class,
        ExternalToolEntity::class,
        CustomEndpointEntity::class
    ],
    version = 8,
    exportSchema = false
)
abstract class NexaDatabase : RoomDatabase() {
    abstract fun workspaceDao(): WorkspaceDao
    abstract fun runtimeDao(): RuntimeDao
    abstract fun teamAndAgentDao(): TeamAndAgentDao
    abstract fun orchestrationDao(): OrchestrationDao
    abstract fun skillAndPromptDao(): SkillAndPromptDao
    abstract fun customEndpointDao(): CustomEndpointDao

    companion object {
        @Volatile
        private var INSTANCE: NexaDatabase? = null

        val MIGRATION_1_2: Migration = object : Migration(1, 2) {
            override fun migrate(db: SupportSQLiteDatabase) {
                db.execSQL(
                    """
                    CREATE TABLE IF NOT EXISTS `agent_skills` (
                        `id` TEXT NOT NULL,
                        `name` TEXT NOT NULL,
                        `slug` TEXT NOT NULL,
                        `description` TEXT NOT NULL,
                        `category` TEXT NOT NULL,
                        `contentMarkdown` TEXT NOT NULL,
                        `sourceType` TEXT NOT NULL,
                        `sourceUrl` TEXT,
                        `localFilePath` TEXT,
                        `installedByAgent` TEXT,
                        `sharedWithAllAgents` INTEGER NOT NULL,
                        `enabled` INTEGER NOT NULL,
                        `createdAt` INTEGER NOT NULL,
                        `updatedAt` INTEGER NOT NULL,
                        PRIMARY KEY(`id`)
                    )
                    """.trimIndent()
                )
                db.execSQL("CREATE INDEX IF NOT EXISTS `index_agent_skills_slug` ON `agent_skills` (`slug`)")
                db.execSQL("CREATE INDEX IF NOT EXISTS `index_agent_skills_enabled` ON `agent_skills` (`enabled`)")
                db.execSQL("CREATE INDEX IF NOT EXISTS `index_agent_skills_sharedWithAllAgents` ON `agent_skills` (`sharedWithAllAgents`)")

                db.execSQL(
                    """
                    CREATE TABLE IF NOT EXISTS `prompt_instructions` (
                        `id` TEXT NOT NULL,
                        `title` TEXT NOT NULL,
                        `scope` TEXT NOT NULL,
                        `targetId` TEXT,
                        `content` TEXT NOT NULL,
                        `priority` INTEGER NOT NULL,
                        `sharedWithAllAgents` INTEGER NOT NULL,
                        `enabled` INTEGER NOT NULL,
                        `createdAt` INTEGER NOT NULL,
                        `updatedAt` INTEGER NOT NULL,
                        PRIMARY KEY(`id`)
                    )
                    """.trimIndent()
                )
                db.execSQL("CREATE INDEX IF NOT EXISTS `index_prompt_instructions_scope` ON `prompt_instructions` (`scope`)")
                db.execSQL("CREATE INDEX IF NOT EXISTS `index_prompt_instructions_enabled` ON `prompt_instructions` (`enabled`)")
            }
        }

        val MIGRATION_2_3: Migration = object : Migration(2, 3) {
            override fun migrate(db: SupportSQLiteDatabase) {
                db.execSQL(
                    """
                    CREATE TABLE IF NOT EXISTS `external_tools` (
                        `id` TEXT NOT NULL,
                        `name` TEXT NOT NULL,
                        `slug` TEXT NOT NULL,
                        `category` TEXT NOT NULL,
                        `binaryCommand` TEXT NOT NULL,
                        `defaultArgs` TEXT NOT NULL,
                        `installCommand` TEXT NOT NULL,
                        `skillUrl` TEXT,
                        `description` TEXT NOT NULL,
                        `installedInTermux` INTEGER NOT NULL,
                        `detectedPath` TEXT,
                        `sharedWithAllAgents` INTEGER NOT NULL,
                        `enabled` INTEGER NOT NULL,
                        `createdAt` INTEGER NOT NULL,
                        `updatedAt` INTEGER NOT NULL,
                        PRIMARY KEY(`id`)
                    )
                    """.trimIndent()
                )
                db.execSQL("CREATE INDEX IF NOT EXISTS `index_external_tools_slug` ON `external_tools` (`slug`)")
                db.execSQL("CREATE INDEX IF NOT EXISTS `index_external_tools_enabled` ON `external_tools` (`enabled`)")
                db.execSQL("CREATE INDEX IF NOT EXISTS `index_external_tools_sharedWithAllAgents` ON `external_tools` (`sharedWithAllAgents`)")
            }
        }

        val MIGRATION_3_4: Migration = object : Migration(3, 4) {
            override fun migrate(db: SupportSQLiteDatabase) {
                db.execSQL("ALTER TABLE `external_tools` ADD COLUMN `installedByAgent` TEXT")
            }
        }

        val MIGRATION_4_5: Migration = object : Migration(4, 5) {
            override fun migrate(db: SupportSQLiteDatabase) {
                db.execSQL(
                    """
                    CREATE TABLE IF NOT EXISTS `chat_sessions` (
                        `id` TEXT NOT NULL,
                        `workspaceId` TEXT NOT NULL,
                        `title` TEXT NOT NULL,
                        `selectedAgentId` TEXT,
                        `selectedAgentName` TEXT NOT NULL,
                        `createdAt` INTEGER NOT NULL,
                        `updatedAt` INTEGER NOT NULL,
                        PRIMARY KEY(`id`)
                    )
                    """.trimIndent()
                )
                db.execSQL("CREATE INDEX IF NOT EXISTS `index_chat_sessions_workspaceId` ON `chat_sessions` (`workspaceId`)")
                db.execSQL("CREATE INDEX IF NOT EXISTS `index_chat_sessions_updatedAt` ON `chat_sessions` (`updatedAt`)")
                db.execSQL("ALTER TABLE `agent_messages` ADD COLUMN `sessionId` TEXT NOT NULL DEFAULT 'session_default'")
                db.execSQL("CREATE INDEX IF NOT EXISTS `index_agent_messages_sessionId` ON `agent_messages` (`sessionId`)")
            }
        }

        val MIGRATION_5_6: Migration = object : Migration(5, 6) {
            override fun migrate(db: SupportSQLiteDatabase) {
                db.execSQL(
                    """
                    CREATE TABLE IF NOT EXISTS `custom_endpoints` (
                        `id` TEXT NOT NULL,
                        `name` TEXT NOT NULL,
                        `providerFormat` TEXT NOT NULL,
                        `baseUrl` TEXT NOT NULL,
                        `defaultModel` TEXT NOT NULL,
                        `apiKeyPreview` TEXT NOT NULL,
                        `customHeadersJson` TEXT NOT NULL,
                        `isDefault` INTEGER NOT NULL,
                        `enabled` INTEGER NOT NULL,
                        `createdAt` INTEGER NOT NULL,
                        `updatedAt` INTEGER NOT NULL,
                        PRIMARY KEY(`id`)
                    )
                    """.trimIndent()
                )
                db.execSQL("ALTER TABLE `agents` ADD COLUMN `customEndpointId` TEXT")
            }
        }

        val MIGRATION_6_7: Migration = object : Migration(6, 7) {
            override fun migrate(db: SupportSQLiteDatabase) {
                db.execSQL("ALTER TABLE `external_tools` ADD COLUMN `transportType` TEXT NOT NULL DEFAULT 'STDIO'")
                db.execSQL("ALTER TABLE `external_tools` ADD COLUMN `endpointUrl` TEXT")
                db.execSQL("ALTER TABLE `external_tools` ADD COLUMN `oauthStatus` TEXT NOT NULL DEFAULT 'NONE'")
                db.execSQL("ALTER TABLE `external_tools` ADD COLUMN `oauthAccountLabel` TEXT")
                db.execSQL("ALTER TABLE `external_tools` ADD COLUMN `discoveredToolsCsv` TEXT NOT NULL DEFAULT ''")
            }
        }

        val MIGRATION_7_8: Migration = object : Migration(7, 8) {
            override fun migrate(db: SupportSQLiteDatabase) {
                db.execSQL("ALTER TABLE `agents` ADD COLUMN `customAcpScript` TEXT NOT NULL DEFAULT ''")
                db.execSQL("ALTER TABLE `agent_runtimes` ADD COLUMN `customAcpScript` TEXT NOT NULL DEFAULT ''")
            }
        }

        fun getInstance(context: Context): NexaDatabase {
            return INSTANCE ?: synchronized(this) {
                INSTANCE ?: Room.databaseBuilder(
                    context.applicationContext,
                    NexaDatabase::class.java,
                    "nexa_agent_hub.db"
                )
                    .addMigrations(
                        MIGRATION_1_2,
                        MIGRATION_2_3,
                        MIGRATION_3_4,
                        MIGRATION_4_5,
                        MIGRATION_5_6,
                        MIGRATION_6_7,
                        MIGRATION_7_8
                    )
                    .fallbackToDestructiveMigration()
                    .build()
                    .also { INSTANCE = it }
            }
        }
    }
}

