package com.mewname.app

import android.content.Context
import androidx.test.core.app.ApplicationProvider
import com.mewname.app.domain.BackgroundAcronymStore
import com.mewname.app.domain.NameGenerator
import com.mewname.app.model.NamingConfig
import com.mewname.app.model.PokemonScreenData
import com.mewname.app.model.SpecialBackgroundType
import org.junit.After
import org.junit.Assert.*
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner

@RunWith(RobolectricTestRunner::class)
class BackgroundAcronymStoreTest {
    private val context = ApplicationProvider.getApplicationContext<Context>()
    private val goFest = "background_refs/location_cards/go_fest/sb_GoFest2025.png"
    private val learned = "learned/calibration/eventos_especiais/learned_1797261982250.webp"
    private val concierge = "background_refs/location_cards/eventos_especiais/sb_Concierge2025.png"

    @After fun clean() { context.getSharedPreferences(BackgroundAcronymStore.PREFS, 0).edit().clear().commit() }

    @Test fun onlyAnAcronymDifferentFromTheCategoryDefaultIsKept() {
        BackgroundAcronymStore.setAcronym(context, goFest, "  ★F25 ", "★GF")
        assertEquals("★F25", BackgroundAcronymStore.acronym(context, goFest))
        BackgroundAcronymStore.setAcronym(context, goFest, "★GF", "★GF")
        assertNull(BackgroundAcronymStore.acronym(context, goFest))
        BackgroundAcronymStore.setAcronym(context, goFest, "★ABCDEFGH", "★GF")
        assertEquals("★ABCDE", BackgroundAcronymStore.acronym(context, goFest))
    }

    @Test fun bundledReferenceIdentifiesItsCardOnlyForTheDetectedCategory() {
        BackgroundAcronymStore.setAcronym(context, goFest, "★F25", "★GF")
        assertEquals(goFest to "★F25", BackgroundAcronymStore.identify(context, goFest, SpecialBackgroundType.GO_FEST))
        assertNull(BackgroundAcronymStore.identify(context, goFest, SpecialBackgroundType.SPECIAL))
    }

    @Test fun learnedReferenceResolvesAfterBeingLinked() {
        assertNull(BackgroundAcronymStore.identify(context, learned, SpecialBackgroundType.SPECIAL))
        BackgroundAcronymStore.link(context, learned, concierge)
        BackgroundAcronymStore.setAcronym(context, concierge, "★CO", "★FE")
        assertEquals(concierge to "★CO", BackgroundAcronymStore.identify(context, learned, SpecialBackgroundType.SPECIAL))
        // A bundled card is its own identity and is never relinked.
        BackgroundAcronymStore.link(context, goFest, concierge)
        assertEquals(goFest, BackgroundAcronymStore.backgroundFor(context, goFest))
    }

    @Test fun releaseDatesNameBundledBackgroundsAndSortNewestFirst() {
        val dates = backgroundReleaseDates(context)
        val files = com.mewname.app.domain.SpecialBackgroundCatalog.files(context).map { it.substringAfterLast('/') }.toSet()
        assertTrue(dates.size > 250)
        assertEquals(emptySet<String>(), dates.keys - files)
        assertTrue(dates.values.all { it.matches(Regex("\\d{4}-\\d{2}-\\d{2}")) })
        val choices = loadBackgroundChoices(context)
        assertEquals("sb_Duolingo_2026.png", choices.first { it.releaseDate == "2026-11-17" }.assetPath.substringAfterLast('/'))
        val dated = choices.mapNotNull { it.releaseDate }
        assertEquals(dated.sortedDescending(), dated)
        assertTrue(choices.dropWhile { it.releaseDate != null }.all { it.releaseDate == null })
    }

    @Test fun ownAcronymReplacesTheCategorySymbolInTheName() {
        val generator = NameGenerator()
        val config = NamingConfig()
        val data = PokemonScreenData(hasSpecialBackground = true, specialBackgroundType = SpecialBackgroundType.SPECIAL)
        assertEquals("★FE", generator.specialBackgroundSymbol(data, config))
        assertEquals("★HE", generator.specialBackgroundSymbol(data.copy(specialBackgroundFile = concierge,
            specialBackgroundAcronym = "★HE"), config))
        assertNull(generator.specialBackgroundSymbol(data.copy(hasSpecialBackground = false, specialBackgroundAcronym = "★HE"), config))
    }
}
