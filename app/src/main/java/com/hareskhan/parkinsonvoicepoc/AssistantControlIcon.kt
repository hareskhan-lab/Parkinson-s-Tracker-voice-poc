package com.hareskhan.parkinsonvoicepoc

import android.graphics.*
import android.graphics.drawable.Drawable

/** Home playback controls; independent of the launcher-icon selection. */
class AssistantControlIcon(private val start:Boolean,private val pixels:Int):Drawable(){
    private val paint=Paint(Paint.ANTI_ALIAS_FLAG)
    override fun getIntrinsicWidth()=pixels
    override fun getIntrinsicHeight()=pixels
    override fun draw(canvas:Canvas){
        canvas.save();canvas.translate(bounds.left.toFloat(),bounds.top.toFloat());canvas.scale(bounds.width()/40f,bounds.height()/40f)
        val color=if(start)Color.rgb(30,216,189)else Color.rgb(244,146,136)
        paint.style=Paint.Style.FILL;paint.color=Color.argb(24,Color.red(color),Color.green(color),Color.blue(color));canvas.drawCircle(20f,20f,18f,paint)
        paint.style=Paint.Style.STROKE;paint.strokeWidth=1.6f;paint.color=color;canvas.drawCircle(20f,20f,18f,paint)
        paint.style=Paint.Style.FILL
        if(start){val path=Path();path.moveTo(16f,11f);path.lineTo(29f,20f);path.lineTo(16f,29f);path.close();canvas.drawPath(path,paint)}else canvas.drawRoundRect(12f,12f,28f,28f,2f,2f,paint)
        canvas.restore()
    }
    override fun setAlpha(alpha:Int){paint.alpha=alpha;invalidateSelf()}
    override fun setColorFilter(filter:ColorFilter?){paint.colorFilter=filter;invalidateSelf()}
    @Deprecated("Drawable opacity is no longer used") override fun getOpacity()=PixelFormat.TRANSLUCENT
}
