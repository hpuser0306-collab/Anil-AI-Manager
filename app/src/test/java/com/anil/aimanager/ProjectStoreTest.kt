package com.anil.aimanager

import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.RuntimeEnvironment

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
