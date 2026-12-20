package com.anil.aimanager

import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.RuntimeEnvironment
import android.content.ContentValues
import android.database.sqlite.SQLiteDatabase

@RunWith(RobolectricTestRunner::class)
class ProjectStoreTest {

    @Test
    fun savesAndRestoresProjectAndOrderedClips() {
        val context = RuntimeEnvironment.getApplication()
        val store = ProjectStore(context)
        val projectId = "project-test-1"
        val clips = listOf(
            SavedClip("content://media/1", "one.mp4", 10_000, 500, 8_000, 0),
            SavedClip("content://media/2", "two.mp4", 7_000, 0, 6_000, 1)
        )

        store.saveProject(projectId, "Test edit", clips)

        val restored = store.clips(projectId)
        assertEquals(2, restored.size)
        assertEquals("one.mp4", restored[0].name)
        assertEquals(500L, restored[0].startMs)
        assertEquals(1, restored[1].sortOrder)
        val recent = store.recentProjects()
        assertTrue(recent.any { it.id == projectId && it.title == "Test edit" && it.clipCount == 2 })
        store.close()
    }

    @Test
    fun splitAndDuplicateClipsCanReuseTheSameSourceUri() {
        val context = RuntimeEnvironment.getApplication()
        val store = ProjectStore(context)
        val projectId = "project-test-duplicate-source"
        store.saveProject(
            projectId,
            "Split source",
            listOf(
                SavedClip("content://media/source", "source.mp4", 10_000, 0, 5_000, 0),
                SavedClip("content://media/source", "source.mp4 (Split 2)", 10_000, 5_000, 10_000, 1),
                SavedClip("content://media/source", "source.mp4 (Copy)", 10_000, 0, 10_000, 2)
            )
        )

        val restored = store.clips(projectId)
        assertEquals(3, restored.size)
        assertTrue(restored.all { it.uri == "content://media/source" })
        assertEquals(listOf(0, 1, 2), restored.map { it.sortOrder })
        store.close()
    }

    @Test
    fun upgradesLegacyUriPrimaryKeySchemaAndPreservesExistingClips() {
        val context = RuntimeEnvironment.getApplication()
        context.deleteDatabase("anil_studio_projects.db")
        val databaseFile = context.getDatabasePath("anil_studio_projects.db")
        databaseFile.parentFile?.mkdirs()
        val legacyDb = SQLiteDatabase.openOrCreateDatabase(databaseFile, null)
        legacyDb.execSQL("""CREATE TABLE projects (
            id TEXT PRIMARY KEY NOT NULL, title TEXT NOT NULL, updated_at INTEGER NOT NULL
        )""")
        legacyDb.execSQL("""CREATE TABLE clips (
            project_id TEXT NOT NULL, uri TEXT NOT NULL, name TEXT NOT NULL,
            duration_ms INTEGER NOT NULL, start_ms INTEGER NOT NULL, end_ms INTEGER NOT NULL,
            sort_order INTEGER NOT NULL, PRIMARY KEY(project_id, uri),
            FOREIGN KEY(project_id) REFERENCES projects(id) ON DELETE CASCADE
        )""")
        legacyDb.execSQL("INSERT INTO projects VALUES ('legacy-project', 'Legacy', 1)")
        legacyDb.execSQL("INSERT INTO clips VALUES ('legacy-project', 'content://old', 'old.mp4', 1000, 0, 1000, 0)")
        legacyDb.version = 1
        legacyDb.close()

        val store = ProjectStore(context)
        store.saveProject(
            "legacy-project",
            "Migrated project",
            listOf(
                SavedClip("content://same", "part 1", 2000, 0, 1000, 0),
                SavedClip("content://same", "part 2", 2000, 1000, 2000, 1)
            )
        )
        val clips = store.clips("legacy-project")
        assertEquals(2, clips.size)
        assertEquals("part 2", clips.last().name)
        store.close()
    }

    @Test
    fun replacingProjectSnapshotRemovesDeletedClips() {
        val context = RuntimeEnvironment.getApplication()
        val store = ProjectStore(context)
        val projectId = "project-test-2"
        store.saveProject(
            projectId, "Before",
            listOf(
                SavedClip("content://media/a", "a.mp4", 1000, 0, 1000, 0),
                SavedClip("content://media/b", "b.mp4", 1000, 0, 1000, 1)
            )
        )

        store.saveProject(
            projectId, "After",
            listOf(SavedClip("content://media/b", "b.mp4", 1000, 100, 900, 0))
        )

        val restored = store.clips(projectId)
        assertEquals(1, restored.size)
        assertEquals("b.mp4", restored.single().name)
        assertEquals(100L, restored.single().startMs)
        assertEquals("After", store.recentProjects().first { it.id == projectId }.title)
        store.close()
    }
}
