package dev.eggmasonvalue.applibrary.library

import org.json.JSONObject
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

class LibraryTest {
    @Test
    fun loadsLegacyJsonWithoutUserCategories() {
        val library = Library.fromJson("""{"sortedAt":42,"categories":[{"name":"Maps","apps":["map/.Main"]}]}""")

        assertEquals(Library(listOf(Category("Maps", setOf("map/.Main"))), 42), library)
        assertFalse(JSONObject(library.toJson()).has("userCategories"))
    }

    @Test
    fun roundTripsUserFoldersWithAndWithoutQueries() {
        val library =
            Library(
                listOf(Category("Maps", setOf("map/.Main"))),
                42,
                listOf(UserCategory("Hiking", setOf("map/.Main", "trail/.Main"), "Apps for hiking"), UserCategory("Empty", emptySet())),
            )

        val json = library.toJson()
        assertEquals(library, Library.fromJson(json))
        assertFalse(JSONObject(json).getJSONArray("userCategories").getJSONObject(1).has("query"))
    }

    @Test
    fun exactLookupPrefersAutomaticFoldersAndFindsUserFolders() {
        val maps = Category("Maps", setOf("auto"))
        val library = Library(listOf(maps), 42, listOf(UserCategory("Maps", setOf("user")), UserCategory("Hiking", setOf("user"))))

        assertEquals(maps, library["Maps"])
        assertEquals(Category("Hiking", setOf("user")), library["Hiking"])
        assertNull(library["hiking"])
        assertTrue(library.hasCategoryNameIgnoreCase("MAPS"))
        assertTrue(library.hasCategoryNameIgnoreCase("HIKING"))
        assertFalse(library.hasCategoryNameIgnoreCase("Music"))
    }

    @Test
    fun retainPrunesBothKindsButKeepsEmptyQueryFolders() {
        val library =
            Library(
                listOf(Category("Maps", setOf("keep", "remove")), Category("Games", setOf("remove"))),
                42,
                listOf(
                    UserCategory("Hiking", setOf("keep", "remove")),
                    UserCategory("Manual", setOf("remove")),
                    UserCategory("Query", setOf("remove"), "Search"),
                ),
            )

        val retained = library.retain(setOf("keep"))
        assertEquals(listOf(Category("Maps", setOf("keep"))), retained.categories)
        assertEquals(listOf(UserCategory("Hiking", setOf("keep")), UserCategory("Query", emptySet(), "Search")), retained.userCategories)
        assertEquals(library.sortedAt, retained.sortedAt)
    }

    @Test
    fun plusAddsOnlyAutomaticPlacementsAndPreservesUserFolders() {
        val library =
            Library(
                listOf(Category("Maps", setOf("existing")), Category("Games", emptySet())),
                42,
                listOf(UserCategory("Hiking", setOf("manual"), "Hiking apps")),
            )

        val result = library.plus(mapOf("new" to "Maps", "ignored" to "Hiking"))
        assertEquals(listOf(Category("Maps", setOf("existing", "new"))), result.categories)
        assertEquals(setOf("existing", "new"), result.placed)
        assertEquals(library.userCategories, result.userCategories)
        assertEquals(library.sortedAt, result.sortedAt)
    }

    @Test
    fun renamesAndDeletesUserFoldersWithValidation() {
        val library =
            Library(
                listOf(Category("Maps", setOf("a"))),
                42,
                listOf(UserCategory("Hiking", setOf("a"), "Trails"), UserCategory("Work", setOf("b"))),
            )

        val renamed = library.renameUserCategory("Hiking", "  Outdoors  ")
        assertEquals(
            listOf(UserCategory("Outdoors", setOf("a"), "Trails"), UserCategory("Work", setOf("b"))),
            renamed.userCategories,
        )
        // Case-only rename of the same folder is allowed.
        assertEquals(
            "outdoors",
            renamed
                .renameUserCategory("Outdoors", "outdoors")
                .userCategories
                .first()
                .name,
        )
        // Duplicate or blank names are rejected.
        org.junit.Assert.assertThrows(IllegalArgumentException::class.java) { library.renameUserCategory("Hiking", "maps") }
        org.junit.Assert.assertThrows(IllegalArgumentException::class.java) { library.renameUserCategory("Hiking", "WORK") }
        org.junit.Assert.assertThrows(IllegalArgumentException::class.java) { library.renameUserCategory("Hiking", "   ") }

        val deleted = renamed.deleteUserCategory("Outdoors")
        assertEquals(listOf(UserCategory("Work", setOf("b"))), deleted.userCategories)
        assertEquals(library.categories, deleted.categories)
    }
}
