package com.hareskhan.parkinsonvoicepoc

import android.app.Activity
import android.graphics.Bitmap
import android.graphics.Canvas
import android.graphics.drawable.AdaptiveIconDrawable
import org.junit.Test
import org.junit.Assert.*
import org.junit.runner.RunWith
import org.robolectric.Robolectric
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config
import org.robolectric.annotation.GraphicsMode
import java.io.File

@RunWith(RobolectricTestRunner::class)
@Config(sdk=[26,34])
@GraphicsMode(GraphicsMode.Mode.NATIVE)
class LauncherIconTest {
    @Test fun launcherUsesSelectedAdaptiveArtworkAtMinimumAndModernAndroidVersions(){
        val a=Robolectric.buildActivity(Activity::class.java).setup().get()
        val info=a.packageManager.getApplicationInfo(a.packageName,0)
        assertTrue(info.icon!=0)
        val icon=info.loadIcon(a.packageManager)
        assertTrue(icon is AdaptiveIconDrawable)
        val adaptive=icon as AdaptiveIconDrawable
        assertNotNull(adaptive.foreground);assertNotNull(adaptive.background)
        if(android.os.Build.VERSION.SDK_INT>=33)assertNotNull(adaptive.monochrome)
        val round=a.resources.getIdentifier("ic_launcher_round","mipmap",a.packageName)
        assertTrue(round!=0);assertTrue(a.getDrawable(round) is AdaptiveIconDrawable)
        val bitmap=Bitmap.createBitmap(256,256,Bitmap.Config.ARGB_8888)
        adaptive.setBounds(0,0,256,256);adaptive.draw(Canvas(bitmap))
        assertTrue(android.graphics.Color.alpha(bitmap.getPixel(128,128))>0)
        val center=bitmap.getPixel(128,128)
        assertTrue(android.graphics.Color.red(center)>35 || android.graphics.Color.green(center)>35)
        for((x,y) in listOf(128 to 3,3 to 128,252 to 128,128 to 252)){
            val edge=bitmap.getPixel(x,y)
            assertTrue("Launcher mask crops the orb at $x,$y",android.graphics.Color.alpha(edge)==0 || (android.graphics.Color.red(edge)<32 && android.graphics.Color.green(edge)<34 && android.graphics.Color.blue(edge)<36))
        }
        val folder=File("build/testscreenshots").apply{mkdirs()}
        File(folder,"launcher-rhythm-glass-api${android.os.Build.VERSION.SDK_INT}.png").outputStream().use{bitmap.compress(Bitmap.CompressFormat.PNG,100,it)}
    }
}
