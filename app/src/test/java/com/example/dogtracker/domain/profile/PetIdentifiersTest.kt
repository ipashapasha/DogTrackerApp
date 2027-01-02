package com.example.dogtracker.domain.profile

import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Test

class PetIdentifiersTest {
    @Test
    fun `a chip number is stored without spaces`() {
        assertEquals("643098100012345", PetIdentifiers.normalizeChip(" 643 0981 0001 2345 "))
        assertEquals("643098100012345", PetIdentifiers.normalizeChip("643 098 100 012 345"))
        // Old AVID chips have letters.
        assertEquals("AVID123456789", PetIdentifiers.normalizeChip("avid 123 456 789"))
    }

    @Test
    fun `a tattoo keeps single spaces and capitals`() {
        assertEquals("ABC 1234", PetIdentifiers.normalizeTattoo("  abc   1234 "))
        assertEquals("КЛМ 123", PetIdentifiers.normalizeTattoo("клм 123"))
    }

    @Test
    fun `blank means none`() {
        assertNull(PetIdentifiers.normalizeChip("   "))
        assertNull(PetIdentifiers.normalizeTattoo(""))
    }

    @Test
    fun `a chip reads in groups of three`() {
        assertEquals("643 098 100 012 345", PetIdentifiers.displayChip("643098100012345"))
        assertEquals("123 456 789 0", PetIdentifiers.displayChip("1234567890"))
    }
}
