package com.anil.aimanager

import android.content.ContentValues
import android.content.Context
import android.database.sqlite.SQLiteDatabase
import android.database.sqlite.SQLiteOpenHelper

data class SavedProject(val id: String, val title: String, val updatedAt: Long, val clipCount: Int)
data class SavedClip(
    val uri: String, val name: String, val durationMs: Long,
    val startMs: Long, val endMs: Long, val sortOrder: Int
)

/** Stores project metadata and granted media URIs locally; never copies source media bytes. */
class ProjectStore(context: Context) :
    SQLiteOpenHelper(context.applicationContext, "anil_studio_projects.db", null, 2) {

    override fun onConfigure(db: SQLiteDatabase) {
        super.onConfigure(db)
        db.setForeignKeyConstraintsEnabled(true)
    }

    override fun onCreate(db: SQLiteDatabase) {
        db.execSQL("""CREATE TABLE projects (
            id TEXT PRIMARY KEY NOT NULL, title TEXT NOT NULL, updated_at INTEGER NOT NULL
        )""".trimIndent())
        createClipsTable(db)
        db.execSQL("CREATE INDEX idx_projects_updated ON projects(updated_at DESC)")
        db.execSQL("CREATE INDEX idx_clips_project_order ON clips(project_id, sort_order)")
    }

    private fun createClipsTable(db: SQLiteDatabase) {
        db.execSQL("""CREATE TABLE clips (
            project_id TEXT NOT NULL, uri TEXT NOT NULL, name TEXT NOT NULL,
            duration_ms INTEGER NOT NULL, start_ms INTEGER NOT NULL, end_ms INTEGER NOT NULL,
            sort_order INTEGER NOT NULL, PRIMARY KEY(project_id, sort_order),
            FOREIGN KEY(project_id) REFERENCES projects(id) ON DELETE CASCADE
        )""".trimIndent())
    }

    override fun onUpgrade(db: SQLiteDatabase, oldVersion: Int, newVersion: Int) {
        if (oldVersion < 2) {
            db.execSQL("DROP INDEX IF EXISTS idx_clips_project_order")
            db.execSQL("ALTER TABLE clips RENAME TO clips_v1")
            createClipsTable(db)
            db.execSQL("""INSERT INTO clips
                (project_id, uri, name, duration_ms, start_ms, end_ms, sort_order)
                SELECT project_id, uri, name, duration_ms, start_ms, end_ms, sort_order
                FROM clips_v1""".trimIndent())
            db.execSQL("DROP TABLE clips_v1")
            db.execSQL("CREATE INDEX idx_clips_project_order ON clips(project_id, sort_order)")
        }
    }

    fun saveProject(id: String, title: String, clips: List<SavedClip>) {
        val db = writableDatabase
        db.beginTransaction()
        try {
            val project = ContentValues().apply {
                put("id", id)
                put("title", title.ifBlank { "Untitled project" })
                put("updated_at", System.currentTimeMillis())
            }
            db.insertWithOnConflict("projects", null, project, SQLiteDatabase.CONFLICT_REPLACE)
            db.delete("clips", "project_id = ?", arrayOf(id))
            clips.forEach { clip ->
                val values = ContentValues().apply {
                    put("project_id", id); put("uri", clip.uri); put("name", clip.name)
                    put("duration_ms", clip.durationMs); put("start_ms", clip.startMs)
                    put("end_ms", clip.endMs); put("sort_order", clip.sortOrder)
                }
                db.insertOrThrow("clips", null, values)
            }
            db.setTransactionSuccessful()
        } finally { db.endTransaction() }
    }

    fun recentProjects(limit: Int = 12): List<SavedProject> {
        val result = mutableListOf<SavedProject>()
        readableDatabase.rawQuery(
            """SELECT p.id, p.title, p.updated_at,
                (SELECT COUNT(*) FROM clips c WHERE c.project_id = p.id)
                FROM projects p ORDER BY p.updated_at DESC LIMIT ?""",
            arrayOf(limit.coerceIn(1, 50).toString())
        ).use { cursor ->
            while (cursor.moveToNext()) result += SavedProject(
                cursor.getString(0), cursor.getString(1), cursor.getLong(2), cursor.getInt(3)
            )
        }
        return result
    }

    fun clips(projectId: String): List<SavedClip> {
        val result = mutableListOf<SavedClip>()
        readableDatabase.query(
            "clips", arrayOf("uri", "name", "duration_ms", "start_ms", "end_ms", "sort_order"),
            "project_id = ?", arrayOf(projectId), null, null, "sort_order ASC"
        ).use { cursor ->
            while (cursor.moveToNext()) result += SavedClip(
                cursor.getString(0), cursor.getString(1), cursor.getLong(2),
                cursor.getLong(3), cursor.getLong(4), cursor.getInt(5)
            )
        }
        return result
    }
}
