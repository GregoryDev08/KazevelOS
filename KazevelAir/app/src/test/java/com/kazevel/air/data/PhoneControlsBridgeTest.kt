package com.kazevel.air.data

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Test

class PhoneControlsBridgeTest {

    @Test
    fun secureAdapterHookIsNullByDefaultForPlaySafety() {
        assertNull(PhoneUtilitiesHelper.secureAdapter)
    }

    @Test
    fun torchStateStartsOff() {
        assertFalse(PhoneUtilitiesHelper.isTorchOn())
    }

    @Test
    fun secureAdapterHookCanBeRegisteredAndCleared() {
        val fake = object : SecureSettingsAdapter {
            override fun tryToggle(context: android.content.Context, key: String): Pair<Boolean, String>? {
                return true to "OK:$key"
            }
        }
        try {
            PhoneUtilitiesHelper.secureAdapter = fake
            assertEquals(fake, PhoneUtilitiesHelper.secureAdapter)
        } finally {
            PhoneUtilitiesHelper.secureAdapter = null
        }
        assertNull(PhoneUtilitiesHelper.secureAdapter)
    }
}
