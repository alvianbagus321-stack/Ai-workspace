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
        AgentMessageEntity::class,
        ApprovalRequestEntity::class,
        ExecutionEventEntity::class,
        ArtifactEntity::class,
        AgentSkillEntity::class,
        PromptInstructionEntity::class,
        ExternalToolEntity::class
    ],
    version = 4,
    exportSchema = false
)
abstract class NexaDatabase : RoomDatabase() {
    abstract fun workspaceDao(): WorkspaceDao
    abstract fun runtimeDao(): RuntimeDao
    abstract fun teamAndAgentDao(): TeamAndAgentDao
    abstract fun orchestrationDao(): OrchestrationDao
    abstract fun skillAndPromptDao(): SkillAndPromptDao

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

        fun getInstance(context: Context): NexaDatabase {
            return INSTANCE ?: synchronized(this) {
                INSTANCE ?: Room.databaseBuilder(
                    context.applicationContext,
                    NexaDatabase::class.java,
                    "nexa_agent_hub.db"
                )
                    .addMigrations(MIGRATION_1_2, MIGRATION_2_3, MIGRATION_3_4)
                    .build()
                    .also { INSTANCE = it }
            }
        }
    }
}

