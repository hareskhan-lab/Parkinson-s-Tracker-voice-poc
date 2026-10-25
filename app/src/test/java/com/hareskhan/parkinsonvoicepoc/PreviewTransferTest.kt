package com.hareskhan.parkinsonvoicepoc

import android.app.Activity
import android.content.ComponentName
import org.junit.Assert.*
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.Robolectric
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config

@RunWith(RobolectricTestRunner::class)
@Config(sdk=[34])
class PreviewTransferTest {
    @Test fun absentOrUnknownAppsCannotReceivePrivateRecords() {
        val a=Robolectric.buildActivity(Activity::class.java).setup().get()
        assertFalse(PreviewTransfer.trusted(a,"unrelated.app"))
        assertFalse(PreviewTransfer.trusted(a,PreviewTransfer.PREVIEW))
        assertFalse(PreviewTransfer.trusted(a,PreviewTransfer.TRACKER))
    }
    @Test fun exportWithoutTheTrustedCallingTrackerFinishesWithoutOpeningRecords() {
        val a=Robolectric.buildActivity(PreviewExportActivity::class.java).setup().get()
        assertTrue(a.isFinishing)
    }
    @Test fun releaseDoesNotExposeTheExportActivity() {
        val a=Robolectric.buildActivity(Activity::class.java).setup().get()
        val info=a.packageManager.getActivityInfo(ComponentName(a,PreviewExportActivity::class.java),0)
        assertEquals(BuildConfig.DEBUG,info.exported)
    }
}
