package tv.boosty.app

import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Test

class PhoneLoginTest {
    @Test
    fun normalizesRussianEightPrefix() {
        assertEquals("+79991234567", normalizePhone("8 (999) 123-45-67"))
    }

    @Test
    fun keepsInternationalNumber() {
        assertEquals("+79991234567", normalizePhone("+7 999 123 45 67"))
    }

    @Test
    fun rejectsTooShortNumber() {
        assertNull(normalizePhone("12345"))
    }
}
