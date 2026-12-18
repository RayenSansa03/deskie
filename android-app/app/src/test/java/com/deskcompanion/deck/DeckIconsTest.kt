package com.deskcompanion.deck

import com.deskcompanion.R
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Test

class DeckIconsTest {
    @Test fun `the coding tools show their logo`() {
        assertEquals(R.drawable.ic_brand_spotify, brandIconFor("spotify"))
        assertEquals(R.drawable.ic_brand_github, brandIconFor("github"))
        assertEquals(R.drawable.ic_brand_colab, brandIconFor("colab"))
        assertEquals(R.drawable.ic_brand_kaggle, brandIconFor("kaggle"))
    }

    @Test fun `other names keep the generic icons`() {
        assertNull(brandIconFor("folder"))
        assertNull(brandIconFor("unknown"))
    }
}
