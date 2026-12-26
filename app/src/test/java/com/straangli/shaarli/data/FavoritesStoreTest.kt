package com.straangli.shaarli.data

import org.junit.Assert.assertEquals
import org.junit.Assert.assertNotEquals
import org.junit.Assert.assertTrue
import org.junit.Test

class FavoritesStoreTest {
    private fun link(id: Int, url: String, title: String = "Titre") = ShaarliLink(
        id = id,
        title = title,
        url = url,
        description = "",
        tags = emptyList(),
        isPrivate = false,
        created = ""
    )

    @Test
    fun favoriteKeysAreScopedToInstanceAndUseServerId() {
        val first = linkFavoriteKeys(link(id = 42, url = "https://Example.test/path"), "https://one.test/")
        val sameLinkOtherInstance = linkFavoriteKeys(
            link(id = 42, url = "https://Example.test/path"),
            "https://two.test"
        )

        assertEquals(setOf("instance:https://one.test|id:42"), first)
        assertNotEquals(first, sameLinkOtherInstance)
    }

    @Test
    fun localNotesHaveDistinctKeysEvenWithoutUrl() {
        val first = linkFavoriteKeys(
            ensureLocalIdentity(link(id = 0, url = "", title = "Première note")),
            "https://one.test"
        )
        val second = linkFavoriteKeys(
            ensureLocalIdentity(link(id = 0, url = "", title = "Deuxième note")),
            "https://one.test"
        )

        assertEquals(1, first.size)
        assertTrue(first.single().startsWith("instance:https://one.test|local-id:"))
        assertNotEquals(first, second)
    }
}
