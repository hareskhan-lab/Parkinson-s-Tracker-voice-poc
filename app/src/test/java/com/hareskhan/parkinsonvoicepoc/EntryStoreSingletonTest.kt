package com.hareskhan.parkinsonvoicepoc

import android.app.Activity
import org.junit.Assert.*
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.Robolectric
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config

@RunWith(RobolectricTestRunner::class)
@Config(sdk = [34])
class EntryStoreSingletonTest {
    @Test fun constructorIsPrivateSoCallersMustUseShared() {
        assertTrue(
            "EntryStore constructor must remain private; use EntryStore.shared(context) so activities and receivers cannot hold divergent encrypted-ledger snapshots.",
            EntryStore::class.java.constructors.none { !it.isSynthetic }
        )
    }

    @Test fun sharedReturnsSameInstanceAcrossContextsInOneApplication() {
        val first = Robolectric.buildActivity(Activity::class.java).setup().get()
        val second = Robolectric.buildActivity(Activity::class.java).setup().get()
        assertSame(EntryStore.shared(first), EntryStore.shared(second))
        assertSame(EntryStore.shared(first), EntryStore.shared(first.applicationContext))
    }
}
