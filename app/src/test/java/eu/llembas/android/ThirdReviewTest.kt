package eu.llembas.android

import eu.llembas.android.ui.appended
import eu.llembas.android.ui.chat.composerPhoto
import eu.llembas.android.update.Updater
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

/** What the third review of the app found and fixed, each as the rule it now follows. */
class ThirdReviewTest {
    // --- The updater compares versions as the rest of the app does ------------------------------

    @Test
    fun aBetaIsOfferedTheReleaseItWasATestOf() {
        // What the website's manifest names is a release; the app asking may be one of its betas.
        assertTrue(Updater.newer("1.0.0", "1.0.0-beta.17"))
        assertTrue(Updater.newer("1.0.0", "1.0.0-beta.2"))
        assertFalse(Updater.newer("1.0.0-beta.17", "1.0.0"))
        assertFalse(Updater.newer("1.0.0", "1.0.0"))
    }

    @Test
    fun betasCompareByTheirNumberAndPatchesByTheirs() {
        assertTrue(Updater.newer("1.0.0-beta.10", "1.0.0-beta.9"))
        assertFalse(Updater.newer("1.0.0-beta.9", "1.0.0-beta.10"))
        assertTrue(Updater.newer("1.0.1", "1.0.0"))
        // The beta of a later patch is later than the release before it.
        assertTrue(Updater.newer("1.0.1-beta.1", "1.0.0"))
        assertFalse(Updater.newer("1.0.0", "1.0.1-beta.1"))
        assertTrue(Updater.newer("v1.2.0", "1.1.9"))
    }

    @Test
    fun aVersionThatCannotBeReadIsNeverLater() {
        assertFalse(Updater.newer("", "1.0.0"))
        assertFalse(Updater.newer("newest", "1.0.0"))
        assertFalse(Updater.newer("2.0", "1.0.0"))
        assertFalse(Updater.newer("1.0.1", "unknown"))
    }

    // --- A list read a page at a time never holds a row twice -----------------------------------

    @Test
    fun aPageThatArrivesTwiceAddsItsRowsOnce() {
        val held = listOf("a", "b")
        val once = appended(held, listOf("c", "d")) { it }
        assertEquals(listOf("a", "b", "c", "d"), once)
        // The same page again -- asked for twice while the first answer was on its way.
        assertEquals(once, appended(once, listOf("c", "d")) { it })
    }

    @Test
    fun aPageThatOverlapsTheListAddsOnlyWhatIsNew() {
        // The list was read again meanwhile and already holds part of the page.
        assertEquals(listOf("a", "b", "c", "d"), appended(listOf("a", "b", "c"), listOf("b", "c", "d")) { it })
        // A page that names a row twice itself.
        assertEquals(listOf("a", "b"), appended(listOf("a"), listOf("b", "b")) { it })
        assertEquals(listOf("a"), appended(listOf("a"), emptyList()) { it })
        assertEquals(listOf("a"), appended(emptyList(), listOf("a")) { it })
    }

    @Test
    fun rowsAreToldApartByTheirIdNotByWhatElseTheyHold() {
        val held = listOf("1" to "old title")
        val page = listOf("1" to "new title", "2" to "another")
        // The row held stays as it is; only the one not held is added.
        assertEquals(listOf("1" to "old title", "2" to "another"), appended(held, page) { it.first })
    }

    // --- Only the camera's photo is read with the app's own rights ------------------------------

    @Test
    fun thePhotoTakenForTheComposerIsTheAppsOwn() {
        val own = "eu.example.app.files"
        assertTrue(composerPhoto(own, listOf("camera", "photo-1.jpg"), own))
    }

    @Test
    fun nothingElseOfTheAppsOwnProviderIsAPhoto() {
        val own = "eu.example.app.files"
        // A copy of one of the account's files, held for another app.
        assertFalse(composerPhoto(own, listOf("shared", "1234", "notes.md"), own))
        assertFalse(composerPhoto(own, listOf("shared", "camera"), own))
        // Deeper than the folder, or the folder alone.
        assertFalse(composerPhoto(own, listOf("camera", "more", "photo-1.jpg"), own))
        assertFalse(composerPhoto(own, listOf("camera"), own))
        assertFalse(composerPhoto(own, emptyList(), own))
    }

    @Test
    fun anotherAppsAddressIsNeverThePhoto() {
        val own = "eu.example.app.files"
        assertFalse(composerPhoto("com.example.gallery", listOf("camera", "photo-1.jpg"), own))
        assertFalse(composerPhoto(null, listOf("camera", "photo-1.jpg"), own))
        // An authority is compared whole: one that merely ends like the app's is another's.
        assertFalse(composerPhoto("x.$own", listOf("camera", "photo-1.jpg"), own))
    }
}
